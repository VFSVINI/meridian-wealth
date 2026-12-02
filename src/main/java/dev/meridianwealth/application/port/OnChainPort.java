package dev.meridianwealth.application.port;

import java.util.List;
import java.util.Optional;

/** Porta de saída dos dados on-chain, somente leitura: oferta de stablecoins em dólar e valor depositado (TVL) por rede. Vazio quando a fonte não respondeu (nada é estimado). */
public interface OnChainPort {
    /** Uma stablecoin atrelada ao dólar; as variações são frações (0,01 = 1%) e vêm nulas quando a fonte não traz o ponto de comparação. */
    record Stablecoin(String name, String symbol, String mechanism, double supplyUsd, Double change1d, Double change7d, Double change30d) {}

    /** Total em circulação de todas as stablecoins em dólar e as maiores. {@code count} é quantas entraram na soma. */
    record Stablecoins(double totalUsd, Double totalChange7d, int count, List<Stablecoin> top) {}

    record ChainTvl(String name, String token, double tvlUsd) {}

    Optional<Stablecoins> stablecoins();

    Optional<List<ChainTvl>> chains();
}
