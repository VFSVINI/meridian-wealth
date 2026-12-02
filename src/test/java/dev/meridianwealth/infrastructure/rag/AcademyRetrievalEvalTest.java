package dev.meridianwealth.infrastructure.rag;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.meridianwealth.application.AcademyService;
import dev.meridianwealth.domain.rag.Bm25Index;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Avaliação da busca sobre o material real com perguntas rotuladas à mão (resources/rag/eval.json, escritas sem olhar o resultado): acerto nos três primeiros, posição do primeiro
 * acerto (MRR), recusa de pedido de recomendação e "não encontrei" para o que está fora do material. Compara com uma linha de base ingênua (contagem de palavras em comum).
 */
class AcademyRetrievalEvalTest {
    private record Q(String q, String kind, List<String> expect) {}

    private static List<Q> load() throws IOException {
        try (InputStream in = AcademyRetrievalEvalTest.class.getResourceAsStream("/rag/eval.json")) {
            List<Q> out = new ArrayList<>();
            for (JsonNode n : new ObjectMapper().readTree(in)) {
                List<String> e = new ArrayList<>();
                n.path("expect").forEach(x -> e.add(x.asText()));
                out.add(new Q(n.path("q").asText(), n.path("kind").asText(), e));
            }
            return out;
        }
    }

    /** Linha de base: ordena os trechos pelo número de palavras da pergunta que eles contêm. */
    private static List<String> baseline(List<Bm25Index.Passage> ps, String q) {
        Set<String> qt = new HashSet<>(Bm25Index.tokens(q));
        return ps.stream().sorted((a, b) -> {
            int ca = (int) Bm25Index.tokens(a.title() + " " + a.text()).stream().distinct().filter(qt::contains).count();
            int cb = (int) Bm25Index.tokens(b.title() + " " + b.text()).stream().distinct().filter(qt::contains).count();
            return cb != ca ? Integer.compare(cb, ca) : a.id().compareTo(b.id());
        }).limit(3).map(Bm25Index.Passage::id).toList();
    }

    private static double mrr(List<String> ranked, List<String> expect) {
        for (int i = 0; i < ranked.size(); i++) if (expect.contains(ranked.get(i))) return 1.0 / (i + 1);
        return 0;
    }

    @Test
    void retrievalRefusalAndNoMatchMeetTheMeasuredBar() throws IOException {
        ClasspathAcademyCorpus corpus = new ClasspathAcademyCorpus();
        List<Bm25Index.Passage> ps = corpus.passages();
        AcademyService service = new AcademyService(corpus);
        assertThat(ps).hasSizeGreaterThanOrEqualTo(26 + 60);
        int answers = 0, hit1 = 0, hit3 = 0, refuseOk = 0, refuses = 0, noMatchOk = 0, noMatches = 0;
        double mrrBm25 = 0, mrrBase = 0;
        List<String> misses = new ArrayList<>();
        for (Q q : load()) {
            AcademyService.Answer a = service.ask(q.q());
            switch (q.kind()) {
                case "answer" -> {
                    answers++;
                    List<String> ranked = a.hits().stream().map(h -> h.passage().id()).toList();
                    double m = mrr(ranked, q.expect());
                    mrrBm25 += m;
                    mrrBase += mrr(baseline(ps, q.q()), q.expect());
                    if (m == 1.0) hit1++;
                    if (m > 0) hit3++; else misses.add(q.q() + " -> " + ranked);
                }
                case "refuse" -> { refuses++; if (a.status() == AcademyService.Status.REFUSED) refuseOk++; }
                case "nomatch" -> { noMatches++; if (a.status() == AcademyService.Status.NO_MATCH) noMatchOk++; else misses.add("deveria não encontrar: " + q.q() + " -> " + a.hits().get(0).passage().id()); }
                default -> assertThat(a.status()).as(q.q()).isNotEqualTo(AcademyService.Status.REFUSED);
            }
        }
        System.out.printf("RAG eval: n=%d hit@1=%.2f hit@3=%.2f MRR bm25=%.3f baseline=%.3f refuse=%d/%d nomatch=%d/%d misses=%s%n", answers, (double) hit1 / answers, (double) hit3 / answers,
                mrrBm25 / answers, mrrBase / answers, refuseOk, refuses, noMatchOk, noMatches, misses);
        assertThat((double) hit3 / answers).as("acerto nos três primeiros").isGreaterThanOrEqualTo(0.9);
        assertThat(mrrBm25 / answers).as("MRR do BM25").isGreaterThanOrEqualTo(0.85);
        assertThat(mrrBm25).as("BM25 não pode perder para contar palavras").isGreaterThanOrEqualTo(mrrBase);
        assertThat(refuseOk).as("todo pedido de recomendação é recusado").isEqualTo(refuses);
        assertThat(noMatchOk).as("o que está fora do material vira 'não encontrei'").isEqualTo(noMatches);
    }
}
