package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Item #66: o painel do selo só desenha a resposta do servidor, mostra a cadeia quebrada sem eufemismo e diz o que o selo NÃO prova. */
class SealContractTest {
    @Test
    void theValidationPageShowsTheSealPanelWithTheHeadHashAndTheVerificationSteps() throws IOException {
        String js = StaticPage.file("validacao.js");
        assertThat(js).contains("fetch('/api/seals')").contains("Selo de data").contains("cadeia íntegra").contains("cadeia quebrada no selo").contains("Hash da ponta da cadeia").contains("Como conferir por conta própria")
                .contains("não que o resultado estava certo").contains("s.howToVerify");
        assertThat(js).as("sem selo, escreve não informado").contains("Selos: ' + ND");
        assertThat(js).doesNotContain("localStorage").doesNotContain("eval(");
        assertThat(StaticPage.file("cosmos.css")).contains(".va-hash code{").contains("overflow-wrap:anywhere").contains(":root[data-theme=\"ivory\"] .va-hash code");
    }
}
