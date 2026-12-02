package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.application.port.SignalStore;
import dev.meridianwealth.domain.Assessment;
import dev.meridianwealth.domain.Phase;
import dev.meridianwealth.domain.Regime;
import dev.meridianwealth.domain.RiskClass;
import dev.meridianwealth.domain.Signal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SignalJournalTest {
    private static Assessment a(String symbol, Signal signal, int score) {
        return new Assessment(symbol, 10, score, signal, Phase.values()[0], Regime.values()[0], 70, RiskClass.MEDIUM, 0, 50, 50, 0, 0.2, 0.1, 1, 0.03, 0.1, 10, 9, 10, 8, 12, 14, 0.1, 0.05, 2, 0, 0.1, 0, 1,
                List.of(), null, 252);
    }

    private static final class Store implements SignalStore {
        final List<SignalRecord> saved = new ArrayList<>();
        boolean fail;

        @Override public void save(SignalRecord record) {
            if (fail) throw new IllegalStateException("banco fora");
            saved.add(record);
        }

        @Override public List<SignalRecord> recent(String symbol, int limit) { return saved.stream().filter(r -> r.symbol().equals(symbol)).limit(limit).toList(); }
    }

    @Test void theFirstSignalOfASymbolIsAChangeAndTheSameSignalAgainIsNot() {
        SignalJournal j = new SignalJournal(new Store());
        var first = j.change(a("PETR4", Signal.values()[0], 40));
        assertThat(first).isPresent();
        assertThat(first.get().symbol()).isEqualTo("PETR4");
        assertThat(first.get().score()).isEqualTo(40);
        assertThat(first.get().signal()).isEqualTo(Signal.values()[0].name());
        assertThat(j.change(a("PETR4", Signal.values()[0], 55))).as("mesmo sinal, nota diferente: não é mudança").isEmpty();
        assertThat(j.change(a("PETR4", Signal.values()[1], 55))).as("sinal diferente").isPresent();
    }

    @Test void eachSymbolHasItsOwnLastSignal() {
        SignalJournal j = new SignalJournal(new Store());
        assertThat(j.change(a("A", Signal.values()[0], 1))).isPresent();
        assertThat(j.change(a("B", Signal.values()[0], 1))).isPresent();
        assertThat(j.change(a("A", Signal.values()[0], 2))).isEmpty();
    }

    @Test void forgettingASymbolMakesItsNextSignalAChangeAgain() {
        SignalJournal j = new SignalJournal(new Store());
        j.change(a("A", Signal.values()[0], 1));
        j.forget("A");
        assertThat(j.change(a("A", Signal.values()[0], 1))).isPresent();
        j.forget("NUNCA_VISTO");
        assertThat(j.change(a("B", Signal.values()[0], 1))).isPresent();
    }

    @Test void aFailingDatabaseNeverBreaksTheUpdateItOnlyLosesTheRecord() {
        Store store = new Store();
        SignalJournal j = new SignalJournal(store);
        var rec = j.change(a("A", Signal.values()[0], 1)).orElseThrow();
        store.fail = true;
        j.save(rec);
        assertThat(store.saved).isEmpty();
        store.fail = false;
        j.save(rec);
        assertThat(store.saved).containsExactly(rec);
        assertThat(j.recent("A", 5)).containsExactly(rec);
    }
}
