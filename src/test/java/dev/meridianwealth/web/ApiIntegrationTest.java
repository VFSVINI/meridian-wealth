package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.infrastructure.provider.HttpGateway;
import dev.meridianwealth.testsupport.FixtureHttpGateway;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Sobe a aplicação inteira com respostas reais gravadas da Yahoo para SPY e AAPL. Os outros ativos
 * não têm fixture (HTTP 404) e precisam aparecer como "sem dado em tempo real", nunca simulados.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"meridianwealth.crypto.stream.enabled=false", "springdoc.api-docs.enabled=true"})
class ApiIntegrationTest {
    @TestConfiguration
    static class Fixtures {
        @Bean
        @Primary
        HttpGateway fixtureGateway() { return new FixtureHttpGateway(); }
    }

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private dev.meridianwealth.infrastructure.bcb.LiveBrazilRates brazilRates;

    @SuppressWarnings("unchecked")
    private Map<String, Object> tick(String symbol) {
        Map<String, Object> body = rest.getForObject("/api/overview", Map.class);
        return ((List<Map<String, Object>>) body.get("ticks")).stream()
                .filter(t -> symbol.equals(t.get("symbol"))).findFirst().orElseThrow();
    }

    @Test void compositionServesSourceDateAndExplicitGaps() {
        Map<?, ?> knri = rest.getForObject("/api/composition/knri11", Map.class);
        assertThat(knri.get("symbol")).isEqualTo("KNRI11");
        assertThat(((Map<?, ?>) knri.get("source")).get("kind")).isEqualTo("OFFICIAL");
        assertThat(knri.get("declaredAssetCount")).isEqualTo(20);
        assertThat(knri.get("listedAssetCount")).isEqualTo(17);
        List<Map<String, Object>> assets = (List<Map<String, Object>>) knri.get("assets");
        Map<String, Object> without = assets.stream().filter(a -> a.get("coordinates") == null).findFirst().orElseThrow();
        assertThat((String) without.get("noCoordinatesReason")).isNotBlank();
        Map<String, Object> with = assets.stream().filter(a -> a.get("coordinates") != null).findFirst().orElseThrow();
        assertThat((String) ((Map<?, ?>) with.get("coordinates")).get("satelliteUrl")).contains("basemap=satellite");
        assertThat((String) knri.get("attribution")).contains("OpenStreetMap");
        assertThat(knri.get("staleAfterDays")).isEqualTo(135);
        assertThat(knri.get("dataAgeDays")).isNotNull();
        assertThat(knri.get("stale")).isNotNull();
    }

    @Test void compositionGeoListsOnlyValidatedPoints() {
        Map<?, ?> geo = rest.getForObject("/api/composition/geo", Map.class);
        assertThat((List<?>) geo.get("points")).as("32 dos curados mais os fundos da CVM").hasSizeGreaterThan(400);
    }

    @Test void compositionWithoutCuratedDataIs404() {
        var response = rest.getForEntity("/api/composition/PETR4", Map.class);
        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertThat((String) response.getBody().get("error")).contains("Sem composição publicada");
    }

    @Test void reportsRadarShowsVerdictWithNumbersRuleAndCalendar() {
        Map<?, ?> petr = rest.getForObject("/api/reports/petr4", Map.class);
        assertThat(petr.get("symbol")).isEqualTo("PETR4");
        assertThat((String) petr.get("rule")).contains("limiar").contains("POSITIVO");
        assertThat((String) petr.get("disclaimer")).contains("não é recomendação");
        List<Map<String, Object>> reports = (List<Map<String, Object>>) petr.get("reports");
        Map<String, Object> q3 = reports.stream().filter(r -> "3T2026".equals(r.get("label"))).findFirst().orElseThrow();
        assertThat(q3.get("verdict")).isEqualTo("POSITIVE");
        assertThat(q3.get("verdictLabel")).isEqualTo("POSITIVO");
        List<Map<String, Object>> signals = (List<Map<String, Object>>) q3.get("signals");
        assertThat(signals).hasSize(2);
        assertThat(signals.get(0).get("thresholdPercent")).isNotNull();
        assertThat((String) signals.get(0).get("explanation")).contains("contra").contains("Limiar");
        List<Map<String, Object>> calendar = (List<Map<String, Object>>) petr.get("calendar");
        assertThat(calendar).isNotEmpty().allSatisfy(c -> assertThat((String) c.get("rule")).contains("Resolução CVM"));
        assertThat(petr.get("nextDeadline")).isNotNull();
        assertThat(petr.get("staleAfterDays")).isEqualTo(45);
        assertThat(petr.get("dataAgeDays")).isNotNull();
        assertThat(petr.get("stale")).isNotNull();
    }

    @Test void reportsSummaryListsEveryCuratedIssuer() {
        List<?> all = rest.getForObject("/api/reports", List.class);
        assertThat(all).hasSize(7);
    }

    @Test void reportsForUnsupportedAssetIs404WithAClearReason() {
        var response = rest.getForEntity("/api/reports/AAPL", Map.class);
        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertThat((String) response.getBody().get("error")).contains("Sem relatórios publicados");
    }

    private static Map<String, String> boldestAnswers() {
        return new java.util.HashMap<>(Map.of("HORIZON", "OVER_10Y", "DRAWDOWN", "BUY_MORE", "PURPOSE", "GROW", "INCOME", "LARGE_SURPLUS",
                "WEALTH_SHARE", "UNDER_30", "LIQUIDITY_RESERVE", "OVER_6M", "KNOWLEDGE", "ADVANCED"));
    }

    @Test void suitabilityQuestionnaireCitesTheLawAndTheLimitation() {
        Map<?, ?> q = rest.getForObject("/api/suitability/questionnaire", Map.class);
        assertThat((List<?>) q.get("questions")).hasSize(7);
        assertThat((String) q.get("disclaimer")).contains("não substitui a análise de um profissional habilitado");
        assertThat(q.get("maxTotalPoints")).isEqualTo(28);
        assertThat((List<?>) q.get("caps")).hasSize(4);
    }

    @Test void suitabilityEvaluatesWithCapsAndReturnsTheModelPortfolio() {
        Map<?, ?> top = rest.postForObject("/api/suitability/evaluate", Map.of("answers", boldestAnswers()), Map.class);
        assertThat(top.get("profile")).isEqualTo("AGGRESSIVE");
        assertThat(top.get("profileLabel")).isEqualTo("AGRESSIVO");
        Map<?, ?> portfolio = (Map<?, ?>) top.get("modelPortfolio");
        assertThat((List<?>) portfolio.get("targets")).hasSize(6);
        Map<String, String> shortHorizon = boldestAnswers();
        shortHorizon.put("HORIZON", "UP_TO_1Y");
        Map<?, ?> capped = rest.postForObject("/api/suitability/evaluate", Map.of("answers", shortHorizon), Map.class);
        assertThat(capped.get("scoreProfile")).isEqualTo("AGGRESSIVE");
        assertThat(capped.get("profile")).isEqualTo("CONSERVATIVE");
        assertThat((List<?>) capped.get("appliedCaps")).hasSize(1);
    }

    @Test void suitabilityIncompleteAnswersAre400() {
        Map<String, String> partial = boldestAnswers();
        partial.remove("INCOME");
        var response = rest.postForEntity("/api/suitability/evaluate", Map.of("answers", partial), Map.class);
        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat((String) response.getBody().get("error")).contains("INCOME");
    }

    @Test void modelPortfoliosListEveryProfileWithTargetsSummingToOneHundred() {
        Map<?, ?> m = rest.getForObject("/api/suitability/model-portfolios", Map.class);
        List<Map<String, Object>> list = (List<Map<String, Object>>) m.get("portfolios");
        assertThat(list).hasSize(4);
        for (Map<String, Object> p : list) {
            double sum = ((List<Map<String, Object>>) p.get("targets")).stream().mapToDouble(t -> ((Number) t.get("percent")).doubleValue()).sum();
            assertThat(sum).isEqualTo(100.0);
        }
    }

    @Test void adherenceReportsDeviationPerClassAndRejectsInvalidInput() {
        Map<String, Object> body = Map.of("profile", "MODERATE", "holdings", List.of(Map.of("type", "ACAO", "valueBrl", "700"),
                Map.of("type", "TESOURO_SELIC", "valueBrl", "300")));
        Map<?, ?> ok = rest.postForObject("/api/suitability/adherence", body, Map.class);
        assertThat((List<?>) ok.get("classes")).hasSize(6);
        assertThat(ok.get("classesOutsideBand")).isNotNull();
        assertThat((String) ok.get("disclaimer")).contains("nada aqui é recomendação");
        var index = rest.postForEntity("/api/suitability/adherence", Map.of("profile", "MODERATE",
                "holdings", List.of(Map.of("type", "INDICE", "valueBrl", "100"))), Map.class);
        assertThat(index.getStatusCode().value()).isEqualTo(400);
        var huge = rest.postForEntity("/api/suitability/adherence", "{\"profile\":\"MODERATE\",\"holdings\":[{\"type\":\"ACAO\",\"valueBrl\":1E999999999},"
                + "{\"type\":\"TESOURO_SELIC\",\"valueBrl\":1}]}", Map.class);
        assertThat(huge.getStatusCode().value()).isIn(400, 415);
        var empty = rest.postForEntity("/api/suitability/adherence", Map.of("profile", "MODERATE", "holdings", List.of()), Map.class);
        assertThat(empty.getStatusCode().value()).isEqualTo(400);
        var badType = rest.postForEntity("/api/suitability/adherence", Map.of("profile", "MODERATE",
                "holdings", List.of(Map.of("type", "NAO_EXISTE", "valueBrl", "100"))), Map.class);
        assertThat(badType.getStatusCode().is4xxClientError()).isTrue();
    }

    @Test void glossaryServesEveryEntryAndUnknownIdIs404() {
        Map<?, ?> g = rest.getForObject("/api/glossary", Map.class);
        assertThat((List<?>) g.get("entries")).hasSizeGreaterThanOrEqualTo(55);
        Map<?, ?> score = rest.getForObject("/api/glossary/score", Map.class);
        assertThat(score.get("term")).isEqualTo("Score do timing");
        assertThat((String) score.get("whenToWorry")).isNotBlank();
        var missing = rest.getForEntity("/api/glossary/nao-existe", Map.class);
        assertThat(missing.getStatusCode().value()).isEqualTo(404);
    }

    @Test void preOrderSimulationIsLabeledAsSimulationAndUsesRealVolatility() {
        Map<String, Object> body = Map.of("positions", List.of(Map.of("symbol", "SPY", "valueBrl", "6000"), Map.of("type", "TESOURO_SELIC", "valueBrl", "4000")),
                "order", Map.of("side", "BUY", "symbol", "AAPL", "valueBrl", "2000"), "profile", "MODERATE");
        Map<?, ?> r = rest.postForObject("/api/impact/pre-order", body, Map.class);
        assertThat(r.get("simulation")).isEqualTo(true);
        assertThat((String) r.get("label")).contains("não é cotação").contains("não executa ordens");
        Map<?, ?> before = (Map<?, ?>) r.get("before");
        Map<?, ?> after = (Map<?, ?>) r.get("after");
        assertThat(before.get("positions")).isEqualTo(2);
        assertThat(after.get("positions")).isEqualTo(3);
        assertThat(before.get("weightedVolatility")).as("volatilidade real do SPY").isNotNull();
        assertThat(((Number) before.get("hhi")).doubleValue()).isEqualTo(5200.0);
        assertThat((List<?>) r.get("assumptions")).isNotEmpty();
        assertThat((String) r.get("disclaimer")).contains("Nada aqui é recomendação");
        assertThat(r.get("adherenceBefore")).isNotNull();
    }

    @Test void preOrderSimulationRejectsInvalidInputWithClearErrors() {
        Map<String, Object> sellTooMuch = Map.of("positions", List.of(Map.of("symbol", "SPY", "valueBrl", "100")),
                "order", Map.of("side", "SELL", "symbol", "SPY", "valueBrl", "100.01"));
        var tooMuch = rest.postForEntity("/api/impact/pre-order", sellTooMuch, Map.class);
        assertThat(tooMuch.getStatusCode().value()).isEqualTo(400);
        assertThat((String) tooMuch.getBody().get("error")).contains("passa do valor da posição");
        Map<String, Object> unknown = Map.of("positions", List.of(), "order", Map.of("side", "BUY", "symbol", "NAOEXISTE", "valueBrl", "10"));
        assertThat((String) rest.postForEntity("/api/impact/pre-order", unknown, Map.class).getBody().get("error")).contains("fora do universo");
        Map<String, Object> index = Map.of("positions", List.of(), "order", Map.of("side", "BUY", "type", "INDICE", "valueBrl", "10"));
        assertThat(rest.postForEntity("/api/impact/pre-order", index, Map.class).getStatusCode().value()).isEqualTo(400);
        var huge = rest.postForEntity("/api/impact/pre-order", "{\"positions\":[],\"order\":{\"side\":\"BUY\",\"type\":\"ACAO\",\"valueBrl\":1E999999999}}", Map.class);
        assertThat(huge.getStatusCode().value()).isIn(400, 415);
        var noOrder = rest.postForEntity("/api/impact/pre-order", Map.of("positions", List.of()), Map.class);
        assertThat(noOrder.getStatusCode().value()).isEqualTo(400);
    }

    @Test void thesisLensTranslatesPortfolioAndStatesThatThesesAreIllustrative() {
        Map<String, Object> body = Map.of("positions", List.of(Map.of("symbol", "AAPL", "valueBrl", "6000"), Map.of("type", "TESOURO_SELIC", "valueBrl", "4000")));
        Map<?, ?> r = rest.postForObject("/api/thesis/lens", body, Map.class);
        assertThat(r.get("illustrative")).isEqualTo(true);
        assertThat((String) r.get("disclaimer")).contains("Não representam posições reais de nenhuma instituição");
        Map<?, ?> geo = (Map<?, ?>) r.get("geopolitics");
        assertThat(((Number) geo.get("unclassifiedPercent")).doubleValue()).isEqualTo(40.0);
        List<Map<String, Object>> sectors = (List<Map<String, Object>>) geo.get("sectors");
        assertThat(sectors).hasSize(1);
        assertThat(sectors.get(0).get("sector")).isEqualTo("tecnologia");
        assertThat(((Number) sectors.get(0).get("exposurePercent")).doubleValue()).isEqualTo(60.0);
        assertThat((List<?>) geo.get("assumptions")).isNotEmpty();
        assertThat((List<?>) r.get("readings")).hasSize(5);
        assertThat(r.get("macro")).isNotNull();
        Map<?, ?> catalog = rest.getForObject("/api/thesis", Map.class);
        assertThat((List<?>) catalog.get("theses")).hasSize(5);
        assertThat((String) catalog.get("disclaimer")).contains("ilustrativas");
    }

    @Test void thesisLensRejectsInvalidInputWithClearErrors() {
        assertThat(rest.postForEntity("/api/thesis/lens", Map.of("positions", List.of()), Map.class).getStatusCode().value()).isEqualTo(400);
        assertThat(rest.postForEntity("/api/thesis/lens", Map.of(), Map.class).getStatusCode().value()).isEqualTo(400);
        var unknown = rest.postForEntity("/api/thesis/lens", Map.of("positions", List.of(Map.of("symbol", "NAOEXISTE", "valueBrl", "10"))), Map.class);
        assertThat((String) unknown.getBody().get("error")).contains("fora do universo");
        var index = rest.postForEntity("/api/thesis/lens", Map.of("positions", List.of(Map.of("type", "INDICE", "valueBrl", "10"))), Map.class);
        assertThat(index.getStatusCode().value()).isEqualTo(400);
        var huge = rest.postForEntity("/api/thesis/lens", "{\"positions\":[{\"type\":\"ACAO\",\"valueBrl\":1E999999999}]}", Map.class);
        assertThat(huge.getStatusCode().value()).isIn(400, 415);
    }

    @Test void overviewShowsRealSourcesAndExplicitGaps() {
        Map<?, ?> body = rest.getForObject("/api/overview", Map.class);
        assertThat(body.get("mode")).isEqualTo("PARCIAL");
        assertThat((List<?>) body.get("ticks")).hasSize(41);

        Map<String, Object> spy = tick("SPY");
        assertThat(spy.get("status")).isEqualTo("LIVE");
        assertThat(spy.get("source")).isEqualTo("Yahoo");
        assertThat(spy.get("freshness")).isIn("DELAYED", "END_OF_DAY");
        assertThat(((Number) spy.get("quoteTime")).longValue()).isPositive();
        assertThat(spy.get("candle")).isNotNull();
        assertThat(spy.get("assessment")).isNotNull();

        Map<String, Object> petr = tick("PETR4");
        assertThat(petr.get("status")).isEqualTo("LIVE");
        assertThat(petr.get("source")).isEqualTo("brapi");

        Map<String, Object> usdbrl = tick("USDBRL");
        assertThat(usdbrl.get("source")).as("sem fixture da Yahoo, o câmbio cai no Frankfurter").isEqualTo("Frankfurter");
        assertThat(usdbrl.get("freshness")).isEqualTo("END_OF_DAY");
        assertThat(spy).containsKey("stale");

        Map<String, Object> msft = tick("MSFT");
        assertThat(msft.get("status")).isEqualTo("UNAVAILABLE");
        assertThat(msft.get("candle")).isNull();
        assertThat(msft.get("assessment")).isNull();
        assertThat(msft.get("source")).isNull();
    }

    @Test void assessmentExposesScoreSignalAndFactors() {
        ResponseEntity<Map> r = rest.getForEntity("/api/assessment/SPY", Map.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).containsKeys("score", "signal", "phase", "regime", "factors", "relStrength");
    }

    @Test void instrumentWithoutRealDataIs503AndSaysSo() {
        ResponseEntity<Map> r = rest.getForEntity("/api/assessment/MSFT", Map.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat((String) r.getBody().get("error")).contains("Sem dado em tempo real");
        assertThat(r.getBody().get("status")).isEqualTo("UNAVAILABLE");
        assertThat(rest.getForObject("/api/candles/MSFT", List.class)).isEmpty();
    }

    @Test void unknownSymbolIs404() {
        assertThat(rest.getForEntity("/api/assessment/NOPE", Map.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test void invalidLimitIs400() {
        assertThat(rest.getForEntity("/api/candles/SPY?limit=0", Map.class).getStatusCode().is4xxClientError()).isTrue();
    }

    @Test void backtestRunsOnRealHistory() {
        ResponseEntity<Map> r = rest.getForEntity("/api/backtest/AAPL?buyScore=35&sellScore=30&bars=400", Map.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).containsKeys("trades", "strategyReturn", "buyHoldReturn");
    }

    @Test void statusShowsProvidersAndPerInstrumentProvenance() {
        Map<String, Object> body = rest.getForObject("/api/status", Map.class);
        assertThat(body.get("cache")).isEqualTo("memory");
        assertThat(body).doesNotContainKeys("flow", "dataMode");
        assertThat((List<?>) body.get("providers")).isNotEmpty();
        assertThat((List<?>) body.get("instruments")).hasSize(41);
    }

    @Test void simulatedFlowEndpointNoLongerExists() {
        ResponseEntity<String> r = rest.postForEntity("/api/settings/flow?enabled=true", null, String.class);
        assertThat(r.getStatusCode().is4xxClientError()).isTrue();
    }

    @Test void marketsReportEveryExchangeWithReasonAndCalendarStatus() {
        List<Map<String, Object>> markets = rest.getForObject("/api/markets", List.class);
        assertThat(markets).extracting(m -> m.get("exchange"))
                .contains("NYSE", "B3", "XETRA", "LSE", "TSE", "HKEX", "ASX", "TADAWUL", "JSE", "GLOBAL_24H", "CRYPTO");
        assertThat(markets).allSatisfy(m -> {
            assertThat(m).containsKeys("open", "reason", "localTime", "holidaysVerified");
            assertThat((String) m.get("reason")).isNotBlank();
        });
    }

    @Test void cryptoUsesYahooHistoryBeta365AndShowsGapsForTheRest() {
        Map<String, Object> btc = tick("BTC");
        assertThat(btc.get("status")).isEqualTo("LIVE");
        assertThat(btc.get("source")).isEqualTo("Yahoo");
        assertThat(btc.get("marketOpen")).isEqualTo(true);
        assertThat(tick("SOL").get("status")).as("sem fixture da Yahoo para SOL").isEqualTo("UNAVAILABLE");

        Map<String, Object> eth = rest.getForObject("/api/assessment/ETH", Map.class);
        assertThat(eth.get("periodsPerYear")).isEqualTo(365);
        assertThat(eth.get("beta")).as("beta contra o BTC").isNotNull();
        Map<String, Object> btcAssessment = rest.getForObject("/api/assessment/BTC", Map.class);
        assertThat(btcAssessment.get("beta")).as("o BTC é o próprio benchmark").isNull();
        assertThat(rest.getForObject("/api/assessment/SPY", Map.class).get("periodsPerYear")).isEqualTo(252);
    }

    @Test void fiiTradesOnB3AndIsPricedByYahooWithItsClassFromTheTaxonomy() {
        Map<String, Object> hglg = tick("HGLG11");
        assertThat(hglg.get("status")).isEqualTo("LIVE");
        assertThat(hglg.get("source")).isEqualTo("Yahoo");
        List<Map<String, Object>> universe = rest.getForObject("/api/universe", List.class);
        Map<String, Object> inst = universe.stream().filter(u -> "HGLG11".equals(u.get("symbol"))).findFirst().orElseThrow();
        assertThat(inst.get("assetClass")).isEqualTo("FII");
        assertThat(inst.get("currency")).isEqualTo("BRL");
        assertThat(tick("KNRI11").get("status")).as("sem fixture, aparece como sem dado").isEqualTo("UNAVAILABLE");
    }

    @Test void taxonomyEndpointListsEveryTypeWithPortugueseLabels() {
        List<Map<String, Object>> types = rest.getForObject("/api/taxonomy", List.class);
        assertThat(types).hasSize(dev.meridianwealth.domain.AssetType.values().length);
        Map<String, Object> lci = types.stream().filter(t -> "LCI".equals(t.get("key"))).findFirst().orElseThrow();
        assertThat(lci.get("protection")).isEqualTo("FGC_ATE_LIMITE");
        assertThat(lci.get("protectionLabel")).isEqualTo("Garantido pelo FGC até o limite");
        assertThat(lci.get("hasMaturity")).isEqualTo(true);
        Map<String, Object> cri = types.stream().filter(t -> "CRI".equals(t.get("key"))).findFirst().orElseThrow();
        assertThat(cri.get("protection")).isEqualTo("SEM_GARANTIA_FGC");
        Map<String, Object> ntnb = types.stream().filter(t -> "TESOURO_IPCA_JUROS".equals(t.get("key"))).findFirst().orElseThrow();
        assertThat(ntnb.get("code")).isEqualTo("NTN-B");
        assertThat(ntnb.get("income")).isEqualTo("CUPOM_SEMESTRAL");
    }

    @Test void brazilRatesAreServedAsExactTextWithDateSourceAndStatus() {
        brazilRates.refresh();
        Map<String, Object> body = rest.getForObject("/api/brazil/rates", Map.class);
        List<Map<String, Object>> items = (List<Map<String, Object>>) body.get("items");
        assertThat(items).hasSize(dev.meridianwealth.domain.RateSeries.values().length);
        assertThat(body.get("notice").toString()).contains("não é recomendação financeira");

        Map<String, Object> selic = items.stream().filter(i -> "selicTarget".equals(i.get("key"))).findFirst().orElseThrow();
        assertThat(selic.get("value")).as("texto exato, sem passar por double").isEqualTo("13.75");
        assertThat(selic.get("unit")).isEqualTo("% a.a.");
        assertThat(selic.get("dateLabel")).as("série preenchida para a frente").isEqualTo("vigente em");
        assertThat(selic.get("confirmedAt")).isNotNull();
        assertThat(items.stream().filter(i -> "cdiDaily".equals(i.get("key"))).findFirst().orElseThrow().get("dateLabel"))
                .isEqualTo("referência");
        assertThat(selic.get("source")).isEqualTo("BCB/SGS 432");
        java.time.LocalDate selicDate = java.time.LocalDate.parse((String) selic.get("date"));
        assertThat(selicDate).as("nunca uma data posterior a hoje (a fixture traz até 21/11/2026)")
                .isAfterOrEqualTo("2026-11-01").isBeforeOrEqualTo(java.time.LocalDate.parse((String) body.get("today")));
        assertThat(items.stream().filter(i -> "ptaxSell".equals(i.get("key"))).findFirst().orElseThrow().get("value"))
                .isEqualTo("5.88890");
        assertThat(items.stream().filter(i -> "cdiDaily".equals(i.get("key"))).findFirst().orElseThrow().get("value"))
                .isEqualTo("0.050788");
        assertThat(items).extracting(i -> i.get("status")).as("depois do refresh nenhum indicador fica sem dado")
                .isSubsetOf("OK", "STALE").doesNotContain("UNAVAILABLE");
    }

    @Test void staticFilesAreAlwaysRevalidatedSoANewDeployNeverLeavesStaleScriptsInTheBrowser() {
        for (String path : new String[] {"/app.js", "/cockpit.js", "/app.css", "/index.html"}) {
            var r = rest.getForEntity(path, String.class);
            assertThat(r.getStatusCode()).as(path).isEqualTo(HttpStatus.OK);
            assertThat(r.getHeaders().getCacheControl()).as(path).contains("no-cache");
            assertThat(r.getHeaders().getETag() != null || r.getHeaders().getLastModified() > 0).as(path + " tem validador (Last-Modified ou ETag) para a revalidação").isTrue();
        }
    }

    @Test void openApiAndHealthAreUp() {
        assertThat(rest.getForEntity("/v3/api-docs", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rest.getForEntity("/actuator/health", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test void sparklinesServeTheLastRealClosesOfEveryAssetWithDataInOneCall() {
        @SuppressWarnings("unchecked")
        Map<String, List<Number>> sp = rest.getForObject("/api/sparklines?bars=30", Map.class);
        assertThat(sp).containsKeys("SPY", "AAPL");                       // as duas com dado real gravado nas fixtures
        assertThat(sp.get("SPY")).hasSize(30);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> ticks = (List<Map<String, Object>>) rest.getForObject("/api/overview", Map.class).get("ticks");
        for (Map<String, Object> t : ticks) {
            // só tem série quem tem candle real; quem não tem fica de fora, nunca com série inventada
            assertThat(sp.containsKey((String) t.get("symbol"))).as((String) t.get("symbol")).isEqualTo(t.get("candle") != null);
        }
        assertThat(rest.getForEntity("/api/sparklines?bars=4", String.class).getStatusCode().value()).as("limite mínimo").isEqualTo(400);
        assertThat(rest.getForEntity("/api/sparklines?bars=121", String.class).getStatusCode().value()).as("limite máximo").isEqualTo(400);
    }

    @SuppressWarnings("unchecked")
    @Test void stressTestReportsMissingHistoryAsMissingNeverAsAGuessAndRefusesBadInput() {
        var ok = rest.postForEntity("/api/stress", Map.of("positions", List.of(Map.of("symbol", "PETR4", "valueBrl", "10000"), Map.of("symbol", "NAO_EXISTE_XYZ", "valueBrl", "50"))), Map.class);
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        Map<String, Object> d = ok.getBody();
        assertThat((String) d.get("disclaimer")).contains("retrato do passado, não uma previsão");
        assertThat((List<String>) d.get("unknownSymbols")).containsExactly("NAO_EXISTE_XYZ");
        List<Map<String, Object>> scenarios = (List<Map<String, Object>>) d.get("scenarios");
        assertThat(scenarios).extracting(x -> x.get("id")).containsExactly("GFC_2008", "TAPER_2013", "JBS_2017", "COVID_2020", "JUROS_2022");
        for (Map<String, Object> sc : scenarios) {
            assertThat(((Number) sc.get("coveredPercent")).doubleValue()).as("sem fixture de série, nada entra e nada é estimado").isZero();
            Map<String, Object> pos = ((List<Map<String, Object>>) sc.get("positions")).get(0);
            assertThat(pos.get("returnPercent")).isNull();
            assertThat(pos.get("missing")).isEqualTo("sem série histórica");
            assertThat(pos.get("label")).isEqualTo("PETR4 · Petrobras PN");
            assertThat(((List<?>) sc.get("references"))).hasSize(2);
        }
        assertThat(rest.postForEntity("/api/stress", Map.of("positions", List.of()), Map.class).getStatusCode().value()).isEqualTo(400);
        assertThat(rest.postForEntity("/api/stress", Map.of("positions", List.of(Map.of("symbol", "PETR4", "valueBrl", "-1"))), Map.class).getStatusCode().value()).isEqualTo(400);
        var none = rest.postForEntity("/api/stress", Map.of("positions", List.of(Map.of("symbol", "NAO_EXISTE_XYZ", "valueBrl", "10"))), Map.class);
        assertThat(none.getStatusCode().value()).isEqualTo(400);
        assertThat((String) none.getBody().get("error")).contains("Nenhum ativo conhecido");
    }

    @SuppressWarnings("unchecked")
    @Test void sealsExposeTheVerifiableChainAndHowToCheckItAndNeverClaimTheResultWasRight() {
        Map<String, Object> d = rest.getForObject("/api/seals", Map.class);
        assertThat(d.get("genesis")).isEqualTo("0".repeat(64));
        assertThat(((Map<String, Object>) d.get("verification")).get("valid")).isEqualTo(true);
        var how = (java.util.List<String>) d.get("howToVerify");
        assertThat(how).hasSize(4);
        assertThat(String.join(" ", how)).contains("SHA-256").contains("OpenTimestamps").contains("Não prova que o resultado estava certo");
        int count = (Integer) d.get("count");
        var seals = (java.util.List<Map<String, Object>>) d.get("seals");
        if (count > 0) {
            assertThat(d.get("head")).isEqualTo(seals.get(seals.size() - 1).get("hash"));
            assertThat((String) seals.get(0).get("hash")).hasSize(64);
        } else {
            assertThat(d.get("head")).isNull();
        }
    }

    @SuppressWarnings("unchecked")
    @Test void cryptoCoinsListsTheCoinbaseDollarPairsMarksTheLiveOnesAndNeverInventsWhenTheSourceIsDown() {
        Map<String, Object> d = rest.getForObject("/api/crypto/coins?q=btc", Map.class);
        assertThat((String) d.get("notice")).contains("sem o stream em tempo real");
        var coins = (java.util.List<Map<String, Object>>) d.get("coins");
        if (Boolean.TRUE.equals(d.get("available"))) {
            assertThat(coins).anyMatch(c -> "BTC-USD".equals(c.get("symbol")) && Boolean.TRUE.equals(c.get("live")));
        } else {
            assertThat(coins).isEmpty();
        }
        assertThat(rest.getForEntity("/api/crypto/coins?limit=0", Map.class).getStatusCode().is4xxClientError()).isTrue();
    }

    @SuppressWarnings("unchecked")
    @Test void chartByRangeRejectsBadInputAndNeverInventsBarsWhenThereIsNoRealData() {
        assertThat(rest.getForEntity("/api/chart/PETR4?range=2A", Map.class).getStatusCode().value()).isEqualTo(400);
        assertThat(rest.getForEntity("/api/chart/PETR4?range=1A", Map.class).getStatusCode().value()).isIn(200, 503);
        var unknown = rest.getForEntity("/api/chart/NAOEXISTEXYZ?range=1M", Map.class);
        assertThat(unknown.getStatusCode().value()).isEqualTo(503);
        assertThat((String) unknown.getBody().get("error")).contains("Nada é estimado");
        assertThat(rest.getForEntity("/api/chart/%24%24%24?range=1M", Map.class).getStatusCode().value()).isEqualTo(400);
    }

    @SuppressWarnings("unchecked")
    @Test void browseTheCatalogPagesFiltersAndRejectsBadPaging() {
        Map<String, Object> d = rest.getForObject("/api/catalog/browse?size=20", Map.class);
        assertThat((Integer) d.get("total")).isGreaterThan(10_000);
        assertThat((java.util.List<?>) d.get("items")).hasSize(20);
        assertThat((String) d.get("notice")).contains("só o cadastro");
        Map<String, Object> etf = rest.getForObject("/api/catalog/browse?cls=ETF&exchange=B3&size=10", Map.class);
        for (Map<String, Object> i : (java.util.List<Map<String, Object>>) etf.get("items")) assertThat(i.get("assetClass")).isEqualTo("ETF");
        Map<String, Object> petr = rest.getForObject("/api/catalog/browse?q=PETR4", Map.class);
        assertThat(((java.util.List<Map<String, Object>>) petr.get("items")).stream().anyMatch(i -> "PETR4".equals(i.get("symbol")) && Boolean.TRUE.equals(i.get("tracked")))).isTrue();
        assertThat(rest.getForEntity("/api/catalog/browse?size=5", Map.class).getStatusCode().value()).isEqualTo(400);
        assertThat(rest.getForEntity("/api/catalog/browse?page=-1", Map.class).getStatusCode().value()).isEqualTo(400);
    }

    @SuppressWarnings("unchecked")
    @Test void browseTheFundsCatalogFiltersByInstitutionAndRejectsBadPaging() {
        Map<String, Object> d = rest.getForObject("/api/funds/browse?size=20", Map.class);
        assertThat((Integer) d.get("total")).isGreaterThan(10_000);
        assertThat((java.util.List<?>) d.get("items")).hasSize(20);
        assertThat((String) d.get("notice")).contains("D+1").contains("não informado");
        Map<String, Object> btg = rest.getForObject("/api/funds/browse?inst=BTG&cls={c}&size=10", Map.class, "Renda Fixa");
        assertThat((Integer) btg.get("total")).isPositive();
        for (Map<String, Object> i : (java.util.List<Map<String, Object>>) btg.get("items")) assertThat(i.get("classification")).isEqualTo("Renda Fixa");
        assertThat((String) d.get("source")).startsWith("Dados até ").contains("CVM").contains("atualização automática diária");
        assertThat((String) d.get("notice")).contains("Rentabilidade passada não garante");
        Map<String, Object> top = rest.getForObject("/api/funds/browse?sort=ret12m&size=10", Map.class);
        Map<String, Object> perf = (Map<String, Object>) ((java.util.List<Map<String, Object>>) top.get("items")).get(0).get("perf");
        assertThat(perf.get("date")).isNotNull();
        assertThat(((Map<String, Object>) perf.get("returns")).keySet()).containsExactly("1m", "3m", "6m", "12m", "ano");
        assertThat(rest.getForEntity("/api/funds/browse?sort=x", Map.class).getStatusCode().value()).isEqualTo(400);
        Map<String, Object> best = ((java.util.List<Map<String, Object>>) top.get("items")).get(0);
        assertThat(((Map<String, Object>) best.get("radar")).get("verdict")).isIn("FAVORABLE", "WATCH", "WAIT", "OUT_OF_PROFILE", "INSUFFICIENT");
        assertThat((String) top.get("disclaimer")).contains("não é ordem nem recomendação").contains("Rentabilidade passada");
        assertThat(rest.getForEntity("/api/funds/browse?sort=sharpe12m&size=10", Map.class).getStatusCode().value()).isEqualTo(200);
        assertThat(rest.getForEntity("/api/funds/browse?sort=mdd12m&size=10", Map.class).getStatusCode().value()).isEqualTo(200);
        assertThat(rest.getForEntity("/api/funds/browse?profile=NADA", Map.class).getStatusCode().value()).isEqualTo(400);
        Map<String, Object> det = rest.getForObject("/api/funds/{c}?profile=CONSERVATIVE&horizon=LONG", Map.class, best.get("cnpj"));
        assertThat(((Map<String, Object>) det.get("fund")).get("cnpj")).isEqualTo(best.get("cnpj"));
        assertThat(((Map<String, Object>) det.get("rule")).get("favorableFrom")).isEqualTo(65);
        assertThat((String) det.get("source")).startsWith("Dados até ");
        assertThat(rest.getForEntity("/api/funds/{c}", Map.class, "00000000000000").getStatusCode().value()).isEqualTo(404);
        assertThat(rest.getForEntity("/api/funds/{c}", Map.class, "abc").getStatusCode().value()).isEqualTo(400);
        assertThat(rest.getForEntity("/api/funds/browse?size=5", Map.class).getStatusCode().value()).isEqualTo(400);
        assertThat(rest.getForEntity("/api/funds/browse?page=-1", Map.class).getStatusCode().value()).isEqualTo(400);
        assertThat(rest.getForEntity("/api/funds/browse?q=" + "x".repeat(61), Map.class).getStatusCode().value()).isEqualTo(400);
    }

    @SuppressWarnings("unchecked")
    @Test void forecastGivesBandsAndCalibrationLabelledAsProjectionAndRejectsUnknownAssets() {
        var unknown = rest.getForEntity("/api/forecast/NAO_EXISTE_XYZ", Map.class);
        assertThat(unknown.getStatusCode().value()).isEqualTo(404);
        Map<String, Object> d = rest.getForObject("/api/forecast/SPY", Map.class);
        assertThat((String) d.get("disclaimer")).contains("Projeção, não promessa").contains("não é recomendação de investimento");
        assertThat(d.get("status")).isIn("READY", "INSUFFICIENT");
        var cal = (Map<String, Object>) d.get("calibration");
        var cov = (java.util.List<Map<String, Object>>) cal.get("coverage");
        assertThat(cov).extracting(c -> c.get("horizon")).containsExactly(5, 20, 60);
        assertThat(cov).allSatisfy(c -> assertThat((String) c.get("verdictText")).isNotBlank());
        if ("READY".equals(d.get("status"))) {
            var hs = (java.util.List<Map<String, Object>>) d.get("horizons");
            assertThat(hs).isNotEmpty();
            var bands = (java.util.List<Map<String, Object>>) hs.get(0).get("bands");
            assertThat(bands).extracting(b -> b.get("percentile")).containsExactly(10.0, 25.0, 50.0, 75.0, 90.0);
        } else {
            assertThat((java.util.List<?>) d.get("horizons")).isEmpty();
        }
    }

    @SuppressWarnings("unchecked")
    @Test void askTheDataRefusesAdviceSaysWhenItHasNoToolAndShowsTheQueriesItMade() {
        Map<String, Object> refused = rest.getForObject("/api/agent/ask?q={q}", Map.class, "Devo comprar PETR4 agora?");
        assertThat(refused.get("status")).isEqualTo("REFUSED");
        assertThat((java.util.List<?>) refused.get("steps")).isEmpty();
        Map<String, Object> none = rest.getForObject("/api/agent/ask?q={q}", Map.class, "Qual a capital da França?");
        assertThat(none.get("status")).isEqualTo("NO_TOOL");
        assertThat((String) none.get("message")).contains("Eu só sei consultar");
        Map<String, Object> rates = rest.getForObject("/api/agent/ask?q={q}", Map.class, "quanto está a Selic?");
        assertThat(rates.get("status")).isIn("ANSWERED", "NO_DATA");
        var steps = (java.util.List<Map<String, Object>>) rates.get("steps");
        assertThat(steps).hasSize(1);
        assertThat(steps.get(0).get("tool")).isEqualTo("juros e inflação");
        for (Map<String, Object> f : (java.util.List<Map<String, Object>>) steps.get(0).get("facts")) assertThat((String) f.get("source")).isNotBlank();
        assertThat((String) rates.get("disclaimer")).contains("não é recomendação de investimento");
        assertThat(rest.getForEntity("/api/agent/ask?q=ab", Map.class).getStatusCode().value()).isEqualTo(400);
    }

    @SuppressWarnings("unchecked")
    @Test void askTheAcademyAnswersFromTheMaterialRefusesAdviceAdmitsGapsAndRejectsBadInput() {
        Map<String, Object> ok = rest.getForObject("/api/academy/ask?q={q}", Map.class, "O que são juros compostos?");
        assertThat(ok.get("status")).isEqualTo("ANSWERED");
        var hits = (java.util.List<Map<String, Object>>) ok.get("hits");
        assertThat(hits.get(0).get("id")).isEqualTo("m1c3");
        assertThat((String) hits.get(0).get("excerpt")).isNotBlank();
        assertThat((String) ok.get("disclaimer")).contains("nada aqui é recomendação de investimento");
        Map<String, Object> refused = rest.getForObject("/api/academy/ask?q={q}", Map.class, "Devo comprar Petrobras agora?");
        assertThat(refused.get("status")).isEqualTo("REFUSED");
        assertThat((java.util.List<?>) refused.get("hits")).isEmpty();
        assertThat((String) refused.get("message")).contains("não indico");
        assertThat(rest.getForObject("/api/academy/ask?q={q}", Map.class, "Qual a capital da França?").get("status")).isEqualTo("NO_MATCH");
        assertThat(rest.getForEntity("/api/academy/ask?q=ab", Map.class).getStatusCode().value()).isEqualTo(400);
        assertThat(rest.getForEntity("/api/academy/ask", Map.class).getStatusCode().is4xxClientError()).isTrue();
    }

    @SuppressWarnings("unchecked")
    @Test void onChainAnswersReadOnlyWithNoticeAndNeverInventsWhenTheSourceIsMissing() {
        Map<String, Object> d = rest.getForObject("/api/crypto/onchain", Map.class);
        assertThat((String) d.get("notice")).contains("Somente leitura").contains("não é recomendação de investimento");
        assertThat(d.get("source")).isEqualTo("DeFiLlama");
        var missing = (java.util.List<String>) d.get("unavailable");
        if (missing.contains("stablecoins")) assertThat(d.get("stablecoins")).isNull();
        else assertThat(((Map<String, Object>) d.get("stablecoins")).get("top")).isNotNull();
        if (missing.contains("chains")) assertThat(d.get("chains")).isNull();
    }

    @SuppressWarnings("unchecked")
    @Test void engineValidationAnswersAtOnceAndEitherComputingOrWithTheThreeHorizonsAndTheDisclaimer() throws Exception {
        Map<String, Object> d = null;
        for (int i = 0; i < 100; i++) {
            d = rest.getForObject("/api/validation", Map.class);
            if ("READY".equals(d.get("status"))) break;
            assertThat(d.get("status")).isIn("COMPUTING", "UNAVAILABLE");
            Thread.sleep(100);
        }
        assertThat((String) d.get("disclaimer")).contains("Não prevê nada").contains("não é recomendação de investimento");
        assertThat((java.util.List<String>) d.get("assumptions")).hasSize(5);
        if ("READY".equals(d.get("status"))) {
            var hs = (java.util.List<Map<String, Object>>) d.get("horizons");
            assertThat(hs).extracting(h -> h.get("horizon")).containsExactly(5, 20, 60);
            assertThat(hs).allSatisfy(h -> {
                assertThat((String) h.get("verdictText")).isNotBlank();
                assertThat((java.util.List<?>) h.get("bands")).hasSize(5);
            });
        }
    }

    @SuppressWarnings("unchecked")
    @Test void opportunitiesRadarReadsTheEngineMetricsAndPublishesItsRule() {
        Map<String, Object> d = rest.getForObject("/api/opportunities?profile=MODERATE&horizon=YEAR", Map.class);
        assertThat(d.get("profile")).isEqualTo("MODERATE");
        assertThat(d.get("horizonLabel")).isEqualTo("Cerca de 1 ano");
        assertThat((String) d.get("disclaimer")).contains("Nenhum indicador sabe o que o preço fará amanhã").contains("não é ordem nem recomendação");
        Map<String, Object> rule = (Map<String, Object>) d.get("rule");
        Map<String, Integer> weights = (Map<String, Integer>) rule.get("weights");
        assertThat(weights.values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(100);
        assertThat(rule.get("volatilityCap")).isEqualTo(0.45);
        assertThat(rule.get("favorableFrom")).isEqualTo(65);
        List<Map<String, Object>> items = (List<Map<String, Object>>) d.get("items");
        assertThat(items).isNotEmpty().hasSize((Integer) d.get("count"));
        assertThat(items).extracting(i -> i.get("assetClass")).as("índice é referência e não entra").doesNotContain("Índice");
        boolean seenOut = false;
        int previous = 101;
        for (Map<String, Object> i : items) {
            boolean out = "OUT_OF_PROFILE".equals(i.get("verdict"));
            assertThat(!out || ((Number) i.get("annVol")).doubleValue() > 0.45).as(i.get("symbol") + " só sai do perfil acima do teto").isTrue();
            if (out) seenOut = true;
            else {
                assertThat(seenOut).as("fora do perfil vem ao final").isFalse();
                assertThat(((Number) i.get("score")).intValue()).isLessThanOrEqualTo(previous);
                previous = ((Number) i.get("score")).intValue();
            }
            assertThat((List<?>) i.get("factors")).hasSize(6);
        }
        Map<String, Object> cons = rest.getForObject("/api/opportunities?profile=CONSERVATIVE&horizon=SHORT", Map.class);
        assertThat(((Map<String, Object>) cons.get("rule")).get("volatilityCap")).isEqualTo(0.25);
        assertThat(((Map<String, Object>) rest.getForObject("/api/opportunities?profile=AGGRESSIVE", Map.class).get("rule")).get("volatilityCap")).as("o agressivo não tem teto").isNull();
        var bad = rest.getForEntity("/api/opportunities?profile=NOPE", Map.class);
        assertThat(bad.getStatusCode().value()).isEqualTo(400);
        assertThat((String) bad.getBody().get("error")).contains("profile");
    }

    @SuppressWarnings("unchecked")
    @Test void actuatorInfoIsPublicAndNamesTheCommitSoTheDeployWorkflowCanConfirmWhatIsLive() {
        Map<String, Object> info = rest.getForObject("/actuator/info", Map.class);
        assertThat(info.get("commit")).as("sem RENDER_GIT_COMMIT nem GIT_COMMIT o valor é 'desconhecido', nunca ausente").isNotNull();
        assertThat(((Map<String, Object>) info.get("app")).get("name")).isEqualTo("MeridianWealth");
    }

    @SuppressWarnings("unchecked")
    @Test void cryptoInsightsServeTheHourlyVolumeProfileAndTheFearGreedIndexFromRealRecordedResponses() {
        Map<String, Object> d = rest.getForObject("/api/crypto/insights", Map.class);
        Map<String, Object> hourly = (Map<String, Object>) d.get("hourly");
        assertThat(hourly.get("source")).isEqualTo("Coinbase");
        assertThat(hourly.get("zone")).isEqualTo("America/Sao_Paulo");
        assertThat(hourly.get("symbol")).isEqualTo("BTC");
        List<Map<String, Object>> hours = (List<Map<String, Object>>) hourly.get("hours");
        assertThat(hours).hasSize(24);
        assertThat(hours).allSatisfy(h -> assertThat(((Number) h.get("relative")).doubleValue()).isBetween(0.0, 1.0));
        assertThat(hours.stream().mapToDouble(h -> ((Number) h.get("relative")).doubleValue()).max().orElse(0)).as("o pico vale 100% de si mesmo").isEqualTo(1.0);
        Map<String, Object> fg = (Map<String, Object>) d.get("fearGreed");
        assertThat(fg.get("value")).isEqualTo(10);
        assertThat(fg.get("label")).isEqualTo("Medo extremo");
        assertThat(fg.get("source")).isEqualTo("alternative.me");
        assertThat((List<?>) d.get("unavailable")).isEmpty();
    }

    @SuppressWarnings("unchecked")
    @Test void brazilHistoryServesRealSeriesAsExactTextAndNeverEstimatesWhatIsMissing() {
        Map<String, Object> h = rest.getForObject("/api/brazil/history", Map.class);
        Map<String, Map<String, Object>> series = (Map<String, Map<String, Object>>) h.get("series");
        List<String> missing = (List<String>) h.get("unavailable");
        // cada série ou chegou ou está listada como indisponível: nenhuma some em silêncio (os dados gravados envelhecem; o contrato não)
        java.util.Set<String> all = new java.util.TreeSet<>(series.keySet());
        all.addAll(missing);
        assertThat(all).containsExactlyInAnyOrder("selic", "cdiAnnual", "ipca12m", "ipcaMonthly", "ptax");
        series.values().forEach(s -> {
            assertThat((String) s.get("source")).startsWith("BCB/SGS ");
            assertThat((String) s.get("lastValue")).matches("\\d+(\\.\\d+)?");           // texto exato, sem notação científica
            assertThat((List<?>) s.get("points")).isNotEmpty();
        });
        assertThat((String) h.get("notice")).contains("Banco Central").contains("não é recomendação");
        assertThat((List<?>) h.get("decisions")).isNotNull();
        assertThat((List<?>) h.get("comparison")).isNotNull();
    }
}
