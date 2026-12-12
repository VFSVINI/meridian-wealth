package dev.meridianwealth.infrastructure.provider;

import dev.meridianwealth.application.port.FundsBrowsePort;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Catálogo estático dos fundos abertos da CVM (ADR 058, gerado por {@code scripts/build-funds.py} do registro de fundos da CVM): filtra e fatia em memória,
 * sem rede. Guarda só cadastro: <b>nenhuma cota, taxa ou rentabilidade</b>.
 */
@Component
public class FundsBrowser implements FundsBrowsePort {
    private record Fund(Row row, String folded, String name, String people) {}

    /** Instituições mais procuradas: o texto é o rótulo da tela e a palavra buscada no gestor ou no administrador (início de palavra, sem acento). */
    private static final List<String> INSTITUTIONS = List.of("BTG", "Itaú", "Bradesco", "Safra", "Santander", "Caixa", "Banco do Brasil", "XP", "Genial", "Sicredi", "Vinci");
    private static final String RESOURCE = "/catalog/funds.tsv";
    private static final List<Fund> FUNDS = load();
    private static final List<Facet> CLASSES = classCounts();
    private static final List<Facet> INSTITUTION_FACETS = INSTITUTIONS.stream().map(i -> new Facet(i, (int) FUNDS.stream().filter(f -> matchesInstitution(f, i)).count())).toList();

    private static List<Fund> load() {
        try (InputStream in = FundsBrowser.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException("Catálogo de fundos ausente: " + RESOURCE);
            List<Fund> out = new ArrayList<>(12_500);
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                for (String line = r.readLine(); line != null; line = r.readLine()) {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    String[] f = line.split("\t", -1);
                    if (f.length != 7) throw new IllegalStateException("Linha inválida no catálogo de fundos: " + line);
                    out.add(new Fund(new Row(f[0], f[1], f[2], f[3], f[4], f[5], f[6]), fold(f[0] + " " + f[1]), fold(f[1]), " " + fold(f[5]) + " | " + fold(f[6])));
                }
            }
            return List.copyOf(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Facet> classCounts() {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (Fund f : FUNDS) m.merge(f.row().classification().isBlank() ? "Sem classe" : f.row().classification(), 1, Integer::sum);
        return m.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).map(e -> new Facet(e.getKey(), e.getValue())).toList();
    }

    static String fold(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    public static int size() { return FUNDS.size(); }

    private static boolean matchesInstitution(Fund f, String institution) {
        String k = fold(institution).trim();
        return k.isEmpty() || f.people().contains(" " + k) || f.people().contains("| " + k);
    }

    @Override
    public Page browse(String query, String classification, String institution, int offset, int limit) {
        String[] tokens = query == null ? new String[0] : Arrays.stream(fold(query).trim().split("\\s+")).filter(t -> !t.isEmpty()).toArray(String[]::new);
        String cls = classification == null ? "" : classification.trim();
        List<Fund> hits = new ArrayList<>();
        for (Fund f : FUNDS) {
            if (!cls.isEmpty() && !cls.equals(f.row().classification().isBlank() ? "Sem classe" : f.row().classification())) continue;
            if (institution != null && !matchesInstitution(f, institution)) continue;
            if (!matchesAll(f, tokens)) continue;
            hits.add(f);
        }
        if (tokens.length > 0) {
            // nome que contém todas as palavras vem antes do fundo que só combina pelo gestor ou administrador; dentro de cada grupo vale a ordem alfabética do arquivo
            String first = tokens[0];
            hits.sort(Comparator.comparingInt((Fund f) -> f.name().startsWith(first) ? 0 : nameHas(f, tokens) ? 1 : 2));
        }
        int from = Math.min(Math.max(offset, 0), hits.size()), to = Math.min(from + Math.max(limit, 0), hits.size());
        return new Page(hits.size(), hits.subList(from, to).stream().map(Fund::row).toList(), CLASSES, INSTITUTION_FACETS);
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
