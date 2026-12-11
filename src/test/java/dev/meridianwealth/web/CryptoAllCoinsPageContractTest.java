package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Issue #149: o painel Ao vivo escolhe entre todas as moedas, diz quando uma não é tempo real e não inventa gráfico sem dado. */
class CryptoAllCoinsPageContractTest {
    @Test
    void theLivePanelHasASearchOverAllCoinsInsteadOfThreeFixedButtons() throws IOException {
        String html = StaticPage.file("index.html"), js = StaticPage.file("cripto.js");
        assertThat(html).contains("id=\"crFind\"").contains("for=\"crFind\"").contains("list=\"crAll\"").contains("id=\"crAll\"").contains("Buscar entre todas as moedas");
        assertThat(js).doesNotContain("const LIVE = ['BTC', 'ETH', 'SOL']").contains("liveSyms").contains("/api/crypto/coins");
    }

    @Test
    void coinsOutsideTheStreamShowTheDayChartWithTheDelayAndSayWhenThereIsNoData() throws IOException {
        String js = StaticPage.file("cripto.js");
        assertThat(js).contains("/api/chart/' + encodeURIComponent(pair) + '?range=1D").contains("(sem o stream em tempo real)").contains("Esta moeda não está no stream em tempo real").contains("Nada é estimado")
                .contains("Moeda não encontrada na lista da Coinbase.").contains("Lista de moedas indisponível agora");
        assertThat(js).doesNotContain("Math.random").doesNotContain("eval(");
        assertThat(StaticPage.file("cosmos.css")).contains(".cr-find{");
    }
}
