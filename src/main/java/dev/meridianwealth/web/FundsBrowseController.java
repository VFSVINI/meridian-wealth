package dev.meridianwealth.web;

import dev.meridianwealth.application.FundsBrowseService;
import dev.meridianwealth.application.port.FundsBrowsePort;
import dev.meridianwealth.domain.opportunity.FundRadar;
import dev.meridianwealth.domain.opportunity.OpportunityRadar.Horizon;
import dev.meridianwealth.domain.suitability.InvestorProfile;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Navegar o catálogo de fundos abertos da CVM, com busca por nome, gestor ou administrador, filtro por classe e por instituição, ordenação por retorno em 12 meses, em páginas. Cota e rentabilidade só de cotas reais da CVM (ADR 059). */
@RestController
@RequestMapping("/api/funds")
public class FundsBrowseController {
    static final String RADAR_NOTICE = "Leitura das condições dos últimos 12 meses, com métricas de cotas reais da CVM e pesos definidos pelo produto. Rentabilidade passada não garante rentabilidade futura. "
            + "Ferramenta analítica e educacional: não é ordem nem recomendação de investimento.";
    private static final DateTimeFormatter BR = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    static final String NOTICE = "Cadastro dos fundos abertos da CVM (registro de fundos, Resolução CVM 175) e cotas do informe diário da CVM. A cota de fundo aberto é diária e a CVM a publica com 1 a 2 dias úteis de atraso (D+1 ou D+2): não há preço em tempo real. "
            + "Rentabilidade passada não garante rentabilidade futura. Retornos de cotas reais; sem cota suficiente na janela, não informado. CDI: Banco Central (SGS 12). Risco (volatilidade, queda máxima, Sharpe) e benchmark da classe: de 12 meses, só com cotas reais. Taxas: não informado nesta etapa.";

    /** Retorno do fundo, CDI do mesmo período e quanto do CDI o fundo rendeu, em %; nulo = não informado. */
    public record ReturnView(BigDecimal fund, BigDecimal cdi, BigDecimal percentOfCdi) {}

    /** Última cota (data ISO), valor, patrimônio líquido em reais, cotistas e retornos por janela (1m, 3m, 6m, 12m, ano). */
    public record PerfView(String date, BigDecimal quota, BigDecimal netWorth, Long holders, java.util.Map<String, ReturnView> returns, RiskView risk) {}

    /** Risco de 12 meses em %: volatilidade anualizada, queda máxima, Sharpe contra o CDI, meses positivos (de 12), pior mês, e o benchmark da classe com o retorno dele e o excesso do fundo sobre ele (p.p.). */
    public record RiskView(BigDecimal volatility, BigDecimal maxDrawdown, BigDecimal sharpe, Integer positiveMonths, BigDecimal worstMonth, String benchmark, BigDecimal benchmarkReturn, BigDecimal excess) {}

    public record FactorView(String key, String label, Double score, int weight) {}

    public record ReasonView(String factor, String text) {}

    /** Leitura do radar para o perfil e o horizonte: nota (nula se os dados não bastam), veredito, fatores, por que sim e por que talvez não, e o que faltou (não informado). */
    public record RadarView(Integer score, String verdict, int coverage, List<FactorView> factors, List<ReasonView> whyYes, List<ReasonView> whyNot, List<String> missing) {}

    public record RuleView(java.util.Map<String, Integer> weights, Double volatilityCap, int favorableFrom, int watchFrom, int minCoverage, List<Map<String, String>> factors) {}

    public record DetailView(FundView fund, String profile, String profileLabel, String horizon, String horizonLabel, RuleView rule, String asOf, String source, String disclaimer, String notice) {}

    public record FundView(String cnpj, String name, String classification, String anbima, String audience, String manager, String administrator, PerfView perf, RadarView radar) {}

    public record FacetView(String value, int count) {}

    public record BrowseView(int total, int page, int pages, int size, List<FundView> items, List<FacetView> classes, List<FacetView> institutions, String asOf, String source, String profile, String horizon, String disclaimer, String notice) {}

    private final FundsBrowseService service;

    public FundsBrowseController(FundsBrowseService service) { this.service = service; }

    @GetMapping("/browse")
    public BrowseView browse(@RequestParam(defaultValue = "") String q, @RequestParam(name = "cls", defaultValue = "") String cls, @RequestParam(name = "inst", defaultValue = "") String inst,
                             @RequestParam(defaultValue = "") String sort, @RequestParam(name = "holders", defaultValue = "0") long holders, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
                             @RequestParam(defaultValue = "MODERATE") InvestorProfile profile, @RequestParam(defaultValue = "YEAR") Horizon horizon) {
        FundsBrowseService.View v = service.browse(q, cls, inst, sort, holders, page, size);
        return new BrowseView(v.total(), v.page(), v.pages(), v.size(), v.items().stream().map(r -> view(r, profile, horizon)).toList(), v.classes().stream().map(f -> new FacetView(f.value(), f.count())).toList(),
                v.institutions().stream().map(f -> new FacetView(f.value(), f.count())).toList(), v.asOf() == null ? null : v.asOf().toString(), source(v.asOf()), profile.name(), horizon.name(), RADAR_NOTICE, NOTICE);
    }

    /** Um fundo pelo CNPJ da classe (14 dígitos, sem pontuação) com cota, risco, benchmark e a regra pública do radar. */
    @GetMapping("/{cnpj}")
    public ResponseEntity<DetailView> detail(@PathVariable String cnpj, @RequestParam(defaultValue = "MODERATE") InvestorProfile profile, @RequestParam(defaultValue = "YEAR") Horizon horizon) {
        return service.find(cnpj).map(r -> {
            var weights = new LinkedHashMap<String, Integer>();
            int[] w = FundRadar.weights(profile, horizon);
            for (FundRadar.Factor f : FundRadar.Factor.values()) weights.put(f.name(), w[f.ordinal()]);
            List<Map<String, String>> factors = java.util.Arrays.stream(FundRadar.Factor.values()).map(f -> Map.of("key", f.name(), "label", f.label())).toList();
            var rule = new RuleView(weights, FundRadar.volatilityCap(profile), FundRadar.FAVORABLE_FROM, FundRadar.WATCH_FROM, FundRadar.MIN_COVERAGE, factors);
            return ResponseEntity.ok(new DetailView(view(r, profile, horizon), profile.name(), profile.label(), horizon.name(), horizon.label(), rule, r.perf() == null ? null : r.perf().date().toString(), source(r.perf() == null ? null : r.perf().date()), RADAR_NOTICE, NOTICE));
        }).orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).build());
    }

    private static String source(java.time.LocalDate asOf) {
        return asOf == null ? null : "Dados até " + BR.format(asOf) + ", CVM (informe diário) e Banco Central (CDI), atualização automática diária";
    }

    private static FundView view(FundsBrowsePort.Row r, InvestorProfile profile, Horizon horizon) {
        FundsBrowsePort.Perf p = r.perf();
        PerfView pv = null;
        if (p != null) {
            var ordered = new LinkedHashMap<String, ReturnView>();
            p.returns().forEach((k, x) -> ordered.put(k, new ReturnView(x.fund(), x.cdi(), x.percentOfCdi())));
            pv = new PerfView(p.date().toString(), p.quota(), p.netWorth(), p.holders(), ordered, risk(p));
        }
        return new FundView(r.cnpj(), r.name(), r.classification(), r.anbima(), r.audience(), r.manager(), r.administrator(), pv, radar(FundsBrowseService.analyze(r, profile, horizon)));
    }

    private static RiskView risk(FundsBrowsePort.Perf p) {
        FundsBrowsePort.Risk k = p.risk();
        if (k == null) return null;
        FundsBrowsePort.Ret r12 = p.returns().get("12m");
        BigDecimal excess = r12 == null || r12.fund() == null || k.benchmark12m() == null ? null : r12.fund().subtract(k.benchmark12m());
        return new RiskView(k.volatility(), k.maxDrawdown(), k.sharpe(), k.positiveMonths(), k.worstMonth(), FundsBrowseService.BENCHMARKS.get(k.benchmark()), k.benchmark12m(), excess);
    }

    private static RadarView radar(FundRadar.Reading r) {
        List<FactorView> fv = r.factors().stream().map(f -> new FactorView(f.factor().name(), f.factor().label(), f.score() == null ? null : Math.round(f.score() * 1000) / 1000.0, f.weight())).toList();
        List<ReasonView> yes = r.reasons().stream().filter(FundRadar.Reason::positive).map(x -> new ReasonView(x.factor().name(), x.text())).toList();
        List<ReasonView> no = r.reasons().stream().filter(x -> !x.positive()).map(x -> new ReasonView(x.factor().name(), x.text())).toList();
        return new RadarView(r.score(), r.verdict().name(), r.coverage(), fv, yes, no, r.missing().stream().map(FundRadar.Factor::label).toList());
    }

    @RestControllerAdvice(assignableTypes = FundsBrowseController.class)
    static class Errors {
        @ExceptionHandler(IllegalArgumentException.class)
        @ResponseStatus(HttpStatus.BAD_REQUEST)
        Map<String, String> bad(IllegalArgumentException e) { return Map.of("error", e.getMessage()); }

        @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
        @ResponseStatus(HttpStatus.BAD_REQUEST)
        Map<String, String> badParam(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException e) {
            return Map.of("error", "Valor inválido para " + e.getName() + ": use um dos valores publicados.");
        }
    }
}
