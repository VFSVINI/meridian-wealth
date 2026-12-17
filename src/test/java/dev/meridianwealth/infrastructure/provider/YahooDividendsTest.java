package dev.meridianwealth.infrastructure.provider;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.domain.income.IncomeForecast.Payout;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class YahooDividendsTest {
    @Test
    void parsesTheDividendEventsOfARealYahooResponseInDateOrder() throws IOException {
        String json = Files.readString(Path.of("src/test/resources/fixtures/yahoo/XPML11.SA-2y-glitch.json"), StandardCharsets.UTF_8);
        List<Payout> d = YahooClient.parseDividends(json);
        assertThat(d).hasSizeGreaterThan(5);
        assertThat(d.get(0).amount()).isEqualByComparingTo("0.91984");
        assertThat(d).extracting(Payout::date).isSorted();
    }

    @Test
    void responseWithoutDividendEventsIsAnEmptyListNotAnError() throws IOException {
        assertThat(YahooClient.parseDividends("{\"chart\":{\"result\":[{\"meta\":{\"exchangeTimezoneName\":\"America/Sao_Paulo\"}}]}}")).isEmpty();
    }

    @Test
    void responseWithoutResultFails() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> YahooClient.parseDividends("{\"chart\":{\"result\":null}}")).isInstanceOf(IOException.class);
    }

    @Test
    void cacheEncodingRoundTrips() {
        List<Payout> l = List.of(new Payout(LocalDate.parse("2026-01-14"), new BigDecimal("0.919840")), new Payout(LocalDate.parse("2026-02-13"), new BigDecimal("1.1")));
        assertThat(YahooDividends.decode(YahooDividends.encode(l))).isEqualTo(l);
        assertThat(YahooDividends.decode("")).isEmpty();
    }
}
