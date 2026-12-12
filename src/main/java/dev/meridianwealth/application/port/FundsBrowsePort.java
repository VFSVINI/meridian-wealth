package dev.meridianwealth.application.port;

import java.util.List;

/** Porta de saída para navegar o catálogo de fundos abertos da CVM (só cadastro: CNPJ, nome, classe, público-alvo, gestor e administrador; nenhuma cota, taxa ou rentabilidade). */
public interface FundsBrowsePort {
    record Row(String cnpj, String name, String classification, String anbima, String audience, String manager, String administrator) {}

    record Facet(String value, int count) {}

    /** {@code total} é o número de fundos que passam no filtro; {@code items} é só a fatia pedida. As contagens por classe e instituição são do catálogo todo. */
    record Page(int total, List<Row> items, List<Facet> classes, List<Facet> institutions) {
        public Page {
            items = List.copyOf(items);
            classes = List.copyOf(classes);
            institutions = List.copyOf(institutions);
        }
    }

    /** @param query palavras do nome, do gestor, do administrador ou o CNPJ; @param classification classe da CVM (ex.: Renda Fixa); @param institution parte do nome do gestor ou do administrador */
    Page browse(String query, String classification, String institution, int offset, int limit);
}
