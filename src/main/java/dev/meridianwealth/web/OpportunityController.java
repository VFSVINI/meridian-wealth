package dev.meridianwealth.web;

import dev.meridianwealth.application.OpportunityService;
import dev.meridianwealth.domain.opportunity.OpportunityRadar;
import dev.meridianwealth.domain.opportunity.OpportunityRadar.Factor;
import dev.meridianwealth.domain.opportunity.OpportunityRadar.Horizon;
import dev.meridianwealth.domain.suitability.InvestorProfile;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Radar de janelas por perfil e horizonte: leitura de condições com regra pública, nunca previsão nem recomendação. */
@RestController
@RequestMapping("/api/opportunities")
public class OpportunityController {
    static final String DISCLAIMER = "Leitura das condições de hoje, com métricas de preço e risco do motor e pesos definidos pelo produto. Nenhum indicador sabe o que o preço fará amanhã. "
            + "Ferramenta analítica e educacional: não é ordem nem recomendação de investimento.";

    public record FactorView(String key, String label, double score, int weight, double raw, Double raw2) {}

    public record ItemView(String symbol, String name, String assetClass, String region, String exchange, int score, String verdict, double annVol, List<FactorView> factors, String strongest,
                           String weakest) {}

    public record RuleView(Map<String, Integer> weights, Double volatilityCap, int favorableFrom, int watchFrom, List<Map<String, String>> factors) {}

    public record RadarView(String profile, String profileLabel, String horizon, String horizonLabel, String disclaimer, RuleView rule, int count, List<ItemView> items) {}

    private final OpportunityService service;

    public OpportunityController(OpportunityService service) { this.service = service; }

    @GetMapping
    public RadarView radar(@RequestParam(defaultValue = "MODERATE") InvestorProfile profile, @RequestParam(defaultValue = "YEAR") Horizon horizon) {
        Map<String, Integer> weights = new LinkedHashMap<>();
        OpportunityRadar.weightMap(profile, horizon).forEach((f, w) -> weights.put(f.name(), w));
        List<Map<String, String>> factors = java.util.Arrays.stream(Factor.values()).map(f -> Map.of("key", f.name(), "label", f.label())).toList();
        List<ItemView> items = service.radar(profile, horizon).stream().map(e -> {
            var r = e.reading();
            List<FactorView> fv = r.factors().stream().map(f -> new FactorView(f.factor().name(), f.factor().label(), Math.round(f.score() * 1000) / 1000.0, f.weight(), f.raw(), f.raw2())).toList();
            return new ItemView(e.instrument().symbol(), e.instrument().name(), e.instrument().assetClass(), e.instrument().region(), e.instrument().exchange().name(), r.score(), r.verdict().name(),
                    r.annVol(), fv, r.strongest() == null ? null : r.strongest().name(), r.weakest() == null ? null : r.weakest().name());
        }).toList();
        return new RadarView(profile.name(), profile.label(), horizon.name(), horizon.label(), DISCLAIMER,
                new RuleView(weights, OpportunityRadar.volatilityCap(profile), OpportunityRadar.FAVORABLE_FROM, OpportunityRadar.WATCH_FROM, factors), items.size(), items);
    }

    @RestControllerAdvice(assignableTypes = OpportunityController.class)
    static class Errors {
        @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
        ResponseEntity<Map<String, String>> badParam(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", "Valor inválido para " + e.getName() + ": use um dos valores publicados."));
        }
    }
}
