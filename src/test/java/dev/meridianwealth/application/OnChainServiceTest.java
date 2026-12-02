package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.application.port.OnChainPort;
import dev.meridianwealth.testsupport.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class OnChainServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-02T12:00:00Z");
    private static final OnChainPort.Stablecoins S = new OnChainPort.Stablecoins(100, 0.01, 1, List.of(new OnChainPort.Stablecoin("T", "T", "fiat-backed", 100, null, 0.01, null)));
    private static final List<OnChainPort.ChainTvl> C = List.of(new OnChainPort.ChainTvl("Ethereum", "ETH", 50));

    private static final class Fake implements OnChainPort {
        final AtomicInteger calls = new AtomicInteger();
        volatile boolean up = true;
        public Optional<Stablecoins> stablecoins() { calls.incrementAndGet(); return up ? Optional.of(S) : Optional.empty(); }
        public Optional<List<ChainTvl>> chains() { return up ? Optional.of(C) : Optional.empty(); }
    }

    @Test void cachesForAnHourThenRefreshes() {
        Fake f = new Fake(); MutableClock clock = new MutableClock(NOW); OnChainService s = new OnChainService(f, clock);
        OnChainService.View v = s.view();
        assertThat(v.stablecoins()).isEqualTo(S);
        assertThat(v.chains()).isEqualTo(C);
        assertThat(v.unavailable()).isEmpty();
        clock.advance(Duration.ofMinutes(59)); s.view();
        assertThat(f.calls.get()).isEqualTo(1);
        clock.advance(Duration.ofMinutes(2)); s.view();
        assertThat(f.calls.get()).isEqualTo(2);
    }

    @Test void whenTheSourceIsDownNothingIsEstimatedAndItIsNotRetriedBeforeTheBackoff() {
        Fake f = new Fake(); f.up = false; MutableClock clock = new MutableClock(NOW); OnChainService s = new OnChainService(f, clock);
        OnChainService.View v = s.view();
        assertThat(v.stablecoins()).isNull();
        assertThat(v.chains()).isNull();
        assertThat(v.unavailable()).containsExactly("stablecoins", "chains");
        clock.advance(Duration.ofMinutes(1)); s.view();
        assertThat(f.calls.get()).isEqualTo(1);
        clock.advance(Duration.ofMinutes(2)); s.view();
        assertThat(f.calls.get()).isEqualTo(2);
    }

    @Test void theLastGoodDataSurvivesAFailureAfterTheCacheExpires() {
        Fake f = new Fake(); MutableClock clock = new MutableClock(NOW); OnChainService s = new OnChainService(f, clock);
        s.view(); f.up = false; clock.advance(Duration.ofHours(2));
        OnChainService.View v = s.view();
        assertThat(v.stablecoins()).isEqualTo(S);
        assertThat(v.unavailable()).isEmpty();
    }

    @Test void aThrowingPortIsTreatedAsUnavailable() {
        OnChainService s = new OnChainService(new OnChainPort() {
            public Optional<Stablecoins> stablecoins() { throw new IllegalStateException("x"); }
            public Optional<List<ChainTvl>> chains() { return Optional.empty(); }
        }, new MutableClock(NOW));
        assertThat(s.view().unavailable()).hasSize(2);
    }
}
