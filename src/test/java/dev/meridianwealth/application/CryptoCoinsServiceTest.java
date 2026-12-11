package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.application.port.CryptoCoinsPort;
import dev.meridianwealth.testsupport.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class CryptoCoinsServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");
    private static final List<CryptoCoinsPort.Coin> COINS = List.of(new CryptoCoinsPort.Coin("BTC", "Bitcoin", "BTC-USD"), new CryptoCoinsPort.Coin("DOGE", "Dogecoin", "DOGE-USD"),
            new CryptoCoinsPort.Coin("ETH", "Ethereum", "ETH-USD"));
    private final AtomicInteger calls = new AtomicInteger();
    private volatile boolean up = true;
    private final MutableClock clock = new MutableClock(NOW);
    private final CryptoCoinsService service = new CryptoCoinsService(() -> {
        calls.incrementAndGet();
        return up ? Optional.of(COINS) : Optional.empty();
    }, clock);

    @Test void searchesByCodeOrNameWithoutCaseOrAccentAndEmptyMeansAll() {
        assertThat(service.search("", 10)).hasSize(3);
        assertThat(service.search("doge", 10)).extracting(CryptoCoinsPort.Coin::base).containsExactly("DOGE");
        assertThat(service.search("ETHER", 10)).extracting(CryptoCoinsPort.Coin::base).containsExactly("ETH");
        assertThat(service.search("coin", 10)).extracting(CryptoCoinsPort.Coin::base).containsExactly("BTC", "DOGE");
        assertThat(service.search(null, 2)).hasSize(2);
        assertThat(service.search("zzz", 10)).isEmpty();
        assertThat(service.search("btc", 0)).isEmpty();
    }

    @Test void cachesForSixHoursThenRefreshes() {
        service.all();
        clock.advance(Duration.ofHours(5));
        service.all();
        assertThat(calls.get()).isEqualTo(1);
        clock.advance(Duration.ofHours(2));
        service.all();
        assertThat(calls.get()).isEqualTo(2);
        assertThat(service.fetchedAt()).isEqualTo(NOW.plus(Duration.ofHours(7)));
    }

    @Test void whenTheSourceIsDownNothingIsInventedItBacksOffTwoMinutesAndKeepsTheLastGoodList() {
        up = false;
        assertThat(service.all()).isEmpty();
        service.all();
        assertThat(calls.get()).isEqualTo(1);
        up = true;
        clock.advance(Duration.ofMinutes(3));
        assertThat(service.all()).hasSize(3);
        up = false;
        clock.advance(Duration.ofHours(7));
        assertThat(service.all()).as("a fonte caiu depois: segue a última lista boa").hasSize(3);
    }

    @Test void aThrowingPortIsTreatedAsUnavailable() {
        CryptoCoinsService s = new CryptoCoinsService(() -> { throw new IllegalStateException("x"); }, clock);
        assertThat(s.all()).isEmpty();
    }
}
