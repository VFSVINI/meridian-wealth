package dev.meridianwealth.application.port;

import java.util.List;
import java.util.Optional;

/** Porta de saída da lista de moedas: todas as que a Coinbase negocia contra o dólar, com o nome. Vazio quando a fonte não respondeu (nada é estimado). */
public interface CryptoCoinsPort {
    /** {@code base} é o código da moeda (DOGE); {@code pair} é o par em dólar (DOGE-USD). */
    record Coin(String base, String name, String pair) {}

    Optional<List<Coin>> coins();
}
