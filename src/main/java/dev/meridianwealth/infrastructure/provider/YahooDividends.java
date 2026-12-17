package dev.meridianwealth.infrastructure.provider;

import dev.meridianwealth.application.port.CacheStore;
import dev.meridianwealth.application.port.DividendHistoryPort;
import dev.meridianwealth.domain.income.IncomeForecast.Payout;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import org.springframework.stereotype.Component;

/** Histórico de proventos pela Yahoo (evento de dividendos), em cache por 12 h: o passado não muda e a carteira consulta vários ativos de uma vez. */
@Component
public class YahooDividends implements DividendHistoryPort {
    private static final Logger LOG = Logger.getLogger(YahooDividends.class.getName());
    static final Duration TTL = Duration.ofHours(12);

    private final YahooClient yahoo;
    private final CacheStore cache;

    public YahooDividends(YahooClient yahoo, CacheStore cache) {
        this.yahoo = yahoo;
        this.cache = cache;
    }

    @Override
    public Optional<List<Payout>> history(String symbol) {
        String code = YahooRangeChart.yahooCode(symbol);
        if (code == null) return Optional.empty();
        String key = "div:" + code;
        try {
            Optional<String> hit = cache.get(key);
            if (hit.isPresent()) return Optional.of(decode(hit.get()));
            List<Payout> fresh = yahoo.dividends(code);
            cache.put(key, encode(fresh), TTL);
            return Optional.of(fresh);
        } catch (RuntimeException ex) {
            LOG.fine("Proventos de " + symbol + " indisponíveis: " + ex.getMessage());
            return Optional.empty();
        }
    }

    static String encode(List<Payout> l) {
        StringBuilder b = new StringBuilder();
        for (Payout p : l) b.append(p.date()).append('=').append(p.amount().toPlainString()).append(';');
        return b.toString();
    }

    static List<Payout> decode(String s) {
        List<Payout> out = new ArrayList<>();
        for (String part : s.split(";")) {
            if (part.isBlank()) continue;
            String[] kv = part.split("=");
            out.add(new Payout(LocalDate.parse(kv[0]), new BigDecimal(kv[1])));
        }
        return out;
    }
}
