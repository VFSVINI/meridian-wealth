package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.domain.seal.SealChain;
import dev.meridianwealth.domain.seal.SealChain.Seal;
import dev.meridianwealth.infrastructure.persistence.InMemorySealStore;
import dev.meridianwealth.testsupport.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SealServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");

    @Test void sealsWithTheServerClockAndChainsEachSealToThePrevious() {
        MutableClock clock = new MutableClock(NOW);
        SealService s = new SealService(new InMemorySealStore(), clock);
        Seal a = s.seal(SealService.VALIDATION, "resultado A").orElseThrow();
        clock.advance(Duration.ofHours(1));
        Seal b = s.seal(SealService.VALIDATION, "resultado B").orElseThrow();
        assertThat(a.at()).isEqualTo("2026-12-03T12:00:00Z");
        assertThat(b.at()).isEqualTo("2026-12-03T13:00:00Z");
        assertThat(a.payloadHash()).isEqualTo(SealChain.sha256Hex("resultado A"));
        assertThat(b.prevHash()).isEqualTo(a.hash());
        SealService.Snapshot snap = s.snapshot();
        assertThat(snap.seals()).containsExactly(a, b);
        assertThat(snap.head()).isEqualTo(b.hash());
        assertThat(snap.verification().valid()).isTrue();
    }

    @Test void theSameResultAsTheLastSealOfTheSameKindDoesNotSealAgain() {
        SealService s = new SealService(new InMemorySealStore(), new MutableClock(NOW));
        assertThat(s.seal(SealService.VALIDATION, "igual")).isPresent();
        Optional<Seal> again = s.seal(SealService.VALIDATION, "igual");
        assertThat(again).isEmpty();
        assertThat(s.snapshot().seals()).hasSize(1);
        assertThat(s.seal(SealService.VALIDATION, "diferente")).isPresent();
        assertThat(s.seal(SealService.VALIDATION, "igual")).as("voltou ao valor antigo, mas é diferente do último").isPresent();
        assertThat(s.snapshot().seals()).hasSize(3);
    }

    @Test void kindsAreComparedSeparatelyButShareOneChain() {
        SealService s = new SealService(new InMemorySealStore(), new MutableClock(NOW));
        s.seal("VALIDATION", "x");
        assertThat(s.seal("SIGNALS", "x")).as("outro tipo com o mesmo conteúdo ainda não foi selado").isPresent();
        assertThat(s.seal("VALIDATION", "x")).isEmpty();
        assertThat(s.snapshot().seals()).extracting(Seal::seq).containsExactly(1L, 2L);
        assertThat(s.snapshot().verification().valid()).isTrue();
    }

    @Test void anEmptyChainHasNoHeadAndIsValid() {
        SealService.Snapshot snap = new SealService(new InMemorySealStore(), new MutableClock(NOW)).snapshot();
        assertThat(snap.head()).isNull();
        assertThat(snap.seals()).isEmpty();
        assertThat(snap.verification().valid()).isTrue();
    }

    @Test void theInMemoryStoreRefusesARepeatedSequenceSoTheChainCannotFork() {
        InMemorySealStore store = new InMemorySealStore();
        Seal one = SealChain.next(null, "K", "T", "P");
        store.append(one);
        assertThatThrownBy(() -> store.append(one)).isInstanceOf(IllegalStateException.class);
        assertThat(store.all()).hasSize(1);
    }
}
