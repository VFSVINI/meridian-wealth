package dev.meridianwealth.application;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Símbolos acompanhados sob demanda, do mais antigo ao mais recente, com teto: passando dele, saem os mais antigos. Não é seguro entre threads: quem o usa já serializa o acesso. */
final class TrackedSet {
    private final LinkedHashSet<String> symbols = new LinkedHashSet<>();
    private final int max;

    TrackedSet(int max) {
        if (max < 1) throw new IllegalArgumentException("O teto precisa ser de pelo menos 1");
        this.max = max;
    }

    /** Aberto de novo: passa a ser o mais recente. Devolve se já estava acompanhado. */
    boolean touch(String symbol) {
        if (!symbols.remove(symbol)) return false;
        symbols.add(symbol);
        return true;
    }

    /** Passa a acompanhar o símbolo como o mais recente e devolve os que saíram por causa do teto, do mais antigo ao mais novo. */
    List<String> add(String symbol) {
        symbols.remove(symbol);
        symbols.add(symbol);
        List<String> evicted = new ArrayList<>();
        while (symbols.size() > max) {
            String oldest = symbols.iterator().next();
            symbols.remove(oldest);
            evicted.add(oldest);
        }
        return evicted;
    }

    boolean contains(String symbol) { return symbols.contains(symbol); }

    int size() { return symbols.size(); }
}
