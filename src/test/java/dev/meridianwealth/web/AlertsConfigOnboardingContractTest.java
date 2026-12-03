package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Item #56 (parte 2): Alertas e calendário, Configurações, boas-vindas e Radar no Cosmos. Só dado real e nada sai do aparelho. */
class AlertsConfigOnboardingContractTest {

    @Test
    void alertsAndConfigArePagesInTheMenuNotComingSoon() throws IOException {
        String html = StaticPage.file("index.html"), app = StaticPage.file("app.js");
        assertThat(html).contains("data-page=\"alertas\"").contains("data-page=\"config\"").contains("id=\"alCal\"").contains("id=\"cfBody\"").contains("<script src=\"/alertas.js\"></script>").contains("<script src=\"/config.js\"></script>")
                .contains("enquanto o app está aberto");
        assertThat(app).contains("['alertas','Alertas e calendário']").contains("['config','Configurações']").doesNotContain("'Alertas','sob pedido'");
    }

    @Test
    void alertsAreLocalCheckedAgainstTheRealAssessmentAndSayTheyNeedTheAppOpen() throws IOException {
        String js = StaticPage.file("alertas.js");
        assertThat(js).contains("fetch('/api/assessment/'").contains("fetch('/api/reports')").contains("localStorage").doesNotContain("Math.random").doesNotContain("eval(");
        assertThat(js).contains("Não há e-mail nem push".replace("Não há", "não há")).contains("não informado").contains("Limite de 30 alertas").contains("Não encontramos dado para");
    }

    @Test
    void settingsOnlyTouchTheDeviceAndOnboardingIsSkippableAndKeyboardSafe() throws IOException {
        String js = StaticPage.file("config.js");
        assertThat(js).doesNotContain("fetch('/api/me").doesNotContain("Math.random").doesNotContain("eval(");
        assertThat(js).contains("Não vão para o servidor").contains("mw-onboarded").contains("Pular").contains("e.key === 'Escape'").contains("aria-modal").contains("back.focus");
        assertThat(js).as("o site é só escuro: sem escolha de tema nem de movimento").doesNotContain("data-cf=\"theme").doesNotContain("data-cf=\"motion").doesNotContain("mw-motion");
        assertThat(StaticPage.file("index.html")).doesNotContain("id=\"theme\"");
        assertThat(StaticPage.file("theme.js")).contains("dataset.theme='dark'");
        assertThat(StaticPage.file("cosmos.css")).doesNotContain("data-motion");
        assertThat(StaticPage.file("cosmos.css")).contains(".rr-next{").contains(":root[data-theme=\"ivory\"] .al-card");
    }

    @Test
    void theReportsRadarShowsTheNextDeadlineAsAHighlightedCard() throws IOException {
        assertThat(StaticPage.file("app.js")).contains("class=\"rr-next\"").contains("prazo máximo legal");
    }
}
