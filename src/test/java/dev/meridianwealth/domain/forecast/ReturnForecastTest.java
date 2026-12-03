package dev.meridianwealth.domain.forecast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.meridianwealth.domain.forecast.ReturnForecast.Bands;
import dev.meridianwealth.domain.forecast.ReturnForecast.Coverage;
import dev.meridianwealth.domain.forecast.ReturnForecast.Verdict;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ReturnForecastTest {
    /** Passeio aleatório com retornos normais de média zero e volatilidade {@code vol}; semente fixa. */
    private static double[] walk(long seed, int n, double vol) {
        Random r = new Random(seed);
        double[] c = new double[n];
        c[0] = 100;
        for (int i = 1; i < n; i++) c[i] = c[i - 1] * Math.exp(vol * r.nextGaussian());
        return c;
    }

    @Test void quantileInterpolatesLinearlyBetweenOrderedValues() {
        double[] v = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
        assertThat(ReturnForecast.quantile(v, 0.5)).isEqualTo(5.0);
        assertThat(ReturnForecast.quantile(v, 0.1)).isEqualTo(1.0);
        assertThat(ReturnForecast.quantile(v, 0.0)).isEqualTo(0.0);
        assertThat(ReturnForecast.quantile(v, 1.0)).isEqualTo(10.0);
        assertThat(ReturnForecast.quantile(new double[] {0, 10}, 0.25)).isCloseTo(2.5, within(1e-12));
        assertThat(ReturnForecast.quantile(new double[] {7}, 0.9)).isEqualTo(7.0);
    }

    @Test void bandsAreOrderedUseTheWindowSizeAndHaveTheDocumentedSampleCount() {
        double[] c = walk(1, 400, 0.02);
        Bands b = ReturnForecast.bands(c, 399, 20, ReturnForecast.LOOKBACK);
        assertThat(b.horizon()).isEqualTo(20);
        assertThat(b.samples()).isEqualTo(ReturnForecast.LOOKBACK - 20 + 1);
        double[] q = b.returns();
        assertThat(q).hasSize(5).isSorted();
        assertThat(q[0]).isNegative();
        assertThat(q[4]).isPositive();
        assertThat(ReturnForecast.PROBS).containsExactly(0.10, 0.25, 0.50, 0.75, 0.90);
    }

    @Test void aSteadyClimbHasNoDriftExtrapolatedBecauseTheBandsAreCenteredOnZero() {
        double[] c = new double[300];
        for (int i = 0; i < c.length; i++) c[i] = 100 * Math.pow(1.01, i);
        double[] q = ReturnForecast.bands(c, 299, 20, ReturnForecast.LOOKBACK).returns();
        for (double x : q) assertThat(x).isCloseTo(0.0, within(1e-9));
    }

    @Test void bandsNeverLookPastTheLastKnownBar() {
        double[] c = walk(2, 400, 0.02);
        double[] changed = c.clone();
        for (int i = 301; i < changed.length; i++) changed[i] = 1.0 + i;
        assertThat(ReturnForecast.bands(c, 300, 20, ReturnForecast.LOOKBACK).returns()).isEqualTo(ReturnForecast.bands(changed, 300, 20, ReturnForecast.LOOKBACK).returns());
    }

    @Test void bandsAreNullWhenThereAreNotEnoughBarsOrTheInputIsInvalid() {
        double[] c = walk(3, 400, 0.02);
        assertThat(ReturnForecast.bands(c, 200, 20, ReturnForecast.LOOKBACK)).as("menos que a janela de 252 barras").isNull();
        assertThat(ReturnForecast.bands(c, 252, 20, ReturnForecast.LOOKBACK)).as("exatamente a janela").isNotNull();
        assertThat(ReturnForecast.bands(c, 400, 20, ReturnForecast.LOOKBACK)).as("fim fora da série").isNull();
        assertThat(ReturnForecast.bands(c, 399, 0, ReturnForecast.LOOKBACK)).isNull();
        assertThat(ReturnForecast.bands(c, 399, 1, 50)).as("menos de 60 retornos na janela").isNull();
        double[] bad = c.clone();
        bad[300] = 0;
        assertThat(ReturnForecast.bands(bad, 399, 20, ReturnForecast.LOOKBACK)).as("fechamento zero dentro da janela").isNull();
        double[] neg = c.clone();
        neg[399] = -1;
        assertThat(ReturnForecast.bands(neg, 399, 20, ReturnForecast.LOOKBACK)).isNull();
    }

    @Test void theBandsRecordDoesNotExposeItsInternalArray() {
        double[] raw = {1, 2, 3, 4, 5};
        Bands b = new Bands(5, 100, raw);
        raw[0] = 99;
        b.returns()[1] = 99;
        assertThat(b.returns()).containsExactly(1, 2, 3, 4, 5);
    }

    @Test void onStableVolatilityTheEightyPercentIntervalIsCalibrated() {
        List<double[]> series = new ArrayList<>();
        for (int s = 0; s < 25; s++) series.add(walk(100 + s, 1500, 0.015));
        Coverage c = ReturnForecast.walkForward(series, 5, ReturnForecast.LOOKBACK);
        assertThat(c.n()).isGreaterThan(5000);
        assertThat(c.observed80()).isCloseTo(0.8, within(0.03));
        assertThat(c.observed50()).isCloseTo(0.5, within(0.03));
        assertThat(c.verdict()).isEqualTo(Verdict.CALIBRATED);
    }

    @Test void whenVolatilityJumpsAfterTheWindowTheIntervalsAreTooNarrowAndTheVerdictSaysSo() {
        List<double[]> series = new ArrayList<>();
        for (int s = 0; s < 25; s++) {
            double[] calm = walk(200 + s, 700, 0.005), wild = walk(300 + s, 800, 0.04);
            double[] c = new double[1500];
            System.arraycopy(calm, 0, c, 0, 700);
            for (int i = 700; i < 1500; i++) c[i] = c[699] * wild[i - 700] / 100;
            series.add(c);
        }
        Coverage c = ReturnForecast.walkForward(series, 5, ReturnForecast.LOOKBACK);
        assertThat(c.observed80()).isLessThan(0.75);
        assertThat(c.verdict()).isEqualTo(Verdict.TOO_NARROW);
    }

    @Test void walkForwardUsesOnlyPointsSeparatedByTheHorizonAndHandlesEmptyInput() {
        Coverage none = ReturnForecast.walkForward(List.of(), 5, ReturnForecast.LOOKBACK);
        assertThat(none.n()).isZero();
        assertThat(none.verdict()).isEqualTo(Verdict.TOO_FEW);
        assertThat(none.observed80()).isNaN();
        double[] c = walk(5, 300, 0.02);   // t = 252, 257, ..., 292 (t + 5 < 300): 9 pontos
        assertThat(ReturnForecast.walkForward(List.of(c), 5, ReturnForecast.LOOKBACK).n()).isEqualTo(9);
        assertThat(ReturnForecast.walkForward(List.of(c, c), 5, ReturnForecast.LOOKBACK).n()).isEqualTo(18);
        assertThat(ReturnForecast.walkForward(List.of(walk(6, 100, 0.02)), 5, ReturnForecast.LOOKBACK).n()).as("série curta demais").isZero();
    }

    @Test void theVerdictBoundariesAreInclusiveAtFivePointsAndNeedAHundredTestPoints() {
        assertThat(ReturnForecast.TOLERANCE).isEqualTo(0.05);
        assertThat(ReturnForecast.MIN_TEST_POINTS).isEqualTo(100);
        assertThat(ReturnForecast.verdict(100, 0.75)).isEqualTo(Verdict.CALIBRATED);
        assertThat(ReturnForecast.verdict(100, 0.85)).isEqualTo(Verdict.CALIBRATED);
        assertThat(ReturnForecast.verdict(100, 0.7499)).isEqualTo(Verdict.TOO_NARROW);
        assertThat(ReturnForecast.verdict(100, 0.8501)).isEqualTo(Verdict.TOO_WIDE);
        assertThat(ReturnForecast.verdict(99, 0.80)).isEqualTo(Verdict.TOO_FEW);
        assertThat(ReturnForecast.verdict(5000, 0.80)).isEqualTo(Verdict.CALIBRATED);
    }
}
