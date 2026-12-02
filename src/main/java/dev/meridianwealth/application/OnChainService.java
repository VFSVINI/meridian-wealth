package dev.meridianwealth.application;

import dev.meridianwealth.application.port.OnChainPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Dados on-chain somente leitura. Cache de 1 hora (a oferta e o TVL mudam devagar), <b>último dado bom</b> se a fonte falha e espera de 2 minutos antes de tentar de novo.
 * O que não chegou vem em {@code unavailable}; nada é estimado.
 */
public class OnChainService {
    public static final Duration TTL = Duration.ofHours(1);
    public static final Duration BACKOFF = Duration.ofMinutes(2);

    public record View(OnChainPort.Stablecoins stablecoins, List<OnChainPort.ChainTvl> chains, Instant asOf, List<String> unavailable) {}

    private static final class Slot<T> {
        volatile T value;
        volatile Instant fetchedAt;
        volatile Instant retryAt = Instant.MIN;
    }

    private final OnChainPort port;
    private final Clock clock;
    private final Slot<OnChainPort.Stablecoins> stables = new Slot<>();
    private final Slot<List<OnChainPort.ChainTvl>> chains = new Slot<>();
    /** Só uma visita busca na fonte por vez; as outras recebem na hora o que já está guardado. */
    private final ReentrantLock refreshing = new ReentrantLock();

    public OnChainService(OnChainPort port, Clock clock) {
        this.port = port;
        this.clock = clock;
    }

    public View view() {
        Instant now = clock.instant();
        if (refreshing.tryLock()) {
            try {
                refresh(stables, now, port::stablecoins);
                refresh(chains, now, port::chains);
            } finally {
                refreshing.unlock();
            }
        }
        List<String> missing = new ArrayList<>();
        if (stables.value == null) missing.add("stablecoins");
        if (chains.value == null) missing.add("chains");
        return new View(stables.value, chains.value, now, missing);
    }

    private static <T> void refresh(Slot<T> slot, Instant now, Supplier<Optional<T>> load) {
        boolean fresh = slot.value != null && slot.fetchedAt != null && now.isBefore(slot.fetchedAt.plus(TTL));
        if (fresh || now.isBefore(slot.retryAt)) return;
        Optional<T> got;
        try {
            got = load.get();
        } catch (RuntimeException e) {
            got = Optional.empty();
        }
        if (got.isPresent()) {
            slot.value = got.get();
            slot.fetchedAt = now;
            slot.retryAt = Instant.MIN;
        } else {
            slot.retryAt = now.plus(BACKOFF);
        }
    }
}
