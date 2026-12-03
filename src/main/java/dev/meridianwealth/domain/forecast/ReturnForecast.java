package dev.meridianwealth.domain.forecast;

import java.util.Arrays;
import java.util.List;

/**
 * Projeção probabilística do retorno de um ativo: em vez de um preço, faixas de cenários (percentis 10, 25, 50, 75 e 90) tiradas da distribuição <b>histórica</b> dos retornos de
 * {@code h} barras do próprio ativo, numa janela de {@link #LOOKBACK} barras que termina na última barra conhecida, <b>centradas em retorno zero</b> (a média da janela é removida,
 * para a alta ou a queda do passado não virar projeção). Não supõe curva normal (a distribuição empírica carrega as caudas
 * gordas) e não diz para onde o preço vai: descreve o quanto ele costumava variar.
 *
 * <p>Diferente da nota do motor, uma projeção assim pode ser <b>testada no que afirma</b>: um intervalo de 80% deveria conter o retorno realizado em cerca de 80% dos casos.
 * {@link #walkForward} mede isso caminhando no tempo, usando em cada data só os dados até ela.
 */
public final class ReturnForecast {
    public static final int[] HORIZONS = {5, 20, 60};
    public static final int LOOKBACK = 252;
    /** Mínimo de retornos de {@code h} barras na janela para a projeção valer. */
    public static final int MIN_SAMPLES = 60;
    public static final double[] PROBS = {0.10, 0.25, 0.50, 0.75, 0.90};
    /** Diferença aceita, em pontos de proporção, entre a cobertura observada e a nominal para chamar a projeção de calibrada. */
    public static final double TOLERANCE = 0.05;
    /** Menos pontos de teste que isto e a calibração não conclui nada. */
    public static final int MIN_TEST_POINTS = 100;

    public enum Verdict { CALIBRATED, TOO_NARROW, TOO_WIDE, TOO_FEW }

    /** Retornos nos percentis de {@link #PROBS} e quantos retornos de {@code h} barras formaram a distribuição. */
    public record Bands(int horizon, int samples, double[] returns) {
        public Bands {
            returns = returns.clone();
        }

        @Override
        public double[] returns() { return returns.clone(); }
    }

    /** Cobertura observada dos intervalos de 50% (p25 a p75) e de 80% (p10 a p90) contra o realizado, somando todos os ativos. */
    public record Coverage(int horizon, int n, double observed50, double observed80, Verdict verdict) {}

    private ReturnForecast() {}

    /** Quantil com interpolação linear (o mesmo critério do tipo 7 do R) de um vetor já ordenado. */
    static double quantile(double[] sorted, double p) {
        double pos = p * (sorted.length - 1);
        int lo = (int) Math.floor(pos), hi = (int) Math.ceil(pos);
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo);
    }

    /**
     * As faixas para o horizonte {@code h} usando só {@code closes[0..end]}; nulo se faltam barras ou se há fechamento não positivo na janela.
     *
     * @param end índice da última barra conhecida
     */
    public static Bands bands(double[] closes, int end, int h, int lookback) {
        int start = end - lookback;
        if (h < 1 || start < 0 || end >= closes.length) return null;
        int count = lookback - h + 1;
        if (count < MIN_SAMPLES) return null;
        double[] r = new double[count];
        for (int j = 0; j < count; j++) {
            double a = closes[start + j], b = closes[start + j + h];
            if (!(a > 0) || !(b > 0)) return null;
            r[j] = b / a - 1;
        }
        double mean = 0;
        for (double x : r) mean += x;
        mean /= r.length;
        for (int j = 0; j < r.length; j++) r[j] -= mean;   // sem deriva: a tendência da janela passada não é extrapolada (medido: calibra melhor e não vira promessa de alta)
        Arrays.sort(r);
        double[] q = new double[PROBS.length];
        for (int i = 0; i < PROBS.length; i++) q[i] = quantile(r, PROBS[i]);
        return new Bands(h, count, q);
    }

    /**
     * Caminha no tempo em cada série: a cada {@code h} barras, monta as faixas só com os dados até aquela barra e confere se o retorno das {@code h} barras seguintes caiu dentro
     * delas. Pontos de teste a {@code h} barras de distância não se sobrepõem em cada ativo; entre ativos há dependência (andam juntos), por isso o veredito usa uma tolerância fixa
     * e exige muitos pontos.
     */
    public static Coverage walkForward(List<double[]> series, int h, int lookback) {
        int n = 0, in50 = 0, in80 = 0;
        for (double[] c : series) {
            for (int t = lookback; t + h < c.length; t += h) {
                Bands b = bands(c, t, h, lookback);
                if (b == null || !(c[t] > 0) || !(c[t + h] > 0)) continue;
                double actual = c[t + h] / c[t] - 1;
                double[] q = b.returns();
                n++;
                if (actual >= q[1] && actual <= q[3]) in50++;
                if (actual >= q[0] && actual <= q[4]) in80++;
            }
        }
        if (n == 0) return new Coverage(h, 0, Double.NaN, Double.NaN, Verdict.TOO_FEW);
        double o50 = (double) in50 / n, o80 = (double) in80 / n;
        return new Coverage(h, n, o50, o80, verdict(n, o80));
    }

    /** Veredito sobre o intervalo de 80%. */
    static Verdict verdict(int n, double observed80) {
        if (n < MIN_TEST_POINTS) return Verdict.TOO_FEW;
        double dev = observed80 - 0.8;
        if (Math.abs(dev) <= TOLERANCE + 1e-9) return Verdict.CALIBRATED;   // 0,75 - 0,8 dá -0,05000000000000004 em ponto flutuante: o limite é inclusivo
        return dev < 0 ? Verdict.TOO_NARROW : Verdict.TOO_WIDE;
    }
}
