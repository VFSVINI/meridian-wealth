package dev.meridianwealth.domain.income;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.domain.income.IncomeForecast.Frequency;
import dev.meridianwealth.domain.income.IncomeForecast.Payout;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class IncomeForecastTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);

    private static Payout p(String date, String amount) { return new Payout(LocalDate.parse(date), new BigDecimal(amount)); }

    /** Fundo imobiliário: um pagamento por mês nos últimos 24 meses. */
    private static List<Payout> monthly(String amount) {
        List<Payout> l = new ArrayList<>();
        for (int i = 24; i >= 1; i--) l.add(new Payout(TODAY.minusMonths(i).withDayOfMonth(20), new BigDecimal(amount)));
        return l;
    }

    @Test
    void noHistoryMeansNoForecastAndNeverZeroPretendingToBeData() {
        IncomeForecast.Result r = IncomeForecast.of(List.of(), TODAY);
        assertThat(r.hasData()).isFalse();
        assertThat(r.frequency()).isEqualTo(Frequency.SEM_DADO);
        assertThat(r.schedule()).isEmpty();
        assertThat(r.windows()).allSatisfy(w -> assertThat(w.low()).isNull());
        assertThat(IncomeForecast.of(null, TODAY).hasData()).isFalse();
    }

    @Test
    void paymentsOlderThanTwelveMonthsDoNotCountAsRecentIncome() {
        assertThat(IncomeForecast.of(List.of(p("2025-06-10", "1.00")), TODAY).hasData()).isFalse();
    }

    @Test
    void monthlyPayerRepeatsEachPastPaymentOneYearLaterAndSumsTheWindows() {
        IncomeForecast.Result r = IncomeForecast.of(monthly("0.90"), TODAY);
        assertThat(r.frequency()).isEqualTo(Frequency.MENSAL);
        assertThat(r.paymentsLast12()).isEqualTo(12);
        assertThat(r.trailing12()).isEqualByComparingTo("10.80");
        assertThat(r.prior12()).isEqualByComparingTo("10.80");
        assertThat(r.coveredMonths()).isEqualTo(23);
        assertThat(r.schedule()).hasSize(12).allSatisfy(e -> assertThat(e.date()).isAfter(TODAY));
        assertThat(r.windows().get(3).central()).isEqualByComparingTo("10.80");
        assertThat(r.windows().get(3).payments()).isEqualTo(12);
        assertThat(r.windows().get(0).central()).isEqualByComparingTo("0.90");
        assertThat(r.windows().get(3).low()).isEqualByComparingTo("10.80");
        assertThat(r.windows().get(3).high()).isEqualByComparingTo("10.80");
    }

    @Test
    void rangeUsesTheLowestAndHighestPaymentOfTheLastYear() {
        List<Payout> h = List.of(p("2026-03-10", "0.50"), p("2026-06-10", "1.00"), p("2026-09-10", "0.70"), p("2026-12-01", "0.80"));
        IncomeForecast.Result r = IncomeForecast.of(h, TODAY);
        assertThat(r.frequency()).isEqualTo(Frequency.TRIMESTRAL);
        assertThat(r.schedule()).extracting(IncomeForecast.Expected::date).containsExactly(LocalDate.parse("2027-03-10"), LocalDate.parse("2027-06-10"), LocalDate.parse("2027-09-10"),
                LocalDate.parse("2027-12-01"));
        IncomeForecast.Window year = r.windows().get(3);
        assertThat(year.central()).isEqualByComparingTo("3.00");
        assertThat(year.low()).isEqualByComparingTo("2.00");
        assertThat(year.high()).isEqualByComparingTo("4.00");
        assertThat(r.windows().get(1).payments()).as("em 3 meses, só o pagamento de março").isEqualTo(1);
    }

    @Test
    void fewPaymentsGiveNoRangeInsteadOfAFakeOne() {
        IncomeForecast.Result r = IncomeForecast.of(List.of(p("2026-05-10", "2.00"), p("2026-11-10", "1.00")), TODAY);
        assertThat(r.frequency()).isEqualTo(Frequency.SEMESTRAL);
        assertThat(r.windows().get(3).central()).isEqualByComparingTo("3.00");
        assertThat(r.windows().get(3).low()).isNull();
        assertThat(r.schedule()).allSatisfy(e -> assertThat(e.low()).isNull());
    }

    @Test
    void shortHistoryHasNoGrowthComparisonAndSaysHowManyMonthsItCovers() {
        IncomeForecast.Result r = IncomeForecast.of(List.of(p("2026-02-10", "1.00")), TODAY);
        assertThat(r.frequency()).isEqualTo(Frequency.ANUAL);
        assertThat(r.prior12()).isNull();
        assertThat(r.coveredMonths()).isEqualTo(10);
    }

    @Test
    void futureDatedPayoutsAreIgnoredAndTimesRoundsToCentsOrKeepsNull() {
        assertThat(IncomeForecast.of(List.of(p("2027-01-10", "1.00")), TODAY).hasData()).isFalse();
        assertThat(IncomeForecast.times(new BigDecimal("0.919840"), new BigDecimal("100"))).isEqualByComparingTo("91.98");
        assertThat(IncomeForecast.times(null, BigDecimal.TEN)).isNull();
    }

    @Test
    void invalidPayoutIsRejected() {
        assertThatThrownBy(() -> new Payout(TODAY, BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Payout(null, BigDecimal.ONE)).isInstanceOf(NullPointerException.class);
    }
}
