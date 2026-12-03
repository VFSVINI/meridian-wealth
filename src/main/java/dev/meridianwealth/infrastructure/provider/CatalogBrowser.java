package dev.meridianwealth.infrastructure.provider;

import dev.meridianwealth.application.port.CatalogBrowsePort;
import java.util.List;
import org.springframework.stereotype.Component;

/** Navegação do catálogo estático (Nasdaq Trader e brapi, gerado em 2026-11-25): filtra e fatia em memória, sem rede e sem preço. */
@Component
public class CatalogBrowser implements CatalogBrowsePort {
    @Override
    public Page browse(String query, String assetClass, String exchange, int offset, int limit) {
        List<Catalog.Entry> all = Catalog.browse(query, assetClass, exchange);
        int from = Math.min(Math.max(offset, 0), all.size()), to = Math.min(from + Math.max(limit, 0), all.size());
        List<Row> items = all.subList(from, to).stream().map(e -> new Row(e.instrument().symbol(), e.instrument().name(), e.instrument().assetClass(), e.instrument().exchange().name(),
                e.instrument().sector(), e.kind())).toList();
        return new Page(all.size(), items, Catalog.classCounts().entrySet().stream().map(c -> new Facet(c.getKey(), c.getValue())).toList(),
                Catalog.exchangeCounts().entrySet().stream().map(c -> new Facet(c.getKey(), c.getValue())).toList());
    }
}
