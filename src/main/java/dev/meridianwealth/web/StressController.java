package dev.meridianwealth.web;

import dev.meridianwealth.application.StressService;
import dev.meridianwealth.domain.stress.StressTest.PositionResult;
import dev.meridianwealth.domain.stress.StressTest.ScenarioResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Stress test da carteira informada nas janelas históricas reais. É só cálculo sobre séries reais: a carteira vem na requisição e não é gravada nem registrada em log; a resposta
 * diz que descreve o passado e não prevê nada.
 */
@RestController
@RequestMapping("/api/stress")
public class StressController {
    static final String DISCLAIMER = "Mostra o que a carteira de hoje teria feito se cada ativo repetisse o que realmente fez naquelas janelas passadas. É um retrato do passado, não uma previsão: "
            + "uma crise futura não repete as anteriores. Ferramenta analítica e educacional; não é recomendação de investimento.";

    public record PositionRequest(String symbol, BigDecimal valueBrl) {}

    public record StressRequest(List<PositionRequest> positions) {}

    public record PositionView(String key, String label, BigDecimal valueBrl, BigDecimal returnPercent, BigDecimal impactBrl, String missing) {}

    public record ReferenceView(String symbol, String label, String currency, BigDecimal returnPercent) {}

    public record ScenarioView(String id, String name, String description, String from, String to, BigDecimal totalBrl, BigDecimal impactBrl, BigDecimal impactPercent, BigDecimal impactPercentOfCovered,
                               BigDecimal coveredPercent, int coveredPositions, int totalPositions, BigDecimal usdReturnPercent, List<ReferenceView> references, List<PositionView> positions) {}

    public record StressView(String disclaimer, String dataFrom, String dataTo, List<String> unknownSymbols, List<ScenarioView> scenarios) {}

    private final StressService service;

    public StressController(StressService service) { this.service = service; }

    private static BigDecimal r2(double v) { return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_EVEN); }

    private static BigDecimal r2(Double v) { return v == null ? null : r2(v.doubleValue()); }

    @PostMapping
    public StressView stress(@RequestBody StressRequest request) {
        if (request == null || request.positions() == null) throw new IllegalArgumentException("Informe a carteira");
        List<StressService.Position> ps = request.positions().stream().map(p -> {
            if (p == null || p.valueBrl() == null) throw new IllegalArgumentException("Posição inválida");
            return new StressService.Position(p.symbol(), p.valueBrl().doubleValue());
        }).toList();
        StressService.View v = service.run(ps);
        List<ScenarioView> sc = v.scenarios().stream().map(s -> {
            ScenarioResult r = s.result();
            List<PositionView> pos = r.positions().stream().map((PositionResult p) -> new PositionView(p.key(), p.label(), r2(p.valueBrl()), r2(p.returnPercent()), r2(p.impactBrl()), p.missing())).toList();
            return new ScenarioView(r.scenario().id(), r.scenario().name(), r.scenario().description(), r.scenario().from().toString(), r.scenario().to().toString(), r2(r.totalBrl()), r2(r.impactBrl()),
                    r2(r.impactPercent()), r2(r.impactPercentOfCovered()), r2(r.coveredPercent()), r.coveredPositions(), r.totalPositions(), r2(r.usdReturnPercent()),
                    s.references().stream().map(x -> new ReferenceView(x.symbol(), x.label(), x.currency(), r2(x.returnPercent()))).toList(), pos);
        }).toList();
        return new StressView(DISCLAIMER, v.from().toString(), v.to().toString(), v.unknownSymbols(), sc);
    }

    @RestControllerAdvice(assignableTypes = StressController.class)
    static class Errors {
        @ExceptionHandler(IllegalArgumentException.class)
        ResponseEntity<Map<String, String>> invalid(IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
        }
    }
}
