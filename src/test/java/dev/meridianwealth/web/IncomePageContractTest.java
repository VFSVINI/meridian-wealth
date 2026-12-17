package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** A aba Proventos da carteira mostra números reais ou "não informado", a faixa, o aviso de que o passado não garante o futuro e o simulador, sem inventar nem gravar nada. */
class IncomePageContractTest {
    @Test
    void walletHasTheIncomeTabWithTheCardAndTheScript() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("data-ctt=\"proventos\"").contains("id=\"ctInc\" data-ctg=\"proventos\"").contains("<script src=\"/proventos.js\"></script>");
        assertThat(StaticPage.file("cosmos.css")).contains("[data-tab=\"proventos\"]").contains(".pv-kpis{");
    }

    @Test
    void scriptUsesTheRealEndpointsShowsGapsAndTheRangeAndNeverInventsNumbers() throws IOException {
        String js = StaticPage.file("proventos.js");
        assertThat(js).contains("/api/me/income").contains("/api/income/").contains("não informada").contains("sem dado de proventos").contains("E se eu comprar mais?").contains("Próximo mês")
                .contains("não é promessa nem recomendação").contains("Nada é gravado na sua carteira").contains("d.disclaimer").contains("esc(");
        assertThat(js).doesNotContain("Math.random").doesNotContain("localStorage").doesNotContain("eval(").doesNotContain("onclick=");
    }
}
