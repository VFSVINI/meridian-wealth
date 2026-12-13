package dev.meridianwealth.application;

import dev.meridianwealth.application.port.FundsBrowsePort;
import java.time.LocalDate;
import java.util.List;

/** Navegar o catálogo de fundos abertos da CVM, página a página. Traz cota e rentabilidade só quando o informe diário da CVM tem cotas reais (a cota de fundo aberto é diária, D+1 ou D+2). */
public class FundsBrowseService {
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

    /** @throws IllegalArgumentException ordenação diferente de vazio e ret12m, página fora de 0 a 100 mil, tamanho fora de 10 a 100 ou texto longo demais */
    public View browse(String query, String classification, String institution, String sort, int page, int size) {
        if (page < 0 || page > MAX_PAGE) throw new IllegalArgumentException("A página deve ser de 0 a " + MAX_PAGE + ".");
        if (size < MIN_SIZE || size > MAX_SIZE) throw new IllegalArgumentException("O tamanho da página deve ser de " + MIN_SIZE + " a " + MAX_SIZE + ".");
        if (tooLong(query) || tooLong(classification) || tooLong(institution)) throw new IllegalArgumentException("Cada filtro deve ter no máximo " + MAX_QUERY + " caracteres.");
        String order = sort == null ? "" : sort.trim();
        if (!order.isEmpty() && !order.equals("ret12m")) throw new IllegalArgumentException("Ordenação desconhecida: use vazio ou ret12m.");
        FundsBrowsePort.Page p = funds.browse(query, classification, institution, order, page * size, size);
        int pages = Math.max(1, (p.total() + size - 1) / size);
        return new View(p.total(), page, pages, size, p.items(), p.classes(), p.institutions(), p.asOf());
    }

    private static boolean tooLong(String s) { return s != null && s.length() > MAX_QUERY; }
}
