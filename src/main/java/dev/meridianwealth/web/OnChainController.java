package dev.meridianwealth.web;

import dev.meridianwealth.application.OnChainService;
import dev.meridianwealth.application.port.OnChainPort;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Dados on-chain somente leitura: oferta de stablecoins em dólar e TVL por rede, de fonte pública. O que falta vem em {@code unavailable}; nada é estimado. */
@RestController
@RequestMapping("/api/crypto/onchain")
public class OnChainController {
    static final String NOTICE = "Dados públicos lidos de blockchains pelo DeFiLlama, atualizados a cada hora. Somente leitura: o MeridianWealth não pede chave, não guarda carteira e não faz operação. "
            + "Ferramenta analítica e educacional; não é recomendação de investimento.";

    public record StablecoinView(String name, String symbol, String mechanism, double supplyUsd, Double change1d, Double change7d, Double change30d) {}

    public record StablecoinsView(double totalUsd, Double totalChange7d, int count, List<StablecoinView> top) {}

    public record ChainView(String name, String token, double tvlUsd) {}

    public record OnChainView(String asOf, String notice, String source, StablecoinsView stablecoins, List<ChainView> chains, List<String> unavailable) {}

    private final OnChainService service;

    public OnChainController(OnChainService service) { this.service = service; }

    private static Double r(Double v) { return v == null ? null : Math.round(v * 10_000) / 10_000.0; }

    @GetMapping
    public OnChainView onchain() {
        OnChainService.View v = service.view();
        OnChainPort.Stablecoins s = v.stablecoins();
        StablecoinsView sv = s == null ? null : new StablecoinsView(Math.round(s.totalUsd()), r(s.totalChange7d()), s.count(),
                s.top().stream().map(x -> new StablecoinView(x.name(), x.symbol(), x.mechanism(), Math.round(x.supplyUsd()), r(x.change1d()), r(x.change7d()), r(x.change30d()))).toList());
        List<ChainView> cs = v.chains() == null ? null : v.chains().stream().map(c -> new ChainView(c.name(), c.token(), Math.round(c.tvlUsd()))).toList();
        return new OnChainView(v.asOf().toString(), NOTICE, "DeFiLlama", sv, cs, v.unavailable());
    }
}
