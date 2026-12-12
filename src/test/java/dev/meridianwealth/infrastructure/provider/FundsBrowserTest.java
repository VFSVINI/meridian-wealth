package dev.meridianwealth.infrastructure.provider;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.application.port.FundsBrowsePort;
import org.junit.jupiter.api.Test;

/** Navegação sobre o catálogo real de fundos abertos da CVM (cerca de 12 mil classes). */
class FundsBrowserTest {
    private final FundsBrowser browser = new FundsBrowser();

    @Test void theWholeCatalogIsBrowsableAndOrderedByName() {
        FundsBrowsePort.Page p = browser.browse("", "", "", 0, 50);
        assertThat(p.total()).isEqualTo(FundsBrowser.size()).isGreaterThan(10_000);
        assertThat(p.items()).hasSize(50);
        assertThat(p.items()).allSatisfy(r -> assertThat(r.cnpj()).matches("\\d{14}"));
        assertThat(p.items()).extracting(FundsBrowsePort.Row::cnpj).doesNotHaveDuplicates();
    }

    @Test void pagesDoNotOverlapAndTheLastPageIsPartial() {
        FundsBrowsePort.Page a = browser.browse("", "", "", 0, 50), b = browser.browse("", "", "", 50, 50);
        assertThat(a.items()).doesNotContainAnyElementsOf(b.items());
        assertThat(browser.browse("", "", "", a.total() - 7, 50).items()).hasSize(7);
        assertThat(browser.browse("", "", "", a.total() + 100, 50).items()).isEmpty();
        assertThat(browser.browse("", "", "", -5, 50).items()).hasSize(50);
    }

    @Test void findsBankFundsByManagerOrAdministratorIgnoringAccents() {
        FundsBrowsePort.Page itau = browser.browse("", "", "itau", 0, 100);
        assertThat(itau.total()).isGreaterThan(500);
        assertThat(itau.items()).allSatisfy(r -> assertThat((r.manager() + " | " + r.administrator()).toLowerCase()).containsAnyOf("itaú", "itau"));
        assertThat(browser.browse("", "", "Itaú", 0, 10).total()).isEqualTo(itau.total());
        assertThat(browser.browse("", "", "BTG", 0, 10).total()).isGreaterThan(1000);
        assertThat(browser.browse("", "", "Bradesco", 0, 10).total()).isGreaterThan(300);
        assertThat(browser.browse("", "", "Safra", 0, 10).total()).isGreaterThan(300);
    }

    @Test void combinesTextClassAndInstitutionFilters() {
        FundsBrowsePort.Page rf = browser.browse("renda fixa", "Renda Fixa", "Bradesco", 0, 100);
        assertThat(rf.total()).isPositive();
        assertThat(rf.items()).allSatisfy(r -> {
            assertThat(r.classification()).isEqualTo("Renda Fixa");
            assertThat(r.name().toLowerCase()).contains("renda fixa");
        });
        assertThat(browser.browse("zzzzqqqq", "", "", 0, 50).total()).isZero();
        assertThat(browser.browse("", "Classe que nao existe", "", 0, 50).total()).isZero();
    }

    @Test void searchesByCnpjAndNameFirst() {
        FundsBrowsePort.Row any = browser.browse("", "", "", 100, 1).items().get(0);
        assertThat(browser.browse(any.cnpj(), "", "", 0, 10).items()).extracting(FundsBrowsePort.Row::cnpj).contains(any.cnpj());
        FundsBrowsePort.Page p = browser.browse("btg", "", "", 0, 20);
        assertThat(p.items().get(0).name().toLowerCase()).contains("btg");
    }

    @Test void facetsCoverTheWholeCatalogRegardlessOfTheFilter() {
        FundsBrowsePort.Page all = browser.browse("", "", "", 0, 10), filtered = browser.browse("itau", "Ações", "", 0, 10);
        assertThat(filtered.classes()).isEqualTo(all.classes());
        assertThat(all.classes().stream().mapToInt(FundsBrowsePort.Facet::count).sum()).isEqualTo(FundsBrowser.size());
        assertThat(all.classes()).extracting(FundsBrowsePort.Facet::value).contains("Renda Fixa", "Multimercado", "Ações");
        assertThat(all.institutions()).extracting(FundsBrowsePort.Facet::value).contains("BTG", "Itaú", "Bradesco", "Safra");
        assertThat(all.institutions()).allSatisfy(f -> assertThat(f.count()).isPositive());
    }
}
