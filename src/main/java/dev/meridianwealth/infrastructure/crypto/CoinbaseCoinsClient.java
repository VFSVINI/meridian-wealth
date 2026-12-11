package dev.meridianwealth.infrastructure.crypto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.meridianwealth.application.port.CryptoCoinsPort;
import dev.meridianwealth.infrastructure.provider.HttpGateway;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import org.springframework.stereotype.Component;

/** Moedas negociadas contra o dólar na Coinbase (produtos ativos e com negociação aberta), com o nome vindo da lista de moedas da própria Coinbase. Público e sem chave. */
@Component
public class CoinbaseCoinsClient implements CryptoCoinsPort {
    private static final Logger LOG = Logger.getLogger(CoinbaseCoinsClient.class.getName());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, String> HEADERS = Map.of("Accept", "application/json");

    private final HttpGateway http;

    public CoinbaseCoinsClient(HttpGateway http) { this.http = http; }

    @Override
    public Optional<List<Coin>> coins() {
        try {
            String products = http.get("https://api.exchange.coinbase.com/products", HEADERS);
            /* os nomes são um enfeite: se a lista de moedas (grande) não vier a tempo, as moedas aparecem pelo código em vez de a lista inteira sumir */
            String currencies;
            try {
                currencies = http.get("https://api.exchange.coinbase.com/currencies", HEADERS);
            } catch (IOException | RuntimeException e) {
                LOG.fine("Nomes das moedas indisponíveis: " + e.getMessage());
                currencies = "[]";
            }
            List<Coin> c = parse(products, currencies);
            return c.isEmpty() ? Optional.empty() : Optional.of(c);
        } catch (IOException | RuntimeException e) {
            LOG.fine("Lista de moedas da Coinbase indisponível: " + e.getMessage());
            return Optional.empty();
        }
    }

    /** Só produtos em dólar, ativos e com negociação aberta; sem nome na lista de moedas, o nome é o próprio código. Ordem alfabética pelo código. */
    static List<Coin> parse(String productsJson, String currenciesJson) throws IOException {
        JsonNode products = JSON.readTree(productsJson), currencies = JSON.readTree(currenciesJson);
        if (!products.isArray() || !currencies.isArray()) throw new IOException("Coinbase: resposta inesperada");
        Map<String, String> names = new HashMap<>();
        for (JsonNode c : currencies) if (!c.path("id").asText("").isBlank() && !c.path("name").asText("").isBlank()) names.put(c.path("id").asText(), c.path("name").asText());
        List<Coin> out = new ArrayList<>();
        for (JsonNode p : products) {
            if (!"USD".equals(p.path("quote_currency").asText()) || !"online".equals(p.path("status").asText()) || p.path("trading_disabled").asBoolean(false)) continue;
            String base = p.path("base_currency").asText("");
            if (!base.matches("[A-Z0-9]{2,12}")) continue;
            out.add(new Coin(base, names.getOrDefault(base, base), base + "-USD"));
        }
        out.sort(Comparator.comparing(Coin::base));
        return List.copyOf(out);
    }
}
