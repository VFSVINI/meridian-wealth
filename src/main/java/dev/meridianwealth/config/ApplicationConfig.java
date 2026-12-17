package dev.meridianwealth.config;

import dev.meridianwealth.application.BacktestService;
import dev.meridianwealth.application.BrazilHistoryService;
import dev.meridianwealth.application.BrazilRatesService;
import dev.meridianwealth.application.CompositionService;
import dev.meridianwealth.application.AcademyService;
import dev.meridianwealth.application.AgentService;
import dev.meridianwealth.application.ChartRangeService;
import dev.meridianwealth.application.CryptoCoinsService;
import dev.meridianwealth.application.port.CryptoCoinsPort;
import dev.meridianwealth.application.port.RangeChartPort;
import dev.meridianwealth.application.CatalogBrowseService;
import dev.meridianwealth.application.port.CatalogBrowsePort;
import dev.meridianwealth.application.FundsBrowseService;
import dev.meridianwealth.application.port.FundsBrowsePort;
import dev.meridianwealth.application.ForecastService;
import dev.meridianwealth.application.CryptoInsightsService;
import dev.meridianwealth.application.port.CorpusPort;
import dev.meridianwealth.application.OnChainService;
import dev.meridianwealth.application.SealService;
import dev.meridianwealth.application.port.SealStore;
import dev.meridianwealth.application.port.OnChainPort;
import dev.meridianwealth.application.port.CryptoInsightsPort;
import dev.meridianwealth.application.ReportsService;
import dev.meridianwealth.application.port.ReportsPort;
import dev.meridianwealth.application.port.CompositionPort;
import dev.meridianwealth.application.MarketService;
import dev.meridianwealth.application.OpportunityService;
import dev.meridianwealth.application.MarketHistories;
import dev.meridianwealth.domain.TimingEngine;
import dev.meridianwealth.application.StressService;
import dev.meridianwealth.application.ValidationService;
import dev.meridianwealth.application.port.HistoricalPricePort;
import dev.meridianwealth.application.OrderImpactService;
import dev.meridianwealth.application.ThesisService;
import dev.meridianwealth.application.StatusService;
import dev.meridianwealth.application.StreamService;
import dev.meridianwealth.application.port.BacktestCache;
import dev.meridianwealth.application.port.BrazilHistoryPort;
import dev.meridianwealth.application.port.BrazilRatesPort;
import dev.meridianwealth.application.port.CacheStore;
import dev.meridianwealth.application.port.FundamentalsPort;
import dev.meridianwealth.application.port.MarketDataPort;
import dev.meridianwealth.application.port.EventPublisher;
import dev.meridianwealth.application.port.FxHistoryPort;
import dev.meridianwealth.application.auth.AuthService;
import dev.meridianwealth.application.port.PortfolioLedger;
import dev.meridianwealth.application.port.PositionStore;
import dev.meridianwealth.application.port.ProviderStatusSource;
import dev.meridianwealth.application.port.RefreshTokenStore;
import dev.meridianwealth.application.port.UserStore;
import dev.meridianwealth.application.portfolio.PortfolioService;
import dev.meridianwealth.application.privacy.DataSubjectService;
import dev.meridianwealth.application.risk.CorrelationService;
import dev.meridianwealth.application.risk.MonteCarloService;
import dev.meridianwealth.application.port.SignalStore;
import dev.meridianwealth.application.port.TickSink;
import dev.meridianwealth.infrastructure.events.InProcessEventBus;
import dev.meridianwealth.infrastructure.events.PortfolioEventMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Composição na borda (ADR 001): os casos de uso da camada {@code application} são POJOs e só
 * aqui são ligados às portas implementadas pelos adaptadores de {@code infrastructure} e {@code web}.
 */
@Configuration
public class ApplicationConfig {
    @Bean
    BacktestService backtestService() { return new BacktestService(); }

    @Bean(initMethod = "loadHistories")
    MarketService marketService(MarketDataPort data, SignalStore signals, BacktestCache backtestCache,
                                FundamentalsPort fundamentals, BacktestService backtests) {
        return new MarketService(data, signals, backtestCache, fundamentals, backtests);
    }

    @Bean
    StreamService streamService(MarketService market, List<TickSink> sinks) {
        return new StreamService(market, sinks);
    }

    /** Relógio de Brasília: define o "hoje" da regra de defasagem dos indicadores oficiais. */
    @Bean
    Clock brasiliaClock() { return Clock.system(ZoneId.of("America/Sao_Paulo")); }

    @Bean
    BrazilRatesService brazilRatesService(BrazilRatesPort rates, Clock brasiliaClock) {
        return new BrazilRatesService(rates, brasiliaClock);
    }

    @Bean
    BrazilHistoryService brazilHistoryService(BrazilHistoryPort history, Clock brasiliaClock) {
        return new BrazilHistoryService(history, brasiliaClock);
    }

    @Bean
    CryptoInsightsService cryptoInsightsService(CryptoInsightsPort port, Clock brasiliaClock) {
        return new CryptoInsightsService(port, brasiliaClock);
    }

    @Bean
    AcademyService academyService(CorpusPort corpus) {
        return new AcademyService(corpus);
    }

    @Bean
    AgentService agentService(MarketService market, BrazilRatesService rates) {
        return new AgentService(market, rates);
    }

    @Bean
    ForecastService forecastService(MarketService market, Clock brasiliaClock) {
        return new ForecastService(market, new MarketHistories(market), brasiliaClock);
    }

    @Bean
    CatalogBrowseService catalogBrowseService(CatalogBrowsePort catalog, MarketService market) {
        return new CatalogBrowseService(catalog, market);
    }

    @Bean
    FundsBrowseService fundsBrowseService(FundsBrowsePort funds) {
        return new FundsBrowseService(funds);
    }

    @Bean
    ChartRangeService chartRangeService(RangeChartPort port, Clock brasiliaClock) {
        return new ChartRangeService(port, brasiliaClock);
    }

    @Bean
    CryptoCoinsService cryptoCoinsService(CryptoCoinsPort port, Clock brasiliaClock) {
        return new CryptoCoinsService(port, brasiliaClock);
    }

    @Bean
    OnChainService onChainService(OnChainPort port, Clock brasiliaClock) {
        return new OnChainService(port, brasiliaClock);
    }

    @Bean
    CompositionService compositionService(CompositionPort composition, Clock brasiliaClock) {
        return new CompositionService(composition, brasiliaClock);
    }

    @Bean
    ReportsService reportsService(ReportsPort reports, Clock brasiliaClock) { return new ReportsService(reports, brasiliaClock); }

    @Bean
    OrderImpactService orderImpactService(MarketService market) { return new OrderImpactService(market); }

    @Bean
    StressService stressService(HistoricalPricePort prices, Clock brasiliaClock) { return new StressService(prices, brasiliaClock); }

    @Bean
    ValidationService validationService(MarketService market, Clock brasiliaClock, SealService seals) {
        return new ValidationService(new MarketHistories(market), new TimingEngine(), brasiliaClock, r -> seals.seal(SealService.VALIDATION, ValidationService.canonical(r)));
    }

    @Bean
    SealService sealService(SealStore store, Clock brasiliaClock) { return new SealService(store, brasiliaClock); }

    @Bean
    OpportunityService opportunityService(MarketService market) { return new OpportunityService(market); }

    @Bean
    ThesisService thesisService(MarketService market) { return new ThesisService(market); }

    @Bean
    InProcessEventBus eventBus(MeterRegistry metrics) {
        InProcessEventBus bus = new InProcessEventBus();
        bus.subscribe(new PortfolioEventMetrics(metrics));
        return bus;
    }

    @Bean
    PortfolioService portfolioService(PositionStore positions, PortfolioLedger ledger, MarketService market, BrazilRatesService rates, FxHistoryPort fxHistory,
                                      EventPublisher events, Clock brasiliaClock) {
        return new PortfolioService(positions, ledger, market, rates, fxHistory, events, brasiliaClock);
    }

    @Bean
    dev.meridianwealth.application.portfolio.IncomeService incomeService(PortfolioService portfolio, MarketService market, dev.meridianwealth.application.port.DividendHistoryPort dividends,
                                                               Clock brasiliaClock) {
        return new dev.meridianwealth.application.portfolio.IncomeService(portfolio, market, dividends, brasiliaClock);
    }

    @Bean
    MonteCarloService.PortfolioSource riskPortfolioSource(PortfolioService portfolio, MarketService market) {
        return who -> portfolio.list(who).lines().stream().map(l -> new MonteCarloService.Holding(l.assetKey(), l.valuation().position().asset().label(), l.symbol(),
                l.valuation().position().currency().name(), l.valuation().currentValueBrl(), l.type().category().name(), l.type().category().label(), riskOf(market, l.symbol()))).toList();
    }

    /** Faixa de risco do motor para o ativo, ou {@code null} sem dado suficiente (a tela chama de "sem classificação"). */
    private static String riskOf(MarketService market, String symbol) {
        if (symbol == null) return null;
        try {
            return market.assessment(symbol).risk().name();
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Bean
    MonteCarloService monteCarloService(MonteCarloService.PortfolioSource source, MarketService market) { return new MonteCarloService(source, market::candles); }

    @Bean
    CorrelationService correlationService(MonteCarloService.PortfolioSource source, MarketService market) { return new CorrelationService(source, market::candles); }

    @Bean
    DataSubjectService dataSubjectService(AuthService auth, UserStore users, RefreshTokenStore refreshTokens, PositionStore positions, PortfolioLedger ledger,
                                          Clock brasiliaClock) {
        return new DataSubjectService(auth, users, refreshTokens, positions, ledger, brasiliaClock);
    }

    @Bean
    StatusService statusService(CacheStore cache, StreamService stream, List<ProviderStatusSource> providers,
                                MarketService market,
                                @Value("${meridianwealth.persistence.enabled:false}") boolean persistence) {
        return new StatusService(cache, persistence, stream, providers, market);
    }
}
