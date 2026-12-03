package dev.meridianwealth.application;

import dev.meridianwealth.domain.Assessment;
import dev.meridianwealth.domain.Instrument;
import dev.meridianwealth.domain.RateSeries;
import dev.meridianwealth.domain.agent.AgentPlanner;
import dev.meridianwealth.domain.agent.AgentPlanner.Call;
import dev.meridianwealth.domain.rag.AdviceGuard;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * "Pergunte aos dados": um agente sem modelo de linguagem. Planeja por regras publicadas ({@link AgentPlanner}), chama as ferramentas que o sistema já tem (sinal e cotação de um ativo,
 * taxas do Banco Central) e devolve <b>cada número com a sua fonte e o seu horário</b>, junto com a lista das consultas feitas. Não calcula nada novo, não prevê, recusa pedido de
 * recomendação e diz quando não tem ferramenta para a pergunta. Dados da carteira do usuário não são ferramenta: exigiriam consentimento explícito que esta etapa não implementa.
 */
public class AgentService {
    public static final int MIN_QUESTION = 3, MAX_QUESTION = 200;
    private static final Locale PT = Locale.forLanguageTag("pt-BR");
    private static final String ND = "não informado";

    public enum Status { ANSWERED, REFUSED, NO_TOOL, NO_DATA }

    /** Um número com a origem dele. {@code asOf} é o horário ou a data da fonte; nulo vira "não informado" na tela. */
    public record Fact(String label, String value, String source, String asOf) {}

    /** Uma consulta feita: a ferramenta, o que foi pedido, se deu certo e os números que voltaram. */
    public record Step(String tool, String query, boolean ok, String note, List<Fact> facts) {
        public Step {
            facts = List.copyOf(facts);
        }
    }

    public record Answer(Status status, String question, List<Step> steps) {
        public Answer {
            steps = List.copyOf(steps);
        }
    }

    private final MarketService market;
    private final BrazilRatesService rates;

    public AgentService(MarketService market, BrazilRatesService rates) {
        this.market = market;
        this.rates = rates;
    }

    /** @throws IllegalArgumentException pergunta vazia, curta demais ou longa demais */
    public Answer ask(String question) {
        String q = question == null ? "" : question.strip();
        if (q.length() < MIN_QUESTION || q.length() > MAX_QUESTION) throw new IllegalArgumentException("A pergunta deve ter de " + MIN_QUESTION + " a " + MAX_QUESTION + " caracteres.");
        if (AdviceGuard.isAdviceRequest(q)) return new Answer(Status.REFUSED, q, List.of());
        List<Instrument> universe = market.universe();
        List<Call> calls = AgentPlanner.plan(q, symbolIndex(universe));
        if (calls.isEmpty()) return new Answer(Status.NO_TOOL, q, List.of());
        List<Step> steps = new ArrayList<>();
        for (Call c : calls) steps.add(c.tool() == AgentPlanner.Tool.SIGNAL ? signal(c.argument(), universe) : rates());
        boolean any = steps.stream().anyMatch(Step::ok);
        return new Answer(any ? Status.ANSWERED : Status.NO_DATA, q, steps);
    }

    /** Símbolo e primeira palavra do nome (só se única e com 4 letras ou mais), em minúsculas e sem acento. */
    static Map<String, String> symbolIndex(List<Instrument> universe) {
        Map<String, String> index = new LinkedHashMap<>();
        Map<String, Integer> nameCount = new HashMap<>();
        Map<String, String> nameOwner = new HashMap<>();
        for (Instrument i : universe) {
            index.put(AgentPlanner.normalize(i.symbol()), i.symbol());
            String[] words = AgentPlanner.normalize(i.name()).split("[^a-z0-9]+");
            if (words.length > 0 && words[0].length() >= 4) {
                nameCount.merge(words[0], 1, Integer::sum);
                nameOwner.put(words[0], i.symbol());
            }
        }
        Set<String> symbols = new HashSet<>(index.keySet());
        nameCount.forEach((w, n) -> { if (n == 1 && !symbols.contains(w)) index.put(w, nameOwner.get(w)); });
        return index;
    }

    private static String num(double v, int d) { return String.format(PT, "%,." + d + "f", v); }

    private static String pct(double v) { return num(v * 100, 1) + "%"; }

    private Step signal(String symbol, List<Instrument> universe) {
        String query = "Sinal e cotação de " + symbol;
        Instrument inst = universe.stream().filter(i -> i.symbol().equals(symbol)).findFirst().orElse(null);
        MarketService.SourceView src = market.sources().stream().filter(s -> s.symbol().equals(symbol)).findFirst().orElse(null);
        Assessment a;
        try {
            a = market.assessment(symbol);
        } catch (RuntimeException e) {
            return new Step("sinal", query, false, "Sem dado suficiente para " + symbol + " agora: " + ND + ".", List.of());
        }
        String source = src == null ? ND : src.source() + (src.freshness() == null ? "" : " (" + src.freshness().label() + ")");
        String asOf = src == null || src.quoteTime() <= 0 ? null : Instant.ofEpochMilli(src.quoteTime()).toString();
        String cur = inst == null ? "" : inst.currency() + " ";
        List<Fact> f = new ArrayList<>();
        f.add(new Fact("Preço", cur + num(a.price(), 2), source, asOf));
        f.add(new Fact("Nota do motor (−100 a +100)", String.valueOf(a.score()), "motor de timing sobre o histórico de " + source, asOf));
        f.add(new Fact("Sinal", a.signal().name(), "motor de timing", asOf));
        f.add(new Fact("Classe de risco", a.risk().name(), "motor de timing", asOf));
        f.add(new Fact("RSI", num(a.rsi(), 1), "motor de timing", asOf));
        f.add(new Fact("Volatilidade anualizada", pct(a.annVol()), "motor de timing", asOf));
        f.add(new Fact("Queda máxima no histórico", pct(Math.abs(a.maxDrawdown())), "motor de timing", asOf));
        f.add(new Fact("Sharpe", num(a.sharpe(), 2), "motor de timing", asOf));
        return new Step("sinal", query, true, null, f);
    }

    private Step rates() {
        List<Fact> f = new ArrayList<>();
        boolean any = false;
        RateSeries[] wanted = {RateSeries.SELIC_TARGET, RateSeries.CDI_ANNUAL, RateSeries.IPCA_12M, RateSeries.PTAX_SELL};
        List<BrazilRatesService.Item> items = rates.items();
        for (RateSeries s : wanted) {
            BrazilRatesService.Item item = items.stream().filter(i -> i.series() == s).findFirst().orElse(null);
            if (item == null || item.observation() == null) {
                f.add(new Fact(s.label(), ND, s.source(), null));
                continue;
            }
            any = true;
            f.add(new Fact(s.label() + (item.status() == BrazilRatesService.Status.STALE ? " (desatualizado)" : ""), num(item.observation().value().doubleValue(), 2) + " " + s.unit(), s.source(),
                    item.observation().date().toString()));
        }
        return new Step("juros e inflação", "Taxas oficiais do Banco Central", any, any ? null : "Taxas do Banco Central: " + ND + " agora.", f);
    }
}
