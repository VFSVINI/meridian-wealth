package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.application.MarketServiceTest.InMemoryMarketData;
import dev.meridianwealth.application.port.SignalStore;
import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.Freshness;
import dev.meridianwealth.domain.forecast.ReturnForecast;
import dev.meridianwealth.testsupport.MutableClock;
import dev.meridianwealth.testsupport.SyntheticCandles;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ForecastServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");
    private final AtomicInteger sourceCalls = new AtomicInteger();
    private InMemoryMarketData data;
    private MarketService market;
    private MutableClock clock;
    private ForecastService service;

    @BeforeEach
    void setUp() {
        data = new InMemoryMarketData();
        SignalStore store = new SignalStore() {
            @Override public void save(SignalRecord record) { }

            @Override public List<SignalRecord> recent(String symbol, int limit) { return List.of(); }
        };
        market = new MarketService(data, store, new MarketServiceTest.CountingCache(), symbol -> Optional.empty(), new BacktestService());
        clock = new MutableClock(NOW);
        service = new ForecastService(market, () -> {
            sourceCalls.incrementAndGet();
            return List.of(new AssetHistory("A", "A", "Ação", 252, SyntheticCandles.series(1, 600, 100, 0.2), null), new AssetHistory("B", "B", "Ação", 252, SyntheticCandles.series(2, 600, 100, 0.2), null));
        }, clock);
    }

    private void withHistory(String symbol, long seed, int bars) {
        List<Candle> c = SyntheticCandles.series(seed, bars, 100, 0.25);
        data.histories.put(symbol, new HistoryResult(c, "Yahoo", c.get(c.size() - 1).time(), Freshness.DELAYED));
        market.loadHistories();
    }

    @Test void projectsThreeHorizonsWithOrderedBandsAndPricesFromTheLastClose() {
        withHistory("AAPL", 7, 300);
        ForecastService.View v = service.forecast("AAPL");
        assertThat(v.horizons()).extracting(ForecastService.HorizonForecast::horizon).containsExactly(5, 20, 60);
        double last = v.lastPrice();
        for (ForecastService.HorizonForecast h : v.horizons()) {
            assertThat(h.returns()).isSorted();
            assertThat(h.prices()).isSorted();
            for (int i = 0; i < 5; i++) assertThat(h.prices()[i]).isEqualTo(last * (1 + h.returns()[i]));
        }
        assertThat(v.lastBarTime()).isPositive();
        assertThat(v.symbol()).isEqualTo("AAPL");
    }

    @Test void anAssetWithTooFewBarsGetsNoProjectionNothingIsGuessed() {
        withHistory("AAPL", 7, 120);
        ForecastService.View v = service.forecast("AAPL");
        assertThat(v.horizons()).isEmpty();
    }

    @Test void anAssetWithoutHistoryHasNoHorizonsAndAnUnknownSymbolIsRejected() {
        assertThat(service.forecast("AAPL").horizons()).isEmpty();
        assertThatThrownBy(() -> service.forecast("NAO_EXISTE_XYZ")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("NAO_EXISTE_XYZ");
    }

    @Test void calibrationCoversEveryHorizonIsCachedForAnHourAndThenRefreshed() {
        ForecastService.Calibration c = service.calibration();
        assertThat(c.assets()).isEqualTo(2);
        assertThat(c.coverage()).extracting(x -> x.horizon()).containsExactly(5, 20, 60);
        assertThat(c.computedAt()).isEqualTo(NOW);
        service.calibration();
        clock.advance(Duration.ofMinutes(59));
        service.calibration();
        assertThat(sourceCalls.get()).as("dentro de uma hora não refaz").isEqualTo(1);
        clock.advance(Duration.ofMinutes(2));
        ForecastService.Calibration again = service.calibration();
        assertThat(sourceCalls.get()).isEqualTo(2);
        assertThat(again.computedAt()).isEqualTo(NOW.plus(Duration.ofMinutes(61)));
    }

    @Test void theProjectionCarriesTheSameCalibrationAsTheService() {
        withHistory("AAPL", 7, 300);
        assertThat(service.forecast("AAPL").calibration().coverage()).hasSize(ReturnForecast.HORIZONS.length);
    }
}
