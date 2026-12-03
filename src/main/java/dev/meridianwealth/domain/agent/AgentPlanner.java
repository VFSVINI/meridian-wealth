package dev.meridianwealth.domain.agent;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Planejador por regras publicadas: decide quais ferramentas chamar a partir das palavras da pergunta, sem modelo de linguagem. Cada regra é explícita e testável: ativo citado (pelo
 * símbolo ou pelo nome) chama a leitura de sinal e cotação; palavras de juros, inflação ou câmbio oficial chamam as taxas do Banco Central. Pergunta sem nenhuma dessas pistas não
 * chama nada, e o agente diz isso em vez de improvisar. Uma interface com o mesmo contrato permitiria trocar este planejador por um modelo depois.
 */
public final class AgentPlanner {
    public enum Tool { SIGNAL, RATES }

    public record Call(Tool tool, String argument) {}

    public static final int MAX_SYMBOLS = 3;
    private static final Set<String> RATE_WORDS = Set.of("selic", "cdi", "ipca", "inflacao", "juros", "ptax", "dolar", "cambio", "copom");

    private AgentPlanner() {}

    public static String normalize(String text) {
        return Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    /**
     * @param symbolIndex chave normalizada (símbolo ou palavra do nome do ativo) para o símbolo; a mais à esquerda na pergunta vem primeiro
     */
    public static List<Call> plan(String question, Map<String, String> symbolIndex) {
        String q = normalize(question);
        List<Call> calls = new ArrayList<>();
        TreeMap<Integer, String> found = new TreeMap<>();
        for (Map.Entry<String, String> e : symbolIndex.entrySet()) {
            Matcher m = Pattern.compile("(?<![a-z0-9])" + Pattern.quote(e.getKey()) + "(?![a-z0-9])").matcher(q);
            if (m.find() && !found.containsValue(e.getValue())) found.put(m.start(), e.getValue());
        }
        int n = 0;
        for (String symbol : found.values()) {
            if (n++ >= MAX_SYMBOLS) break;
            calls.add(new Call(Tool.SIGNAL, symbol));
        }
        for (String token : q.split("[^a-z0-9]+")) {
            if (RATE_WORDS.contains(token)) {
                calls.add(new Call(Tool.RATES, ""));
                break;
            }
        }
        return calls;
    }
}
