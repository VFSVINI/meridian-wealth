package dev.meridianwealth.domain.opportunity;

import dev.meridianwealth.domain.Assessment;
import dev.meridianwealth.domain.suitability.InvestorProfile;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Radar de janelas (item #55): lê as métricas que o motor já calcula de cada ativo e diz como as condições estão HOJE para um perfil e um horizonte. Não prevê preço e
 * não recomenda: a regra inteira (fatores, pesos, tetos de volatilidade e cortes dos veredictos) é pública e está aqui, com números definidos pelo produto e sem fonte externa.
 *
 * <p>Seis fatores de 0 a 1, todos de métricas de preço e risco do motor: {@link Factor#PRICE} (distância da média: quanto mais abaixo, melhor), {@link Factor#STRENGTH} (RSI,
 * melhor perto de 45), {@link Factor#MOMENTUM} (força relativa contra o benchmark), {@link Factor#RISK} (volatilidade e queda máxima, menos é melhor),
 * {@link Factor#RETURN_RISK} (Sharpe) e {@link Factor#ASYMMETRY} (relação risco e retorno do motor). Fundamentos (P/VP, renda) não entram. A nota é a média dos fatores com os pesos do
 * perfil, ajustados pelo horizonte; ativo mais volátil que o teto do perfil fica "fora do perfil", seja qual for a nota.
 */
public final class OpportunityRadar {
    public enum Factor {
        PRICE("Preço frente à média"), STRENGTH("Força (RSI)"), MOMENTUM("Momento contra o benchmark"), RISK("Risco (volatilidade e queda)"), RETURN_RISK("Retorno por risco (Sharpe)"),
        ASYMMETRY("Assimetria (risco e retorno do motor)");

        private final String label;

        Factor(String label) { this.label = label; }

        public String label() { return label; }
    }

    public enum Horizon {
        SHORT("Curto prazo"), YEAR("Cerca de 1 ano"), LONG("Longo prazo");

        private final String label;

        Horizon(String label) { this.label = label; }

        public String label() { return label; }
    }

    public enum Verdict { FAVORABLE, WATCH, WAIT, OUT_OF_PROFILE }

    public static final int FAVORABLE_FROM = 65;
    public static final int WATCH_FROM = 45;
    /** Teto de volatilidade anualizada por perfil (fração); o agressivo não tem teto. */
    private static final Map<InvestorProfile, Double> VOL_CAP = Map.of(InvestorProfile.CONSERVATIVE, 0.25, InvestorProfile.MODERATE, 0.45, InvestorProfile.BOLD, 0.70, InvestorProfile.AGGRESSIVE,
            Double.POSITIVE_INFINITY);
    /** Pesos por perfil, na ordem de {@link Factor#values()}; cada linha soma 100. */
    private static final Map<InvestorProfile, int[]> BASE = Map.of(InvestorProfile.CONSERVATIVE, new int[] {20, 10, 10, 35, 15, 10}, InvestorProfile.MODERATE, new int[] {20, 12, 15, 20, 18, 15},
            InvestorProfile.BOLD, new int[] {18, 12, 22, 12, 18, 18}, InvestorProfile.AGGRESSIVE, new int[] {15, 12, 28, 12, 17, 16});
    /** Ajuste dos pesos pelo horizonte (em pontos, soma zero): curto prazo pesa força e momento; longo prazo pesa preço e risco. */
    private static final Map<Horizon, int[]> SHIFT = Map.of(Horizon.SHORT, new int[] {-8, 8, 8, -8, 0, 0}, Horizon.YEAR, new int[] {0, 0, 0, 0, 0, 0}, Horizon.LONG, new int[] {8, -8, -8, 8, 0, 0});

    /** Um fator: nota de 0 a 1, o peso usado (em pontos) e os números do motor que o explicam ({@code raw2} só no risco: a queda máxima). */
    public record FactorScore(Factor factor, double score, int weight, double raw, Double raw2) {}

    public record Reading(String symbol, int score, Verdict verdict, double annVol, Double volCap, List<FactorScore> factors, Factor strongest, Factor weakest) {
        public Reading {
            factors = List.copyOf(factors);
        }
    }

    private OpportunityRadar() {}

    public static int[] weights(InvestorProfile profile, Horizon horizon) {
        int[] base = BASE.get(profile), shift = SHIFT.get(horizon), out = new int[base.length];
        for (int i = 0; i < out.length; i++) out[i] = base[i] + shift[i];
        return out;
    }

    /** Teto de volatilidade do perfil, ou nulo quando não há (agressivo). */
    public static Double volatilityCap(InvestorProfile profile) {
        double c = VOL_CAP.get(profile);
        return Double.isInfinite(c) ? null : c;
    }

    public static Map<Factor, Integer> weightMap(InvestorProfile profile, Horizon horizon) {
        int[] w = weights(profile, horizon);
        Map<Factor, Integer> m = new EnumMap<>(Factor.class);
        for (Factor f : Factor.values()) m.put(f, w[f.ordinal()]);
        return m;
    }

    public static Reading read(Assessment a, InvestorProfile profile, Horizon horizon) {
        int[] w = weights(profile, horizon);
        double[] s = {price(a.zScore()), strength(a.rsi()), momentum(a.relStrength()), risk(a.annVol(), a.maxDrawdown()), returnRisk(a.sharpe()), asymmetry(a.riskReward())};
        double[] raw = {a.zScore(), a.rsi(), a.relStrength(), a.annVol(), a.sharpe(), a.riskReward()};
        double total = 0;
        List<FactorScore> out = new ArrayList<>();
        for (Factor f : Factor.values()) {
            int i = f.ordinal();
            total += w[i] * s[i];
            out.add(new FactorScore(f, s[i], w[i], raw[i], f == Factor.RISK ? a.maxDrawdown() : null));
        }
        int score = (int) Math.round(total);
        Factor best = null, worst = null;
        for (FactorScore fs : out) {
            if (fs.weight() < 10) continue;
            if (best == null || fs.score() > score(out, best)) best = fs.factor();
            if (worst == null || fs.score() < score(out, worst)) worst = fs.factor();
        }
        Double cap = volatilityCap(profile);
        Verdict v = cap != null && a.annVol() > cap ? Verdict.OUT_OF_PROFILE : score >= FAVORABLE_FROM ? Verdict.FAVORABLE : score >= WATCH_FROM ? Verdict.WATCH : Verdict.WAIT;
        return new Reading(a.symbol(), score, v, a.annVol(), cap, out, best, worst);
    }

    private static double score(List<FactorScore> l, Factor f) { return l.get(f.ordinal()).score(); }

    static double clamp01(double v) { return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v)); }

    /** z = -2 (bem abaixo da média) vale 1; z = +2 vale 0. */
    static double price(double z) { return clamp01((2 - z) / 4); }

    /** RSI 45 vale 1; cada ponto de distância tira 1/45 (RSI 0 ou 90 valem 0). */
    static double strength(double rsi) { return clamp01(1 - Math.abs(rsi - 45) / 45); }

    /** Força relativa em fração (0,08 = 8 pontos percentuais acima do benchmark): -20 p.p. vale 0, 0 vale 0,5, +20 p.p. vale 1. */
    static double momentum(double rel) { return clamp01(0.5 + rel * 2.5); }

    /** Metade pela volatilidade (0 vale 1, 60% ao ano vale 0) e metade pela queda máxima (0 vale 1, 50% vale 0). */
    static double risk(double annVol, double maxDrawdown) { return 0.5 * clamp01(1 - annVol / 0.6) + 0.5 * clamp01(1 - maxDrawdown / 0.5); }

    /** Sharpe -0,5 vale 0; 2 vale 1. */
    static double returnRisk(double sharpe) { return clamp01((sharpe + 0.5) / 2.5); }

    /** Relação risco e retorno do motor: 3 ou mais vale 1. */
    static double asymmetry(double riskReward) { return clamp01(riskReward / 3); }
}
