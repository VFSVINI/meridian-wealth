package dev.meridianwealth.application.port;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Porta de saída para navegar o catálogo de fundos abertos da CVM: cadastro (CNPJ, nome, classe, público-alvo, gestor e administrador) e, quando o informe diário traz,
 * cota, patrimônio e rentabilidade já calculadas de cotas reais. Sem cota suficiente, o campo é nulo (a tela diz "não informado"), nunca zero.
 */
public interface FundsBrowsePort {
    /** Janelas de rentabilidade, na ordem do arquivo. */
    List<String> WINDOWS = List.of("1m", "3m", "6m", "12m", "ano");

    /** Retorno do fundo e CDI acumulado no mesmo período, em % (ambos nulos quando a janela não tem cotas reais). */
    record Ret(BigDecimal fund, BigDecimal cdi) {
        /** Quanto do CDI o fundo rendeu, em %: só quando os dois existem e o CDI é positivo. */
        public BigDecimal percentOfCdi() {
            return fund == null || cdi == null || cdi.signum() <= 0 ? null : fund.multiply(BigDecimal.valueOf(100)).divide(cdi, 1, RoundingMode.HALF_UP);
        }
    }

    /** Última cota do fundo (data, valor, patrimônio líquido em reais, cotistas) e retornos por janela ({@link #WINDOWS}). */
    record Perf(LocalDate date, BigDecimal quota, BigDecimal netWorth, Long holders, Map<String, Ret> returns) {
        public Perf {
            returns = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(returns));
        }
    }

    record Row(String cnpj, String name, String classification, String anbima, String audience, String manager, String administrator, Perf perf) {
        public Row(String cnpj, String name, String classification, String anbima, String audience, String manager, String administrator) {
            this(cnpj, name, classification, anbima, audience, manager, administrator, null);
        }
    }

    record Facet(String value, int count) {}

    /** {@code total} é o número de fundos que passam no filtro; {@code items} é só a fatia pedida. As contagens por classe e instituição são do catálogo todo. {@code asOf} é a última data completa do informe (nula se o arquivo de retornos não existe). */
    record Page(int total, List<Row> items, List<Facet> classes, List<Facet> institutions, LocalDate asOf) {
        public Page {
            items = List.copyOf(items);
            classes = List.copyOf(classes);
            institutions = List.copyOf(institutions);
        }

        public Page(int total, List<Row> items, List<Facet> classes, List<Facet> institutions) {
            this(total, items, classes, institutions, null);
        }
    }

    /**
     * @param query palavras do nome, do gestor, do administrador ou o CNPJ; @param classification classe da CVM (ex.: Renda Fixa); @param institution parte do nome do gestor ou do administrador;
     * @param sort vazio (alfabética, com o nome que casa primeiro) ou {@code ret12m} (maior retorno em 12 meses primeiro; fundo sem retorno vai para o fim)
     */
    Page browse(String query, String classification, String institution, String sort, int offset, int limit);
}
