package dev.meridianwealth.infrastructure.provider;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.application.port.FundsBrowsePort;
import org.junit.jupiter.api.Test;

/** Navegação sobre o catálogo real de fundos abertos da CVM (cerca de 12 mil classes). */
class FundsBrowserTest {
    private final FundsBrowser browser = new FundsBrowser();

    @Test void theWholeCatalogIsBrowsableAndOrderedByName() {
        FundsBrowsePort.Page p = browser.browse("", "", "", "", 0, 50);
        assertThat(p.total()).isEqualTo(browser.size()).isGreaterThan(10_000);
        assertThat(p.items()).hasSize(50);
        assertThat(p.items()).allSatisfy(r -> assertThat(r.cnpj()).matches("\\d{14}"));
        assertThat(p.items()).extracting(FundsBrowsePort.Row::cnpj).doesNotHaveDuplicates();
    }

    @Test void pagesDoNotOverlapAndTheLastPageIsPartial() {
        FundsBrowsePort.Page a = browser.browse("", "", "", "", 0, 50), b = browser.browse("", "", "", "", 50, 50);
        assertThat(a.items()).doesNotContainAnyElementsOf(b.items());
        assertThat(browser.browse("", "", "", "", a.total() - 7, 50).items()).hasSize(7);
        assertThat(browser.browse("", "", "", "", a.total() + 100, 50).items()).isEmpty();
        assertThat(browser.browse("", "", "", "", -5, 50).items()).hasSize(50);
    }

    @Test void findsBankFundsByManagerOrAdministratorIgnoringAccents() {
        FundsBrowsePort.Page itau = browser.browse("", "", "itau", "", 0, 100);
        assertThat(itau.total()).isGreaterThan(500);
        assertThat(itau.items()).allSatisfy(r -> assertThat((r.manager() + " | " + r.administrator()).toLowerCase()).containsAnyOf("itaú", "itau"));
        assertThat(browser.browse("", "", "Itaú", "", 0, 10).total()).isEqualTo(itau.total());
        assertThat(browser.browse("", "", "BTG", "", 0, 10).total()).isGreaterThan(1000);
        assertThat(browser.browse("", "", "Bradesco", "", 0, 10).total()).isGreaterThan(300);
        assertThat(browser.browse("", "", "Safra", "", 0, 10).total()).isGreaterThan(300);
    }

    @Test void combinesTextClassAndInstitutionFilters() {
        FundsBrowsePort.Page rf = browser.browse("renda fixa", "Renda Fixa", "Bradesco", "", 0, 100);
        assertThat(rf.total()).isPositive();
        assertThat(rf.items()).allSatisfy(r -> {
            assertThat(r.classification()).isEqualTo("Renda Fixa");
            assertThat(r.name().toLowerCase()).contains("renda fixa");
        });
        assertThat(browser.browse("zzzzqqqq", "", "", "", 0, 50).total()).isZero();
        assertThat(browser.browse("", "Classe que nao existe", "", "", 0, 50).total()).isZero();
    }

    @Test void searchesByCnpjAndNameFirst() {
        FundsBrowsePort.Row any = browser.browse("", "", "", "", 100, 1).items().get(0);
        assertThat(browser.browse(any.cnpj(), "", "", "", 0, 10).items()).extracting(FundsBrowsePort.Row::cnpj).contains(any.cnpj());
        FundsBrowsePort.Page p = browser.browse("btg", "", "", "", 0, 20);
        assertThat(p.items().get(0).name().toLowerCase()).contains("btg");
    }

    @Test void facetsCoverTheWholeCatalogRegardlessOfTheFilter() {
        FundsBrowsePort.Page all = browser.browse("", "", "", "", 0, 10), filtered = browser.browse("itau", "Ações", "", "", 0, 10);
        assertThat(filtered.classes()).isEqualTo(all.classes());
        assertThat(all.classes().stream().mapToInt(FundsBrowsePort.Facet::count).sum()).isEqualTo(browser.size());
        assertThat(all.classes()).extracting(FundsBrowsePort.Facet::value).contains("Renda Fixa", "Multimercado", "Ações");
        assertThat(all.institutions()).extracting(FundsBrowsePort.Facet::value).contains("BTG", "Itaú", "Bradesco", "Safra");
        assertThat(all.institutions()).allSatisfy(f -> assertThat(f.count()).isPositive());
    }

    @Test void realReturnsComeWithTheirDateAndOnlyFromRealQuotes() {
        FundsBrowsePort.Page p = browser.browse("", "", "", "ret12m", 0, 100);
        assertThat(p.asOf()).isNotNull();
        assertThat(p.items()).allSatisfy(r -> {
            assertThat(r.perf()).as("os 100 primeiros por retorno em 12 meses têm cota").isNotNull();
            assertThat(r.perf().date()).isBetween(p.asOf().minusDays(7), p.asOf());
            assertThat(r.perf().returns().keySet()).containsExactlyElementsOf(FundsBrowsePort.WINDOWS);
        });
        java.util.List<java.math.BigDecimal> r12 = p.items().stream().map(r -> r.perf().returns().get("12m").fund()).toList();
        assertThat(r12).doesNotContainNull().isSortedAccordingTo(java.util.Comparator.reverseOrder());
    }

    @Test void fundsWithoutReturnsAreNullNotZeroAndGoLastWhenSortingByReturn() {
        FundsBrowsePort.Page all = browser.browse("", "", "", "ret12m", 0, 100);
        int total = all.total();
        FundsBrowsePort.Page tail = browser.browse("", "", "", "ret12m", total - 50, 50);
        assertThat(tail.items()).allSatisfy(r -> assertThat(r.perf() == null || r.perf().returns().get("12m").fund() == null).isTrue());
        assertThat(browser.browse("", "", "", "ret12m", total - 1, 10).items()).hasSize(1);
    }

    @Test void parsesAReturnsLineWithEmptyFieldsAsNull() {
        FundsBrowsePort.Perf p = FundsBrowser.parse("00017024000153\t2026-12-09\t45.79\t1237324\t1\t0.79\t1.07\t\t\t\t\t10.73\t14.11\t\t\t0.05\t0.4\t\t12\t0.7\tcdi\t14.11");
        assertThat(p.returns().get("1m").percentOfCdi()).isEqualByComparingTo("73.8");
        assertThat(p.returns().get("3m").fund()).isNull();
        assertThat(p.returns().get("12m").percentOfCdi()).isEqualByComparingTo("76.0");
        assertThat(p.returns().get("ano").cdi()).isNull();
    }

    @Test void riskAndBenchmarkComeFromTheFileAndSortsPutMissingLast() {
        FundsBrowsePort.Perf p = FundsBrowser.parse("00017024000153\t2026-12-09\t45.79\t1237324\t1\t0.79\t1.07\t\t\t\t\t10.73\t14.11\t\t\t0.05\t0.4\t\t12\t0.7\tcdi\t14.11");
        assertThat(p.risk().volatility()).isEqualByComparingTo("0.05");
        assertThat(p.risk().sharpe()).as("Sharpe vazio é não informado, nunca zero").isNull();
        assertThat(p.risk().positiveMonths()).isEqualTo(12);
        assertThat(p.risk().benchmark()).isEqualTo("cdi");
        FundsBrowsePort.Page sharpe = browser.browse("", "", "", "sharpe12m", 0, 100);
        java.util.List<java.math.BigDecimal> sh = sharpe.items().stream().map(r -> r.perf().risk().sharpe()).toList();
        assertThat(sh).doesNotContainNull().isSortedAccordingTo(java.util.Comparator.reverseOrder());
        FundsBrowsePort.Page mdd = browser.browse("", "", "", "mdd12m", 0, 100);
        assertThat(mdd.items().stream().map(r -> r.perf().risk().maxDrawdown()).toList()).doesNotContainNull().isSorted();
    }

    @Test void minHoldersKeepsOnlyFundsWithQuotesAndEnoughHolders() {
        FundsBrowsePort.Page all = browser.browse("", "", "", "ret12m", 0, 0, 100), big = browser.browse("", "", "", "ret12m", 1000, 0, 100);
        assertThat(big.total()).isPositive().isLessThan(all.total());
        assertThat(big.items()).allSatisfy(r -> assertThat(r.perf().holders()).isGreaterThanOrEqualTo(1000));
        assertThat(browser.browse("", "", "", "", 0, 0, 10).total()).isEqualTo(browser.browse("", "", "", "", 0, 10).total());
    }

    @Test void findsAFundByCnpjAndOnlyByItsExactCnpj() {
        FundsBrowsePort.Row any = browser.browse("", "", "", "ret12m", 0, 1).items().get(0);
        assertThat(browser.find(any.cnpj())).hasValueSatisfying(r -> assertThat(r.perf()).isNotNull());
        assertThat(browser.find("00000000000000")).isEmpty();
    }

    @Test void classBenchmarksFollowThePublishedRule() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String cls : new String[] {"Ações", "Cambial", "Renda Fixa", "FMP-FGTS"})
            browser.browse("", cls, "", "ret12m", 0, 100).items().forEach(r -> {
                if (r.perf() == null || r.perf().risk() == null) return;
                String b = r.perf().risk().benchmark();
                seen.add(cls + ":" + b);
            });
        assertThat(seen).contains("Ações:ibov", "Cambial:usd", "Renda Fixa:cdi").doesNotContain("Ações:cdi", "Renda Fixa:ibov").noneMatch(x -> x.startsWith("FMP-FGTS:") && !x.endsWith(":none"));
    }
}
