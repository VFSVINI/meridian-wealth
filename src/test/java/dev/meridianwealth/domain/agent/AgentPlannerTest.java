package dev.meridianwealth.domain.agent;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.domain.agent.AgentPlanner.Call;
import dev.meridianwealth.domain.agent.AgentPlanner.Tool;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AgentPlannerTest {
    private static final Map<String, String> INDEX = new LinkedHashMap<>(Map.of("petr4", "PETR4", "petrobras", "PETR4", "vale3", "VALE3", "btc-usd", "BTC-USD", "bitcoin", "BTC-USD", "aapl", "AAPL",
            "apple", "AAPL"));

    @Test void normalizeRemovesAccentsAndLowercases() {
        assertThat(AgentPlanner.normalize("Inflação NO Brasil")).isEqualTo("inflacao no brasil");
        assertThat(AgentPlanner.normalize(null)).isEmpty();
    }

    @Test void anAssetBySymbolOrByNameCallsTheSignalToolOnce() {
        assertThat(AgentPlanner.plan("Qual o sinal da PETR4?", INDEX)).containsExactly(new Call(Tool.SIGNAL, "PETR4"));
        assertThat(AgentPlanner.plan("como está a Petrobras hoje", INDEX)).containsExactly(new Call(Tool.SIGNAL, "PETR4"));
        assertThat(AgentPlanner.plan("petr4 e petrobras", INDEX)).as("o mesmo ativo por dois nomes é uma consulta só").hasSize(1);
    }

    @Test void symbolsWithDashAndCaseAreFoundAndOnlyAsWholeTokens() {
        assertThat(AgentPlanner.plan("preço do BTC-USD", INDEX)).containsExactly(new Call(Tool.SIGNAL, "BTC-USD"));
        assertThat(AgentPlanner.plan("quanto está o bitcoin?", INDEX)).containsExactly(new Call(Tool.SIGNAL, "BTC-USD"));
        assertThat(AgentPlanner.plan("apples and oranges", INDEX)).as("apple não casa dentro de apples").isEmpty();
        assertThat(AgentPlanner.plan("xpetr4x", INDEX)).isEmpty();
    }

    @Test void severalAssetsKeepTheOrderOfTheQuestionAndAreCappedAtThree() {
        assertThat(AgentPlanner.plan("compare vale3 com petr4", INDEX)).containsExactly(new Call(Tool.SIGNAL, "VALE3"), new Call(Tool.SIGNAL, "PETR4"));
        Map<String, String> many = new LinkedHashMap<>();
        for (String s : List.of("aaaa1", "bbbb2", "cccc3", "dddd4")) many.put(s, s.toUpperCase());
        List<Call> calls = AgentPlanner.plan("aaaa1 bbbb2 cccc3 dddd4", many);
        assertThat(calls).hasSize(AgentPlanner.MAX_SYMBOLS).extracting(Call::argument).containsExactly("AAAA1", "BBBB2", "CCCC3");
    }

    @Test void rateWordsCallTheRatesToolOnceWithAndWithoutAccents() {
        for (String q : List.of("quanto está a Selic?", "qual o CDI de hoje", "inflação atual", "IPCA", "juros no Brasil", "dólar PTAX", "o que o Copom decidiu", "câmbio")) {
            assertThat(AgentPlanner.plan(q, INDEX)).as(q).containsExactly(new Call(Tool.RATES, ""));
        }
        assertThat(AgentPlanner.plan("selic cdi ipca", INDEX)).hasSize(1);
    }

    @Test void anAssetAndARateCallBothToolsAndAnUnrelatedQuestionCallsNone() {
        assertThat(AgentPlanner.plan("a petr4 sobe quando a selic cai?", INDEX)).containsExactly(new Call(Tool.SIGNAL, "PETR4"), new Call(Tool.RATES, ""));
        assertThat(AgentPlanner.plan("qual a capital da França", INDEX)).isEmpty();
        assertThat(AgentPlanner.plan("", INDEX)).isEmpty();
        assertThat(AgentPlanner.plan(null, INDEX)).isEmpty();
    }
}
