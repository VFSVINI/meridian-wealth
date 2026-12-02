package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Validação do motor (item #58): a tela só desenha a resposta do servidor, inclusive o resultado incômodo, e nunca esconde a falta de evidência. */
class ValidationPageContractTest {

    @Test
    void thePageAsksTheQuestionIsInTheMenuAndLoadsItsScript() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("data-page=\"validacao\"").contains("A nota do motor ordenou o que veio depois?").contains("id=\"vaBody\"").contains("id=\"vaNote\"")
                .contains("Resultado honesto vale mais que resultado bonito.").contains("<script src=\"/validacao.js\"></script>");
        assertThat(StaticPage.file("app.js")).contains("['validacao','Validação do motor']");
    }

    @Test
    void everyVerdictHasItsOwnWordingAndTheScreenPollsWhileTheServerComputes() throws IOException {
        String js = StaticPage.file("validacao.js");
        assertThat(js).contains("fetch('/api/validation')").doesNotContain("Math.random").doesNotContain("localStorage").doesNotContain("sessionStorage").doesNotContain("eval(");
        assertThat(js).contains("POSITIVE_EVIDENCE").contains("NO_EVIDENCE").contains("INVERSE_EVIDENCE").contains("TOO_FEW");
        assertThat(js).contains("Sem evidência").contains("Relação inversa").contains("Resultado incômodo").contains("não há evidência de que a nota ordene");
        assertThat(js).as("enquanto calcula, atualiza sozinha").contains("VA.data.status !== 'READY'").contains("setTimeout(load, 3000)");
    }

    @Test
    void theBandsAreComparedWithTheBaseRateAndTheExcludedAssetsAreListedWithTheReason() throws IOException {
        String js = StaticPage.file("validacao.js");
        assertThat(js).contains("média geral").contains("Intervalo de 95%").contains("Comprar e segurar").contains("Ativos deixados de fora").contains("d.excluded");
        assertThat(js).as("ausência de dado é dita, não vira zero").contains("não informado");
        assertThat(js).contains("n.focus({preventScroll: true})");
    }

    @Test
    void theStylesCoverMobileAndIvory() throws IOException {
        String css = StaticPage.file("cosmos.css");
        assertThat(css).contains(".va-c.on{border-color:var(--gold)").contains(":root[data-theme=\"ivory\"] .va-card{background:var(--panel)}").contains(":root[data-theme=\"ivory\"] .va-c{background:var(--panel)}")
                .contains("@media(max-width:1100px){.va-cards{grid-template-columns:1fr}");
    }
}
