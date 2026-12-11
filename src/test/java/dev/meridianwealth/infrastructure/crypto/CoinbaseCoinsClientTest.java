package dev.meridianwealth.infrastructure.crypto;

import static dev.meridianwealth.testsupport.FixtureHttpGateway.resource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.application.port.CryptoCoinsPort;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Parser contra respostas reais da Coinbase gravadas em 2026-12-11 (amostra de produtos, com um par fora do dólar e produtos desativados). */
class CoinbaseCoinsClientTest {
    @Test void keepsOnlyOnlineDollarPairsWithNamesSortedByCode() throws IOException {
        List<CryptoCoinsPort.Coin> c = CoinbaseCoinsClient.parse(resource("/fixtures/crypto/coinbase-products.json"), resource("/fixtures/crypto/coinbase-currencies.json"));
        assertThat(c).isNotEmpty().allSatisfy(x -> {
            assertThat(x.pair()).isEqualTo(x.base() + "-USD");
            assertThat(x.name()).isNotBlank();
        });
        assertThat(c).extracting(CryptoCoinsPort.Coin::base).isSorted().doesNotHaveDuplicates();
        assertThat(c.stream().anyMatch(x -> !x.name().equals(x.base()))).as("pelo menos uma moeda com nome de verdade").isTrue();
    }

    @Test void skipsDisabledOfflineOrNonDollarProductsAndFallsBackToTheCodeAsName() throws IOException {
        String products = "[{\"id\":\"AAA-USD\",\"base_currency\":\"AAA\",\"quote_currency\":\"USD\",\"status\":\"online\",\"trading_disabled\":false},"
                + "{\"id\":\"BBB-USD\",\"base_currency\":\"BBB\",\"quote_currency\":\"USD\",\"status\":\"delisted\",\"trading_disabled\":false},"
                + "{\"id\":\"CCC-USD\",\"base_currency\":\"CCC\",\"quote_currency\":\"USD\",\"status\":\"online\",\"trading_disabled\":true},"
                + "{\"id\":\"DDD-EUR\",\"base_currency\":\"DDD\",\"quote_currency\":\"EUR\",\"status\":\"online\",\"trading_disabled\":false},"
                + "{\"id\":\"x\",\"base_currency\":\"bad code!\",\"quote_currency\":\"USD\",\"status\":\"online\",\"trading_disabled\":false}]";
        List<CryptoCoinsPort.Coin> c = CoinbaseCoinsClient.parse(products, "[{\"id\":\"BBB\",\"name\":\"Bbb Coin\"}]");
        assertThat(c).containsExactly(new CryptoCoinsPort.Coin("AAA", "AAA", "AAA-USD"));
    }

    @Test void unexpectedShapesAreRejectedAndAFailingSourceGivesEmpty() {
        assertThatThrownBy(() -> CoinbaseCoinsClient.parse("{}", "[]")).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> CoinbaseCoinsClient.parse("[]", "{}")).isInstanceOf(IOException.class);
        assertThat(new CoinbaseCoinsClient((u, h) -> { throw new IOException("fora"); }).coins()).isEmpty();
        assertThat(new CoinbaseCoinsClient((u, h) -> "[]").coins()).as("lista vazia não vale como dado").isEmpty();
    }

    @Test void ifOnlyTheNamesFailTheCoinsStillComeWithTheCodeAsName() {
        String products = "[{\"id\":\"AAA-USD\",\"base_currency\":\"AAA\",\"quote_currency\":\"USD\",\"status\":\"online\",\"trading_disabled\":false}]";
        CoinbaseCoinsClient c = new CoinbaseCoinsClient((url, h) -> {
            if (url.endsWith("/currencies")) throw new IOException("lento");
            return products;
        });
        assertThat(c.coins()).contains(List.of(new CryptoCoinsPort.Coin("AAA", "AAA", "AAA-USD")));
    }
}
