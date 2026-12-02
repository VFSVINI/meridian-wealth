package dev.meridianwealth.infrastructure.crypto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.meridianwealth.application.port.OnChainPort;
import dev.meridianwealth.infrastructure.provider.HttpGateway;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import org.springframework.stereotype.Component;

/** DeFiLlama (público e sem chave): oferta das stablecoins atreladas ao dólar e TVL por rede. Somente leitura. */
@Component
public class OnChainClient implements OnChainPort {
    private static final Logger LOG = Logger.getLogger(OnChainClient.class.getName());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, String> HEADERS = Map.of("Accept", "application/json");
    static final int TOP_STABLES = 6, TOP_CHAINS = 8;

    private final HttpGateway http;

    public OnChainClient(HttpGateway http) { this.http = http; }

    @Override
    public Optional<Stablecoins> stablecoins() {
        try {
            return Optional.ofNullable(parseStablecoins(http.get("https://stablecoins.llama.fi/stablecoins?includePrices=false", HEADERS)));
        } catch (IOException | RuntimeException e) {
            LOG.fine("Stablecoins indisponíveis: " + e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public Optional<List<ChainTvl>> chains() {
        try {
            List<ChainTvl> c = parseChains(http.get("https://api.llama.fi/v2/chains", HEADERS));
            return c.isEmpty() ? Optional.empty() : Optional.of(c);
        } catch (IOException | RuntimeException e) {
            LOG.fine("TVL por rede indisponível: " + e.getMessage());
            return Optional.empty();
        }
    }

    private static Double change(double now, JsonNode before) {
        double b = before == null ? 0 : before.path("peggedUSD").asDouble(0);
        return b > 0 ? now / b - 1 : null;
    }

    /** Só as atreladas ao dólar ({@code peggedUSD}); sem circulante informado, a moeda fica de fora. A variação do total soma só as moedas com a semana anterior informada. */
    static Stablecoins parseStablecoins(String json) throws IOException {
        JsonNode assets = JSON.readTree(json).path("peggedAssets");
        if (!assets.isArray()) throw new IOException("DeFiLlama: resposta inesperada");
        List<Stablecoin> all = new ArrayList<>();
        double total = 0, totalWeekAgo = 0, matchedNow = 0;
        for (JsonNode a : assets) {
            if (!"peggedUSD".equals(a.path("pegType").asText())) continue;
            double now = a.path("circulating").path("peggedUSD").asDouble(0);
            if (now <= 0) continue;
            total += now;
            double week = a.path("circulatingPrevWeek").path("peggedUSD").asDouble(0);
            if (week > 0) { totalWeekAgo += week; matchedNow += now; }
            all.add(new Stablecoin(a.path("name").asText(), a.path("symbol").asText(), a.path("pegMechanism").asText(null), now,
                    change(now, a.get("circulatingPrevDay")), change(now, a.get("circulatingPrevWeek")), change(now, a.get("circulatingPrevMonth"))));
        }
        if (all.isEmpty()) return null;
        all.sort(Comparator.comparingDouble(Stablecoin::supplyUsd).reversed());
        return new Stablecoins(total, totalWeekAgo > 0 ? matchedNow / totalWeekAgo - 1 : null, all.size(), List.copyOf(all.subList(0, Math.min(TOP_STABLES, all.size()))));
    }

    static List<ChainTvl> parseChains(String json) throws IOException {
        JsonNode root = JSON.readTree(json);
        if (!root.isArray()) throw new IOException("DeFiLlama: resposta inesperada");
        List<ChainTvl> out = new ArrayList<>();
        for (JsonNode c : root) {
            double tvl = c.path("tvl").asDouble(0);
            if (tvl > 0 && !c.path("name").asText("").isBlank()) out.add(new ChainTvl(c.path("name").asText(), c.path("tokenSymbol").isNull() ? null : c.path("tokenSymbol").asText(null), tvl));
        }
        out.sort(Comparator.comparingDouble(ChainTvl::tvlUsd).reversed());
        return List.copyOf(out.subList(0, Math.min(TOP_CHAINS, out.size())));
    }
}
