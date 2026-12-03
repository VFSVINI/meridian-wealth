package dev.meridianwealth.application;

import dev.meridianwealth.application.port.CatalogBrowsePort;
import java.util.List;

/** Navegar o catálogo inteiro, página a página. Cada item diz se o ativo já é acompanhado pelo sistema; abrir um que não é passa a acompanhá-lo sob demanda (cotação só nesse momento). */
public class CatalogBrowseService {
    public static final int MIN_SIZE = 10, MAX_SIZE = 100, MAX_QUERY = 60;

    public record Item(CatalogBrowsePort.Row row, boolean tracked) {}

    public record View(int total, int page, int pages, int size, List<Item> items, List<CatalogBrowsePort.Facet> classes, List<CatalogBrowsePort.Facet> exchanges) {
        public View {
            items = List.copyOf(items);
            classes = List.copyOf(classes);
            exchanges = List.copyOf(exchanges);
        }
    }

    private final CatalogBrowsePort catalog;
    private final MarketService market;

    public CatalogBrowseService(CatalogBrowsePort catalog, MarketService market) {
        this.catalog = catalog;
        this.market = market;
    }

    /** @throws IllegalArgumentException página negativa, tamanho fora de 10 a 100 ou texto longo demais */
    public View browse(String query, String assetClass, String exchange, int page, int size) {
        if (page < 0) throw new IllegalArgumentException("A página não pode ser negativa.");
        if (size < MIN_SIZE || size > MAX_SIZE) throw new IllegalArgumentException("O tamanho da página deve ser de " + MIN_SIZE + " a " + MAX_SIZE + ".");
        if (query != null && query.length() > MAX_QUERY) throw new IllegalArgumentException("A busca deve ter no máximo " + MAX_QUERY + " caracteres.");
        CatalogBrowsePort.Page p = catalog.browse(query, assetClass, exchange, page * size, size);
        int pages = Math.max(1, (p.total() + size - 1) / size);
        return new View(p.total(), page, pages, size, p.items().stream().map(r -> new Item(r, market.isTracked(r.symbol()))).toList(), p.classes(), p.exchanges());
    }
}
