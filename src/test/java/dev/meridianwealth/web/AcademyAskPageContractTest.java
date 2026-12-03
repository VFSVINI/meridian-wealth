package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Item #59: a caixa só desenha a resposta do servidor, copia o texto do material e trata recusa e "não encontrei" como respostas de primeira classe. */
class AcademyAskPageContractTest {
    @Test
    void theAcademyPageHasTheLabelledSearchBoxAndLoadsItsScript() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("id=\"pqBox\"").contains("id=\"pqIn\"").contains("for=\"pqIn\"").contains("id=\"pqOut\"").contains("aria-live=\"polite\"").contains("busca no material, sem IA").contains("<script src=\"/pergunte.js\"></script>");
    }

    @Test
    void everyOutcomeIsDrawnAndTheTextIsEscapedAndNeverGeneratedInTheBrowser() throws IOException {
        String js = StaticPage.file("pergunte.js");
        assertThat(js).contains("fetchJson('/api/academy/ask?q=' + encodeURIComponent(q))").contains("Muitas perguntas em pouco tempo").contains("pode estar acordando").contains("pq-refuse").contains("pq-none").contains("pq-ok").contains("Abrir no glossário").contains("Abrir o capítulo").contains("copiado do material".replace("copiado", "copiado"));
        assertThat(js).contains("esc(x.excerpt)").contains("if (me !== seq) return").doesNotContain("Math.random").doesNotContain("localStorage").doesNotContain("eval(").doesNotContain("innerHTML = d.");
        assertThat(StaticPage.file("cosmos.css")).contains(".pq-hit{").contains(".sr-only{").contains(":root[data-theme=\"ivory\"] .pq-card");
    }
}
