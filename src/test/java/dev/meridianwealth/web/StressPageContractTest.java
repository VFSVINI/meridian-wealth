package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Stress test (item #35): a tela só desenha a resposta do servidor, diz que é retrato do passado e mostra o que ficou sem dado. */
class StressPageContractTest {

    @Test
    void thePageAsksTheQuestionHasThePortfolioInputTheScenarioCardsAndTheDetail() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("Como a minha carteira teria passado pelas crises?").contains("id=\"stRows\"").contains("id=\"stCards\"").contains("id=\"stDet\"").contains("data-sts=\"saved:0\"").contains("id=\"stRun\"")
                .contains("O passado não se repete igual.").contains("<script src=\"/stress.js\"></script>");
        assertThat(StaticPage.file("app.js")).as("a entrada deixou de ser 'sob pedido'").contains("['stress','Stress test']").doesNotContain("'Stress testing','sob pedido'");
    }

    @Test
    void everyNumberComesFromTheServerAndAMissingWindowIsSaidNotDrawnAsZero() throws IOException {
        String js = StaticPage.file("stress.js");
        assertThat(js).contains("fetch('/api/stress'").contains("method: 'POST'").doesNotContain("Math.random").doesNotContain("localStorage").doesNotContain("sessionStorage");
        assertThat(js).contains("p.returnPercent == null").contains("${ND}: ${esc(p.missing)}").contains("cobertura ").contains("toda a carteira coberta");
        assertThat(js).contains("O dólar variou").contains("Para comparar").contains("só os ${f(cov, 0)}% que têm dado nessa janela");
        assertThat(js).as("a carteira não é gravada nem sai do navegador além da própria consulta").contains("Nada é gravado").contains("/api/me/portfolio");
    }

    @Test
    void theRedrawKeepsKeyboardFocusAndTheHeavyRouteHasTheShortRateLimit() throws IOException {
        assertThat(StaticPage.file("stress.js")).contains("['sts', 'str', 'stx']").contains("n.focus({preventScroll: true})");
        String filter = Files.readString(Path.of("src", "main", "java", "dev", "meridianwealth", "infrastructure", "security", "ApiRateLimitFilter.java"), StandardCharsets.UTF_8);
        assertThat(filter).contains("path.equals(\"/api/stress\")");
        assertThat(StaticPage.file("cosmos.css")).contains(".st-c.on{border-color:var(--gold)").contains(":root[data-theme=\"ivory\"] .st-card{background:var(--panel)}");
    }
}
