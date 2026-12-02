package dev.meridianwealth.domain.rag;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.domain.rag.Bm25Index.Hit;
import dev.meridianwealth.domain.rag.Bm25Index.Passage;
import java.util.List;
import org.junit.jupiter.api.Test;

class Bm25IndexTest {
    private static Passage p(String id, String title, String text) { return new Passage(id, "CHAPTER", title, text, "#/" + id); }

    private static final List<Passage> CORPUS = List.of(
            p("a", "Juros compostos", "Juros compostos são juros sobre juros. O tempo multiplica o efeito. A inflação reduz o ganho real."),
            p("b", "Diversificação", "Diversificar é não colocar todos os ovos na mesma cesta. Ativos diferentes reagem de forma diferente."),
            p("c", "Dividendos", "Dividendos são a parte do lucro que a empresa distribui aos acionistas. O pagamento pode variar."));

    @Test void tokensIgnoreCaseAccentsStopwordsAndSimplePlurals() {
        assertThat(Bm25Index.tokens("Quais são as AÇÕES e os Dividendos?")).containsExactly("acao", "dividend");
        assertThat(Bm25Index.tokens("P/L e P/VP")).containsExactly("pl", "pvp");
        assertThat(Bm25Index.tokens(null)).isEmpty();
    }

    @Test void stemJoinsPluralsAndInfinitivesToTheSameRoot() {
        assertThat(Bm25Index.stem("guardar")).isEqualTo(Bm25Index.stem("guarda"));
        assertThat(Bm25Index.stem("opcoes")).isEqualTo(Bm25Index.stem("opcao"));
        assertThat(Bm25Index.stem("ativos")).isEqualTo(Bm25Index.stem("ativo"));
        assertThat(Bm25Index.stem("gas")).as("palavra curta fica como está").isEqualTo("gas");
    }

    @Test void theBestPassageComesFirstAndTheTitleCountsMore() {
        List<Hit> hits = new Bm25Index(CORPUS).search("o que são juros compostos?", 3);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).passage().id()).isEqualTo("a");
        assertThat(hits.get(0).score()).isPositive();
        assertThat(hits.get(0).coverage()).isEqualTo(1.0);
        assertThat(hits).isSortedAccordingTo((x, y) -> Double.compare(y.score(), x.score()));
        assertThat(new Bm25Index(CORPUS).search("diversificação", 1).get(0).passage().id()).isEqualTo("b");
    }

    @Test void aQuestionOutsideTheMaterialFindsNothingEvenIfOneWordMatchesByChance() {
        Bm25Index idx = new Bm25Index(CORPUS);
        assertThat(idx.search("qual a capital da França?", 3)).isEmpty();
        assertThat(idx.search("receita de bolo de chocolate", 3)).isEmpty();
        assertThat(idx.search("lucro de foguete espacial", 3)).as("uma palavra conhecida e duas desconhecidas").isEmpty();
        assertThat(idx.search("", 3)).isEmpty();
        assertThat(idx.search("juros", 0)).isEmpty();
        assertThat(new Bm25Index(List.of()).search("juros", 3)).isEmpty();
    }

    @Test void excerptIsCopiedFromTheTextNotRewrittenAndKeepsTheOriginalOrder() {
        Hit h = new Bm25Index(CORPUS).search("inflação reduz ganho real", 1).get(0);
        assertThat(h.passage().text()).contains(h.excerpt().replace("…", ""));
        assertThat(h.excerpt()).contains("inflação");
        Hit two = new Bm25Index(CORPUS).search("dividendos pagamento", 1).get(0);
        assertThat(two.passage().id()).isEqualTo("c");
    }

    @Test void longTextsAreClippedAndTheSameQuestionGivesTheSameAnswer() {
        String long1 = "Palavra chave aqui. " + "x".repeat(400) + ". Outra frase sobre chave. Mais uma frase. E outra.";
        Bm25Index idx = new Bm25Index(List.of(p("l", "Longo", long1), p("m", "Outro", "assunto totalmente diferente")));
        Hit h = idx.search("chave", 1).get(0);
        assertThat(h.excerpt().length()).isLessThanOrEqualTo(320);
        assertThat(idx.search("chave", 1)).isEqualTo(idx.search("chave", 1));
        assertThat(idx.size()).isEqualTo(2);
    }

    @Test void ties_areBrokenByIdSoTheOrderIsStable() {
        Bm25Index idx = new Bm25Index(List.of(p("z", "Mesmo", "mesmo texto"), p("y", "Mesmo", "mesmo texto")));
        assertThat(idx.search("mesmo texto", 2)).extracting(x -> x.passage().id()).containsExactly("y", "z");
    }
}
