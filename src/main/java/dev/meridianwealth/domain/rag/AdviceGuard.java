package dev.meridianwealth.domain.rag;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Reconhece o pedido de recomendação ("devo comprar", "o que comprar", "vai subir") para recusar antes de qualquer busca: o material ensina, não indica. A regra é uma lista
 * de expressões publicada no código; ela erra para o lado de recusar, e a recusa aponta para o que dá para aprender (ADR 004).
 */
public final class AdviceGuard {
    private static final List<String> PATTERNS = List.of("devo comprar", "devo vender", "devo investir", "devo aplicar", "devo manter", "devo segurar", "vale a pena comprar", "vale a pena vender",
            "vale a pena investir", "o que comprar", "o que vender", "qual comprar", "qual acao comprar", "qual fii comprar", "qual a melhor acao", "qual o melhor fii", "melhor acao para", "melhor investimento para mim",
            "onde investir meu", "onde colocar meu dinheiro", "me recomenda", "me indica", "voce recomenda", "recomenda uma", "recomende", "indique uma", "indica uma", "vai subir", "vai cair", "vai valorizar",
            "vai desvalorizar", "preco alvo", "quanto vai custar", "ficar rico", "enriquecer rapido", "dica de investimento", "dica quente");

    private AdviceGuard() {}

    public static boolean isAdviceRequest(String question) {
        if (question == null) return false;
        String n = Normalizer.normalize(question, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]+", " ").replaceAll("\\s+", " ").trim();
        for (String p : PATTERNS) if (n.contains(p)) return true;
        return false;
    }

    public static List<String> patterns() { return PATTERNS; }
}
