package dev.meridianwealth.application;

import dev.meridianwealth.application.port.SignalStore;
import dev.meridianwealth.domain.Assessment;
import dev.meridianwealth.domain.Signal;
import java.lang.System.Logger.Level;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Diário de sinais: lembra o último sinal de cada ativo, diz quando ele mudou e grava só as mudanças. {@link #change} muda estado e só pode ser chamado por quem já serializa a escrita
 * (o lock do {@link MarketService}); {@link #save} é I/O e deve ser chamado fora desse lock, e uma falha do banco vira aviso, nunca derruba a atualização.
 */
final class SignalJournal {
    private static final System.Logger LOG = System.getLogger(SignalJournal.class.getName());

    private final SignalStore store;
    private final Map<String, Signal> last = new HashMap<>();

    SignalJournal(SignalStore store) { this.store = store; }

    /** O registro da mudança, ou vazio quando o sinal é o mesmo de antes. */
    Optional<SignalRecord> change(Assessment a) {
        if (a.signal() == last.get(a.symbol())) return Optional.empty();
        last.put(a.symbol(), a.signal());
        return Optional.of(new SignalRecord(a.symbol(), System.currentTimeMillis(), a.score(), a.signal().name(), a.phase().name(), a.regime().name(), a.confidence(), a.risk().name(), a.price()));
    }

    /** O ativo saiu do acompanhamento: ao voltar, o primeiro sinal conta como mudança. */
    void forget(String symbol) { last.remove(symbol); }

    void save(SignalRecord r) {
        try {
            store.save(r);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Banco: gravação do sinal de {0} falhou ({1})", r.symbol(), e.getMessage());
        }
    }

    List<SignalRecord> recent(String symbol, int limit) { return store.recent(symbol, limit); }
}
