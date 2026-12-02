package dev.meridianwealth.domain.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import dev.meridianwealth.domain.validation.EngineValidation.Band;
import dev.meridianwealth.domain.validation.EngineValidation.BandStat;
import dev.meridianwealth.domain.validation.EngineValidation.HorizonStat;
import dev.meridianwealth.domain.validation.EngineValidation.Observation;
import dev.meridianwealth.domain.validation.EngineValidation.StrategyResult;
import dev.meridianwealth.domain.validation.EngineValidation.Verdict;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;

class EngineValidationTest {
    // ---------- correlação de postos ----------
    @Test void spearmanIsOneForAnyIncreasingRelationAndMinusOneForADecreasingOne() {
        double[] x = {1, 2, 3, 4, 5, 6}, ySquared = {1, 4, 9, 16, 25, 36}, yReverse = {60, 50, 40, 30, 20, 10};
        assertThat(EngineValidation.spearman(x, ySquared)).isCloseTo(1.0, within(1e-12));
        assertThat(EngineValidation.spearman(x, yReverse)).isCloseTo(-1.0, within(1e-12));
    }

    @Test void tiesGetTheAverageRankAndTheKnownValueComesOut() {
        assertThat(EngineValidation.ranks(new double[] {10, 20, 20, 30})).containsExactly(1.0, 2.5, 2.5, 4.0);
        assertThat(EngineValidation.ranks(new double[] {5, 5, 5})).containsExactly(2.0, 2.0, 2.0);
        assertThat(EngineValidation.spearman(new double[] {1, 2, 3, 4, 5}, new double[] {1, 2, 2, 4, 5})).isCloseTo(0.9746794344808963, within(1e-9));
    }

    @Test void spearmanIsNotANumberWithoutVariationOrWithTooFewPointsAndRefusesDifferentSizes() {
        assertThat(EngineValidation.spearman(new double[] {1, 1, 1, 1}, new double[] {1, 2, 3, 4})).isNaN();
        assertThat(EngineValidation.spearman(new double[] {1, 2, 3, 4}, new double[] {7, 7, 7, 7})).isNaN();
        assertThat(EngineValidation.spearman(new double[] {1, 2}, new double[] {1, 2})).isNaN();
        assertThat(EngineValidation.spearman(new double[] {1, 2, 3}, new double[] {1, 3, 2})).isCloseTo(0.5, within(1e-12));
        assertThatThrownBy(() -> EngineValidation.spearman(new double[] {1, 2, 3}, new double[] {1, 2})).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void percentileInterpolatesIgnoresNaNAndIsNullWhenNothingIsLeft() {
        assertThat(EngineValidation.percentile(new double[] {4, 1, 3, 2}, 0.5)).isCloseTo(2.5, within(1e-12));
        assertThat(EngineValidation.percentile(new double[] {1, 2, 3, 4, 5}, 0.0)).isEqualTo(1.0);
        assertThat(EngineValidation.percentile(new double[] {1, 2, 3, 4, 5}, 1.0)).isEqualTo(5.0);
        assertThat(EngineValidation.percentile(new double[] {1, 2, 3, 4, 5}, 0.025)).isCloseTo(1.1, within(1e-12));
        assertThat(EngineValidation.percentile(new double[] {Double.NaN, 10, Double.NaN, 20}, 0.5)).isCloseTo(15.0, within(1e-12));
        assertThat(EngineValidation.percentile(new double[] {Double.NaN}, 0.5)).isNull();
        assertThat(EngineValidation.percentile(new double[] {}, 0.5)).isNull();
    }

    @Test void theBandsAreClosedOnTheLeftOpenOnTheRightAndCoverMinusOneHundredToOneHundred() {
        assertThat(EngineValidation.bandOf(-100)).isZero();
        assertThat(EngineValidation.bandOf(-40.0001)).isZero();
        assertThat(EngineValidation.bandOf(-40)).isEqualTo(1);
        assertThat(EngineValidation.bandOf(-10)).isEqualTo(2);
        assertThat(EngineValidation.bandOf(9.999)).isEqualTo(2);
        assertThat(EngineValidation.bandOf(10)).isEqualTo(3);
        assertThat(EngineValidation.bandOf(40)).isEqualTo(4);
        assertThat(EngineValidation.bandOf(100)).isEqualTo(4);
        assertThat(EngineValidation.bandOf(100.5)).isEqualTo(-1);
        assertThat(EngineValidation.bandOf(-100.5)).isEqualTo(-1);
        assertThat(EngineValidation.BANDS).extracting(Band::label).hasSize(5);
    }

    // ---------- horizonte ----------
    private static List<Observation> sequence(int n, IntToDoubleFunction score, IntToDoubleFunction fwd) {
        List<Observation> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(new Observation(score.applyAsDouble(i), fwd.applyAsDouble(i)));
        return out;
    }

    @Test void aScoreThatPerfectlyRanksTheFutureReturnShowsPositiveEvidence() {
        List<List<Observation>> assets = new ArrayList<>();
        for (int a = 0; a < 4; a++) assets.add(sequence(300, i -> (i % 100) - 50 + 0.0, i -> ((i % 100) - 50) / 1000.0));
        HorizonStat h = EngineValidation.horizon(20, assets, 7, 200);
        assertThat(h.n()).isEqualTo(1200);
        assertThat(h.effectiveN()).isCloseTo(60.0, within(1e-12));
        assertThat(h.ic()).isCloseTo(1.0, within(1e-9));
        assertThat(h.icLow()).isGreaterThan(0.9);
        assertThat(h.verdict()).isEqualTo(Verdict.POSITIVE_EVIDENCE);
    }

    @Test void aScoreThatRanksTheFutureBackwardsShowsInverseEvidence() {
        List<List<Observation>> assets = new ArrayList<>();
        for (int a = 0; a < 4; a++) assets.add(sequence(300, i -> (i % 100) - 50 + 0.0, i -> -((i % 100) - 50) / 1000.0));
        HorizonStat h = EngineValidation.horizon(20, assets, 7, 200);
        assertThat(h.ic()).isCloseTo(-1.0, within(1e-9));
        assertThat(h.icHigh()).isLessThan(-0.9);
        assertThat(h.verdict()).isEqualTo(Verdict.INVERSE_EVIDENCE);
    }

    @Test void independentNoiseGivesNoEvidenceAndAnIntervalThatContainsZero() {
        Random r = new Random(42);
        List<List<Observation>> assets = new ArrayList<>();
        for (int a = 0; a < 5; a++) assets.add(sequence(400, i -> r.nextDouble() * 200 - 100, i -> r.nextGaussian() * 0.05));
        HorizonStat h = EngineValidation.horizon(20, assets, 11, 300);
        assertThat(h.verdict()).isEqualTo(Verdict.NO_EVIDENCE);
        assertThat(h.icLow()).isLessThan(0);
        assertThat(h.icHigh()).isGreaterThan(0);
        assertThat(Math.abs(h.ic())).isLessThan(0.1);
        assertThat(h.icHigh() - h.icLow()).as("o intervalo tem largura real").isGreaterThan(0.01);
    }

    @Test void tooFewIndependentObservationsGiveASmallSampleVerdictEvenWithAPerfectRelation() {
        HorizonStat h = EngineValidation.horizon(20, List.of(sequence(40, i -> i - 20.0, i -> (i - 20) / 100.0)), 1, 100);
        assertThat(h.effectiveN()).isCloseTo(2.0, within(1e-12));
        assertThat(h.verdict()).isEqualTo(Verdict.TOO_FEW);
        assertThat(h.ic()).isCloseTo(1.0, within(1e-9));
        HorizonStat empty = EngineValidation.horizon(20, List.of(), 1, 100);
        assertThat(empty.n()).isZero();
        assertThat(empty.ic()).isNull();
        assertThat(empty.verdict()).isEqualTo(Verdict.TOO_FEW);
        assertThat(empty.bands()).hasSize(5).allSatisfy(b -> assertThat(b.n()).isZero());
        assertThat(EngineValidation.horizon(5, List.of(List.of(), List.of()), 1, 100).n()).isZero();
        int enough = EngineValidation.MIN_EFFECTIVE_N * 20;
        assertThat(EngineValidation.horizon(20, List.of(sequence(enough, i -> (i % 90) - 45.0, i -> ((i % 90) - 45) / 100.0)), 1, 100).verdict()).as("30 observações independentes bastam")
                .isEqualTo(Verdict.POSITIVE_EVIDENCE);
        assertThat(EngineValidation.horizon(20, List.of(sequence(enough - 1, i -> (i % 90) - 45.0, i -> ((i % 90) - 45) / 100.0)), 1, 100).verdict()).isEqualTo(Verdict.TOO_FEW);
    }

    @Test void hitRateAndMeanForwardReturnAreComputedPerBandAndOverall() {
        List<Observation> obs = new ArrayList<>();
        for (int i = 0; i < 10; i++) obs.add(new Observation(60, i < 8 ? 0.02 : -0.01));    // faixa Comprar: 8 acertos em 10, média 0,014
        for (int i = 0; i < 10; i++) obs.add(new Observation(-60, i < 3 ? 0.01 : -0.02));   // faixa Vender: 3 acertos em 10
        for (int i = 0; i < 4; i++) obs.add(new Observation(0, 0.0));                        // faixa Neutra: retorno zero não é acerto
        HorizonStat h = EngineValidation.horizon(1, List.of(obs), 3, 100);
        BandStat buy = h.bands().get(4), sell = h.bands().get(0), neutral = h.bands().get(2), accumulate = h.bands().get(3);
        assertThat(buy.n()).isEqualTo(10);
        assertThat(buy.hitRate()).isCloseTo(0.8, within(1e-12));
        assertThat(buy.meanForward()).isCloseTo(0.014, within(1e-12));
        assertThat(sell.hitRate()).isCloseTo(0.3, within(1e-12));
        assertThat(sell.meanForward()).isCloseTo(-0.011, within(1e-12));
        assertThat(neutral.n()).isEqualTo(4);
        assertThat(neutral.hitRate()).isZero();
        assertThat(accumulate.n()).isZero();
        assertThat(accumulate.hitRate()).as("faixa sem observação: nulo, nunca zero").isNull();
        assertThat(accumulate.hitLow()).isNull();
        assertThat(accumulate.meanForward()).isNull();
        assertThat(h.baseHitRate()).isCloseTo(11.0 / 24, within(1e-12));
        assertThat(h.baseMeanForward()).isCloseTo((0.14 - 0.11) / 24, within(1e-12));
        assertThat(buy.hitLow()).isLessThanOrEqualTo(0.8);
        assertThat(buy.hitHigh()).isGreaterThanOrEqualTo(0.8);
    }

    @Test void theSameSeedGivesTheSameIntervalsAndAnotherSeedGivesSlightlyDifferentOnes() {
        Random r = new Random(5);
        List<List<Observation>> assets = List.of(sequence(300, i -> r.nextDouble() * 200 - 100, i -> r.nextGaussian() * 0.04), sequence(300, i -> r.nextDouble() * 200 - 100, i -> r.nextGaussian() * 0.04));
        HorizonStat a = EngineValidation.horizon(10, assets, 99, 200), b = EngineValidation.horizon(10, assets, 99, 200), c = EngineValidation.horizon(10, assets, 100, 200);
        assertThat(a).isEqualTo(b);
        assertThat(c.ic()).isEqualTo(a.ic());
        assertThat(c.icLow()).isNotEqualTo(a.icLow());
    }

    @Test void invalidArgumentsAreRefused() {
        assertThatThrownBy(() -> EngineValidation.horizon(0, List.of(), 1, 100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EngineValidation.horizon(5, List.of(), 1, 49)).isInstanceOf(IllegalArgumentException.class);
        assertThat(EngineValidation.horizon(5, List.of(), 1, 50).n()).isZero();
    }

    // ---------- estratégia ----------
    private static double[] growth(int n, double perBar) {
        double[] c = new double[n];
        c[0] = 100;
        for (int i = 1; i < n; i++) c[i] = c[i - 1] * (1 + perBar);
        return c;
    }

    private static double[] filled(int n, double v) {
        double[] s = new double[n];
        Arrays.fill(s, v);
        return s;
    }

    @Test void alwaysInTheMarketEqualsBuyAndHoldMinusTheEntryAndExitCosts() {
        double[] c = growth(12, 0.01), s = filled(12, 50);
        StrategyResult r = EngineValidation.strategy(c, s, 40, 0.001);
        int steps = 11;
        double expected = Math.pow(1 + 0.01 - 0.001, 2) * Math.pow(1.01, steps - 2) - 1;
        assertThat(r.totalReturn()).isCloseTo(expected, within(1e-12));
        assertThat(r.buyHoldReturn()).isCloseTo(Math.pow(1.01, steps) - 1, within(1e-12));
        assertThat(r.trades()).isEqualTo(2);
        assertThat(r.exposure()).isEqualTo(1.0);
        assertThat(r.totalReturn()).isLessThan(r.buyHoldReturn());
        assertThat(EngineValidation.strategy(c, s, 40, 0).totalReturn()).as("sem custo é igual ao comprar e segurar").isCloseTo(r.buyHoldReturn(), within(1e-12));
    }

    @Test void neverInTheMarketMeansNoReturnNoTradesAndNoExposure() {
        StrategyResult r = EngineValidation.strategy(growth(12, 0.01), filled(12, -50), 40, 0.001);
        assertThat(r.totalReturn()).isZero();
        assertThat(r.trades()).isZero();
        assertThat(r.exposure()).isZero();
        assertThat(r.sharpe()).isZero();
        assertThat(r.maxDrawdown()).isZero();
        assertThat(r.buyHoldReturn()).isGreaterThan(0.1);
    }

    @Test void todaysScoreDecidesTomorrowsPositionNeverTodaysReturn() {
        // a nota alta vem nas duas primeiras barras; o ganho de +10% acontece depois que a nota já caiu: a estratégia não o pega
        double[] c = {100, 100, 100, 110, 100};
        double[] s = {50, 50, -50, -50, -50};
        StrategyResult r = EngineValidation.strategy(c, s, 40, 0.001);
        assertThat(r.totalReturn()).isCloseTo((1 - 0.001) * (1 - 0.001) - 1, within(1e-12));
        assertThat(r.trades()).isEqualTo(2);
        assertThat(r.exposure()).isCloseTo(0.5, within(1e-12));
    }

    @Test void theEvaluationStartsAtTheFirstValidScoreAndEveryPositionChangeCountsAsATrade() {
        double nan = Double.NaN;
        double[] c = growth(10, 0.01), s = {nan, nan, 50, -50, 50, -50, 50, 50, 50, 50};
        StrategyResult r = EngineValidation.strategy(c, s, 40, 0.0);
        assertThat(r.trades()).as("entra, sai, entra, sai, entra e sai no fim").isEqualTo(6);
        assertThat(r.buyHoldReturn()).as("a janela começa na barra 2: 7 passos").isCloseTo(Math.pow(1.01, 7) - 1, within(1e-12));
        assertThat(r.exposure()).isCloseTo(5.0 / 7, within(1e-12));
    }

    @Test void buyHoldDrawdownAndSharpeAreMeasuredOnTheSameWindow() {
        double[] c = {100, 120, 60, 90, 95, 99};
        StrategyResult r = EngineValidation.strategy(c, filled(6, 50), 40, 0.0);
        assertThat(r.buyHoldMaxDrawdown()).isCloseTo(0.5, within(1e-12));
        assertThat(r.maxDrawdown()).isCloseTo(0.5, within(1e-12));
        assertThat(r.sharpe()).isCloseTo(r.buyHoldSharpe(), within(1e-12));
        StrategyResult avoid = EngineValidation.strategy(c, new double[] {50, -50, -50, 50, 50, 50}, 40, 0.0);
        assertThat(avoid.maxDrawdown()).as("fora do mercado na queda").isLessThan(avoid.buyHoldMaxDrawdown());
    }

    @Test void tooShortSeriesGiveAnEmptyResultAndBadInputIsRefused() {
        assertThat(EngineValidation.strategy(new double[] {100, 101}, new double[] {50, 50}, 40, 0.001)).isEqualTo(new StrategyResult(0, 0, 0, 0, 0, 0, 0, 0));
        assertThat(EngineValidation.strategy(new double[] {100, 101, 102, 103}, new double[] {Double.NaN, Double.NaN, Double.NaN, Double.NaN}, 40, 0.001).trades()).isZero();
        assertThatThrownBy(() -> EngineValidation.strategy(new double[] {1, 2, 3}, new double[] {1, 2}, 40, 0.001)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EngineValidation.strategy(new double[] {1, 2, 3}, new double[] {1, 2, 3}, 40, -0.1)).isInstanceOf(IllegalArgumentException.class);
    }
}
