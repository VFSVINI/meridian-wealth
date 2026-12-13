package dev.meridianwealth.application.port;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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

    /**
     * Risco de 12 meses (ADR 060), em % (volatilidade e queda máxima positivas, pior mês pode ser negativo) e Sharpe puro; nulos = não informado. {@code benchmark} é o código da classe ({@code cdi},
     * {@code ibov}, {@code usd} ou {@code none}) e {@code benchmark12m} o retorno dele na mesma janela do fundo.
     */
    record Risk(BigDecimal volatility, BigDecimal maxDrawdown, BigDecimal sharpe, Integer positiveMonths, BigDecimal worstMonth, String benchmark, BigDecimal benchmark12m) {}

    /** Última cota do fundo (data, valor, patrimônio líquido em reais, cotistas), retornos por janela ({@link #WINDOWS}) e risco de 12 meses. */
    record Perf(LocalDate date, BigDecimal quota, BigDecimal netWorth, Long holders, Map<String, Ret> returns, Risk risk) {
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
     * @param sort vazio (alfabética, com o nome que casa primeiro), {@code ret12m} (maior retorno em 12 meses primeiro), {@code sharpe12m} (maior Sharpe primeiro) ou {@code mdd12m} (menor queda máxima primeiro);
     *             fundo sem a métrica vai para o fim
     */
    Page browse(String query, String classification, String institution, String sort, int offset, int limit);

    /** Igual a {@link #browse(String, String, String, String, int, int)}, só com fundos de pelo menos {@code minHolders} cotistas (0 = todos; fundo sem cota não passa quando for maior que 0). */
    default Page browse(String query, String classification, String institution, String sort, long minHolders, int offset, int limit) {
        return browse(query, classification, institution, sort, offset, limit);
    }

    /** O fundo pelo CNPJ da classe (14 dígitos), com cota e risco quando há. */
    default Optional<Row> find(String cnpj) { return Optional.empty(); }
}
