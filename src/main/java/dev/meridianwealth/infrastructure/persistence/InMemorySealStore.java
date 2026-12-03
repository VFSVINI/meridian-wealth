package dev.meridianwealth.infrastructure.persistence;

import dev.meridianwealth.application.port.SealStore;
import dev.meridianwealth.domain.seal.SealChain.Seal;
import java.util.ArrayList;
import java.util.List;

/** Selos em memória (execução sem banco): somem no reinício, e a tela diz que a cadeia recomeça. */
public class InMemorySealStore implements SealStore {
    private final List<Seal> seals = new ArrayList<>();

    @Override
    public synchronized List<Seal> all() { return List.copyOf(seals); }

    @Override
    public synchronized void append(Seal seal) {
        if (!seals.isEmpty() && seal.seq() <= seals.get(seals.size() - 1).seq()) throw new IllegalStateException("Sequência de selo já existe: " + seal.seq());
        seals.add(seal);
    }
}
