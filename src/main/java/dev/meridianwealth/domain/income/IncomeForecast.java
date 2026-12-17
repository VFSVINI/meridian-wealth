package dev.meridianwealth.domain.income;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Previsão de proventos por cota a partir do histórico REAL de pagamentos do ativo (ADR 061). Domínio puro: sem rede e sem relógio
 * (a data de hoje entra como parâmetro).
 *
 * <p>Regra, pública e sem modelo escondido: a agenda dos próximos 12 meses repete, mês a mês, os pagamentos dos últimos 12 meses
 * (cada pagamento passado reaparece um ano depois, no mesmo dia do mês). É a leitura mais honesta de "o que costuma acontecer": ela
 * respeita a sazonalidade (ações pagam em meses específicos, fundos imobiliários todo mês) e não inventa crescimento. A faixa
 * (mínimo e máximo) usa o menor e o maior pagamento dos últimos 12 meses e só existe com 3 ou mais pagamentos. Histórico menor
 * que 12 meses, ou vazio, é dito como tal: sem dado, sem previsão. O passado não garante o futuro.
 */
public final class IncomeForecast {
    /** Quão regular é o pagamento, pela contagem de pagamentos nos últimos 12 meses. */
    public enum Frequency {
        MENSAL("mensal"), TRIMESTRAL("trimestral"), SEMESTRAL("semestral"), ANUAL("anual"), IRREGULAR("irregular"), SEM_DADO("sem proventos no período");

        private final String label;

        Frequency(String label) { this.label = label; }

        public String label() { return label; }
    }

    /** Um pagamento passado: data do pagamento (ou da data-com, conforme a fonte) e valor por cota na moeda do ativo. */
    public record Payout(LocalDate date, BigDecimal amount) {
        public Payout {
            Objects.requireNonNull(date, "date");
            if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("amount");
        }
    }

    /** Um pagamento previsto por cota. {@code low} e {@code high} são nulos sem histórico suficiente para a faixa. */
    public record Expected(LocalDate date, BigDecimal amount, BigDecimal low, BigDecimal high) {}

    /** Total esperado numa janela de meses, por cota; {@code low} e {@code high} nulos sem faixa. */
    public record Window(int months, BigDecimal central, BigDecimal low, BigDecimal high, int payments) {}

    /**
     * @param trailing12 soma dos pagamentos dos últimos 12 meses, por cota; @param prior12 soma dos 12 meses anteriores (nula se o histórico não chega lá);
     * @param coveredMonths meses de histórico disponíveis até 24 (limita a confiança); @param windows janelas de 1, 3, 6 e 12 meses
     */
    public record Result(Frequency frequency, int paymentsLast12, BigDecimal trailing12, BigDecimal prior12, int coveredMonths, List<Expected> schedule,
                         List<Window> windows, LocalDate firstPayout, LocalDate lastPayout) {
        public Result {
            schedule = List.copyOf(schedule);
            windows = List.copyOf(windows);
        }

        public boolean hasData() { return paymentsLast12 > 0; }
    }

    public static final int[] WINDOW_MONTHS = {1, 3, 6, 12};
    static final int MIN_FOR_RANGE = 3;
    private static final int SCALE = 6;

    private IncomeForecast() {}

    public static Result of(List<Payout> history, LocalDate today) {
        Objects.requireNonNull(today, "today");
        List<Payout> all = history == null ? List.of() : history.stream().filter(p -> !p.date().isAfter(today)).sorted(Comparator.comparing(Payout::date)).toList();
        LocalDate start12 = today.minusMonths(12);
        LocalDate start24 = today.minusMonths(24);
        List<Payout> last12 = all.stream().filter(p -> p.date().isAfter(start12)).toList();
        List<Payout> prior12 = all.stream().filter(p -> !p.date().isAfter(start12) && p.date().isAfter(start24)).toList();
        LocalDate first = all.isEmpty() ? null : all.get(0).date();
        LocalDate last = all.isEmpty() ? null : all.get(all.size() - 1).date();
        int covered = first == null ? 0 : (int) Math.min(24, java.time.temporal.ChronoUnit.MONTHS.between(first, today));
        if (last12.isEmpty()) return new Result(Frequency.SEM_DADO, 0, BigDecimal.ZERO, null, covered, List.of(), emptyWindows(), first, last);

        BigDecimal min = last12.stream().map(Payout::amount).min(BigDecimal::compareTo).orElseThrow();
        BigDecimal max = last12.stream().map(Payout::amount).max(BigDecimal::compareTo).orElseThrow();
        boolean range = last12.size() >= MIN_FOR_RANGE;
        List<Expected> schedule = new ArrayList<>();
        for (Payout p : last12) {
            LocalDate next = p.date().plusYears(1);
            if (next.isAfter(today)) schedule.add(new Expected(next, p.amount(), range ? min : null, range ? max : null));
        }
        List<Window> windows = new ArrayList<>();
        for (int m : WINDOW_MONTHS) {
            LocalDate end = today.plusMonths(m);
            BigDecimal central = BigDecimal.ZERO;
            BigDecimal low = BigDecimal.ZERO;
            BigDecimal high = BigDecimal.ZERO;
            int n = 0;
            for (Expected e : schedule) {
                if (e.date().isAfter(end)) continue;
                central = central.add(e.amount());
                if (range) {
                    low = low.add(e.low());
                    high = high.add(e.high());
                }
                n++;
            }
            windows.add(new Window(m, central.setScale(SCALE, RoundingMode.HALF_EVEN), range ? low.setScale(SCALE, RoundingMode.HALF_EVEN) : null,
                    range ? high.setScale(SCALE, RoundingMode.HALF_EVEN) : null, n));
        }
        BigDecimal sum12 = sum(last12);
        BigDecimal sumPrior = prior12.isEmpty() || covered < 23 ? null : sum(prior12);
        return new Result(frequency(last12.size()), last12.size(), sum12, sumPrior, covered, schedule, windows, first, last);
    }

    static Frequency frequency(int paymentsLast12) {
        if (paymentsLast12 >= 10) return Frequency.MENSAL;
        if (paymentsLast12 >= 3 && paymentsLast12 <= 5) return Frequency.TRIMESTRAL;
        if (paymentsLast12 == 2) return Frequency.SEMESTRAL;
        if (paymentsLast12 == 1) return Frequency.ANUAL;
        return Frequency.IRREGULAR;
    }

    private static BigDecimal sum(List<Payout> l) {
        return l.stream().map(Payout::amount).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(SCALE, RoundingMode.HALF_EVEN);
    }

    private static List<Window> emptyWindows() {
        List<Window> w = new ArrayList<>();
        for (int m : WINDOW_MONTHS) w.add(new Window(m, BigDecimal.ZERO.setScale(SCALE), null, null, 0));
        return w;
    }

    /** Multiplica um valor por cota pela quantidade, em 2 casas (valor em dinheiro). Nulo continua nulo. */
    public static BigDecimal times(BigDecimal perUnit, BigDecimal quantity) {
        return perUnit == null || quantity == null ? null : perUnit.multiply(quantity).setScale(2, RoundingMode.HALF_EVEN);
    }
}
