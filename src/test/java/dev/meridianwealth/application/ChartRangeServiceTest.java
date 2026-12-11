package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.application.port.RangeChartPort;
import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.ChartRange;
import dev.meridianwealth.testsupport.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ChartRangeServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T15:00:00Z");
    private final AtomicInteger calls = new AtomicInteger();
    private final MutableClock clock = new MutableClock(NOW);
    private volatile boolean up = true;
    private final ChartRangeService service = new ChartRangeService((symbol, range) -> {
        calls.incrementAndGet();
        if (!up) return Optional.empty();
        return Optional.of(new RangeChartPort.Chart(range, "Yahoo", "UTC", List.of(new Candle(1, 1, 1, 1, 1, 1), new Candle(2, 1, 1, 1, 1, 1))));
    }, clock);

    @Test void cachesIntradayForAMinuteAndLongerRangesForAnHour() {
        assertThat(service.chart("petr4", ChartRange.D1)).isPresent();
        service.chart("PETR4", ChartRange.D1);
        assertThat(calls.get()).as("símbolo em qualquer caixa é o mesmo ativo").isEqualTo(1);
        clock.advance(Duration.ofSeconds(61));
        service.chart("PETR4", ChartRange.D1);
        assertThat(calls.get()).isEqualTo(2);
        service.chart("PETR4", ChartRange.Y5);
        clock.advance(Duration.ofMinutes(59));
        service.chart("PETR4", ChartRange.Y5);
        assertThat(calls.get()).as("5A ainda vale dentro de uma hora").isEqualTo(3);
        clock.advance(Duration.ofMinutes(2));
        service.chart("PETR4", ChartRange.Y5);
        assertThat(calls.get()).isEqualTo(4);
    }

    @Test void aFailureIsRememberedForAMinuteAndThenRetried() {
        up = false;
        assertThat(service.chart("PETR4", ChartRange.M1)).isEmpty();
        service.chart("PETR4", ChartRange.M1);
        assertThat(calls.get()).isEqualTo(1);
        up = true;
        clock.advance(Duration.ofSeconds(61));
        assertThat(service.chart("PETR4", ChartRange.M1)).isPresent();
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test void differentRangesAndSymbolsAreCachedSeparately() {
        service.chart("PETR4", ChartRange.M1);
        service.chart("PETR4", ChartRange.M3);
        service.chart("VALE3", ChartRange.M1);
        assertThat(calls.get()).isEqualTo(3);
    }

    @Test void thePortThrowingIsTreatedAsNoDataAndTheCacheIsBounded() {
        ChartRangeService boom = new ChartRangeService((s, r) -> { throw new IllegalStateException("x"); }, clock);
        assertThat(boom.chart("PETR4", ChartRange.M1)).isEmpty();
        for (int i = 0; i < ChartRangeService.MAX_ENTRIES * 2; i++) service.chart("S" + i, ChartRange.M1);
        int before = calls.get();
        service.chart("S" + (ChartRangeService.MAX_ENTRIES * 2 - 1), ChartRange.M1);
        assertThat(calls.get()).as("o mais recente ainda está no cache").isEqualTo(before);
        service.chart("S0", ChartRange.M1);
        assertThat(calls.get()).as("o mais antigo saiu do cache").isEqualTo(before + 1);
    }
}
