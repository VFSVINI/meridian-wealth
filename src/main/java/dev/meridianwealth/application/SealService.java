package dev.meridianwealth.application;

import dev.meridianwealth.application.port.SealStore;
import dev.meridianwealth.domain.seal.SealChain;
import dev.meridianwealth.domain.seal.SealChain.Seal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * Sela os resultados do motor: guarda o hash do resultado numa cadeia encadeada com a data do servidor. Um resultado igual ao último selo do mesmo tipo não gera selo novo
 * (o cálculo roda de hora em hora e quase sempre dá o mesmo). Serializado, para duas gravações juntas não bifurcarem a cadeia.
 */
public class SealService {
    public static final String VALIDATION = "VALIDATION";

    public record Snapshot(List<Seal> seals, SealChain.Verification verification, String head) {}

    private final SealStore store;
    private final Clock clock;

    public SealService(SealStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /** Sela o conteúdo canônico; vazio se ele é igual ao do último selo do mesmo tipo. */
    public synchronized Optional<Seal> seal(String kind, String canonicalPayload) {
        String payloadHash = SealChain.sha256Hex(canonicalPayload);
        List<Seal> all = store.all();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).kind().equals(kind)) {
                if (all.get(i).payloadHash().equals(payloadHash)) return Optional.empty();
                break;
            }
        }
        Seal next = SealChain.next(all.isEmpty() ? null : all.get(all.size() - 1), kind, clock.instant().toString(), payloadHash);
        store.append(next);
        return Optional.of(next);
    }

    public Snapshot snapshot() {
        List<Seal> all = store.all();
        return new Snapshot(all, SealChain.verify(all), all.isEmpty() ? null : all.get(all.size() - 1).hash());
    }
}
