package dev.meridianwealth.domain.opportunity;

import dev.meridianwealth.domain.opportunity.OpportunityRadar.Horizon;
import dev.meridianwealth.domain.suitability.InvestorProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Radar de janelas de fundos (ADR 060), no formato do {@link OpportunityRadar}: lê as métricas de 12 meses que vieram de cotas reais da CVM e diz como as condições estão HOJE para um perfil e um
 * horizonte. Não prevê rentabilidade e não recomenda: a regra inteira (fatores, pesos, tetos e cortes) é pública e está aqui, com números definidos pelo produto e sem fonte externa.
 *
 * <p>Cinco fatores de 0 a 1: {@link Factor#EXCESS} (retorno contra o benchmark da classe), {@link Factor#RISK} (volatilidade e queda máxima), {@link Factor#RETURN_RISK} (Sharpe contra o CDI),
 * {@link Factor#CONSISTENCY} (meses positivos e pior mês) e {@link Factor#SIZE} (patrimônio e cotistas, como sinal de porte). <b>Fator sem dado fica de fora</b> (nunca vira nota): os pesos dos fatores
 * presentes são refeitos para somar 100 e, se os presentes pesarem menos de {@value #MIN_COVERAGE} pontos, o veredito é {@link Verdict#INSUFFICIENT} em vez de uma nota inventada.
 */
public final class FundRadar {
    public enum Factor {
        EXCESS("Retorno contra o benchmark"), RISK("Risco (volatilidade e queda)"), RETURN_RISK("Retorno por risco (Sharpe)"), CONSISTENCY("Consistência mensal"), SIZE("Porte (patrimônio e cotistas)");

        private final String label;

        Factor(String label) { this.label = label; }

        public String label() { return label; }
    }

    public enum Verdict { FAVORABLE, WATCH, WAIT, OUT_OF_PROFILE, INSUFFICIENT }

    public static final int FAVORABLE_FROM = 65, WATCH_FROM = 45, MIN_COVERAGE = 50;
    /** Teto de volatilidade anualizada por perfil (fração); o agressivo não tem teto. Fundos são menos voláteis que ações, por isso os tetos são menores que os do radar de ativos. */
    private static final Map<InvestorProfile, Double> VOL_CAP = Map.of(InvestorProfile.CONSERVATIVE, 0.05, InvestorProfile.MODERATE, 0.12, InvestorProfile.BOLD, 0.25, InvestorProfile.AGGRESSIVE,
            Double.POSITIVE_INFINITY);
    /** Pesos por perfil, na ordem de {@link Factor#values()}; cada linha soma 100. */
    private static final Map<InvestorProfile, int[]> BASE = Map.of(InvestorProfile.CONSERVATIVE, new int[] {15, 40, 15, 20, 10}, InvestorProfile.MODERATE, new int[] {22, 28, 20, 20, 10},
            InvestorProfile.BOLD, new int[] {30, 20, 22, 18, 10}, InvestorProfile.AGGRESSIVE, new int[] {38, 12, 25, 15, 10});
    /** Ajuste pelo horizonte (soma zero): curto prazo pesa a consistência mensal; longo prazo pesa o retorno contra o benchmark. */
    private static final Map<Horizon, int[]> SHIFT = Map.of(Horizon.SHORT, new int[] {-6, 0, 0, 6, 0}, Horizon.YEAR, new int[] {0, 0, 0, 0, 0}, Horizon.LONG, new int[] {6, 0, 0, -6, 0});
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

    /**
     * Métricas de 12 meses em fração (0,12 = 12%); nulo = não informado. {@code benchmark} é o nome do índice da classe (ou nulo quando a classe não tem). {@code positiveMonths} vai de 0 a 12.
     */
    public record Metrics(Double ret12m, Double benchmark12m, String benchmark, Double volatility, Double maxDrawdown, Double sharpe, Integer positiveMonths, Double worstMonth, Double netWorth,
                          Long holders) {}

    /** Um fator: nota de 0 a 1 (nula sem dado) e o peso refeito em pontos (0 sem dado). */
    public record FactorScore(Factor factor, Double score, int weight) {}

    /** Uma razão com o número real: {@code positive} = por que sim; falso = por que talvez não. */
    public record Reason(Factor factor, boolean positive, String text) {}

    public record Reading(Integer score, Verdict verdict, Double volatilityCap, List<FactorScore> factors, List<Reason> reasons, List<Factor> missing, int coverage) {
        public Reading {
            factors = List.copyOf(factors);
            reasons = List.copyOf(reasons);
            missing = List.copyOf(missing);
        }
    }

    private FundRadar() {}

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

    public static Reading read(Metrics m, InvestorProfile profile, Horizon horizon) {
        int[] w = weights(profile, horizon);
        Double[] s = {excess(m), risk(m), returnRisk(m), consistency(m), size(m)};
        int coverage = 0;
        for (Factor f : Factor.values()) if (s[f.ordinal()] != null) coverage += w[f.ordinal()];
        List<Factor> missing = new ArrayList<>();
        for (Factor f : Factor.values()) if (s[f.ordinal()] == null) missing.add(f);
        double total = 0;
        List<FactorScore> out = new ArrayList<>();
        for (Factor f : Factor.values()) {
            Double v = s[f.ordinal()];
            int weight = v == null ? 0 : (int) Math.round(w[f.ordinal()] * 100.0 / coverage);
            if (v != null) total += w[f.ordinal()] * v / coverage * 100;
            out.add(new FactorScore(f, v, weight));
        }
        Double cap = volatilityCap(profile);
        List<Reason> reasons = reasons(m, s);
        if (coverage < MIN_COVERAGE) return new Reading(null, Verdict.INSUFFICIENT, cap, out, reasons, missing, coverage);
        int score = (int) Math.round(total);
        Verdict v = cap != null && m.volatility() != null && m.volatility() > cap ? Verdict.OUT_OF_PROFILE : score >= FAVORABLE_FROM ? Verdict.FAVORABLE : score >= WATCH_FROM ? Verdict.WATCH : Verdict.WAIT;
        return new Reading(score, v, cap, out, reasons, missing, coverage);
    }

    static double clamp01(double v) { return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v)); }

    /** Excesso sobre o benchmark em fração: -10 p.p. vale 0, 0 vale 0,5, +10 p.p. vale 1. Sem benchmark ou sem retorno: sem nota. */
    static Double excess(Metrics m) {
        if (m.ret12m() == null || m.benchmark12m() == null) return null;
        return clamp01(0.5 + (m.ret12m() - m.benchmark12m()) * 5);
    }

    /** Metade pela volatilidade (0 vale 1, 30% ao ano vale 0) e metade pela queda máxima (0 vale 1, 30% vale 0); precisa das duas. */
    static Double risk(Metrics m) {
        if (m.volatility() == null || m.maxDrawdown() == null) return null;
        return 0.5 * clamp01(1 - m.volatility() / 0.30) + 0.5 * clamp01(1 - m.maxDrawdown() / 0.30);
    }

    /** Sharpe -0,5 vale 0; 2 vale 1. */
    static Double returnRisk(Metrics m) { return m.sharpe() == null ? null : clamp01((m.sharpe() + 0.5) / 2.5); }

    /** 70% pela fração de meses positivos e 30% pelo pior mês (-5% ou pior vale 0; 0 ou mais vale 1); precisa dos dois. */
    static Double consistency(Metrics m) {
        if (m.positiveMonths() == null || m.worstMonth() == null) return null;
        return 0.7 * clamp01(m.positiveMonths() / 12.0) + 0.3 * clamp01(1 + m.worstMonth() / 0.05);
    }

    /** Patrimônio de R$ 1 milhão vale 0 e de R$ 1 bilhão vale 1 (escala logarítmica); cotistas, 10 vale 0 e 10 mil vale 1. Usa a média dos que existem. */
    static Double size(Metrics m) {
        Double nw = m.netWorth() != null && m.netWorth() > 0 ? clamp01(Math.log10(m.netWorth() / 1e6) / 3) : null;
        Double h = m.holders() != null && m.holders() > 0 ? clamp01(Math.log10(m.holders() / 10.0) / 3) : null;
        if (nw == null) return h;
        return h == null ? nw : (nw + h) / 2;
    }

    private static String pct(double fraction) { return String.format(PT_BR, "%.1f%%", fraction * 100); }

    private static String money(double v) { return v >= 1e9 ? String.format(PT_BR, "R$ %.1f bi", v / 1e9) : String.format(PT_BR, "R$ %.1f mi", v / 1e6); }

    /** Uma razão por fator com nota nítida: de 0,6 para cima é "por que sim"; de 0,4 para baixo é "por que talvez não"; no meio, nenhuma. O texto cita o número real. */
    private static List<Reason> reasons(Metrics m, Double[] s) {
        List<Reason> out = new ArrayList<>();
        for (Factor f : Factor.values()) {
            Double v = s[f.ordinal()];
            if (v == null || (v > 0.4 && v < 0.6)) continue;
            boolean yes = v >= 0.6;
            String t = switch (f) {
                case EXCESS -> "Em 12 meses rendeu " + pct(m.ret12m()) + " contra " + pct(m.benchmark12m()) + " do " + m.benchmark() + (yes ? ": acima do benchmark." : ": abaixo do benchmark.");
                case RISK -> "Volatilidade de " + pct(m.volatility()) + " ao ano e queda máxima de " + pct(m.maxDrawdown()) + " em 12 meses" + (yes ? ": risco baixo." : ": risco alto para o que entrega.");
                case RETURN_RISK -> "Sharpe de " + String.format(PT_BR, "%.2f", m.sharpe()) + " contra o CDI" + (yes ? ": bom retorno pelo risco." : ": pouco retorno pelo risco.");
                case CONSISTENCY -> m.positiveMonths() + " de 12 meses positivos e pior mês de " + pct(m.worstMonth()) + (yes ? ": retorno regular." : ": retorno irregular.");
                case SIZE -> "Patrimônio " + (m.netWorth() == null ? "não informado" : money(m.netWorth())) + " e " + (m.holders() == null ? "cotistas não informados" : m.holders() + (m.holders() == 1 ? " cotista" : " cotistas")) + (yes ? ": fundo de porte." : ": fundo pequeno ou concentrado.");
            };
            out.add(new Reason(f, yes, t));
        }
        return out;
    }
}
