package dev.meridianwealth.application.portfolio;

import dev.meridianwealth.application.auth.AuthPrincipal;
import dev.meridianwealth.application.port.DividendHistoryPort;
import dev.meridianwealth.application.MarketService;
import dev.meridianwealth.domain.income.IncomeForecast;
import dev.meridianwealth.domain.income.IncomeForecast.Expected;
import dev.meridianwealth.domain.income.IncomeForecast.Payout;
import dev.meridianwealth.domain.income.IncomeForecast.Window;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Proventos a receber (ADR 061): o histórico real de proventos de cada ativo da carteira, a previsão por cota
 * ({@link IncomeForecast}) multiplicada pela quantidade lançada e somada em reais mês a mês. Sem fonte ou sem pagamento no período, o
 * ativo aparece como "sem dado" e fica fora do total: nada é estimado nem zerado em silêncio.
 */
public class IncomeService {
    public static final String DISCLAIMER = "Previsão pela repetição dos pagamentos reais dos últimos 12 meses de cada ativo. O passado não garante o futuro: a empresa ou o fundo pode reduzir, "
            + "suspender ou aumentar o provento. Valores brutos, sem imposto (JCP e proventos de ativos dos EUA têm retenção na fonte; fundos imobiliários costumam ser isentos para pessoa física). "
            + "As datas são as da fonte (ex-dividendo); o dinheiro cai alguns dias depois. Não é recomendação de investimento.";

    /** Total esperado numa janela de meses, em reais. {@code low} e {@code high} nulos = sem faixa. */
    public record WindowBrl(int months, BigDecimal central, BigDecimal low, BigDecimal high) {}

    /** Um pagamento previsto: valor por cota, valor total na moeda do ativo e em reais (nulo se faltar o câmbio). */
    public record Payment(LocalDate date, BigDecimal perUnit, BigDecimal total, BigDecimal totalBrl) {}

    /** Uma posição (ou a simulação de uma) com a previsão. {@code reason} explica o "sem dado". */
    public record Row(String assetKey, String symbol, String label, String typeLabel, BigDecimal quantity, String currency, BigDecimal price, boolean hasData, String frequency,
                      int paymentsLast12, BigDecimal perUnit12, BigDecimal yieldPercent, BigDecimal growthPercent, BigDecimal annualBrl, int coveredMonths, List<Payment> next,
                      List<WindowBrl> windows, String reason) {}

    /** Mês do calendário dos próximos 12 meses, em reais. */
    public record Month(String month, BigDecimal central, BigDecimal low, BigDecimal high) {}

    public record Overview(LocalDate asOf, List<Row> rows, List<Month> months, List<WindowBrl> windows, int withData, int withoutData, int withoutFx, String source, String disclaimer) {}

    private final PortfolioService portfolio;
    private final DividendHistoryPort dividends;
    private final MarketService market;
    private final Clock clock;

    public IncomeService(PortfolioService portfolio, MarketService market, DividendHistoryPort dividends, Clock clock) {
        this.portfolio = portfolio;
        this.market = market;
        this.dividends = dividends;
        this.clock = clock;
    }

    public Overview overview(AuthPrincipal who) {
        PortfolioService.Summary s = portfolio.list(who);
        BigDecimal fx = s.fx() == null ? null : s.fx().brlPerUsd();
        LocalDate today = LocalDate.now(clock);
        List<Row> rows = new ArrayList<>();
        for (PortfolioService.Line l : s.lines()) {
            var pos = l.valuation().position();
            var p = l.valuation().price();
            rows.add(row(l.assetKey(), l.symbol(), pos.asset().label(), pos.asset().type().label(), pos.quantity(), pos.currency().name(), p == null ? null : p.price(), fx, today));
        }
        return aggregate(today, rows);
    }

    /** Previsão de uma quantidade hipotética de um ativo (o "e se eu comprar mais?"). Vazio se o ativo não existe no cadastro. */
    public Optional<Row> simulate(String symbol, BigDecimal quantity, BigDecimal brlPerUsd) {
        var found = market.universe().stream().filter(i -> i.symbol().equals(symbol)).findFirst();
        if (found.isEmpty()) return Optional.empty();
        var inst = found.get();
        return Optional.of(row(null, symbol, inst.name(), inst.type().label(), quantity, inst.currency(), null, brlPerUsd, LocalDate.now(clock)));
    }

    Row row(String assetKey, String symbol, String label, String typeLabel, BigDecimal quantity, String currency, BigDecimal price, BigDecimal fx, LocalDate today) {
        if (symbol == null) return none(assetKey, symbol, label, typeLabel, quantity, currency, price, "Ativo sem código de mercado: não há fonte pública de proventos para ele.");
        Optional<List<Payout>> h = dividends.history(symbol);
        if (h.isEmpty()) return none(assetKey, symbol, label, typeLabel, quantity, currency, price, "Sem fonte de proventos para este ativo, ou a fonte não respondeu agora.");
        IncomeForecast.Result r = IncomeForecast.of(h.get(), today);
        if (!r.hasData()) return none(assetKey, symbol, label, typeLabel, quantity, currency, price, "Nenhum provento pago nos últimos 12 meses.");
        BigDecimal rate = rate(currency, fx);
        List<Payment> next = new ArrayList<>();
        for (Expected e : r.schedule()) {
            BigDecimal total = IncomeForecast.times(e.amount(), quantity);
            next.add(new Payment(e.date(), e.amount(), total, brl(total, rate)));
        }
        List<WindowBrl> windows = new ArrayList<>();
        for (Window w : r.windows()) windows.add(new WindowBrl(w.months(), brl(IncomeForecast.times(w.central(), quantity), rate), brl(IncomeForecast.times(w.low(), quantity), rate),
                brl(IncomeForecast.times(w.high(), quantity), rate)));
        BigDecimal yield = price == null || price.signum() <= 0 ? null : r.trailing12().multiply(BigDecimal.valueOf(100)).divide(price, 2, RoundingMode.HALF_EVEN);
        BigDecimal growth = r.prior12() == null || r.prior12().signum() <= 0 ? null
                : r.trailing12().subtract(r.prior12()).multiply(BigDecimal.valueOf(100)).divide(r.prior12(), 1, RoundingMode.HALF_EVEN);
        BigDecimal annual = brl(IncomeForecast.times(r.trailing12(), quantity), rate);
        return new Row(assetKey, symbol, label, typeLabel, quantity, currency, price, true, r.frequency().label(), r.paymentsLast12(), r.trailing12(), yield, growth, annual,
                r.coveredMonths(), next, windows, null);
    }

    private static Row none(String assetKey, String symbol, String label, String typeLabel, BigDecimal quantity, String currency, BigDecimal price, String reason) {
        return new Row(assetKey, symbol, label, typeLabel, quantity, currency, price, false, null, 0, null, null, null, null, 0, List.of(), List.of(), reason);
    }

    /** Reais por unidade da moeda do ativo: 1 para BRL, o PTAX para USD, nulo para outras moedas (nada é estimado). */
    private static BigDecimal rate(String currency, BigDecimal fx) {
        if ("BRL".equals(currency)) return BigDecimal.ONE;
        if ("USD".equals(currency)) return fx;
        return null;
    }

    private static BigDecimal brl(BigDecimal v, BigDecimal rate) {
        return v == null || rate == null ? null : v.multiply(rate).setScale(2, RoundingMode.HALF_EVEN);
    }

    private static Overview aggregate(LocalDate today, List<Row> rows) {
        Map<YearMonth, BigDecimal[]> months = new LinkedHashMap<>();
        for (int i = 0; i < 12; i++) months.put(YearMonth.from(today).plusMonths(i), new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE});
        BigDecimal[][] win = new BigDecimal[4][3];
        boolean[] winRange = {true, true, true, true};
        for (BigDecimal[] w : win) java.util.Arrays.fill(w, BigDecimal.ZERO);
        int with = 0, without = 0, noFx = 0;
        for (Row r : rows) {
            if (!r.hasData()) {
                without++;
                continue;
            }
            if (r.annualBrl() == null) {
                noFx++;
                continue;
            }
            with++;
            for (int i = 0; i < r.windows().size(); i++) {
                WindowBrl w = r.windows().get(i);
                win[i][0] = win[i][0].add(w.central());
                if (w.low() == null) winRange[i] = false;
                else {
                    win[i][1] = win[i][1].add(w.low());
                    win[i][2] = win[i][2].add(w.high());
                }
            }
            for (Payment p : r.next()) {
                BigDecimal[] m = months.get(YearMonth.from(p.date()));
                if (m == null || p.totalBrl() == null) continue;
                m[0] = m[0].add(p.totalBrl());
            }
            /* faixa mensal: distribui a faixa de cada pagamento (por cota) pela mesma quantidade */
        }
        List<WindowBrl> windows = new ArrayList<>();
        int[] ms = IncomeForecast.WINDOW_MONTHS;
        for (int i = 0; i < ms.length; i++) windows.add(new WindowBrl(ms[i], win[i][0], winRange[i] && with > 0 ? win[i][1] : null, winRange[i] && with > 0 ? win[i][2] : null));
        List<Month> out = new ArrayList<>();
        months.forEach((ym, v) -> out.add(new Month(ym.toString(), v[0].setScale(2, RoundingMode.HALF_EVEN), null, null)));
        return new Overview(today, rows, out, windows, with, without, noFx, "Yahoo Finance (eventos de dividendos) e a carteira lançada por você", DISCLAIMER);
    }
}
