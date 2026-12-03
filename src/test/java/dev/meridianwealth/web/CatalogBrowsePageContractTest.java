package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Issue #141: Mercados navega o catálogo inteiro e não explica mais a troca automática. */
class CatalogBrowsePageContractTest {
    @Test
    void marketsHasTheCatalogViewWithFiltersPagerAndNoAutoRotationExplanation() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("data-mkv=\"catalogo\"").contains("id=\"mkCatalogo\"").contains("id=\"ctQ\"").contains("id=\"ctCls\"").contains("id=\"ctEx\"").contains("id=\"ctPager\"").contains("aria-live=\"polite\"")
                .contains("<script src=\"/catalogo.js\"></script>").contains("na visão Catálogo você navega por todos os ativos negociados");
        assertThat(html).doesNotContain("troca sozinho a cada 7 segundos").doesNotContain("Troca a cada 7 segundos");
        assertThat(StaticPage.file("mercados.js")).doesNotContain("'Troca a cada 7 segundos'").contains("'catalogo'");
    }

    @Test
    void theListIsOnlyCadastreAndOpeningAnAssetReusesTheTrackingFlow() throws IOException {
        String js = StaticPage.file("catalogo.js");
        assertThat(js).contains("/api/catalog/browse?q=").contains("openAsset(s)").contains("já acompanhado").contains("if (me !== C.seq) return").contains("Nenhum ativo com este filtro");
        assertThat(js).doesNotContain("Math.random").doesNotContain("localStorage").doesNotContain("eval(");
        assertThat(StaticPage.file("cosmos.css")).contains(".ct-it{").contains("@media(max-width:760px){.ct-filters{grid-template-columns:1fr}").contains("[hidden]{display:none!important}");
    }
}
