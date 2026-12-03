package dev.meridianwealth.infrastructure.provider;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.application.port.CatalogBrowsePort;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Navegação sobre o catálogo real (14 mil ativos da B3, NYSE e Nasdaq). */
class CatalogBrowseTest {
    private final CatalogBrowser browser = new CatalogBrowser();

    @Test void theWholeCatalogIsBrowsableAndB3ComesFirstThenBySymbol() {
        CatalogBrowsePort.Page p = browser.browse("", "", "", 0, 50);
        assertThat(p.total()).isEqualTo(Catalog.size()).isGreaterThan(10_000);
        assertThat(p.items()).hasSize(50);
        assertThat(p.items().get(0).exchange()).isEqualTo("B3");
        assertThat(p.items()).extracting(CatalogBrowsePort.Row::symbol).isSorted();
    }

    @Test void pagesDoNotOverlapAndTheLastPageIsPartial() {
        CatalogBrowsePort.Page a = browser.browse("", "", "", 0, 50), b = browser.browse("", "", "", 50, 50);
        assertThat(b.items().get(0).symbol()).isNotEqualTo(a.items().get(0).symbol());
        assertThat(a.items()).doesNotContainAnyElementsOf(b.items());
        int total = a.total();
        assertThat(browser.browse("", "", "", total - 7, 50).items()).hasSize(7);
        assertThat(browser.browse("", "", "", total + 100, 50).items()).isEmpty();
        assertThat(browser.browse("", "", "", -5, 50).items()).as("deslocamento negativo vira zero").hasSize(50);
    }

    @Test void filtersByClassExchangeAndAccentInsensitiveText() {
        CatalogBrowsePort.Page etfs = browser.browse("", "ETF", "", 0, 50);
        assertThat(etfs.total()).isPositive().isLessThan(Catalog.size());
        assertThat(etfs.items()).allSatisfy(r -> assertThat(r.assetClass()).isEqualTo("ETF"));
        CatalogBrowsePort.Page b3 = browser.browse("", "", "B3", 0, 50);
        assertThat(b3.items()).allSatisfy(r -> assertThat(r.exchange()).isEqualTo("B3"));
        assertThat(b3.total()).isGreaterThan(2000);
        assertThat(browser.browse("itau", "", "B3", 0, 50).items()).anySatisfy(r -> assertThat(r.name().toLowerCase()).containsAnyOf("itaú", "itau"));
        assertThat(browser.browse("PETR4", "", "", 0, 50).items()).extracting(CatalogBrowsePort.Row::symbol).contains("PETR4");
        assertThat(browser.browse("zzzzqqqq", "", "", 0, 50).total()).isZero();
    }

    @Test void facetsCoverTheWholeCatalogRegardlessOfTheFilter() {
        CatalogBrowsePort.Page all = browser.browse("", "", "", 0, 10), filtered = browser.browse("petrobras", "", "", 0, 10);
        assertThat(filtered.classes()).isEqualTo(all.classes());
        assertThat(all.exchanges().stream().mapToInt(CatalogBrowsePort.Facet::count).sum()).isEqualTo(Catalog.size());
        assertThat(all.classes().stream().mapToInt(CatalogBrowsePort.Facet::count).sum()).isEqualTo(Catalog.size());
        List<Integer> counts = all.classes().stream().map(CatalogBrowsePort.Facet::count).toList();
        assertThat(counts).isSortedAccordingTo((x, y) -> y - x);
    }
}
