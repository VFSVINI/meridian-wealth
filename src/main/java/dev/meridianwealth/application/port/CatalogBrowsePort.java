package dev.meridianwealth.application.port;

import java.util.List;

/** Porta de saída para navegar o catálogo de ativos negociados (só cadastro: símbolo, nome, classe, bolsa, setor e tipo; nenhum preço). */
public interface CatalogBrowsePort {
    record Row(String symbol, String name, String assetClass, String exchange, String sector, String kind) {}

    record Facet(String value, int count) {}

    /** {@code total} é o número de ativos que passam no filtro; {@code items} é só a fatia pedida. As contagens por classe e bolsa são do catálogo todo. */
    record Page(int total, List<Row> items, List<Facet> classes, List<Facet> exchanges) {
        public Page {
            items = List.copyOf(items);
            classes = List.copyOf(classes);
            exchanges = List.copyOf(exchanges);
        }
    }

    Page browse(String query, String assetClass, String exchange, int offset, int limit);
}
