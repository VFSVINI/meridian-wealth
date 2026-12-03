package dev.meridianwealth.web;

import dev.meridianwealth.application.CatalogBrowseService;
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

/** Navegar o catálogo de ativos negociados, com filtro por classe, bolsa e texto, em páginas. Só cadastro: cotação aparece quando o ativo é aberto. */
@RestController
@RequestMapping("/api/catalog/browse")
public class CatalogBrowseController {
    static final String NOTICE = "Catálogo de ativos negociados na B3 e nos EUA (Nasdaq Trader e brapi, gerado em 2026-11-25). A lista traz só o cadastro; a cotação e o sinal aparecem quando você abre o ativo.";

    public record ItemView(String symbol, String name, String assetClass, String exchange, String sector, String kind, boolean tracked) {}

    public record FacetView(String value, int count) {}

    public record BrowseView(int total, int page, int pages, int size, List<ItemView> items, List<FacetView> classes, List<FacetView> exchanges, String notice) {}

    private final CatalogBrowseService service;

    public CatalogBrowseController(CatalogBrowseService service) { this.service = service; }

    @GetMapping
    public BrowseView browse(@RequestParam(defaultValue = "") String q, @RequestParam(name = "cls", defaultValue = "") String cls, @RequestParam(defaultValue = "") String exchange,
                             @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        CatalogBrowseService.View v = service.browse(q, cls, exchange, page, size);
        return new BrowseView(v.total(), v.page(), v.pages(), v.size(), v.items().stream().map(i -> new ItemView(i.row().symbol(), i.row().name(), i.row().assetClass(), i.row().exchange(),
                i.row().sector(), i.row().kind(), i.tracked())).toList(), v.classes().stream().map(f -> new FacetView(f.value(), f.count())).toList(),
                v.exchanges().stream().map(f -> new FacetView(f.value(), f.count())).toList(), NOTICE);
    }

    @RestControllerAdvice(assignableTypes = CatalogBrowseController.class)
    static class Errors {
        @ExceptionHandler(IllegalArgumentException.class)
        @ResponseStatus(HttpStatus.BAD_REQUEST)
        Map<String, String> bad(IllegalArgumentException e) { return Map.of("error", e.getMessage()); }
    }
}
