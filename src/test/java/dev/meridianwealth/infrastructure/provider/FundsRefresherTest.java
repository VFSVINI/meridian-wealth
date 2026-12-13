package dev.meridianwealth.infrastructure.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** O atualizador troca o retrato só com um conjunto válido e mais novo; qualquer falha mantém o anterior. */
class FundsRefresherTest {
    private static final String FUNDS = read("/catalog/funds.tsv"), RETURNS = read("/catalog/fund-returns.tsv");

    private static String read(String name) {
        try (InputStream in = FundsRefresherTest.class.getResourceAsStream(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Function<String, String> serving(String funds, String returns) { return n -> n.equals("funds.tsv") ? funds : returns; }

    private static String withDate(String returns, String date) { return returns.replaceFirst("Ultima data completa do informe: \\d{4}-\\d{2}-\\d{2}", "Ultima data completa do informe: " + date); }

    @Test void aNewerValidSetReplacesTheWholeSnapshot() {
        FundsBrowser b = new FundsBrowser();
        LocalDate before = b.snapshot().asOf();
        String later = before.plusDays(3).toString();
        assertThat(new FundsRefresher(b, true, serving(FUNDS, withDate(RETURNS, later))).refresh()).isTrue();
        assertThat(b.snapshot().asOf()).isEqualTo(later).isAfter(before);
        assertThat(b.browse("", "", "", "", 0, 10).asOf()).isEqualTo(later);
    }

    @Test void theSameDateIsAcceptedSoAReRunWithNewQuotesOfTheSameDayStillLands() {
        FundsBrowser b = new FundsBrowser();
        assertThat(new FundsRefresher(b, true, serving(FUNDS, RETURNS)).refresh()).isTrue();
    }

    @Test void anOlderDateIsRefusedAndTheCurrentSnapshotStays() {
        FundsBrowser b = new FundsBrowser();
        FundsBrowser.Snapshot kept = b.snapshot();
        assertThat(new FundsRefresher(b, true, serving(FUNDS, withDate(RETURNS, "2020-01-01"))).refresh()).isFalse();
        assertThat(b.snapshot()).isSameAs(kept);
    }

    @Test void truncatedOrEmptyFilesAreRefused() {
        FundsBrowser b = new FundsBrowser();
        FundsBrowser.Snapshot kept = b.snapshot();
        String half = String.join("\n", java.util.Arrays.asList(FUNDS.split("\n")).subList(0, 3000));
        assertThat(new FundsRefresher(b, true, serving(half, RETURNS)).refresh()).isFalse();
        assertThat(new FundsRefresher(b, true, serving(FUNDS, "")).refresh()).isFalse();
        assertThat(new FundsRefresher(b, true, serving(FUNDS, RETURNS.lines().filter(l -> l.startsWith("#")).reduce("", (a, c) -> a + c + "\n"))).refresh()).isFalse();
        assertThat(b.snapshot()).isSameAs(kept);
    }

    @Test void aBrokenLineOrAFailedDownloadKeepsTheSnapshot() {
        FundsBrowser b = new FundsBrowser();
        FundsBrowser.Snapshot kept = b.snapshot();
        assertThat(new FundsRefresher(b, true, serving(FUNDS + "linha\tcom\tpoucos campos\n", RETURNS)).refresh()).isFalse();
        assertThat(new FundsRefresher(b, true, serving(FUNDS, RETURNS + FUNDS.lines().filter(l -> !l.startsWith("#")).findFirst().orElseThrow().split("\t")[0] + "\tdata-ruim\n")).refresh()).isFalse();
        assertThat(new FundsRefresher(b, true, n -> { throw new IllegalStateException("HTTP 404"); }).refresh()).isFalse();
        assertThat(b.snapshot()).isSameAs(kept);
    }

    @Test void disabledDoesNothing() {
        FundsBrowser b = new FundsBrowser();
        boolean[] called = {false};
        assertThat(new FundsRefresher(b, false, n -> { called[0] = true; return ""; }).refresh()).isFalse();
        assertThat(called[0]).isFalse();
    }

    @Test void rejectionExplainsWhy() {
        FundsBrowser b = new FundsBrowser();
        assertThat(FundsRefresher.rejection(b.snapshot(), b.snapshot())).isNull();
        FundsBrowser.Snapshot tiny = FundsBrowser.parse("", RETURNS);
        assertThat(FundsRefresher.rejection(b.snapshot(), tiny)).contains("fundos no cadastro");
        FundsBrowser.Snapshot noDate = FundsBrowser.parse(FUNDS, RETURNS.replaceFirst("Ultima data completa do informe", "x"));
        assertThat(FundsRefresher.rejection(b.snapshot(), noDate)).contains("sem a data");
    }
}
