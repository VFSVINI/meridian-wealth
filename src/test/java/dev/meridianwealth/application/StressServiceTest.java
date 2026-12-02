package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.application.port.HistoricalPricePort;
import dev.meridianwealth.domain.stress.StressTest.Series;
import dev.meridianwealth.testsupport.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StressServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    /** Série de 2008 a 2022 com um fechamento a cada 5 dias, subindo ou caindo pelo fator dado por dia. */
    private static Series series(double startValue, double factorPerStep) {
        List<LocalDate> d = new ArrayList<>();
        List<Double> c = new ArrayList<>();
        double v = startValue;
        for (LocalDate x = LocalDate.of(2008, 8, 20); x.isBefore(LocalDate.of(2022, 11, 10)); x = x.plusDays(5)) {
            d.add(x);
            c.add(v);
            v *= factorPerStep;
        }
        return new Series(d, c.stream().mapToDouble(Double::doubleValue).toArray());
    }

    private static final class FakePort implements HistoricalPricePort {
        final Map<String, Series> data = new HashMap<>();
        final Map<String, String> currency = new HashMap<>();
        final Map<String, Integer> calls = new HashMap<>();
        LocalDate lastFrom, lastTo;
        boolean boom;

        @Override public Optional<Series> closes(String symbol, LocalDate from, LocalDate to) {
            calls.merge(symbol, 1, Integer::sum);
            lastFrom = from;
            lastTo = to;
            if (boom) throw new IllegalStateException("x");
            return Optional.ofNullable(data.get(symbol));
        }

        @Override public Optional<String> currency(String symbol) { return Optional.ofNullable(currency.get(symbol)); }

        @Override public Optional<String> label(String symbol) { return Optional.of(symbol + " · nome"); }
    }

    private static FakePort port() {
        FakePort p = new FakePort();
        p.data.put("PETR4", series(10, 1.001));
        p.data.put("AAPL", series(100, 1.001));
        p.data.put("USDBRL", series(2, 1.0005));
        p.data.put("SPY", series(100, 1.001));
        p.data.put("IBOV", series(50_000, 1.001));
        p.currency.put("PETR4", "BRL");
        p.currency.put("AAPL", "USD");
        p.currency.put("USDBRL", "BRL");
        return p;
    }

    @Test void runsAllFiveScenariosWithReferencesAndTheLabelOfEachAsset() {
        StressService s = new StressService(port(), new MutableClock(NOW));
        StressService.View v = s.run(List.of(new StressService.Position("PETR4", 1000), new StressService.Position("AAPL", 500)));
        assertThat(v.scenarios()).hasSize(5);
        assertThat(v.unknownSymbols()).isEmpty();
        var first = v.scenarios().get(0);
        assertThat(first.result().positions()).extracting(p -> p.label()).containsExactlyInAnyOrder("PETR4 · nome", "AAPL · nome");
        assertThat(first.references()).extracting(StressService.Reference::symbol).containsExactly("SPY", "IBOV");
        assertThat(first.references().get(0).returnPercent()).isNotNull();
        assertThat(first.references().get(0).currency()).isEqualTo("USD");
        assertThat(first.result().usdReturnPercent()).isNotNull();
        assertThat(v.from()).isEqualTo(LocalDate.of(2008, 8, 29));
        assertThat(v.to()).isEqualTo(LocalDate.of(2022, 10, 26));
    }

    @Test void thePastDoesNotChangeSoEachSeriesIsFetchedOnceAcrossRuns() {
        FakePort p = port();
        StressService s = new StressService(p, new MutableClock(NOW));
        s.run(List.of(new StressService.Position("PETR4", 1000)));
        s.run(List.of(new StressService.Position("PETR4", 2000), new StressService.Position("AAPL", 100)));
        assertThat(p.calls.get("PETR4")).isEqualTo(1);
        assertThat(p.calls.get("AAPL")).isEqualTo(1);
        assertThat(p.calls.get("USDBRL")).isEqualTo(1);
        assertThat(p.calls.get("SPY")).isEqualTo(1);
    }

    @Test void aSourceThatFailedIsNotRetriedForTenMinutesAndThenIs() {
        FakePort p = port();
        p.data.remove("PETR4");
        MutableClock clock = new MutableClock(NOW);
        StressService s = new StressService(p, clock);
        var r1 = s.run(List.of(new StressService.Position("PETR4", 1000)));
        assertThat(r1.scenarios().get(0).result().positions().get(0).missing()).isEqualTo("sem série histórica");
        clock.advance(Duration.ofMinutes(5));
        s.run(List.of(new StressService.Position("PETR4", 1000)));
        assertThat(p.calls.get("PETR4")).as("dentro dos 10 minutos não consulta de novo").isEqualTo(1);
        p.data.put("PETR4", series(10, 1.001));
        clock.advance(Duration.ofMinutes(6));
        var r3 = s.run(List.of(new StressService.Position("PETR4", 1000)));
        assertThat(p.calls.get("PETR4")).isEqualTo(2);
        assertThat(r3.scenarios().get(0).result().positions().get(0).returnPercent()).isNotNull();
    }

    @Test void anExceptionFromTheSourceCountsAsMissingDataNotACrash() {
        FakePort p = port();
        p.boom = true;
        var v = new StressService(p, new MutableClock(NOW)).run(List.of(new StressService.Position("PETR4", 1000)));
        assertThat(v.scenarios().get(0).result().positions().get(0).missing()).isEqualTo("sem série histórica");
        assertThat(v.scenarios().get(0).references().get(0).returnPercent()).isNull();
    }

    @Test void duplicateSymbolsAreMergedUnknownOnesAreListedAndSymbolsAreNormalised() {
        StressService s = new StressService(port(), new MutableClock(NOW));
        var v = s.run(List.of(new StressService.Position("petr4", 1000), new StressService.Position(" PETR4 ", 500), new StressService.Position("NOPE", 100)));
        assertThat(v.unknownSymbols()).containsExactly("NOPE");
        var pos = v.scenarios().get(0).result().positions();
        assertThat(pos).hasSize(1);
        assertThat(pos.get(0).valueBrl()).isEqualTo(1500.0);
    }

    @Test void invalidInputIsRefusedBeforeAnyWork() {
        FakePort p = port();
        StressService s = new StressService(p, new MutableClock(NOW));
        assertThatThrownBy(() -> s.run(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.run(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.run(List.of(new StressService.Position("PETR4", 0)))).hasMessageContaining("Valor inválido");
        assertThatThrownBy(() -> s.run(List.of(new StressService.Position("PETR4", -5)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.run(List.of(new StressService.Position("PETR4", Double.NaN)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.run(List.of(new StressService.Position(" ", 10)))).hasMessageContaining("sem ativo");
        assertThatThrownBy(() -> s.run(List.of(new StressService.Position("NOPE", 10)))).hasMessageContaining("Nenhum ativo conhecido");
        List<StressService.Position> many = new ArrayList<>();
        for (int i = 0; i < StressService.MAX_POSITIONS + 1; i++) many.add(new StressService.Position("S" + i, 10));
        assertThatThrownBy(() -> s.run(many)).hasMessageContaining("No máximo " + StressService.MAX_POSITIONS);
        assertThat(p.calls).as("nada foi buscado").isEmpty();
        List<StressService.Position> exactly = new ArrayList<>();
        for (int i = 0; i < StressService.MAX_POSITIONS; i++) exactly.add(new StressService.Position("PETR4", 10));
        assertThat(s.run(exactly).scenarios()).as("o limite é inclusivo, e iguais se juntam").hasSize(5);
    }

    @Test void theSeriesCacheIsBoundedSoAVisitorCannotFillTheMemoryWithOneSymbolAfterAnother() {
        FakePort p = port();
        for (int i = 0; i < StressService.MAX_CACHED_SERIES + 40; i++) {
            p.data.put("S" + i, series(10, 1.001));
            p.currency.put("S" + i, "BRL");
        }
        StressService s = new StressService(p, new MutableClock(NOW));
        for (int i = 0; i < StressService.MAX_CACHED_SERIES + 40; i++) s.run(List.of(new StressService.Position("S" + i, 10)));
        assertThat(s.cachedSeries()).isEqualTo(StressService.MAX_CACHED_SERIES);
        int before = p.calls.get("S0");
        s.run(List.of(new StressService.Position("S0", 10)));
        assertThat(p.calls.get("S0")).as("a mais antiga saiu do cache e volta a ser buscada").isEqualTo(before + 1);
        int recent = p.calls.get("S" + (StressService.MAX_CACHED_SERIES + 39));
        s.run(List.of(new StressService.Position("S" + (StressService.MAX_CACHED_SERIES + 39), 10)));
        assertThat(p.calls.get("S" + (StressService.MAX_CACHED_SERIES + 39))).as("a recente continua guardada").isEqualTo(recent);
    }
}
