package dev.meridianwealth.web;

import dev.meridianwealth.application.ChartRangeService;
import dev.meridianwealth.application.port.RangeChartPort;
import dev.meridianwealth.domain.Candle;
import dev.meridianwealth.domain.ChartRange;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Barras reais de um ativo por período (1D a Máx), só para desenhar o gráfico. Sem dado real, responde 503: nada é estimado. */
@RestController
@org.springframework.validation.annotation.Validated
@RequestMapping("/api/chart")
public class ChartRangeController {
    public record ChartView(String symbol, String range, String rangeLabel, String barSize, String source, String zone, boolean intraday, String asOf, List<Candle> candles) {}

    private final ChartRangeService service;

    public ChartRangeController(ChartRangeService service) { this.service = service; }

    @GetMapping("/{symbol}")
    public ResponseEntity<?> chart(@PathVariable @jakarta.validation.constraints.Pattern(regexp = "[A-Za-z0-9.^=-]{1,20}") String symbol, @RequestParam(defaultValue = "1M") String range) {
        ChartRange r = ChartRange.parse(range).orElseThrow(() -> new IllegalArgumentException("Período inválido: use 1D, 3D, 5D, 1M, 3M, 6M, 1A, 5A ou MAX."));
        Optional<RangeChartPort.Chart> c = service.chart(symbol, r);
        if (c.isEmpty()) return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "Sem dado real para " + symbol.toUpperCase() + " neste período agora. Nada é estimado."));
        RangeChartPort.Chart ch = c.get();
        Candle last = ch.candles().get(ch.candles().size() - 1);
        return ResponseEntity.ok(new ChartView(symbol.toUpperCase(), r.key(), r.label(), r.barSize(), ch.source(), ch.zone(), r.intraday(), Instant.ofEpochMilli(last.time()).toString(), ch.candles()));
    }

    @RestControllerAdvice(assignableTypes = ChartRangeController.class)
    static class Errors {
        @ExceptionHandler({IllegalArgumentException.class, jakarta.validation.ConstraintViolationException.class})
        ResponseEntity<Map<String, String>> bad(Exception e) { return ResponseEntity.badRequest().body(Map.of("error", e instanceof IllegalArgumentException ? e.getMessage() : "Símbolo inválido.")); }
    }
}
