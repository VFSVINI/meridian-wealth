package dev.meridianwealth.web;

import dev.meridianwealth.application.ForecastService;
import dev.meridianwealth.domain.forecast.ReturnForecast;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Projeção probabilística: faixas de cenários do retorno em 5, 20 e 60 barras e a calibração dessa projeção sobre o histórico. É projeção, nunca promessa, e nunca recomendação. */
@RestController
@RequestMapping("/api/forecast")
public class ForecastController {
    static final String DISCLAIMER = "Projeção, não promessa: mostra o quanto o retorno deste ativo costumava variar em janelas passadas, não para onde o preço vai. O futuro pode ser mais ou menos arriscado que o passado. "
            + "Ferramenta analítica e educacional; não é recomendação de investimento.";
    static final List<Double> LEVELS = List.of(10.0, 25.0, 50.0, 75.0, 90.0);

    public record BandView(double percentile, double returnPercent, double price) {}

    public record HorizonView(int horizon, int samples, List<BandView> bands) {}

    public record CoverageView(int horizon, int n, Double observed50, Double observed80, double nominal50, double nominal80, String verdict, String verdictText) {}

    public record CalibrationView(String computedAt, int assets, double tolerance, List<CoverageView> coverage) {}

    public record ForecastView(String symbol, String status, Double lastPrice, Long lastBarTime, String lookbackNote, List<HorizonView> horizons, CalibrationView calibration, String disclaimer) {}

    private final ForecastService service;

    public ForecastController(ForecastService service) { this.service = service; }

    private static double r(double v, int d) {
        double m = Math.pow(10, d);
        return Math.round(v * m) / m;
    }

    private static Double nr(double v) { return Double.isNaN(v) ? null : r(v, 4); }

    private static String text(ReturnForecast.Coverage c) {
        return switch (c.verdict()) {
            case CALIBRATED -> "Calibrada: o intervalo de 80% continha o retorno realizado em " + Math.round(c.observed80() * 100) + "% dos casos, perto dos 80% prometidos.";
            case TOO_NARROW -> "Estreita demais: o intervalo de 80% continha o realizado em só " + Math.round(c.observed80() * 100) + "% dos casos. A projeção subestima o risco neste horizonte.";
            case TOO_WIDE -> "Larga demais: o intervalo de 80% continha o realizado em " + Math.round(c.observed80() * 100) + "% dos casos. A projeção superestima o risco neste horizonte.";
            case TOO_FEW -> "Poucos pontos de teste para concluir.";
        };
    }

    @GetMapping("/{symbol}")
    public ForecastView forecast(@PathVariable String symbol) {
        ForecastService.View v = service.forecast(symbol.toUpperCase(Locale.ROOT));
        ForecastService.Calibration c = v.calibration();
        List<CoverageView> cov = c.coverage().stream().map(x -> new CoverageView(x.horizon(), x.n(), nr(x.observed50()), nr(x.observed80()), 0.5, 0.8, x.verdict().name(), text(x))).toList();
        CalibrationView cal = new CalibrationView(c.computedAt().toString(), c.assets(), ReturnForecast.TOLERANCE, cov);
        List<HorizonView> hs = v.horizons().stream().map(h -> {
            double[] ret = h.returns(), pr = h.prices();
            java.util.ArrayList<BandView> bands = new java.util.ArrayList<>();
            for (int i = 0; i < ret.length; i++) bands.add(new BandView(LEVELS.get(i), r(ret[i] * 100, 2), r(pr[i], 4)));
            return new HorizonView(h.horizon(), h.samples(), bands);
        }).toList();
        String note = "Janela de " + ReturnForecast.LOOKBACK + " barras diárias até a última barra conhecida.";
        if (hs.isEmpty()) return new ForecastView(v.symbol(), "INSUFFICIENT", null, null, note, List.of(), cal, DISCLAIMER);
        return new ForecastView(v.symbol(), "READY", r(v.lastPrice(), 4), v.lastBarTime(), note, hs, cal, DISCLAIMER);
    }

    @RestControllerAdvice(assignableTypes = ForecastController.class)
    static class Errors {
        @ExceptionHandler(IllegalArgumentException.class)
        @ResponseStatus(HttpStatus.NOT_FOUND)
        Map<String, String> unknown(IllegalArgumentException e) { return Map.of("error", e.getMessage()); }
    }
}
