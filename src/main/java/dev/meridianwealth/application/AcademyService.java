package dev.meridianwealth.application;

import dev.meridianwealth.application.port.CorpusPort;
import dev.meridianwealth.domain.rag.AdviceGuard;
import dev.meridianwealth.domain.rag.Bm25Index;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * "Pergunte à Academia": busca no material próprio e devolve os trechos com a fonte; nunca gera texto novo nem inventa número. Três desfechos honestos: recusa (pedido de
 * recomendação), "não encontrei" (o material não cobre) e trechos encontrados. A resposta é extrativa: uma porta de IA generativa poderia ser plugada depois sem mudar o contrato.
 * Cache das últimas perguntas, com limite, para um visitante não encher a memória.
 */
public class AcademyService {
    public static final int MAX_QUESTION = 200, MIN_QUESTION = 3, TOP = 3, CACHE = 200;

    public enum Status { ANSWERED, NO_MATCH, REFUSED }

    public record Answer(Status status, String question, List<Bm25Index.Hit> hits) {}

    private final CorpusPort corpus;
    private volatile Bm25Index index;
    private final Map<String, Answer> cache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Answer> eldest) { return size() > CACHE; }
    };

    public AcademyService(CorpusPort corpus) { this.corpus = corpus; }

    private Bm25Index index() {
        Bm25Index i = index;
        if (i == null) {
            synchronized (this) {
                if (index == null) index = new Bm25Index(corpus.passages());
                i = index;
            }
        }
        return i;
    }

    public int passages() { return index().size(); }

    /** @throws IllegalArgumentException pergunta vazia, curta demais ou longa demais */
    public Answer ask(String question) {
        String q = question == null ? "" : question.strip();
        if (q.length() < MIN_QUESTION || q.length() > MAX_QUESTION) throw new IllegalArgumentException("A pergunta deve ter de " + MIN_QUESTION + " a " + MAX_QUESTION + " caracteres.");
        if (AdviceGuard.isAdviceRequest(q)) return new Answer(Status.REFUSED, q, List.of());
        String key = String.join(" ", Bm25Index.tokens(q));
        synchronized (cache) {
            Answer cached = cache.get(key);
            if (cached != null) return new Answer(cached.status(), q, cached.hits());
        }
        List<Bm25Index.Hit> hits = index().search(q, TOP);
        Answer a = new Answer(hits.isEmpty() ? Status.NO_MATCH : Status.ANSWERED, q, hits);
        synchronized (cache) { cache.put(key, a); }
        return a;
    }
}
