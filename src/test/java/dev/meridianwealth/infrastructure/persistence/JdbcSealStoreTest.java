package dev.meridianwealth.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.domain.seal.SealChain;
import dev.meridianwealth.domain.seal.SealChain.Seal;
import dev.meridianwealth.testsupport.PostgresDb;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class JdbcSealStoreTest {
    private final JdbcTemplate jdbc = PostgresDb.jdbc();
    private final JdbcSealStore store = new JdbcSealStore(jdbc);

    @BeforeEach
    void clean() { PostgresDb.reset(); }

    @Test void storesTheChainInOrderAndItStillVerifiesAfterReading() {
        Seal a = SealChain.next(null, "VALIDATION", "2026-12-03T12:00:00Z", SealChain.sha256Hex("a"));
        Seal b = SealChain.next(a, "VALIDATION", "2026-12-03T13:00:00Z", SealChain.sha256Hex("b"));
        store.append(a);
        store.append(b);
        assertThat(store.all()).containsExactly(a, b);
        assertThat(SealChain.verify(store.all()).valid()).isTrue();
    }

    @Test void theSameSequenceCannotBeWrittenTwiceSoTheChainCannotFork() {
        Seal a = SealChain.next(null, "VALIDATION", "2026-12-03T12:00:00Z", SealChain.sha256Hex("a"));
        store.append(a);
        Seal other = SealChain.next(null, "VALIDATION", "2026-12-03T12:00:01Z", SealChain.sha256Hex("outra"));
        assertThatThrownBy(() -> store.append(other)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(store.all()).containsExactly(a);
    }

    @Test void theDatabaseRefusesToUpdateOrDeleteASeal() {
        Seal a = SealChain.next(null, "VALIDATION", "2026-12-03T12:00:00Z", SealChain.sha256Hex("a"));
        store.append(a);
        assertThatThrownBy(() -> jdbc.update("UPDATE engine_seals SET kind = 'X' WHERE seq = 1")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM engine_seals WHERE seq = 1")).hasMessageContaining("append-only");
        assertThat(store.all()).containsExactly(a);
    }
}
