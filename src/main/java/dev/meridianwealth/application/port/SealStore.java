package dev.meridianwealth.application.port;

import dev.meridianwealth.domain.seal.SealChain.Seal;
import java.util.List;

/** Porta de saída dos selos: só acrescenta e lê, nunca altera (o banco bloqueia UPDATE e DELETE). */
public interface SealStore {
    /** Todos os selos, do mais antigo ao mais novo. */
    List<Seal> all();

    /** Acrescenta um selo; falha se a sequência já existe (duas gravações ao mesmo tempo não podem bifurcar a cadeia). */
    void append(Seal seal);
}
