package dev.meridianwealth.application;

import dev.meridianwealth.application.port.RangeChartPort;
import dev.meridianwealth.domain.ChartRange;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Gráfico por período para exibir. Cada (ativo, período) fica guardado por 1 minuto nos períodos dentro do dia e por 1 hora nos demais, num cache com limite (o catálogo tem 14 mil ativos
 * e um visitante poderia pedi-los um a um até encher a memória). Falha da fonte vira "sem dado" por 1 minuto, para não insistir.
 */
public class ChartRangeService {
    public static final int MAX_ENTRIES = 300;
    static final Duration SHORT = Duration.ofMinutes(1), LONG = Duration.ofHours(1);

    private record Entry(Optional<RangeChartPort.Chart> chart, Instant at) {}

    private final RangeChartPort port;
    private final Clock clock;
    private final Map<String, Entry> cache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Entry> eldest) { return size() > MAX_ENTRIES; }
    };

    public ChartRangeService(RangeChartPort port, Clock clock) {
        this.port = port;
        this.clock = clock;
    }

    public Optional<RangeChartPort.Chart> chart(String symbol, ChartRange range) {
        String sym = symbol.toUpperCase(Locale.ROOT), key = sym + "|" + range.key();
        Instant now = clock.instant();
        synchronized (cache) {
            Entry e = cache.get(key);
            if (e != null && now.isBefore(e.at().plus(e.chart().isEmpty() || range.intraday() ? SHORT : LONG))) return e.chart();
        }
        Optional<RangeChartPort.Chart> got;
        try {
            got = port.chart(sym, range);
        } catch (RuntimeException ex) {
            got = Optional.empty();
        }
        synchronized (cache) { cache.put(key, new Entry(got, now)); }
        return got;
    }
}
