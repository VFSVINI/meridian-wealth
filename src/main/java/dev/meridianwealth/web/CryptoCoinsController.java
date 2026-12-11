package dev.meridianwealth.web;

import dev.meridianwealth.application.CryptoCoinsService;
import dev.meridianwealth.application.MarketService;
import dev.meridianwealth.application.port.CryptoCoinsPort;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Todas as moedas negociadas em dólar na Coinbase, para o seletor do painel Ao vivo. {@code live} diz se a moeda está no stream em tempo real do painel; as outras têm só o gráfico do dia, com atraso. */
@RestController
@Validated
@RequestMapping("/api/crypto/coins")
public class CryptoCoinsController {
    public record CoinView(String symbol, String base, String name, boolean live) {}

    public record CoinsView(int count, boolean available, String source, List<CoinView> coins, String notice) {}

    private final CryptoCoinsService service;
    private final MarketService market;

    public CryptoCoinsController(CryptoCoinsService service, MarketService market) {
        this.service = service;
        this.market = market;
    }

    @GetMapping
    public CoinsView coins(@RequestParam(defaultValue = "") @jakarta.validation.constraints.Size(max = 40) String q, @RequestParam(defaultValue = "1000") @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(1000) int limit) {
        Set<String> live = market.universe().stream().filter(i -> "Cripto".equals(i.assetClass())).map(i -> i.symbol()).collect(Collectors.toSet());
        List<CryptoCoinsPort.Coin> found = service.search(q, limit);
        return new CoinsView(found.size(), !service.all().isEmpty(), "Coinbase", found.stream().map(c -> new CoinView(c.pair(), c.base(), c.name(), live.contains(c.base()))).toList(),
                "Moedas negociadas contra o dólar na Coinbase. As marcadas como ao vivo estão no stream em tempo real do painel; as outras mostram o gráfico do dia, atualizado a cada minuto e sem o stream em tempo real.");
    }
}
