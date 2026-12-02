package dev.meridianwealth.domain.stress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import dev.meridianwealth.domain.stress.StressTest.Holding;
import dev.meridianwealth.domain.stress.StressTest.PositionResult;
import dev.meridianwealth.domain.stress.StressTest.Scenario;
import dev.meridianwealth.domain.stress.StressTest.ScenarioResult;
import dev.meridianwealth.domain.stress.StressTest.Series;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class StressTestTest {
    private static final Scenario SC = new Scenario("T", "Teste", "d", LocalDate.of(2020, 3, 2), LocalDate.of(2020, 3, 9));

    /** Série de um fechamento por dia, a partir de {@code start}, com os valores dados. */
    private static Series daily(LocalDate start, double... closes) {
        List<LocalDate> d = new ArrayList<>();
        for (int i = 0; i < closes.length; i++) d.add(start.plusDays(i));
        return new Series(d, closes);
    }

    @Test void theWindowReturnIsTheEndOverTheStartOfTheRealSeries() {
        Series s = daily(LocalDate.of(2020, 3, 1), 100, 100, 90, 80, 70, 60, 50, 40, 50, 55);   // 1/3 .. 10/3
        assertThat(StressTest.windowReturn(s, SC)).as("fecha em 9/3 (50) sobre 2/3 (100)").isCloseTo(-0.5, within(1e-12));
    }

    @Test void aDateWithoutATradeUsesTheLastCloseUpToSevenDaysBeforeAndNothingOlder() {
        Series s = new Series(List.of(LocalDate.of(2020, 3, 2), LocalDate.of(2020, 3, 6)), new double[] {100, 80});
        assertThat(StressTest.closeAt(s, LocalDate.of(2020, 3, 3))).as("terça sem pregão: vale o de segunda").isEqualTo(100.0);
        assertThat(StressTest.closeAt(s, LocalDate.of(2020, 3, 13))).as("sete dias depois do último: ainda vale").isEqualTo(80.0);
        assertThat(StressTest.closeAt(s, LocalDate.of(2020, 3, 14))).as("oito dias: a série não cobre a data").isNull();
        assertThat(StressTest.closeAt(s, LocalDate.of(2020, 3, 1))).as("antes do primeiro pregão").isNull();
        assertThat(StressTest.closeAt(null, LocalDate.of(2020, 3, 3))).isNull();
        assertThat(StressTest.closeAt(new Series(List.of(), new double[0]), LocalDate.of(2020, 3, 3))).isNull();
        assertThat(StressTest.closeAt(new Series(List.of(LocalDate.of(2020, 3, 2)), new double[] {0}), LocalDate.of(2020, 3, 2))).as("fechamento zero é dado ruim").isNull();
        assertThat(StressTest.closeAt(s, LocalDate.of(2020, 3, 2))).as("na própria data").isEqualTo(100.0);
        assertThat(StressTest.closeAt(s, LocalDate.of(2020, 3, 6))).isEqualTo(80.0);
    }

    @Test void aSeriesThatStartsAfterTheWindowOrEndsBeforeItHasNoData() {
        Series late = daily(LocalDate.of(2020, 3, 5), 10, 11, 12, 13, 14, 15);
        assertThat(StressTest.windowReturn(late, SC)).as("começa depois do início da janela").isNull();
        Series early = daily(LocalDate.of(2020, 1, 1), 10, 11, 12);
        assertThat(StressTest.windowReturn(early, SC)).as("acaba muito antes do fim da janela").isNull();
    }

    @Test void aBrazilianAssetUsesItsOwnReturnAndTheImpactIsAppliedToTodaysValue() {
        Series s = daily(LocalDate.of(2020, 3, 1), 100, 100, 100, 100, 100, 100, 100, 100, 50, 50);   // cai de 100 para 50 até 9/3
        ScenarioResult r = StressTest.run(SC, List.of(new Holding("PETR4", "Petrobras", "BRL", 10_000, s)), null);
        PositionResult p = r.positions().get(0);
        assertThat(p.returnPercent()).isCloseTo(-50.0, within(1e-9));
        assertThat(p.impactBrl()).isCloseTo(-5_000.0, within(1e-9));
        assertThat(r.impactBrl()).isCloseTo(-5_000.0, within(1e-9));
        assertThat(r.impactPercent()).isCloseTo(-50.0, within(1e-9));
        assertThat(r.coveredPercent()).isEqualTo(100.0);
        assertThat(r.coveredPositions()).isEqualTo(1);
    }

    @Test void aDollarAssetAlsoCarriesTheRealMoveOfTheExchangeRateOverTheWindow() {
        Series asset = daily(LocalDate.of(2020, 3, 1), 100, 100, 100, 100, 100, 100, 100, 100, 80, 80);   // -20% em dólar
        Series fx = daily(LocalDate.of(2020, 3, 1), 4, 4, 4, 4, 4, 4, 4, 4, 5, 5);                          // dólar +25%
        ScenarioResult r = StressTest.run(SC, List.of(new Holding("AAPL", "Apple", "USD", 1_000, asset)), fx);
        assertThat(r.positions().get(0).returnPercent()).as("0,8 x 1,25 - 1 = 0%").isCloseTo(0.0, within(1e-9));
        assertThat(r.usdReturnPercent()).isCloseTo(25.0, within(1e-9));
        assertThat(r.impactBrl()).isCloseTo(0.0, within(1e-9));
    }

    @Test void aDollarAssetWithoutAnExchangeRateIsLeftOutNotConvertedAtAGuess() {
        Series asset = daily(LocalDate.of(2020, 3, 1), 100, 100, 100, 100, 100, 100, 100, 100, 80, 80);
        ScenarioResult r = StressTest.run(SC, List.of(new Holding("AAPL", "Apple", "USD", 1_000, asset)), null);
        PositionResult p = r.positions().get(0);
        assertThat(p.returnPercent()).isNull();
        assertThat(p.missing()).isEqualTo("sem câmbio nessa janela");
        assertThat(p.impactBrl()).isZero();
        assertThat(r.usdReturnPercent()).isNull();
        assertThat(r.coveredPercent()).isZero();
    }

    @Test void coverageCountsOnlyWhatHadDataAndTheTwoPercentagesUseTheRightBases() {
        Series down50 = daily(LocalDate.of(2020, 3, 1), 100, 100, 100, 100, 100, 100, 100, 100, 50, 50);
        Series late = daily(LocalDate.of(2020, 3, 5), 10, 11, 12, 13, 14, 15);
        ScenarioResult r = StressTest.run(SC, List.of(new Holding("A", "A", "BRL", 6_000, down50), new Holding("B", "B", "BRL", 2_000, late), new Holding("C", "C", "BRL", 2_000, null)), null);
        assertThat(r.totalBrl()).isEqualTo(10_000.0);
        assertThat(r.coveredPercent()).isCloseTo(60.0, within(1e-9));
        assertThat(r.coveredPositions()).isEqualTo(1);
        assertThat(r.totalPositions()).isEqualTo(3);
        assertThat(r.impactBrl()).isCloseTo(-3_000.0, within(1e-9));
        assertThat(r.impactPercent()).as("sobre o total: -30%").isCloseTo(-30.0, within(1e-9));
        assertThat(r.impactPercentOfCovered()).as("sobre o que tem dado: -50%").isCloseTo(-50.0, within(1e-9));
        assertThat(r.positions()).extracting(PositionResult::missing).containsExactlyInAnyOrder(null, "sem dado nessa janela", "sem série histórica");
    }

    @Test void positionsComeBackWorstImpactFirstAndAnEmptyCoverageNeverDividesByZero() {
        Series down = daily(LocalDate.of(2020, 3, 1), 100, 100, 100, 100, 100, 100, 100, 100, 90, 90), down2 = daily(LocalDate.of(2020, 3, 1), 100, 100, 100, 100, 100, 100, 100, 100, 50, 50),
                up = daily(LocalDate.of(2020, 3, 1), 100, 100, 100, 100, 100, 100, 100, 100, 120, 120);
        ScenarioResult r = StressTest.run(SC, List.of(new Holding("UP", "UP", "BRL", 1_000, up), new Holding("DOWN", "DOWN", "BRL", 1_000, down), new Holding("DOWN2", "DOWN2", "BRL", 1_000, down2)), null);
        assertThat(r.positions()).extracting(PositionResult::key).containsExactly("DOWN2", "DOWN", "UP");
        ScenarioResult none = StressTest.run(SC, List.of(new Holding("X", "X", "BRL", 1_000, null)), null);
        assertThat(none.impactPercentOfCovered()).isZero();
        assertThat(none.coveredPercent()).isZero();
        assertThat(StressTest.run(SC, List.of(), null).impactPercent()).isZero();
    }

    @Test void aSeriesRefusesUnorderedDatesAndMismatchedLengths() {
        assertThatThrownBy(() -> new Series(List.of(LocalDate.of(2020, 3, 2), LocalDate.of(2020, 3, 1)), new double[] {1, 2})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Series(List.of(LocalDate.of(2020, 3, 2), LocalDate.of(2020, 3, 2)), new double[] {1, 2})).as("data repetida").isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Series(List.of(LocalDate.of(2020, 3, 2)), new double[] {1, 2})).isInstanceOf(IllegalArgumentException.class);
        double[] src = {1, 2};
        Series s = new Series(List.of(LocalDate.of(2020, 3, 1), LocalDate.of(2020, 3, 2)), src);
        src[0] = 99;
        s.closes()[1] = 99;
        assertThat(s.closes()).as("a série não muda por fora").containsExactly(1, 2);
    }

    @Test void thePublishedScenariosAreFiveDistinctOrderedWindowsInChronologicalOrder() {
        assertThat(StressTest.SCENARIOS).hasSize(5);
        assertThat(new HashSet<>(StressTest.SCENARIOS.stream().map(Scenario::id).toList())).hasSize(5);
        LocalDate prev = LocalDate.MIN;
        for (Scenario s : StressTest.SCENARIOS) {
            assertThat(s.from()).isBefore(s.to());
            assertThat(s.from()).isAfter(prev);
            assertThat(s.name()).isNotBlank();
            assertThat(s.description()).isNotBlank();
            prev = s.from();
        }
        assertThat(StressTest.SCENARIOS).extracting(Scenario::id).containsExactly("GFC_2008", "TAPER_2013", "JBS_2017", "COVID_2020", "JUROS_2022");
    }
}
