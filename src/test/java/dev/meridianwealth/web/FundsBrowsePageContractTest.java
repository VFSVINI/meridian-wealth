package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Mercados navega o cadastro dos fundos abertos da CVM e mostra cota, patrimônio, retorno e % do CDI com aviso de cota diária e de que rentabilidade passada não garante futuro. */
class FundsBrowsePageContractTest {
    @Test
    void marketsHasTheFundsViewWithFiltersPagerAndTheDailyQuoteWarning() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("data-mkv=\"fundos\"").contains("id=\"mkFundos\"").contains("id=\"fdQ\"").contains("id=\"fdCls\"").contains("id=\"fdInst\"").contains("id=\"fdPager\"").contains("aria-live=\"polite\"")
                .contains("<script src=\"/fundos.js\"></script>").contains("Fundo aberto não tem preço em tempo real").contains("D+1 ou D+2").contains("\"não informado\"").contains("Rentabilidade passada não garante rentabilidade futura").contains("id=\"fdSort\"").contains("id=\"fdProf\"").contains("id=\"fdHor\"").contains("sharpe12m").contains("mdd12m").contains("não ordem nem recomendação").contains("ret12m");
        assertThat(StaticPage.file("mercados.js")).contains("'fundos'");
    }

    @Test
    void theListShowsRealReturnsOrNaoInformadoAndNeverInventsNumbers() throws IOException {
        String js = StaticPage.file("fundos.js");
        assertThat(js).contains("/api/funds/browse?q=").contains("if (me !== U.seq) return").contains("Nenhum fundo com este filtro").contains("Por que sim").contains("Por que talvez não").contains("Queda máxima").contains("Sharpe").contains("Dados insuficientes").contains("&profile=").contains("rendeu ").contains("do CDI").contains("não informado").contains("Cota de ").contains("Patrimônio").contains("D+1 ou D+2");
        assertThat(js).doesNotContain("Math.random").doesNotContain("localStorage").doesNotContain("eval(").doesNotContain("innerHTML = x");
        assertThat(StaticPage.file("cosmos.css")).contains(".fd-it{").contains(".fd-warn{");
    }
}
