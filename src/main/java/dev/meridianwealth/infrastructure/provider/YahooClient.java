package dev.meridianwealth.infrastructure.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.meridianwealth.application.Quote;
import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.CandleGlitches;
import dev.meridianwealth.application.ProviderStatus;
import dev.meridianwealth.application.port.ProviderStatusSource;
import dev.meridianwealth.infrastructure.resilience.ResilientExecutor;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Yahoo Finance (endpoint público de gráfico): histórico diário, cotação atrasada, VIX, dólar e juros. */
@Component
public class YahooClient implements ProviderStatusSource {
    public record Chart(List<Candle> candles, double price, long tsMillis) {}

    private static final java.util.logging.Logger LOG = java.util.logging.Logger.getLogger(YahooClient.class.getName());
    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpGateway http;
    private final ResilientExecutor executor = ResilientExecutor.withDefaults("Yahoo", 5, 2.0);

    public YahooClient(HttpGateway http) { this.http = http; }

    /** Gráfico diário para cotação (falha rápida no rate limit local). */
    public Chart chart(String symbol, String range) {
        return executor.call(() -> parseChart(http.get(url(symbol, range), Map.of())));
    }

    /** Histórico de 2 anos em segundo plano: aguarda o próximo token em vez de descartar a carga. */
    public Chart historyChart(String symbol) {
        return executor.callPatiently(() -> parseChart(http.get(url(symbol, "2y"), Map.of())),
                ResilientExecutor.BACKGROUND_WAIT);
    }

    public List<Candle> history(String symbol) { return historyChart(symbol).candles(); }

    /** Gráfico diário com o fuso da bolsa do ativo: a data de cada barra é a do pregão naquele fuso (a Yahoo marca a barra na abertura, que em UTC pode cair no dia anterior em Tóquio e Sydney). */
    public record Dated(Chart chart, ZoneId zone) {}

    /** Gráfico por período, para exibir: o período e o tamanho da barra são da Yahoo ({@code range} e {@code interval}); falha rápida no limite local. */
    public Dated chartRange(String symbol, String range, String interval) {
        String u = "https://query1.finance.yahoo.com/v8/finance/chart/" + URLEncoder.encode(symbol, StandardCharsets.UTF_8) + "?range=" + range + "&interval=" + interval;
        return executor.call(() -> parseDated(http.get(u, Map.of())));
    }

    /** Fechamentos diários entre duas datas (segundos Unix), para o stress test: o passado não muda, então a chamada espera a vez em vez de falhar no limite local. */
    public Dated chartBetween(String symbol, long fromEpochSeconds, long toEpochSeconds) {
        String u = "https://query1.finance.yahoo.com/v8/finance/chart/" + URLEncoder.encode(symbol, StandardCharsets.UTF_8) + "?period1=" + fromEpochSeconds + "&period2=" + toEpochSeconds + "&interval=1d";
        return executor.callPatiently(() -> parseDated(http.get(u, Map.of())), ResilientExecutor.BACKGROUND_WAIT);
    }

    /** Proventos pagos nos últimos 5 anos (evento de dividendos do mesmo endpoint de gráfico), em ordem de data. A data é a da Yahoo (ex-dividendo), no fuso da bolsa. Vazio quando o ativo não distribui. */
    public List<dev.meridianwealth.domain.income.IncomeForecast.Payout> dividends(String symbol) {
        String u = "https://query1.finance.yahoo.com/v8/finance/chart/" + URLEncoder.encode(symbol, StandardCharsets.UTF_8) + "?range=5y&interval=1mo&events=div";
        return executor.callPatiently(() -> parseDividends(http.get(u, Map.of())), ResilientExecutor.BACKGROUND_WAIT);
    }

    static List<dev.meridianwealth.domain.income.IncomeForecast.Payout> parseDividends(String json) throws IOException {
        JsonNode res = JSON.readTree(json).path("chart").path("result").path(0);
        if (res.isMissingNode() || res.isNull()) throw new IOException("Yahoo: resposta sem resultado");
        ZoneId zone = zoneOf(res.path("meta"));
        List<dev.meridianwealth.domain.income.IncomeForecast.Payout> out = new ArrayList<>();
        for (JsonNode d : res.path("events").path("dividends")) {
            double amount = d.path("amount").asDouble(0);
            long ts = d.path("date").asLong(0);
            if (amount <= 0 || ts <= 0) continue;
            out.add(new dev.meridianwealth.domain.income.IncomeForecast.Payout(Instant.ofEpochSecond(ts).atZone(zone).toLocalDate(), java.math.BigDecimal.valueOf(amount)));
        }
        out.sort(java.util.Comparator.comparing(dev.meridianwealth.domain.income.IncomeForecast.Payout::date));
        return out;
    }

    static Dated parseDated(String json) throws IOException {
        return new Dated(parseChart(json), zoneOf(JSON.readTree(json).path("chart").path("result").path(0).path("meta")));
    }

    private static String url(String symbol, String range) {
        return "https://query1.finance.yahoo.com/v8/finance/chart/"
                + URLEncoder.encode(symbol, StandardCharsets.UTF_8) + "?range=" + range + "&interval=1d";
    }

    public double lastPrice(String symbol) { return chart(symbol, "5d").price(); }

    /** Último preço e a variação sobre o fechamento anterior (fração); a variação é nula quando o histórico não permite calculá-la com segurança. */
    public record PriceChange(double price, Double change) {}

    public PriceChange lastWithChange(String symbol) {
        Chart c = chart(symbol, "5d");
        return new PriceChange(c.price(), dayChange(c));
    }

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    /** Preço atual sobre o último fechamento de um dia anterior ao do preço: nulo sem pelo menos um fechamento anterior com valor positivo. */
    static Double dayChange(Chart c) {
        List<Candle> cs = c.candles();
        if (cs.isEmpty() || c.price() <= 0) return null;
        java.time.LocalDate today = java.time.Instant.ofEpochMilli(c.tsMillis()).atZone(NEW_YORK).toLocalDate();
        for (int i = cs.size() - 1; i >= 0; i--) {
            java.time.LocalDate d = java.time.Instant.ofEpochMilli(cs.get(i).time()).atZone(NEW_YORK).toLocalDate();
            if (d.isBefore(today) && cs.get(i).close() > 0) return c.price() / cs.get(i).close() - 1;
        }
        return null;
    }

    public Quote quote(String symbol, String yahooSymbol) {
        Chart c = chart(yahooSymbol, "5d");
        return new Quote(symbol, c.price(), c.tsMillis(), "Yahoo");
    }

    static Chart parseChart(String json) throws IOException {
        JsonNode res = JSON.readTree(json).path("chart").path("result").path(0);
        if (res.isMissingNode() || res.isNull()) throw new IOException("Yahoo: resposta sem resultado");
        JsonNode meta = res.path("meta");
        JsonNode ts = res.path("timestamp");
        JsonNode q = res.path("indicators").path("quote").path(0);
        double metaPrice = meta.path("regularMarketPrice").asDouble(Double.NaN);
        long metaTime = meta.path("regularMarketTime").asLong(0) * 1000;
        ZoneId zone = zoneOf(meta);
        List<Candle> out = new ArrayList<>();
        for (int i = 0; i < ts.size(); i++) {
            long barTime = ts.get(i).asLong() * 1000;
            JsonNode close = q.path("close").path(i);
            if (close.isNull() || close.isMissingNode()) {
                // Barra do dia ainda aberta: a Yahoo manda open/high/low reais e close nulo. Só a última
                // barra é aproveitada, com o close do meta, e apenas se a cotação for do mesmo dia da barra.
                boolean lastBar = i == ts.size() - 1;
                boolean sameDay = metaTime > 0 && sameLocalDay(barTime, metaTime, zone);
                /* antes do pregão a Yahoo manda a barra do dia com abertura e mínima 0 (medido em FIIs): sem abertura real a barra não é aproveitada */
                if (lastBar && sameDay && !Double.isNaN(metaPrice) && price(q, "open", i, 0) > 0) {
                    double o = price(q, "open", i, 0);
                    double hi = Math.max(price(q, "high", i, o), metaPrice);
                    double lo = Math.min(price(q, "low", i, o), metaPrice);
                    out.add(new Candle(barTime, o, hi, lo, metaPrice, num(q, "volume", i, 0)));
                }
                continue;
            }
            double c = close.asDouble();
            out.add(new Candle(barTime, price(q, "open", i, c), price(q, "high", i, c),
                    price(q, "low", i, c), c, num(q, "volume", i, 0)));
        }
        CandleGlitches.Cleaned cleaned = CandleGlitches.clean(out);
        if (cleaned.dropped() > 0) LOG.warning("Yahoo: " + cleaned.dropped() + " barra(s) com preço fora do patamar e de volta em poucas barras descartada(s) em " + meta.path("symbol").asText("?"));
        out = new ArrayList<>(cleaned.candles());
        double price = metaPrice;
        long t = metaTime;
        if (Double.isNaN(price) && !out.isEmpty()) price = out.get(out.size() - 1).close();
        if (t == 0 && !out.isEmpty()) t = out.get(out.size() - 1).time();
        if (Double.isNaN(price)) throw new IOException("Yahoo: sem preço");
        return new Chart(out, price, t);
    }

    private static ZoneId zoneOf(JsonNode meta) {
        try {
            return ZoneId.of(meta.path("exchangeTimezoneName").asText("UTC"));
        } catch (DateTimeException e) {
            return ZoneOffset.UTC;
        }
    }

    private static boolean sameLocalDay(long a, long b, ZoneId zone) {
        return Instant.ofEpochMilli(a).atZone(zone).toLocalDate().equals(Instant.ofEpochMilli(b).atZone(zone).toLocalDate());
    }

    private static boolean hasNumber(JsonNode q, String field, int i) {
        JsonNode n = q.path(field).path(i);
        return !n.isNull() && !n.isMissingNode();
    }

    /**
     * Preço de uma barra: nulo ou não positivo vira o fechamento. Antes da abertura a Yahoo manda a barra do dia com abertura e mínima 0 (medido
     * em FIIs como HGLG11 e XPSF11): aceitar o zero dava variação infinita na tela e uma mínima falsa no gráfico.
     */
    private static double price(JsonNode q, String field, int i, double fallback) {
        double v = num(q, field, i, fallback);
        return v > 0 ? v : fallback;
    }

    private static double num(JsonNode q, String field, int i, double fallback) {
        JsonNode n = q.path(field).path(i);
        return n.isNull() || n.isMissingNode() ? fallback : n.asDouble();
    }

    @Override
    public ProviderStatus status() { return executor.stats(true); }
}
