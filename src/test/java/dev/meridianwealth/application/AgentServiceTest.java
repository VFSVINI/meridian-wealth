package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.application.MarketServiceTest.InMemoryMarketData;
import dev.meridianwealth.application.port.BacktestCache;
import dev.meridianwealth.application.port.SignalStore;
import dev.meridianwealth.domain.BrazilRates;
import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.Exchange;
import dev.meridianwealth.domain.Freshness;
import dev.meridianwealth.domain.Instrument;
import dev.meridianwealth.domain.RateObservation;
import dev.meridianwealth.domain.RateSeries;
import dev.meridianwealth.testsupport.SyntheticCandles;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AgentServiceTest {
    private MarketService market;
    private InMemoryMarketData data;
    private volatile BrazilRates rates = BrazilRates.unavailable();
    private AgentService agent;

    @BeforeEach
    void setUp() {
        data = new InMemoryMarketData();
        SignalStore store = new SignalStore() {
            @Override public void save(SignalRecord record) { }

            @Override public List<SignalRecord> recent(String symbol, int limit) { return List.of(); }
        };
        BacktestCache cache = new MarketServiceTest.CountingCache();
        market = new MarketService(data, store, cache, symbol -> Optional.empty(), new BacktestService());
        Clock clock = Clock.fixed(Instant.parse("2026-12-03T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        agent = new AgentService(market, new BrazilRatesService(() -> rates, clock));
    }

    private void withHistory(String symbol, long seed) {
        List<Candle> c = SyntheticCandles.series(seed, 300, 100, 0.25);
        data.histories.put(symbol, new HistoryResult(c, "Yahoo", c.get(c.size() - 1).time(), Freshness.DELAYED));
        market.loadHistories();
    }

    private static RateObservation obs(RateSeries s, String value, String date) {
        return new RateObservation(s, new BigDecimal(value), LocalDate.parse(date), Instant.parse("2026-12-03T12:00:00Z"));
    }

    @Test void anAssetQuestionCallsTheSignalToolAndEveryNumberCarriesItsSourceAndTime() {
        withHistory("AAPL", 7);
        AgentService.Answer a = agent.ask("Qual o sinal da AAPL?");
        assertThat(a.status()).isEqualTo(AgentService.Status.ANSWERED);
        assertThat(a.steps()).hasSize(1);
        AgentService.Step s = a.steps().get(0);
        assertThat(s.ok()).isTrue();
        assertThat(s.query()).contains("AAPL");
        assertThat(s.facts()).extracting(AgentService.Fact::label).contains("Preço", "Nota do motor (−100 a +100)", "Sinal", "Classe de risco", "RSI", "Volatilidade anualizada", "Queda máxima no histórico", "Sharpe");
        assertThat(s.facts()).allSatisfy(f -> {
            assertThat(f.value()).isNotBlank();
            assertThat(f.source()).isNotBlank();
            assertThat(f.asOf()).isNotBlank();
        });
        assertThat(s.facts().get(0).value()).startsWith("USD ");
        assertThat(s.facts().get(0).source()).contains("Yahoo").contains("~15 min");
    }

    @Test void theAssetCanBeNamedByTheFirstWordOfItsName() {
        withHistory("AAPL", 7);
        assertThat(agent.ask("como está a Apple?").steps().get(0).query()).contains("AAPL");
    }

    @Test void anAssetWithoutDataIsReportedAsNoDataNeverGuessed() {
        AgentService.Answer a = agent.ask("sinal da MSFT");
        assertThat(a.status()).isEqualTo(AgentService.Status.NO_DATA);
        assertThat(a.steps().get(0).ok()).isFalse();
        assertThat(a.steps().get(0).facts()).isEmpty();
        assertThat(a.steps().get(0).note()).contains("MSFT").contains("não informado");
    }

    @Test void ratesCarryTheirOfficialSourceAndDateAndMissingOnesSayNotInformed() {
        rates = BrazilRates.unavailable().with(RateSeries.SELIC_TARGET, obs(RateSeries.SELIC_TARGET, "13.75", "2026-12-03"), Instant.parse("2026-12-03T12:00:00Z"));
        AgentService.Answer a = agent.ask("quanto está a Selic?");
        assertThat(a.status()).isEqualTo(AgentService.Status.ANSWERED);
        AgentService.Step s = a.steps().get(0);
        AgentService.Fact selic = s.facts().get(0);
        assertThat(selic.label()).startsWith("Meta Selic");
        assertThat(selic.value()).isEqualTo("13,75 % a.a.");
        assertThat(selic.source()).isEqualTo("BCB/SGS 432");
        assertThat(selic.asOf()).isEqualTo("2026-12-03");
        AgentService.Fact missing = s.facts().get(1);
        assertThat(missing.value()).isEqualTo("não informado");
        assertThat(missing.asOf()).isNull();
        assertThat(missing.source()).isNotBlank();
    }

    @Test void whenNoRateIsAvailableTheStepFailsAndTheStatusIsNoData() {
        AgentService.Answer a = agent.ask("qual o IPCA?");
        assertThat(a.status()).isEqualTo(AgentService.Status.NO_DATA);
        assertThat(a.steps().get(0).ok()).isFalse();
        assertThat(a.steps().get(0).note()).contains("não informado");
    }

    @Test void aQuestionWithAnAssetAndARateRunsBothToolsInOrder() {
        withHistory("AAPL", 7);
        rates = BrazilRates.unavailable().with(RateSeries.CDI_ANNUAL, obs(RateSeries.CDI_ANNUAL, "13.65", "2026-12-02"), Instant.parse("2026-12-03T12:00:00Z"));
        AgentService.Answer a = agent.ask("a AAPL reage à selic?");
        assertThat(a.steps()).extracting(AgentService.Step::tool).containsExactly("sinal", "juros e inflação");
        assertThat(a.status()).isEqualTo(AgentService.Status.ANSWERED);
    }

    @Test void adviceIsRefusedWithoutCallingAnyTool() {
        withHistory("AAPL", 7);
        AgentService.Answer a = agent.ask("Devo comprar AAPL agora?");
        assertThat(a.status()).isEqualTo(AgentService.Status.REFUSED);
        assertThat(a.steps()).isEmpty();
    }

    @Test void aQuestionWithNoToolSaysSoInsteadOfImprovising() {
        AgentService.Answer a = agent.ask("Qual a capital da França?");
        assertThat(a.status()).isEqualTo(AgentService.Status.NO_TOOL);
        assertThat(a.steps()).isEmpty();
    }

    @Test void badQuestionLengthsAreRejected() {
        assertThatThrownBy(() -> agent.ask(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> agent.ask(" ab ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> agent.ask("x".repeat(AgentService.MAX_QUESTION + 1))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void theSymbolIndexSkipsAmbiguousOrShortNameWords() {
        List<Instrument> u = List.of(Instrument.of("AAA1", "Banco Alfa", Exchange.NYSE, "Ação", "x", "USD", null), Instrument.of("BBB1", "Banco Beta", Exchange.NYSE, "Ação", "x", "USD", null),
                Instrument.of("CCC1", "Gol Linhas", Exchange.NYSE, "Ação", "x", "USD", null), Instrument.of("DDD1", "Zeta Corp", Exchange.NYSE, "Ação", "x", "USD", null));
        Map<String, String> idx = AgentService.symbolIndex(u);
        assertThat(idx).containsEntry("aaa1", "AAA1").containsEntry("zeta", "DDD1");
        assertThat(idx).as("palavra de nome repetida é ambígua").doesNotContainKey("banco");
        assertThat(idx).as("palavra de nome com menos de 4 letras fica de fora").doesNotContainKey("gol");
    }
}
