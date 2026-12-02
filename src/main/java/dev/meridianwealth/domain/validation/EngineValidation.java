package dev.meridianwealth.domain.validation;

import dev.meridianwealth.domain.Indicators;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Validação do motor (item #58): mede se o score tem relação com o retorno que veio DEPOIS dele, sem olhar o futuro ao calcular a nota (quem monta as observações garante que a nota
 * de cada barra usa só as barras até ela). Tudo aqui é estatística pura e reprodutível: correlação de postos (IC de Spearman), taxa de acerto por faixa de score, intervalos de confiança
 * por <b>bootstrap em blocos</b> (as janelas de retorno se sobrepõem, então reamostrar ponto a ponto enganaria sobre a certeza) e uma estratégia simples com custo de operação contra comprar
 * e segurar. O veredito é conservador: sem intervalo claramente fora de zero, a resposta é "sem evidência", e poucas observações independentes dão "amostra pequena".
 *
 * <p>O sorteio do bootstrap usa semente fixa (mesma entrada, mesmo resultado) e só serve para medir incerteza; não gera preço nem cenário (ADR 049).
 */
public final class EngineValidation {
    public static final int MIN_EFFECTIVE_N = 30;

    public enum Verdict { POSITIVE_EVIDENCE, NO_EVIDENCE, INVERSE_EVIDENCE, TOO_FEW }

    /** Uma observação: a nota do motor numa barra e o retorno acumulado nas barras seguintes (fração). */
    public record Observation(double score, double forwardReturn) {}

    /** Faixa de score: de {@code from} (inclusive) até {@code to} (exclusivo; a última inclui o 100). */
    public record Band(String label, double from, double to) {}

    public static final List<Band> BANDS = List.of(new Band("Vender (−100 a −40)", -100, -40), new Band("Realizar (−40 a −10)", -40, -10), new Band("Neutro (−10 a 10)", -10, 10),
            new Band("Acumular (10 a 40)", 10, 40), new Band("Comprar (40 a 100)", 40, 100.0001));

    /** Estatística de uma faixa; a taxa de acerto e o retorno médio são nulos quando nenhuma observação caiu nela. */
    public record BandStat(Band band, int n, Double hitRate, Double hitLow, Double hitHigh, Double meanForward) {}

    public record HorizonStat(int horizon, int n, double effectiveN, Double ic, Double icLow, Double icHigh, double baseHitRate, double baseMeanForward, Verdict verdict, List<BandStat> bands) {
        public HorizonStat {
            bands = List.copyOf(bands);
        }
    }

    public record StrategyResult(double totalReturn, double buyHoldReturn, double sharpe, double buyHoldSharpe, double maxDrawdown, double buyHoldMaxDrawdown, int trades, double exposure) {}

    private EngineValidation() {}

    /** Correlação de postos de Spearman (postos médios nos empates); {@code NaN} com menos de 3 pontos ou sem variação. */
    public static double spearman(double[] x, double[] y) {
        if (x.length != y.length) throw new IllegalArgumentException("Os dois vetores precisam ter o mesmo tamanho");
        int n = x.length;
        if (n < 3) return Double.NaN;
        double[] rx = ranks(x), ry = ranks(y);
        double mx = 0, my = 0;
        for (int i = 0; i < n; i++) {
            mx += rx[i];
            my += ry[i];
        }
        mx /= n;
        my /= n;
        double sxy = 0, sxx = 0, syy = 0;
        for (int i = 0; i < n; i++) {
            double a = rx[i] - mx, b = ry[i] - my;
            sxy += a * b;
            sxx += a * a;
            syy += b * b;
        }
        return sxx == 0 || syy == 0 ? Double.NaN : sxy / Math.sqrt(sxx * syy);
    }

    static double[] ranks(double[] v) {
        int n = v.length;
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        Arrays.sort(idx, (a, b) -> Double.compare(v[a], v[b]));
        double[] r = new double[n];
        int i = 0;
        while (i < n) {
            int j = i;
            while (j + 1 < n && v[idx[j + 1]] == v[idx[i]]) j++;
            double avg = (i + j) / 2.0 + 1;
            for (int k = i; k <= j; k++) r[idx[k]] = avg;
            i = j + 1;
        }
        return r;
    }

    /**
     * Estatística de um horizonte sobre as observações de vários ativos (cada lista é a sequência de um ativo, em ordem do tempo). O intervalo de 95% vem de {@code resamples} reamostragens
     * por blocos de tamanho igual ao horizonte, tirados da sequência de um ativo sorteado, com a semente dada.
     */
    public static HorizonStat horizon(int horizon, List<List<Observation>> perAsset, long seed, int resamples) {
        if (horizon < 1) throw new IllegalArgumentException("Horizonte inválido");
        if (resamples < 50) throw new IllegalArgumentException("Reamostragens demais poucas para um intervalo");
        List<double[]> scores = new ArrayList<>(), fwd = new ArrayList<>();
        int total = 0;
        for (List<Observation> seq : perAsset) {
            if (seq.isEmpty()) continue;
            double[] s = new double[seq.size()], f = new double[seq.size()];
            for (int i = 0; i < s.length; i++) {
                s[i] = seq.get(i).score();
                f[i] = seq.get(i).forwardReturn();
            }
            scores.add(s);
            fwd.add(f);
            total += s.length;
        }
        double effective = (double) total / horizon;
        if (total == 0) return new HorizonStat(horizon, 0, 0, null, null, null, 0, 0, Verdict.TOO_FEW, emptyBands());
        double[] allS = concat(scores), allF = concat(fwd);
        Stats point = stats(allS, allF);
        SplittableRandom rnd = new SplittableRandom(seed);
        double[] icDraws = new double[resamples];
        double[][] hitDraws = new double[BANDS.size()][resamples];
        int[] weights = new int[scores.size()];
        for (int a = 0; a < weights.length; a++) weights[a] = scores.get(a).length;
        for (int b = 0; b < resamples; b++) {
            double[][] draw = resample(scores, fwd, weights, total, horizon, rnd);
            Stats st = stats(draw[0], draw[1]);
            icDraws[b] = st.ic;
            for (int k = 0; k < BANDS.size(); k++) hitDraws[k][b] = st.band[k].n == 0 ? Double.NaN : (double) st.band[k].hits / st.band[k].n;
        }
        Double ic = Double.isNaN(point.ic) ? null : point.ic, lo = percentile(icDraws, 0.025), hi = percentile(icDraws, 0.975);
        List<BandStat> bands = new ArrayList<>();
        for (int k = 0; k < BANDS.size(); k++) {
            BandAcc acc = point.band[k];
            Double hit = acc.n == 0 ? null : (double) acc.hits / acc.n;
            bands.add(new BandStat(BANDS.get(k), acc.n, hit, hit == null ? null : percentile(hitDraws[k], 0.025), hit == null ? null : percentile(hitDraws[k], 0.975), acc.n == 0 ? null : acc.sum / acc.n));
        }
        Verdict verdict = effective < MIN_EFFECTIVE_N || ic == null || lo == null || hi == null ? Verdict.TOO_FEW : lo > 0 ? Verdict.POSITIVE_EVIDENCE : hi < 0 ? Verdict.INVERSE_EVIDENCE : Verdict.NO_EVIDENCE;
        return new HorizonStat(horizon, total, effective, ic, lo, hi, (double) point.hits / total, point.sum / total, verdict, bands);
    }

    private static List<BandStat> emptyBands() {
        List<BandStat> out = new ArrayList<>();
        for (Band b : BANDS) out.add(new BandStat(b, 0, null, null, null, null));
        return out;
    }

    private static double[] concat(List<double[]> parts) {
        int n = parts.stream().mapToInt(p -> p.length).sum();
        double[] out = new double[n];
        int at = 0;
        for (double[] p : parts) {
            System.arraycopy(p, 0, out, at, p.length);
            at += p.length;
        }
        return out;
    }

    private static final class BandAcc {
        int n, hits;
        double sum;
    }

    private static final class Stats {
        double ic;
        int hits;
        double sum;
        final BandAcc[] band = new BandAcc[BANDS.size()];

        Stats() {
            for (int i = 0; i < band.length; i++) band[i] = new BandAcc();
        }
    }

    private static Stats stats(double[] s, double[] f) {
        Stats st = new Stats();
        st.ic = spearman(s, f);
        for (int i = 0; i < s.length; i++) {
            if (f[i] > 0) st.hits++;
            st.sum += f[i];
            int k = bandOf(s[i]);
            if (k >= 0) {
                BandAcc b = st.band[k];
                b.n++;
                if (f[i] > 0) b.hits++;
                b.sum += f[i];
            }
        }
        return st;
    }

    static int bandOf(double score) {
        for (int k = 0; k < BANDS.size(); k++) if (score >= BANDS.get(k).from() && score < BANDS.get(k).to()) return k;
        return -1;
    }

    /** Reamostra por blocos: sorteia um ativo (proporcional ao tamanho da sequência) e uma posição, e copia até {@code len} observações seguidas dele, até completar o tamanho original. */
    private static double[][] resample(List<double[]> scores, List<double[]> fwd, int[] weights, int total, int len, SplittableRandom rnd) {
        double[] s = new double[total], f = new double[total];
        int filled = 0;
        while (filled < total) {
            int pick = rnd.nextInt(total), asset = 0;
            for (int acc = 0; asset < weights.length; asset++) {
                acc += weights[asset];
                if (pick < acc) {
                    pick -= acc - weights[asset];
                    break;
                }
            }
            double[] ss = scores.get(asset), ff = fwd.get(asset);
            int take = Math.min(len, Math.min(ss.length - pick, total - filled));
            System.arraycopy(ss, pick, s, filled, take);
            System.arraycopy(ff, pick, f, filled, take);
            filled += take;
        }
        return new double[][] {s, f};
    }

    /** Percentil por interpolação linear; ignora {@code NaN}; nulo quando não sobra nenhum valor. */
    static Double percentile(double[] v, double q) {
        double[] a = Arrays.stream(v).filter(x -> !Double.isNaN(x)).sorted().toArray();
        if (a.length == 0) return null;
        double pos = q * (a.length - 1);
        int lo = (int) Math.floor(pos), hi = (int) Math.ceil(pos);
        return a[lo] + (a[hi] - a[lo]) * (pos - lo);
    }

    /**
     * Estratégia simples contra comprar e segurar, numa janela de barras: comprado no fechamento de cada barra cuja nota é de {@code buyScore} ou mais, e o retorno vem da barra seguinte
     * (a nota de hoje decide a posição de amanhã, sem olhar o futuro). Cada troca de posição paga {@code costPerSide} (fração do valor negociado).
     *
     * @param closes fechamentos
     * @param scores nota de cada barra, {@code NaN} onde o motor ainda não tinha barras suficientes; a avaliação começa na primeira nota válida
     */
    public static StrategyResult strategy(double[] closes, double[] scores, double buyScore, double costPerSide) {
        if (closes.length != scores.length) throw new IllegalArgumentException("Fechamentos e notas precisam ter o mesmo tamanho");
        if (costPerSide < 0) throw new IllegalArgumentException("Custo negativo");
        int start = 0;
        while (start < scores.length && Double.isNaN(scores[start])) start++;
        int n = closes.length;
        if (n - start < 3) return new StrategyResult(0, 0, 0, 0, 0, 0, 0, 0);
        int steps = n - 1 - start;
        double[] ret = new double[steps], bh = new double[steps];
        double[] eq = new double[steps + 1], eqBh = new double[steps + 1];
        eq[0] = 1;
        eqBh[0] = 1;
        boolean prev = false;
        int trades = 0, inMarket = 0;
        for (int i = 0; i < steps; i++) {
            int t = start + i;
            boolean pos = !Double.isNaN(scores[t]) && scores[t] >= buyScore;
            double r = closes[t + 1] / closes[t] - 1;
            double cost = pos != prev ? costPerSide : 0;
            if (pos != prev) trades++;
            ret[i] = (pos ? r : 0) - cost;
            bh[i] = r;
            if (pos) inMarket++;
            prev = pos;
            eq[i + 1] = eq[i] * (1 + ret[i]);
            eqBh[i + 1] = eqBh[i] * (1 + r);
        }
        if (prev) {
            ret[steps - 1] -= costPerSide;   // sair no fim da janela também custa
            eq[steps] = eq[steps - 1] * (1 + ret[steps - 1]);
            trades++;
        }
        return new StrategyResult(eq[steps] - 1, eqBh[steps] - 1, Indicators.sharpe(ret, 252), Indicators.sharpe(bh, 252), Indicators.maxDrawdown(eq), Indicators.maxDrawdown(eqBh), trades, (double) inMarket / steps);
    }
}
