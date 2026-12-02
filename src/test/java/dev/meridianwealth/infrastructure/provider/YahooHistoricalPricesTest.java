package dev.meridianwealth.infrastructure.provider;

import static dev.meridianwealth.testsupport.FixtureHttpGateway.resource;
import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.domain.stress.StressTest.Series;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** O adaptador do stress test contra uma resposta real da Yahoo (SPY, setembro de 2008, gravada em 2026-12-01) e o mapeamento de símbolo e moeda. */
class YahooHistoricalPricesTest {
    private static YahooHistoricalPrices adapter(Map<String, String> byContains) {
        HttpGateway http = (url, headers) -> {
            for (var e : byContains.entrySet()) if (url.contains(e.getKey())) return e.getValue();
            throw new IOException("HTTP 404");
        };
        return new YahooHistoricalPrices(new YahooClient(http));
    }

    @Test void parsesTheRealResponseIntoDatedClosesInAscendingOrder() throws IOException {
        Optional<Series> s = adapter(Map.of("/chart/SPY?period1=", resource("/fixtures/yahoo/SPY-2008-09.json"))).closes("SPY", LocalDate.of(2008, 9, 1), LocalDate.of(2008, 10, 1));
        assertThat(s).isPresent();
        Series x = s.get();
        assertThat(x.dates()).hasSize(21).isSorted();
        assertThat(x.dates().get(0)).isEqualTo(LocalDate.of(2008, 9, 2));
        assertThat(x.dates().get(x.dates().size() - 1)).isEqualTo(LocalDate.of(2008, 9, 30));
        assertThat(x.closes()[0]).isBetween(127.9, 128.1);
        assertThat(x.closes()[x.closes().length - 1]).isBetween(115.9, 116.1);
        assertThat(x.dates()).as("12/9 foi uma sexta-feira com pregão").contains(LocalDate.of(2008, 9, 12));
    }

    @Test void theRequestCarriesThePeriodInUnixSecondsAndTheYahooSymbolOfTheAsset() throws IOException {
        java.util.List<String> urls = new java.util.ArrayList<>();
        HttpGateway http = (url, headers) -> { urls.add(url); return resource("/fixtures/yahoo/SPY-2008-09.json"); };
        new YahooHistoricalPrices(new YahooClient(http)).closes("PETR4", LocalDate.of(2008, 9, 1), LocalDate.of(2008, 10, 1));
        assertThat(urls).hasSize(1);
        assertThat(urls.get(0)).contains("/chart/PETR4.SA?period1=1220227200&period2=1222819200&interval=1d");
    }

    @Test void currencyAndLabelComeFromTheCatalogAndUnknownSymbolsAreEmpty() {
        YahooHistoricalPrices a = adapter(Map.of());
        assertThat(a.currency("PETR4")).contains("BRL");
        assertThat(a.currency("AAPL")).contains("USD");
        assertThat(a.label("PETR4")).get().asString().startsWith("PETR4 · ");
        assertThat(a.currency("NAO_EXISTE_XYZ")).isEmpty();
        assertThat(a.label("NAO_EXISTE_XYZ")).isEmpty();
        assertThat(a.closes("NAO_EXISTE_XYZ", LocalDate.of(2008, 9, 1), LocalDate.of(2008, 10, 1))).isEmpty();
    }

    @Test void aFailingSourceOrAnEmptyAnswerIsEmptyNotAnException() {
        assertThat(adapter(Map.of()).closes("SPY", LocalDate.of(2008, 9, 1), LocalDate.of(2008, 10, 1))).isEmpty();
        assertThat(adapter(Map.of("/chart/SPY?", "{\"chart\":{\"result\":null}}")).closes("SPY", LocalDate.of(2008, 9, 1), LocalDate.of(2008, 10, 1))).isEmpty();
    }
}
