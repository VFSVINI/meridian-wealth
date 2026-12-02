package dev.meridianwealth.application;

import dev.meridianwealth.application.port.HistoricalPricePort;
import dev.meridianwealth.domain.stress.StressTest;
import dev.meridianwealth.domain.stress.StressTest.Holding;
import dev.meridianwealth.domain.stress.StressTest.Scenario;
import dev.meridianwealth.domain.stress.StressTest.ScenarioResult;
import dev.meridianwealth.domain.stress.StressTest.Series;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Collections;

/**
 * Aplica os cenários históricos à carteira informada. O passado não muda: a série de cada ativo (de antes da primeira janela até depois da última) é buscada uma vez e guardada
 * para sempre; quem a fonte não entregou é lembrado só por 10 minutos, para uma consulta que falhou não ser repetida a cada visita.
 */
public class StressService {
    public static final int MAX_POSITIONS = 30;
    /** Séries guardadas (a mais antiga sai primeiro): cada uma tem cerca de 3.500 pregões, e o catálogo tem milhares de símbolos que um visitante poderia pedir um a um. */
    static final int MAX_CACHED_SERIES = 150;
    static final int MAX_REMEMBERED_MISSES = 1000;
    static final Duration MISS_TTL = Duration.ofMinutes(10);
    /** Referências mostradas junto com cada cenário: o índice dos EUA (em dólar) e o Ibovespa (em reais). */
    static final String US_INDEX = "SPY";
    static final String BR_INDEX = "IBOV";
    static final String USD_BRL = "USDBRL";

    public record Position(String symbol, double valueBrl) {}

    public record Reference(String symbol, String label, String currency, Double returnPercent) {}

    public record ScenarioView(ScenarioResult result, List<Reference> references) {}

    public record View(List<ScenarioView> scenarios, List<String> unknownSymbols, LocalDate from, LocalDate to) {}

    private final HistoricalPricePort port;
    private final Clock clock;
    private final Map<String, Series> good = lru(MAX_CACHED_SERIES);
    private final Map<String, Instant> missUntil = lru(MAX_REMEMBERED_MISSES);

    public StressService(HistoricalPricePort port, Clock clock) {
        this.port = port;
        this.clock = clock;
    }

    private static <V> Map<String, V> lru(int max) {
        return Collections.synchronizedMap(new LinkedHashMap<String, V>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) { return size() > max; }
        });
    }

    int cachedSeries() { return good.size(); }

    private static LocalDate spanFrom() { return StressTest.SCENARIOS.stream().map(Scenario::from).min(LocalDate::compareTo).orElseThrow().minusDays(14); }

    private static LocalDate spanTo() { return StressTest.SCENARIOS.stream().map(Scenario::to).max(LocalDate::compareTo).orElseThrow().plusDays(14); }

    private Optional<Series> series(String symbol) {
        Series s = good.get(symbol);
        if (s != null) return Optional.of(s);
        Instant until = missUntil.get(symbol);
        if (until != null && clock.instant().isBefore(until)) return Optional.empty();
        Optional<Series> got;
        try {
            got = port.closes(symbol, spanFrom(), spanTo());
        } catch (RuntimeException e) {
            got = Optional.empty();
        }
        if (got.isPresent() && !got.get().isEmpty()) {
            good.put(symbol, got.get());
            missUntil.remove(symbol);
            return got;
        }
        missUntil.put(symbol, clock.instant().plus(MISS_TTL));
        return Optional.empty();
    }

    public View run(List<Position> positions) {
        if (positions == null || positions.isEmpty()) throw new IllegalArgumentException("Informe ao menos uma posição");
        if (positions.size() > MAX_POSITIONS) throw new IllegalArgumentException("No máximo " + MAX_POSITIONS + " posições por vez");
        Map<String, Double> bySymbol = new LinkedHashMap<>();
        for (Position p : positions) {
            if (p == null || p.symbol() == null || p.symbol().isBlank()) throw new IllegalArgumentException("Posição sem ativo");
            if (!(p.valueBrl() > 0) || !Double.isFinite(p.valueBrl())) throw new IllegalArgumentException("Valor inválido para " + p.symbol());
            bySymbol.merge(p.symbol().trim().toUpperCase(java.util.Locale.ROOT), p.valueBrl(), Double::sum);
        }
        List<Holding> holdings = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (Map.Entry<String, Double> e : bySymbol.entrySet()) {
            Optional<String> cur = port.currency(e.getKey());
            if (cur.isEmpty()) {
                unknown.add(e.getKey());
                continue;
            }
            holdings.add(new Holding(e.getKey(), port.label(e.getKey()).orElse(e.getKey()), cur.get(), e.getValue(), series(e.getKey()).orElse(null)));
        }
        if (holdings.isEmpty()) throw new IllegalArgumentException("Nenhum ativo conhecido entre os informados");
        Series fx = series(USD_BRL).orElse(null);
        Series us = series(US_INDEX).orElse(null), br = series(BR_INDEX).orElse(null);
        List<ScenarioView> out = new ArrayList<>();
        for (Scenario sc : StressTest.SCENARIOS) {
            Double usR = StressTest.windowReturn(us, sc), brR = StressTest.windowReturn(br, sc);
            out.add(new ScenarioView(StressTest.run(sc, holdings, fx), List.of(new Reference(US_INDEX, "S&P 500 (SPY)", "USD", usR == null ? null : usR * 100),
                    new Reference(BR_INDEX, "Ibovespa", "BRL", brR == null ? null : brR * 100))));
        }
        return new View(out, unknown, spanFrom(), spanTo());
    }
}
