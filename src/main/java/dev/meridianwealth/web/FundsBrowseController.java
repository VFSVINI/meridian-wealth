package dev.meridianwealth.web;

import dev.meridianwealth.application.FundsBrowseService;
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

/** Navegar o catálogo de fundos abertos da CVM, com busca por nome, gestor ou administrador, filtro por classe e por instituição, em páginas. Só cadastro. */
@RestController
@RequestMapping("/api/funds/browse")
public class FundsBrowseController {
    static final String NOTICE = "Cadastro dos fundos abertos da CVM (registro de fundos, regime da Resolução CVM 175, gerado em 2026-12-12). A cota de fundo aberto é diária e a CVM a publica com 1 a 2 dias úteis de atraso (D+1 ou D+2): não há preço em tempo real. Taxas e rentabilidade: não informado nesta etapa.";

    public record FundView(String cnpj, String name, String classification, String anbima, String audience, String manager, String administrator) {}

    public record FacetView(String value, int count) {}

    public record BrowseView(int total, int page, int pages, int size, List<FundView> items, List<FacetView> classes, List<FacetView> institutions, String notice) {}

    private final FundsBrowseService service;

    public FundsBrowseController(FundsBrowseService service) { this.service = service; }

    @GetMapping
    public BrowseView browse(@RequestParam(defaultValue = "") String q, @RequestParam(name = "cls", defaultValue = "") String cls, @RequestParam(name = "inst", defaultValue = "") String inst,
                             @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        FundsBrowseService.View v = service.browse(q, cls, inst, page, size);
        return new BrowseView(v.total(), v.page(), v.pages(), v.size(), v.items().stream().map(r -> new FundView(r.cnpj(), r.name(), r.classification(), r.anbima(), r.audience(), r.manager(), r.administrator())).toList(),
                v.classes().stream().map(f -> new FacetView(f.value(), f.count())).toList(), v.institutions().stream().map(f -> new FacetView(f.value(), f.count())).toList(), NOTICE);
    }

    @RestControllerAdvice(assignableTypes = FundsBrowseController.class)
    static class Errors {
        @ExceptionHandler(IllegalArgumentException.class)
        @ResponseStatus(HttpStatus.BAD_REQUEST)
        Map<String, String> bad(IllegalArgumentException e) { return Map.of("error", e.getMessage()); }
    }
}
