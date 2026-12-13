package dev.meridianwealth.application;

import dev.meridianwealth.application.port.FundsBrowsePort;
import dev.meridianwealth.domain.opportunity.FundRadar;
import dev.meridianwealth.domain.opportunity.OpportunityRadar.Horizon;
import dev.meridianwealth.domain.suitability.InvestorProfile;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Navegar o catálogo de fundos abertos da CVM, página a página. Traz cota e rentabilidade só quando o informe diário da CVM tem cotas reais (a cota de fundo aberto é diária, D+1 ou D+2). */
public class FundsBrowseService {
    /** Ordenações aceitas além do nome: retorno e Sharpe (maior primeiro) e queda máxima (menor primeiro) de 12 meses. */
    public static final Set<String> SORTS = Set.of("ret12m", "sharpe12m", "mdd12m");
    /** Nome do índice de cada código de benchmark gravado pelo gerador (ADR 060); {@code none} (sem benchmark) não está aqui. */
    public static final java.util.Map<String, String> BENCHMARKS = java.util.Map.of("cdi", "CDI", "ibov", "Ibovespa", "usd", "dólar (PTAX)");
    public static final int MAX_HOLDERS = 1_000_000;
    public static final int MIN_SIZE = 10, MAX_SIZE = 100, MAX_QUERY = 60;
    /** Teto da página pedida: com tamanho de até 100, o deslocamento fica abaixo de 10 milhões e nunca estoura o inteiro (o catálogo tem cerca de 12 mil fundos). */
    public static final int MAX_PAGE = 100_000;

    public record View(int total, int page, int pages, int size, List<FundsBrowsePort.Row> items, List<FundsBrowsePort.Facet> classes, List<FundsBrowsePort.Facet> institutions, LocalDate asOf) {
        public View {
            items = List.copyOf(items);
            classes = List.copyOf(classes);
            institutions = List.copyOf(institutions);
        }
    }

    private final FundsBrowsePort funds;

    public FundsBrowseService(FundsBrowsePort funds) { this.funds = funds; }

    /** @throws IllegalArgumentException ordenação desconhecida, página fora de 0 a 100 mil, tamanho fora de 10 a 100 ou texto longo demais */
    public View browse(String query, String classification, String institution, String sort, int page, int size) {
        return browse(query, classification, institution, sort, 0, page, size);
    }

    /** Igual ao anterior, só com fundos de pelo menos {@code minHolders} cotistas (0 a {@value #MAX_HOLDERS}). */
    public View browse(String query, String classification, String institution, String sort, long minHolders, int page, int size) {
        if (minHolders < 0 || minHolders > MAX_HOLDERS) throw new IllegalArgumentException("O mínimo de cotistas deve ser de 0 a " + MAX_HOLDERS + ".");
        if (page < 0 || page > MAX_PAGE) throw new IllegalArgumentException("A página deve ser de 0 a " + MAX_PAGE + ".");
        if (size < MIN_SIZE || size > MAX_SIZE) throw new IllegalArgumentException("O tamanho da página deve ser de " + MIN_SIZE + " a " + MAX_SIZE + ".");
        if (tooLong(query) || tooLong(classification) || tooLong(institution)) throw new IllegalArgumentException("Cada filtro deve ter no máximo " + MAX_QUERY + " caracteres.");
        String order = sort == null ? "" : sort.trim();
        if (!order.isEmpty() && !SORTS.contains(order)) throw new IllegalArgumentException("Ordenação desconhecida: use vazio, ret12m, sharpe12m ou mdd12m.");
        FundsBrowsePort.Page p = funds.browse(query, classification, institution, order, minHolders, page * size, size);
        int pages = Math.max(1, (p.total() + size - 1) / size);
        return new View(p.total(), page, pages, size, p.items(), p.classes(), p.institutions(), p.asOf());
    }

    /** O fundo pelo CNPJ da classe (só dígitos, 14), com cota e risco quando há; vazio se não está no catálogo. */
    public Optional<FundsBrowsePort.Row> find(String cnpj) {
        if (cnpj == null || !cnpj.matches("\\d{14}")) throw new IllegalArgumentException("O CNPJ da classe deve ter 14 dígitos.");
        return funds.find(cnpj);
    }

    /** Lê o radar de janelas do fundo para o perfil e o horizonte, das métricas de 12 meses (percentuais do arquivo viram fração). Fundo sem cota recente: tudo nulo e veredito insuficiente. */
    public static FundRadar.Reading analyze(FundsBrowsePort.Row row, InvestorProfile profile, Horizon horizon) {
        return FundRadar.read(metrics(row), profile, horizon);
    }

    static FundRadar.Metrics metrics(FundsBrowsePort.Row row) {
        FundsBrowsePort.Perf p = row.perf();
        if (p == null) return new FundRadar.Metrics(null, null, null, null, null, null, null, null, null, null);
        FundsBrowsePort.Ret r12 = p.returns().get("12m");
        FundsBrowsePort.Risk k = p.risk();
        return new FundRadar.Metrics(fraction(r12 == null ? null : r12.fund()), k == null ? null : fraction(k.benchmark12m()), k == null ? null : BENCHMARKS.get(k.benchmark()), k == null ? null : fraction(k.volatility()),
                k == null ? null : fraction(k.maxDrawdown()), k == null || k.sharpe() == null ? null : k.sharpe().doubleValue(), k == null ? null : k.positiveMonths(), k == null ? null : fraction(k.worstMonth()),
                p.netWorth() == null ? null : p.netWorth().doubleValue(), p.holders());
    }

    private static Double fraction(BigDecimal percent) { return percent == null ? null : percent.doubleValue() / 100; }

    private static boolean tooLong(String s) { return s != null && s.length() > MAX_QUERY; }
}
