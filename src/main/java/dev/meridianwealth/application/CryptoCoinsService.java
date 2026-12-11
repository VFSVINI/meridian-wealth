package dev.meridianwealth.application;

import dev.meridianwealth.application.port.CryptoCoinsPort;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Lista de moedas negociadas em dólar (cerca de 400). Cache de 6 horas, último dado bom se a fonte falha e espera de 2 minutos depois de uma falha. Nada é estimado. */
public class CryptoCoinsService {
    public static final Duration TTL = Duration.ofHours(6), BACKOFF = Duration.ofMinutes(2);

    private final CryptoCoinsPort port;
    private final Clock clock;
    private volatile List<CryptoCoinsPort.Coin> coins;
    private volatile Instant fetchedAt, retryAt = Instant.MIN;

    public CryptoCoinsService(CryptoCoinsPort port, Clock clock) {
        this.port = port;
        this.clock = clock;
    }

    private static String fold(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT); }

    /** A lista inteira, ou vazia se a fonte nunca respondeu. */
    public List<CryptoCoinsPort.Coin> all() {
        Instant now = clock.instant();
        boolean fresh = coins != null && fetchedAt != null && now.isBefore(fetchedAt.plus(TTL));
        if (!fresh && !now.isBefore(retryAt)) {
            synchronized (this) {
                if (!(coins != null && fetchedAt != null && now.isBefore(fetchedAt.plus(TTL))) && !now.isBefore(retryAt)) {
                    Optional<List<CryptoCoinsPort.Coin>> got;
                    try {
                        got = port.coins();
                    } catch (RuntimeException e) {
                        got = Optional.empty();
                    }
                    if (got.isPresent()) {
                        coins = got.get();
                        fetchedAt = now;
                        retryAt = Instant.MIN;
                    } else {
                        retryAt = now.plus(BACKOFF);
                    }
                }
            }
        }
        return coins == null ? List.of() : coins;
    }

    public Instant fetchedAt() { return fetchedAt; }

    /** Moedas cujo código ou nome contém o texto (sem acento nem caixa); texto vazio devolve todas. */
    public List<CryptoCoinsPort.Coin> search(String query, int limit) {
        String q = fold(query == null ? "" : query.trim());
        return all().stream().filter(c -> q.isEmpty() || fold(c.base()).contains(q) || fold(c.name()).contains(q)).limit(Math.max(0, limit)).toList();
    }
}
