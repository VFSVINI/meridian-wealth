package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Issue #147: períodos de 1D a Máx em Mercados, só com barras reais e dizendo o que fazer quando não há dado. */
class ChartRangesPageContractTest {
    @Test
    void marketsOffersEveryRangeAndLoadsTheLongOnesFromTheChartRoute() throws IOException {
        String js = StaticPage.file("mercados.js");
        for (String k : new String[] {"'1D'", "'3D'", "'5D'", "'1M'", "'3M'", "'6M'", "'1A'", "'5A'", "'MAX', 'Máx'"}) assertThat(js).contains(k);
        assertThat(js).contains("/api/chart/' + encodeURIComponent(sym) + '?range=").contains("Sem dado real para este período agora. Nada é estimado.").contains("Barras de ${esc(e.data.barSize)}").contains("RANGE_BARS[range]");
        assertThat(js).doesNotContain("Math.random").doesNotContain("eval(");
        assertThat(StaticPage.file("cosmos.css")).contains(".mk-ranges{display:flex;flex-wrap:wrap");
    }

    @Test
    void theCockpitGainsTheTwoYearRangeOverTheHistoryItAlreadyLoads() throws IOException {
        assertThat(StaticPage.file("cockpit.js")).contains("'2A':732");
        assertThat(StaticPage.file("index.html")).contains("data-ckr=\"2A\"");
    }
}
