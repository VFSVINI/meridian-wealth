package dev.meridianwealth.infrastructure.provider;

import dev.meridianwealth.application.port.FundsBrowsePort;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Catálogo dos fundos abertos da CVM (ADR 058, gerado por {@code scripts/build-funds.py} do registro de fundos da CVM): filtra e fatia em memória,
 * sem rede na consulta. Parte do retrato empacotado no jar e o {@link FundsRefresher} o troca pelo mais novo publicado pelo robô (ADR 061). Junta o cadastro com {@code fund-returns.tsv} (ADR 059, gerado por {@code scripts/build-fund-returns.py} do informe diário da CVM e do CDI do BCB): cota, patrimônio e retornos
 * de cotas reais. Fundo sem linha no arquivo, ou janela sem cota suficiente, fica sem o dado ("não informado"). Guarda só o texto da linha de cada fundo e a lê quando a página o pede, para poupar memória.
 */
@Component
public class FundsBrowser implements FundsBrowsePort {
    record Fund(Row row, String folded, String name, String people, String perf, double[] keys) {}

    /** O catálogo inteiro de uma vez: troca-se o retrato todo (nunca pedaço), para a leitura nunca ver arquivos de datas diferentes. */
    record Snapshot(List<Fund> funds, List<Facet> classes, List<Facet> institutions, LocalDate asOf) {}

    /** Instituições mais procuradas: o texto é o rótulo da tela e a palavra buscada no gestor ou no administrador (início de palavra, sem acento). */
    private static final List<String> INSTITUTIONS = List.of("BTG", "Itaú", "Bradesco", "Safra", "Santander", "Caixa", "Banco do Brasil", "XP", "Genial", "Sicredi", "Vinci");
    private static final String RESOURCE = "/catalog/funds.tsv";
    private static final String RETURNS = "/catalog/fund-returns.tsv";
    private static final Pattern AS_OF = Pattern.compile("Ultima data completa do informe: (\\d{4}-\\d{2}-\\d{2})");
    private static final int RET12M = 5 + 2 * WINDOWS.indexOf("12m"), RISK0 = 5 + 2 * WINDOWS.size();

    private volatile Snapshot current = bundled();

    /** O retrato empacotado no jar (a foto da última geração manual), que vale até o atualizador trazer um mais novo. */
    private static Snapshot bundled() {
        return parse(resource(RESOURCE, true), resource(RETURNS, false));
    }

    private static String resource(String name, boolean required) {
        try (InputStream in = FundsBrowser.class.getResourceAsStream(name)) {
            if (in == null) {
                if (required) throw new IllegalStateException("Catálogo de fundos ausente: " + name);
                return "";
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Interpreta o texto do cadastro e o dos retornos e monta o retrato (a data completa do informe vem do cabeçalho dos retornos).
     *
     * @throws IllegalArgumentException linha inválida, para o atualizador manter o retrato anterior
     */
    static Snapshot parse(String fundsText, String returnsText) {
        Map<String, String> returns = new LinkedHashMap<>();
        LocalDate asOf = null;
        for (String line : returnsText.split("\\R")) {
            if (line.startsWith("#")) {
                Matcher m = AS_OF.matcher(line);
                if (m.find()) asOf = LocalDate.parse(m.group(1));
            } else if (!line.isBlank()) {
                int tab = line.indexOf('\t');
                if (tab < 0) throw new IllegalArgumentException("Linha inválida nos retornos dos fundos: " + line);
                returns.put(line.substring(0, tab), line);
            }
        }
        List<Fund> out = new ArrayList<>(12_500);
        for (String line : fundsText.split("\\R")) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] f = line.split("\t", -1);
            if (f.length != 7) throw new IllegalArgumentException("Linha inválida no catálogo de fundos: " + line);
            String perf = returns.get(f[0]);
            if (perf != null) parse(perf);  // valida o formato agora, não quando a página pedir
            out.add(new Fund(new Row(f[0], f[1], f[2], f[3], f[4], f[5], f[6]), fold(f[0] + " " + f[1]), fold(f[1]), " " + fold(f[5]) + " | " + fold(f[6]), perf, sortKeys(perf)));
        }
        List<Fund> funds = List.copyOf(out);
        return new Snapshot(funds, classCounts(funds), INSTITUTIONS.stream().map(i -> new Facet(i, (int) funds.stream().filter(f -> matchesInstitution(f, i)).count())).toList(), asOf);
    }

    /** Troca o retrato todo de uma vez. */
    void replace(Snapshot next) { current = next; }

    Snapshot snapshot() { return current; }

    /** Chaves de ordenação: retorno em 12 meses, Sharpe e queda máxima (NaN = não informado). */
    private static double[] sortKeys(String perf) {
        if (perf == null) return new double[] {Double.NaN, Double.NaN, Double.NaN, Double.NaN};
        String[] f = perf.split("\t", -1);
        return new double[] {key(f[RET12M]), key(f[RISK0 + 2]), key(f[RISK0 + 1]), key(f[4])};
    }

    private static double key(String v) { return v.isEmpty() ? Double.NaN : Double.parseDouble(v); }

    private static BigDecimal num(String s) { return s.isEmpty() ? null : new BigDecimal(s); }

    /** Lê a linha do arquivo de retornos: data, cota, patrimônio, cotistas e, por janela, retorno e CDI (campo vazio = nulo). */
    static Perf parse(String line) {
        String[] f = line.split("\t", -1);
        if (f.length != RISK0 + 7) throw new IllegalArgumentException("Linha inválida nos retornos dos fundos: " + line);
        Map<String, Ret> rets = new LinkedHashMap<>();
        for (int i = 0; i < WINDOWS.size(); i++) rets.put(WINDOWS.get(i), new Ret(num(f[5 + 2 * i]), num(f[6 + 2 * i])));
        Risk risk = new Risk(num(f[RISK0]), num(f[RISK0 + 1]), num(f[RISK0 + 2]), f[RISK0 + 3].isEmpty() ? null : Integer.valueOf(f[RISK0 + 3]), num(f[RISK0 + 4]), f[RISK0 + 5], num(f[RISK0 + 6]));
        return new Perf(LocalDate.parse(f[1]), num(f[2]), num(f[3]), f[4].isEmpty() ? null : Long.valueOf(f[4]), rets, risk);
    }

    private static Row withPerf(Fund f) {
        Row r = f.row();
        return f.perf() == null ? r : new Row(r.cnpj(), r.name(), r.classification(), r.anbima(), r.audience(), r.manager(), r.administrator(), parse(f.perf()));
    }

    private static List<Facet> classCounts(List<Fund> funds) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (Fund f : funds) m.merge(f.row().classification().isBlank() ? "Sem classe" : f.row().classification(), 1, Integer::sum);
        return m.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).map(e -> new Facet(e.getKey(), e.getValue())).toList();
    }

    static String fold(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    public int size() { return current.funds().size(); }

    private static boolean matchesInstitution(Fund f, String institution) {
        String k = fold(institution).trim();
        return k.isEmpty() || f.people().contains(" " + k) || f.people().contains("| " + k);
    }

    @Override
    public Page browse(String query, String classification, String institution, String sort, int offset, int limit) {
        return browse(query, classification, institution, sort, 0, offset, limit);
    }

    @Override
    public Page browse(String query, String classification, String institution, String sort, long minHolders, int offset, int limit) {
        String[] tokens = query == null ? new String[0] : Arrays.stream(fold(query).trim().split("\\s+")).filter(t -> !t.isEmpty()).toArray(String[]::new);
        String cls = classification == null ? "" : classification.trim();
        Snapshot snap = current;
        List<Fund> hits = new ArrayList<>();
        for (Fund f : snap.funds()) {
            if (!cls.isEmpty() && !cls.equals(f.row().classification().isBlank() ? "Sem classe" : f.row().classification())) continue;
            if (institution != null && !matchesInstitution(f, institution)) continue;
            if (minHolders > 0 && !(f.keys()[3] >= minHolders)) continue;
            if (!matchesAll(f, tokens)) continue;
            hits.add(f);
        }
        if (tokens.length > 0) {
            // nome que contém todas as palavras vem antes do fundo que só combina pelo gestor ou administrador; dentro de cada grupo vale a ordem alfabética do arquivo
            String first = tokens[0];
            hits.sort(Comparator.comparingInt((Fund f) -> f.name().startsWith(first) ? 0 : nameHas(f, tokens) ? 1 : 2));
        }
        int key = switch (sort == null ? "" : sort) {
            case "ret12m" -> 0;
            case "sharpe12m" -> 1;
            case "mdd12m" -> 2;
            default -> -1;
        };
        if (key >= 0) {
            double sign = key == 2 ? 1 : -1;  // queda máxima: menor primeiro; os demais: maior primeiro
            hits.sort(Comparator.comparingDouble((Fund f) -> Double.isNaN(f.keys()[key]) ? Double.POSITIVE_INFINITY : sign * f.keys()[key]));
        }
        int from = Math.min(Math.max(offset, 0), hits.size()), to = Math.min(from + Math.max(limit, 0), hits.size());
        return new Page(hits.size(), hits.subList(from, to).stream().map(FundsBrowser::withPerf).toList(), snap.classes(), snap.institutions(), snap.asOf());
    }

    @Override
    public java.util.Optional<Row> find(String cnpj) {
        for (Fund f : current.funds()) if (f.row().cnpj().equals(cnpj)) return java.util.Optional.of(withPerf(f));
        return java.util.Optional.empty();
    }

    private static boolean matchesAll(Fund f, String[] tokens) {
        for (String t : tokens) if (!f.folded().contains(t) && !f.people().contains(t)) return false;
        return true;
    }

    private static boolean nameHas(Fund f, String[] tokens) {
        for (String t : tokens) if (!f.folded().contains(t)) return false;
        return true;
    }
}
