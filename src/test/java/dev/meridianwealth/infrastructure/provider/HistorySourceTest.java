package dev.meridianwealth.infrastructure.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A cadeia de fontes de histórico: ordem de tentativa e quando cada fonte se aplica. */
class HistorySourceTest {
    private static List<HistorySource> chain(boolean stooqEnabled) {
        HttpGateway gw = (url, h) -> { throw new IOException("sem rede nos testes"); };
        return HistorySource.standard(new BrapiClient(gw, ""), new YahooClient(gw), new StooqClient(gw, stooqEnabled), new FrankfurterClient(gw));
    }

    private static List<String> names(List<HistorySource> chain, String symbol) {
        Symbols sy = Universe.entry(symbol).symbols();
        return chain.stream().filter(s -> s.applies(sy)).map(HistorySource::name).toList();
    }

    @Test void theOrderOfAttemptIsBrapiYahooStooqFrankfurter() {
        assertThat(chain(true)).extracting(HistorySource::name).containsExactly("brapi", "Yahoo", "Stooq", "Frankfurter");
    }

    @Test void aBrazilianStockTriesBrapiFirstThenYahoo() {
        assertThat(names(chain(false), "PETR4")).containsExactly("brapi", "Yahoo");
    }

    @Test void aUsStockUsesYahooAndStooqOnlyWhenStooqIsEnabled() {
        assertThat(names(chain(false), "AAPL")).containsExactly("Yahoo");
        assertThat(names(chain(true), "AAPL")).containsExactly("Yahoo", "Stooq");
    }

    @Test void anExchangeRateAddsFrankfurterAfterYahoo() {
        assertThat(names(chain(false), "EURUSD")).containsExactly("Yahoo", "Frankfurter");
    }

    @Test void aCryptoCoinHasOnlyYahooHistory() {
        assertThat(names(chain(true), "BTC")).containsExactly("Yahoo");
    }

    @Test void theListIsImmutable() {
        List<HistorySource> c = chain(true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> c.add(c.get(0))).isInstanceOf(UnsupportedOperationException.class);
    }
}
