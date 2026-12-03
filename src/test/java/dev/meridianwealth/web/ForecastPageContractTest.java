package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Issue #139: a tela só desenha a resposta do servidor, diz "projeção, não promessa" e publica a calibração, inclusive quando a faixa é estreita demais. */
class ForecastPageContractTest {
    @Test
    void thePageIsInTheMenuWithTheLabelledInputTheWarningAndItsScript() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("data-page=\"projecao\"").contains("id=\"fcBox\"").contains("for=\"fcSym\"").contains("id=\"fcOut\"").contains("Projeção, não promessa.").contains("centrada em zero")
                .contains("<script src=\"/projecao.js\"></script>");
        assertThat(StaticPage.file("app.js")).contains("['projecao','Projeção probabilística']");
    }

    @Test
    void everyVerdictIsDrawnTheFanHasATableTwinAndNothingIsComputedInTheBrowser() throws IOException {
        String js = StaticPage.file("projecao.js");
        assertThat(js).contains("fetch('/api/forecast/' + encodeURIComponent(sym))").contains("CALIBRATED").contains("TOO_NARROW").contains("TOO_WIDE").contains("TOO_FEW").contains("Estreita demais")
                .contains("A projeção acerta o que promete?").contains("prometido 80%").contains("A tabela ao lado traz os mesmos números").contains("não extrapolam a alta ou a queda do passado").contains("não informado");
        assertThat(js).contains("if (me !== seq) return").doesNotContain("Math.random").doesNotContain("localStorage").doesNotContain("eval(");
        assertThat(StaticPage.file("cosmos.css")).contains(".fc-o{").contains(".fc-i{").contains(".fc-m{");
    }
}
