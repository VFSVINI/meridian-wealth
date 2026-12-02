package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Item #65: a seção on-chain só desenha a resposta do servidor, diz que é somente leitura e escreve "não informado" quando falta dado. */
class OnChainPageContractTest {
    @Test
    void theCryptoPageHasTheReadOnlySectionAndLoadsItsScript() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("id=\"ocBody\"").contains("id=\"ocNote\"").contains("somente leitura").contains("não guarda carteira e não faz operação").contains("<script src=\"/onchain.js\"></script>");
    }

    @Test
    void missingDataIsSaidNotDrawnAsZeroAndNothingIsStoredOrGuessed() throws IOException {
        String js = StaticPage.file("onchain.js");
        assertThat(js).contains("fetch('/api/crypto/onchain')").contains("não informado").contains("v == null ? ND").contains("Sem dado agora").contains("TVL é o valor em dólar depositado");
        assertThat(js).doesNotContain("Math.random").doesNotContain("localStorage").doesNotContain("eval(").doesNotContain("ethereum.request").doesNotContain("window.ethereum");
        assertThat(StaticPage.file("cosmos.css")).contains(".oc-bars li{").contains("@media(max-width:640px){.oc-bars li");
    }
}
