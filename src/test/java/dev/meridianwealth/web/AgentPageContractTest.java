package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Item #60: a página só desenha a resposta do servidor, mostra as consultas feitas e escreve "não informado" quando a fonte não informou. */
class AgentPageContractTest {
    @Test
    void thePageIsInTheMenuAndHasTheLabelledBoxTheToolListAndItsScript() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("data-page=\"dados\"").contains("id=\"agBox\"").contains("for=\"agIn\"").contains("id=\"agOut\"").contains("aria-live=\"polite\"").contains("Sem IA e sem palpite")
                .contains("O que eu sei consultar").contains("<script src=\"/agente.js\"></script>");
        assertThat(StaticPage.file("app.js")).contains("['dados','Pergunte aos dados']");
    }

    @Test
    void everyStepShowsItsFactsWithSourceAndTimeAndTheBrowserNeverComputesOrGuesses() throws IOException {
        String js = StaticPage.file("agente.js");
        assertThat(js).contains("fetchJson('/api/agent/ask?q=' + encodeURIComponent(q))").contains("Muitas perguntas em pouco tempo").contains("pode estar acordando").contains("Horário da fonte").contains("<th>Fonte</th>").contains("Consulta ${i + 1}").contains("não informado").contains("sem dado");
        assertThat(js).contains("esc(f.value)").contains("esc(f.source)").contains("if (me !== seq) return");
        assertThat(js).doesNotContain("Math.random").doesNotContain("localStorage").doesNotContain("eval(").doesNotContain("toFixed");
    }
}
