package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.application.port.DividendHistoryPort;
import dev.meridianwealth.domain.income.IncomeForecast.Payout;
import dev.meridianwealth.infrastructure.provider.HttpGateway;
import dev.meridianwealth.testsupport.FixtureHttpGateway;
import dev.meridianwealth.testsupport.Http;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Proventos pela API inteira, com um histórico de dividendos controlado: simulação por quantidade, ativo sem dado e entradas inválidas. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"meridianwealth.crypto.stream.enabled=false", "meridianwealth.rate-limit.api-per-minute=100000"})
class IncomeApiIntegrationTest {
    @TestConfiguration
    static class Fixtures {
        @Bean
        @Primary
        HttpGateway fixtureGateway() { return new FixtureHttpGateway(); }

        @Bean
        @Primary
        DividendHistoryPort dividends() {
            return symbol -> {
                if (!"HGLG11".equals(symbol)) return "PETR4".equals(symbol) ? Optional.of(List.of()) : Optional.empty();
                List<Payout> l = new ArrayList<>();
                for (int i = 12; i >= 1; i--) l.add(new Payout(LocalDate.now().minusMonths(i).plusDays(1), new BigDecimal("1.10")));
                return Optional.of(l);
            };
        }
    }

    @Value("${local.server.port}")
    private int port;

    @Test
    void simulationMultipliesThePerShareHistoryByTheQuantity() {
        Http.Reply r = new Http(port).get("/api/income/HGLG11?quantity=100");
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.body()).contains("\"hasData\":true").contains("\"frequency\":\"mensal\"").contains("\"paymentsLast12\":12").contains("\"perUnit12\":13.2").contains("\"currency\":\"BRL\"");
        assertThat(r.body()).contains("\"months\":12").contains("\"central\":1320.00");
    }

    @Test
    void assetWithoutPayoutsOrWithoutSourceIsSaidSoAndNeverZeroed() {
        Http http = new Http(port);
        Http.Reply none = http.get("/api/income/PETR4?quantity=10");
        assertThat(none.status()).isEqualTo(200);
        assertThat(none.body()).contains("\"hasData\":false").contains("Nenhum provento pago nos últimos 12 meses").contains("\"annualBrl\":null").doesNotContain("\"central\"");
        assertThat(http.get("/api/income/VALE3?quantity=10").body()).contains("\"hasData\":false").contains("Sem fonte de proventos");
    }

    @Test
    void invalidQuantityAndUnknownAssetAreRejectedAndTheUserRouteNeedsLogin() {
        Http http = new Http(port);
        assertThat(http.get("/api/income/HGLG11?quantity=0").status()).isEqualTo(400);
        assertThat(http.get("/api/income/HGLG11?quantity=-5").status()).isEqualTo(400);
        assertThat(http.get("/api/income/ZZZZ99?quantity=1").status()).isEqualTo(404);
        assertThat(http.get("/api/me/income").status()).isEqualTo(401);
    }
}
