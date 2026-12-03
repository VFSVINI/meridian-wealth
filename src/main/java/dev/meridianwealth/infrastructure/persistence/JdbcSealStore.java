package dev.meridianwealth.infrastructure.persistence;

import dev.meridianwealth.application.port.SealStore;
import dev.meridianwealth.domain.seal.SealChain.Seal;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Selos no PostgreSQL: só INSERT. A chave primária na sequência impede a bifurcação, e o gatilho da migração V4 bloqueia UPDATE e DELETE. */
@Repository
@ConditionalOnProperty(name = "meridianwealth.persistence.enabled", havingValue = "true")
public class JdbcSealStore implements SealStore {
    private final JdbcTemplate jdbc;

    public JdbcSealStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public List<Seal> all() {
        return jdbc.query("SELECT seq, kind, sealed_at, payload_hash, prev_hash, hash FROM engine_seals ORDER BY seq",
                (rs, i) -> new Seal(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6)));
    }

    @Override
    public void append(Seal s) {
        jdbc.update("INSERT INTO engine_seals(seq, kind, sealed_at, payload_hash, prev_hash, hash) VALUES (?,?,?,?,?,?)", s.seq(), s.kind(), s.at(), s.payloadHash(), s.prevHash(), s.hash());
    }
}
