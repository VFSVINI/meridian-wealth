package dev.meridianwealth.infrastructure.crypto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.meridianwealth.application.port.RangeChartPort;
import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.ChartRange;
import dev.meridianwealth.infrastructure.provider.HttpGateway;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import org.springframework.stereotype.Component;

/**
 * Barras de uma moeda em dólar direto da Coinbase (a mesma bolsa da lista de moedas), para as moedas que a Yahoo não cobre pelo par simples (a Yahoo usa códigos como UNI7083-USD).
 * Dentro do dia as barras são de 5 minutos; os períodos mais longos usam barras de 1 hora e de 1 dia. A Coinbase devolve no máximo 300 barras, então 5 anos e Máx não existem aqui.
 */
@Component
public class CoinbaseCandleChart {
    private static final Logger LOG = Logger.getLogger(CoinbaseCandleChart.class.getName());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, String> HEADERS = Map.of("Accept", "application/json");

    private final HttpGateway http;

    public CoinbaseCandleChart(HttpGateway http) { this.http = http; }

    /** {granularidade em segundos, quantidade de barras} ou nulo se a Coinbase não cobre o período. */
    static int[] spec(ChartRange r) {
        return switch (r) {
            case D1 -> new int[] {300, 288};
            case D3 -> new int[] {3600, 72};
            case D5 -> new int[] {3600, 120};
            case M1 -> new int[] {86400, 30};
            case M3 -> new int[] {86400, 90};
            case M6 -> new int[] {86400, 180};
            case Y1 -> new int[] {86400, 300};
            case Y5, MAX -> null;
        };
    }

    /** Formato da Coinbase: {@code [tempo(s), mínima, máxima, abertura, fechamento, volume]}, da mais nova para a mais antiga; sai em ordem do tempo, só as últimas {@code keep}. */
    static List<Candle> parse(String json, int keep) throws IOException {
        JsonNode root = JSON.readTree(json);
        if (!root.isArray()) throw new IOException("Coinbase: resposta inesperada");
        List<Candle> out = new ArrayList<>();
        for (JsonNode c : root) {
            if (c.size() < 6 || c.get(4).asDouble() <= 0) continue;
            out.add(new Candle(c.get(0).asLong() * 1000, c.get(3).asDouble(), c.get(2).asDouble(), c.get(1).asDouble(), c.get(4).asDouble(), c.get(5).asDouble()));
        }
        out.sort(Comparator.comparingLong(Candle::time));
        return out.size() <= keep ? out : List.copyOf(out.subList(out.size() - keep, out.size()));
    }

    public Optional<RangeChartPort.Chart> chart(String pair, ChartRange range) {
        int[] spec = spec(range);
        if (spec == null || !pair.matches("[A-Z0-9]{2,12}-USD")) return Optional.empty();
        try {
            List<Candle> candles = parse(http.get("https://api.exchange.coinbase.com/products/" + pair + "/candles?granularity=" + spec[0], HEADERS), spec[1]);
            return candles.size() < 2 ? Optional.empty() : Optional.of(new RangeChartPort.Chart(range, "Coinbase", "UTC", candles));
        } catch (IOException | RuntimeException e) {
            LOG.fine("Barras da Coinbase de " + pair + " indisponíveis: " + e.getMessage());
            return Optional.empty();
        }
    }
}
