package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Mercados navega o cadastro dos fundos abertos da CVM e mostra cota, patrimônio, retorno e % do CDI com aviso de cota diária e de que rentabilidade passada não garante futuro. */
class FundsBrowsePageContractTest {
    @Test
    void marketsHasTheFundsViewWithAutocompleteRankingFiltersAndTheDailyQuoteWarning() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("data-mkv=\"fundos\"").contains("id=\"mkFundos\"").contains("id=\"fdQ\"").contains("role=\"combobox\"").contains("id=\"fdSug\"").contains("role=\"listbox\"").contains("id=\"fdCls\"").contains("id=\"fdInst\"")
                .contains("id=\"fdHold\"").contains("id=\"fdSort\"").contains("id=\"fdRank\"").contains("id=\"fdDetail\"").contains("id=\"fdPager\"").contains("aria-live=\"polite\"").contains("<script src=\"/fundos.js\"></script>")
                .contains("Fundo aberto não tem preço em tempo real").contains("D+1 ou D+2").contains("\"não informado\"").contains("Rentabilidade passada não garante rentabilidade futura").contains("sharpe12m").contains("mdd12m")
                .contains("não ordem nem recomendação");
        assertThat(StaticPage.file("mercados.js")).contains("'fundos'");
    }

    @Test
    void theRankingAndTheDetailShowRealNumbersOrNaoInformadoAndNeverInventNumbers() throws IOException {
        String js = StaticPage.file("fundos.js");
        assertThat(js).contains("/api/funds/browse?q=").contains("/api/funds/' + encodeURIComponent(id)").contains("if (me !== U.seq) return").contains("Nenhum fundo com este filtro").contains("aria-activedescendant").contains("ArrowDown").contains("Escape")
                .contains("Voltar ao ranking").contains("Por que sim").contains("Por que talvez não").contains("Queda máxima").contains("Sharpe").contains("Dados insuficientes").contains("do CDI").contains("const ND = 'não informado'")
                .contains("Gestor").contains("CNPJ").contains("Patrimônio líquido").contains("Cotistas").contains("1 mês").contains("3 meses").contains("6 meses").contains("12 meses").contains("No ano").contains("D+1 ou D+2");
        assertThat(js).doesNotContain("Math.random").doesNotContain("localStorage").doesNotContain("eval(").doesNotContain("innerHTML = x");
        String css = StaticPage.file("cosmos.css");
        assertThat(css).contains(".fd-hero{").contains(".fd-sug{").contains(".fd-row{").contains(".fd-detail{").contains(".fd-warn{").contains("prefers-reduced-motion");
    }
}
