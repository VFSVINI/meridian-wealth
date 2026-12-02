package dev.meridianwealth.domain.stress;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Stress test com cenários históricos reais (item #35): aplica à carteira de HOJE o que cada ativo realmente fez numa janela de crise passada. Nada é simulado nem previsto: a variação
 * de cada ativo é o fechamento do fim da janela sobre o do começo, lido da série real; ativo em dólar leva também a variação real do câmbio na janela; ativo que não tinha dado na época
 * (ainda não existia, ou a série não cobre) fica de fora e a cobertura diz quanto da carteira entrou. As datas das janelas são escolhas do produto (veja {@link #SCENARIOS}).
 */
public final class StressTest {
    /** Quantos dias antes da data o fechamento ainda vale (feriado, fim de semana); além disso a série não cobre a data. */
    static final int MAX_GAP_DAYS = 7;

    public record Scenario(String id, String name, String description, LocalDate from, LocalDate to) {}

    /** Fechamentos diários em ordem crescente de data. */
    public record Series(List<LocalDate> dates, double[] closes) {
        public Series {
            if (dates.size() != closes.length) throw new IllegalArgumentException("Datas e fechamentos precisam ter o mesmo tamanho");
            for (int i = 1; i < dates.size(); i++) if (!dates.get(i).isAfter(dates.get(i - 1))) throw new IllegalArgumentException("Datas fora de ordem");
            dates = List.copyOf(dates);
            closes = closes.clone();
        }

        @Override
        public double[] closes() { return closes.clone(); }

        public boolean isEmpty() { return closes.length == 0; }
    }

    /** Posição de hoje: valor em reais e, quando existe, a série do ativo e a moeda dele. */
    public record Holding(String key, String label, String currency, double valueBrl, Series series) {}

    /** Resultado de uma posição numa janela: variação em reais (nula sem dado), impacto sobre o valor de hoje e o motivo de não ter dado. */
    public record PositionResult(String key, String label, double valueBrl, Double returnPercent, double impactBrl, String missing) {}

    public record ScenarioResult(Scenario scenario, double totalBrl, double impactBrl, double impactPercent, double impactPercentOfCovered, double coveredPercent, int coveredPositions,
                                 int totalPositions, Double usdReturnPercent, List<PositionResult> positions) {
        public ScenarioResult {
            positions = List.copyOf(positions);
        }
    }

    public static final List<Scenario> SCENARIOS = List.of(
            new Scenario("GFC_2008", "Crise financeira global", "Da semana da quebra do Lehman Brothers até a mínima das bolsas dos EUA, em março de 2009.", LocalDate.of(2008, 9, 12), LocalDate.of(2009, 3, 9)),
            new Scenario("TAPER_2013", "Taper tantrum", "O aviso do banco central dos EUA de que reduziria os estímulos: juros em alta e fuga dos emergentes, de maio a junho de 2013.", LocalDate.of(2013, 5, 21),
                    LocalDate.of(2013, 6, 24)),
            new Scenario("JBS_2017", "Delação da JBS", "O pior dia do Ibovespa em anos, depois da notícia da gravação do presidente, em 17 e 18 de maio de 2017.", LocalDate.of(2017, 5, 17), LocalDate.of(2017, 5, 18)),
            new Scenario("COVID_2020", "Crash da COVID-19", "Do pico das bolsas dos EUA até a mínima de março de 2020, em pouco mais de um mês.", LocalDate.of(2020, 2, 19), LocalDate.of(2020, 3, 23)),
            new Scenario("JUROS_2022", "Alta de juros e inflação", "Do começo de 2022 até a mínima do mercado de ações dos EUA em outubro, com os bancos centrais subindo os juros.", LocalDate.of(2022, 1, 3), LocalDate.of(2022, 10, 12)));

    private StressTest() {}

    /** Fechamento na data ou no último pregão até {@link #MAX_GAP_DAYS} dias antes dela; nulo quando a série não cobre a data. */
    static Double closeAt(Series s, LocalDate date) {
        if (s == null || s.isEmpty()) return null;
        int idx = Arrays.binarySearch(s.dates().stream().map(LocalDate::toEpochDay).mapToLong(Long::longValue).toArray(), date.toEpochDay());
        int i = idx >= 0 ? idx : -idx - 2;
        if (i < 0) return null;
        if (ChronoUnit.DAYS.between(s.dates().get(i), date) > MAX_GAP_DAYS) return null;
        double c = s.closes()[i];
        return c > 0 && Double.isFinite(c) ? c : null;
    }

    /** Variação da série entre o começo e o fim da janela (fração), ou nulo sem dado nas duas pontas. */
    public static Double windowReturn(Series s, Scenario sc) {
        Double a = closeAt(s, sc.from()), b = closeAt(s, sc.to());
        return a == null || b == null ? null : b / a - 1;
    }

    /** @param usdBrl série do dólar em reais (USD/BRL), ou nula; ativo em dólar sem ela fica sem dado */
    public static ScenarioResult run(Scenario sc, List<Holding> holdings, Series usdBrl) {
        Double fx = windowReturn(usdBrl, sc);
        double total = 0, covered = 0, impact = 0;
        int coveredN = 0;
        List<PositionResult> out = new ArrayList<>();
        for (Holding h : holdings) {
            total += h.valueBrl();
            Double r = h.series() == null ? null : windowReturn(h.series(), sc);
            String missing = null;
            if (h.series() == null) missing = "sem série histórica";
            else if (r == null) missing = "sem dado nessa janela";
            else if ("USD".equals(h.currency())) {
                if (fx == null) {
                    r = null;
                    missing = "sem câmbio nessa janela";
                } else r = (1 + r) * (1 + fx) - 1;
            }
            double imp = r == null ? 0 : h.valueBrl() * r;
            if (r != null) {
                covered += h.valueBrl();
                impact += imp;
                coveredN++;
            }
            out.add(new PositionResult(h.key(), h.label(), h.valueBrl(), r == null ? null : r * 100, imp, missing));
        }
        out.sort((x, y) -> Double.compare(x.impactBrl(), y.impactBrl()));
        return new ScenarioResult(sc, total, impact, total > 0 ? impact / total * 100 : 0, covered > 0 ? impact / covered * 100 : 0, total > 0 ? covered / total * 100 : 0, coveredN, holdings.size(),
                fx == null ? null : fx * 100, out);
    }
}
