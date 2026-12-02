package dev.meridianwealth.domain.rag;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Busca por palavras (BM25) sobre o material próprio, sem modelo e sem rede. Determinística: o mesmo texto e a mesma pergunta dão sempre a mesma resposta.
 * O título pesa três vezes. A pergunta só "encontra" algo quando o melhor trecho cobre uma parte mínima das palavras da pergunta; abaixo disso a resposta é "não encontrei".
 */
public final class Bm25Index {
    public static final double K1 = 1.5, B = 0.75;
    public static final int TITLE_WEIGHT = 3;
    /** Fração mínima do peso das palavras (distintas, sem as de ligação) da pergunta que o melhor trecho precisa conter. */
    public static final double MIN_COVERAGE = 0.3;
    /** Fração mínima, por contagem, das palavras da pergunta que o melhor trecho precisa conter. */
    public static final double MIN_COUNT_COVERAGE = 0.5;
    /** Se metade ou mais das palavras da pergunta não existe em nenhum trecho, o assunto está fora do material, mesmo que a outra palavra apareça por acaso. */
    public static final double MAX_UNKNOWN = 0.5;

    public record Passage(String id, String kind, String title, String text, String ref) {}

    public record Hit(Passage passage, double score, double coverage, String excerpt) {}

    private static final Set<String> STOP = Set.of("a", "o", "as", "os", "um", "uma", "uns", "umas", "de", "do", "da", "dos", "das", "em", "no", "na", "nos", "nas", "por", "para", "pra", "com", "sem", "que",
            "qual", "quais", "como", "quando", "onde", "porque", "se", "e", "ou", "mas", "ao", "aos", "ser", "sao", "foi", "eh", "me", "meu", "minha", "isso", "esse", "essa", "este", "esta", "ha", "pode", "posso", "fazer",
            "faz", "tem", "ter", "mais", "muito", "ja", "so", "sobre", "entre", "ate", "vai", "sua", "seu", "eu", "ele", "ela", "eles", "elas", "voce", "quem", "quanto", "quantos", "significa", "diferenca", "funciona", "funcionam", "exatamente");

    private final List<Passage> passages;
    private final List<Map<String, Integer>> tf = new ArrayList<>();
    private final List<Integer> len = new ArrayList<>();
    private final Map<String, Integer> df = new HashMap<>();
    private final double avgLen;

    public Bm25Index(List<Passage> passages) {
        this.passages = List.copyOf(passages);
        long total = 0;
        for (Passage p : this.passages) {
            Map<String, Integer> counts = new HashMap<>();
            int n = 0;
            for (String t : tokens(p.text())) { counts.merge(t, 1, Integer::sum); n++; }
            for (String t : tokens(p.title())) { counts.merge(t, TITLE_WEIGHT, Integer::sum); n += TITLE_WEIGHT; }
            tf.add(counts);
            len.add(n);
            total += n;
            for (String t : counts.keySet()) df.merge(t, 1, Integer::sum);
        }
        avgLen = this.passages.isEmpty() ? 1 : Math.max(1.0, (double) total / this.passages.size());
    }

    public int size() { return passages.size(); }

    /** Minúsculas, sem acento, sem palavras de ligação, com singular simples. */
    public static List<String> tokens(String text) {
        String n = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("(?<=[a-z0-9])/(?=[a-z0-9])", "");
        List<String> out = new ArrayList<>();
        for (String raw : n.split("[^a-z0-9]+")) {
            if (raw.length() < 2 || STOP.contains(raw)) continue;
            out.add(stem(raw));
        }
        return out;
    }

    static String stem(String t) {
        if (t.length() > 4 && t.endsWith("oes")) t = t.substring(0, t.length() - 3) + "ao";
        else if (t.length() > 4 && t.endsWith("aes")) t = t.substring(0, t.length() - 3) + "ao";
        else if (t.length() > 4 && t.endsWith("is")) t = t.substring(0, t.length() - 2) + "il";
        else if (t.length() > 4 && t.endsWith("es")) t = t.substring(0, t.length() - 2);
        else if (t.length() > 3 && t.endsWith("s") && !t.endsWith("ss")) t = t.substring(0, t.length() - 1);
        if (t.length() > 5 && (t.endsWith("ar") || t.endsWith("er") || t.endsWith("ir"))) t = t.substring(0, t.length() - 1);
        if (t.length() > 4 && (t.endsWith("a") || t.endsWith("e") || t.endsWith("o"))) t = t.substring(0, t.length() - 1);
        return t;
    }

    /** Os {@code k} melhores trechos com pontuação positiva, do mais ao menos relevante; vazio se o melhor não cobre {@link #MIN_COVERAGE} das palavras da pergunta. */
    public List<Hit> search(String query, int k) {
        Set<String> q = new LinkedHashSet<>(tokens(query));
        if (q.isEmpty() || passages.isEmpty() || k <= 0) return List.of();
        long unknown = q.stream().filter(t -> !df.containsKey(t)).count();
        if ((double) unknown / q.size() >= MAX_UNKNOWN) return List.of();
        int n = passages.size();
        double[] score = new double[n];
        for (String term : q) {
            Integer d = df.get(term);
            if (d == null) continue;
            double idf = Math.log(1 + (n - d + 0.5) / (d + 0.5));
            for (int i = 0; i < n; i++) {
                Integer f = tf.get(i).get(term);
                if (f == null) continue;
                score[i] += idf * f * (K1 + 1) / (f + K1 * (1 - B + B * len.get(i) / avgLen));
            }
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) if (score[i] > 0) order.add(i);
        order.sort(Comparator.<Integer>comparingDouble(i -> score[i]).reversed().thenComparing(i -> passages.get(i).id()));
        if (order.isEmpty() || coverage(q, order.get(0)) < MIN_COVERAGE || countCoverage(q, order.get(0)) < MIN_COUNT_COVERAGE) return List.of();
        List<Hit> hits = new ArrayList<>();
        for (int idx : order.subList(0, Math.min(k, order.size()))) {
            Passage p = passages.get(idx);
            hits.add(new Hit(p, Math.round(score[idx] * 1000) / 1000.0, Math.round(coverage(q, idx) * 100) / 100.0, excerpt(p.text(), q)));
        }
        return hits;
    }

    private double countCoverage(Set<String> q, int idx) {
        Map<String, Integer> t = tf.get(idx);
        int hit = 0;
        for (String term : q) if (t.containsKey(term)) hit++;
        return (double) hit / q.size();
    }

    private double idf(String term) {
        int n = passages.size();
        Integer d = df.get(term);
        return d == null ? Math.log(1 + (n + 0.5) / 0.5) : Math.log(1 + (n - d + 0.5) / (d + 0.5));
    }

    /** Parte do peso (idf) das palavras da pergunta que o trecho contém; palavra que não existe em nenhum trecho conta com o maior peso, para "capital da França" não passar só por "capital". */
    private double coverage(Set<String> q, int idx) {
        Map<String, Integer> t = tf.get(idx);
        double got = 0, all = 0;
        for (String term : q) {
            double w = idf(term);
            all += w;
            if (t.containsKey(term)) got += w;
        }
        return all == 0 ? 0 : got / all;
    }

    /** Até duas frases do próprio texto com mais palavras da pergunta, na ordem original, sem reescrever nada. */
    static String excerpt(String text, Set<String> q) {
        String[] sentences = text.split("(?<=[.!?])\\s+");
        if (sentences.length <= 2) return clip(text);
        int[] best = {-1, -1};
        int[] bestScore = {0, 0};
        for (int i = 0; i < sentences.length; i++) {
            Set<String> st = new LinkedHashSet<>(tokens(sentences[i]));
            int s = 0;
            for (String term : q) if (st.contains(term)) s++;
            if (s > bestScore[0]) { best[1] = best[0]; bestScore[1] = bestScore[0]; best[0] = i; bestScore[0] = s; }
            else if (s > bestScore[1]) { best[1] = i; bestScore[1] = s; }
        }
        if (best[0] < 0) return clip(sentences[0]);
        StringBuilder sb = new StringBuilder();
        int a = best[0], b = best[1];
        if (b >= 0 && b < a) { int t = a; a = b; b = t; }
        sb.append(sentences[a]);
        if (b >= 0) sb.append(' ').append(sentences[b]);
        return clip(sb.toString());
    }

    private static String clip(String s) { return s.length() <= 320 ? s : s.substring(0, 317).stripTrailing() + "…"; }
}
