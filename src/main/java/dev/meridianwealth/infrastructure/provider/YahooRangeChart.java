package dev.meridianwealth.infrastructure.provider;

import dev.meridianwealth.application.port.RangeChartPort;
import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.ChartRange;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.logging.Logger;
import org.springframework.stereotype.Component;

/** Gráfico por período pela Yahoo: dentro do dia para 1D, 3D e 5D, diário até 1 ano, semanal para 5 anos e mensal para o máximo. Só exibição; o motor segue com o histórico próprio. */
@Component
public class YahooRangeChart implements RangeChartPort {
    private static final Logger LOG = Logger.getLogger(YahooRangeChart.class.getName());
    private final YahooClient yahoo;

    private final dev.meridianwealth.infrastructure.crypto.CoinbaseCandleChart coinbase;

    public YahooRangeChart(YahooClient yahoo, dev.meridianwealth.infrastructure.crypto.CoinbaseCandleChart coinbase) {
        this.yahoo = yahoo;
        this.coinbase = coinbase;
    }

    /** {range, interval} da Yahoo; o 3D vem do 5D e é cortado nos três últimos dias. */
    static String[] spec(ChartRange r) {
        return switch (r) {
            case D1 -> new String[] {"1d", "5m"};
            case D3, D5 -> new String[] {"5d", "30m"};
            case M1 -> new String[] {"1mo", "1d"};
            case M3 -> new String[] {"3mo", "1d"};
            case M6 -> new String[] {"6mo", "1d"};
            case Y1 -> new String[] {"1y", "1d"};
            case Y5 -> new String[] {"5y", "1wk"};
            case MAX -> new String[] {"max", "1mo"};
        };
    }

    /** Mantém só as barras dos {@code days} últimos dias de pregão (data local da bolsa). */
    static List<Candle> lastDays(List<Candle> candles, ZoneId zone, int days) {
        TreeSet<LocalDate> dates = new TreeSet<>();
        for (Candle c : candles) dates.add(Instant.ofEpochMilli(c.time()).atZone(zone).toLocalDate());
        if (dates.size() <= days) return candles;
        LocalDate from = dates.descendingSet().stream().skip(days - 1).findFirst().orElseThrow();
        return candles.stream().filter(c -> !Instant.ofEpochMilli(c.time()).atZone(zone).toLocalDate().isBefore(from)).toList();
    }

    /** Código na Yahoo: o do cadastro do ativo (universo curado ou catálogo); nulo se o ativo não existe ou não tem código lá. */
    static String yahooCode(String symbol) {
        return Universe.resolve(symbol).map(e -> e.symbols().yahoo()).orElse(null);
    }

    @Override
    public Optional<Chart> chart(String symbol, ChartRange range) {
        /* moeda fora do painel (par em dólar da lista da Coinbase): as barras vêm da própria Coinbase, porque a Yahoo usa outros códigos para muitas delas */
        if (Universe.resolve(symbol).isEmpty()) return coinbase.chart(symbol, range);
        String code = yahooCode(symbol);
        if (code == null) return Optional.empty();
        String[] spec = spec(range);
        try {
            YahooClient.Dated d = yahoo.chartRange(code, spec[0], spec[1]);
            List<Candle> candles = range == ChartRange.D3 ? lastDays(d.chart().candles(), d.zone(), 3) : d.chart().candles();
            if (candles.size() < 2) return Optional.empty();
            return Optional.of(new Chart(range, "Yahoo (atraso típico de 15 minutos)", d.zone().getId(), candles));
        } catch (RuntimeException ex) {
            LOG.fine("Gráfico " + range.key() + " de " + symbol + " indisponível: " + ex.getMessage());
            return Optional.empty();
        }
    }
}
