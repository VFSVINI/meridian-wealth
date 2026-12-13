package dev.meridianwealth.web;

import dev.meridianwealth.application.FundsBrowseService;
import dev.meridianwealth.application.port.FundsBrowsePort;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Navegar o catálogo de fundos abertos da CVM, com busca por nome, gestor ou administrador, filtro por classe e por instituição, ordenação por retorno em 12 meses, em páginas. Cota e rentabilidade só de cotas reais da CVM (ADR 059). */
@RestController
@RequestMapping("/api/funds/browse")
public class FundsBrowseController {
    private static final DateTimeFormatter BR = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    static final String NOTICE = "Cadastro dos fundos abertos da CVM (registro de fundos, Resolução CVM 175) e cotas do informe diário da CVM. A cota de fundo aberto é diária e a CVM a publica com 1 a 2 dias úteis de atraso (D+1 ou D+2): não há preço em tempo real. "
            + "Rentabilidade passada não garante rentabilidade futura. Retornos de cotas reais; sem cota suficiente na janela, não informado. CDI: Banco Central (SGS 12). Taxas: não informado nesta etapa.";

    /** Retorno do fundo, CDI do mesmo período e quanto do CDI o fundo rendeu, em %; nulo = não informado. */
    public record ReturnView(BigDecimal fund, BigDecimal cdi, BigDecimal percentOfCdi) {}

    /** Última cota (data ISO), valor, patrimônio líquido em reais, cotistas e retornos por janela (1m, 3m, 6m, 12m, ano). */
    public record PerfView(String date, BigDecimal quota, BigDecimal netWorth, Long holders, java.util.Map<String, ReturnView> returns) {}

    public record FundView(String cnpj, String name, String classification, String anbima, String audience, String manager, String administrator, PerfView perf) {}

    public record FacetView(String value, int count) {}

    public record BrowseView(int total, int page, int pages, int size, List<FundView> items, List<FacetView> classes, List<FacetView> institutions, String asOf, String source, String notice) {}

    private final FundsBrowseService service;

    public FundsBrowseController(FundsBrowseService service) { this.service = service; }

    @GetMapping
    public BrowseView browse(@RequestParam(defaultValue = "") String q, @RequestParam(name = "cls", defaultValue = "") String cls, @RequestParam(name = "inst", defaultValue = "") String inst,
                             @RequestParam(defaultValue = "") String sort, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        FundsBrowseService.View v = service.browse(q, cls, inst, sort, page, size);
        return new BrowseView(v.total(), v.page(), v.pages(), v.size(), v.items().stream().map(FundsBrowseController::view).toList(),
                v.classes().stream().map(f -> new FacetView(f.value(), f.count())).toList(), v.institutions().stream().map(f -> new FacetView(f.value(), f.count())).toList(),
                v.asOf() == null ? null : v.asOf().toString(), v.asOf() == null ? null : "Dados até " + BR.format(v.asOf()) + ", CVM (informe diário) e Banco Central (CDI), atualização manual", NOTICE);
    }

    private static FundView view(FundsBrowsePort.Row r) {
        FundsBrowsePort.Perf p = r.perf();
        PerfView pv = null;
        if (p != null) {
            var ordered = new LinkedHashMap<String, ReturnView>();
            p.returns().forEach((k, x) -> ordered.put(k, new ReturnView(x.fund(), x.cdi(), x.percentOfCdi())));
            pv = new PerfView(p.date().toString(), p.quota(), p.netWorth(), p.holders(), ordered);
        }
        return new FundView(r.cnpj(), r.name(), r.classification(), r.anbima(), r.audience(), r.manager(), r.administrator(), pv);
    }

    @RestControllerAdvice(assignableTypes = FundsBrowseController.class)
    static class Errors {
        @ExceptionHandler(IllegalArgumentException.class)
        @ResponseStatus(HttpStatus.BAD_REQUEST)
        Map<String, String> bad(IllegalArgumentException e) { return Map.of("error", e.getMessage()); }
    }
}
