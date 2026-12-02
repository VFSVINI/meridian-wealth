package dev.meridianwealth.infrastructure.provider;

import dev.meridianwealth.application.port.HistoricalPricePort;
import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.stress.StressTest.Series;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import org.springframework.stereotype.Component;

/** Fechamentos diários reais numa janela de datas, pela Yahoo, para o stress test: o símbolo vira o da Yahoo pelo universo curado ou pelo catálogo. */
@Component
public class YahooHistoricalPrices implements HistoricalPricePort {
    private static final Logger LOG = Logger.getLogger(YahooHistoricalPrices.class.getName());

    private final YahooClient yahoo;

    public YahooHistoricalPrices(YahooClient yahoo) { this.yahoo = yahoo; }

    @Override
    public Optional<Series> closes(String symbol, LocalDate from, LocalDate to) {
        Optional<Universe.Entry> e = Universe.resolve(symbol);
        if (e.isEmpty() || e.get().symbols().yahoo() == null) return Optional.empty();
        try {
            YahooClient.Dated dated = yahoo.chartBetween(e.get().symbols().yahoo(), from.atStartOfDay().toEpochSecond(ZoneOffset.UTC), to.atStartOfDay().toEpochSecond(ZoneOffset.UTC));
            List<Candle> cs = dated.chart().candles();
            List<LocalDate> dates = new ArrayList<>();
            List<Double> closes = new ArrayList<>();
            for (Candle c : cs) {
                LocalDate d = Instant.ofEpochMilli(c.time()).atZone(dated.zone()).toLocalDate();
                if (!dates.isEmpty() && !d.isAfter(dates.get(dates.size() - 1))) continue;   // a Yahoo às vezes repete o dia
                dates.add(d);
                closes.add(c.close());
            }
            if (dates.isEmpty()) return Optional.empty();
            return Optional.of(new Series(dates, closes.stream().mapToDouble(Double::doubleValue).toArray()));
        } catch (RuntimeException ex) {
            LOG.fine("Série histórica de " + symbol + " indisponível: " + ex.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public Optional<String> currency(String symbol) { return Universe.resolve(symbol).map(x -> x.instrument().currency()); }

    @Override
    public Optional<String> label(String symbol) { return Universe.resolve(symbol).map(x -> x.instrument().symbol() + " · " + x.instrument().name()); }
}
