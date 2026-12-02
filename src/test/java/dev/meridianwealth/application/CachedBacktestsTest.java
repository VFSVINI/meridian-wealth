package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.application.port.BacktestCache;
import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.testsupport.SyntheticCandles;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CachedBacktestsTest {
    private static final class Cache implements BacktestCache {
        final Map<String, BacktestService.Result> map = new HashMap<>();
        Duration lastTtl;
        int puts;

        @Override public Optional<BacktestService.Result> get(String key) { return Optional.ofNullable(map.get(key)); }

        @Override public void put(String key, BacktestService.Result result, Duration ttl) {
            puts++;
            lastTtl = ttl;
            map.put(key, result);
        }
    }

    private static final List<Candle> WINDOW = SyntheticCandles.series(11, 300, 100, 0.2);

    @Test void theSecondIdenticalRunComesFromTheCacheAndIsStoredForTenMinutes() {
        Cache cache = new Cache();
        CachedBacktests b = new CachedBacktests(new BacktestService(), cache);
        var r1 = b.run("X", WINDOW, 40, -40, 300, 0.1, 252);
        var r2 = b.run("X", WINDOW, 40, -40, 300, 0.1, 252);
        assertThat(r2).isSameAs(r1);
        assertThat(cache.puts).isEqualTo(1);
        assertThat(cache.lastTtl).isEqualTo(Duration.ofMinutes(10));
    }

    @Test void anyChangeThatCanChangeTheResultChangesTheKey() {
        String base = CachedBacktests.key("X", 40, -40, 300, WINDOW, 0.1);
        assertThat(CachedBacktests.key("Y", 40, -40, 300, WINDOW, 0.1)).isNotEqualTo(base);
        assertThat(CachedBacktests.key("X", 41, -40, 300, WINDOW, 0.1)).isNotEqualTo(base);
        assertThat(CachedBacktests.key("X", 40, -41, 300, WINDOW, 0.1)).isNotEqualTo(base);
        assertThat(CachedBacktests.key("X", 40, -40, 200, WINDOW, 0.1)).isNotEqualTo(base);
        assertThat(CachedBacktests.key("X", 40, -40, 300, WINDOW, 0.2)).isNotEqualTo(base);
        assertThat(CachedBacktests.key("X", 40, -40, 300, WINDOW.subList(0, 299), 0.1)).as("janela menor").isNotEqualTo(base);
        assertThat(CachedBacktests.key("X", 40, -40, 300, WINDOW, 0.1)).as("mesma entrada, mesma chave").isEqualTo(base);
        List<Candle> changed = new java.util.ArrayList<>(WINDOW);
        Candle last = changed.get(changed.size() - 1);
        changed.set(changed.size() - 1, new Candle(last.time(), last.open(), last.high(), last.low(), last.close() + 0.01, last.volume()));
        assertThat(CachedBacktests.key("X", 40, -40, 300, changed, 0.1)).as("a última barra mudou de valor").isNotEqualTo(base);
    }
}
