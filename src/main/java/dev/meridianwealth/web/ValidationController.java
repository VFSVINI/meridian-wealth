package dev.meridianwealth.web;

import dev.meridianwealth.application.ValidationService;
import dev.meridianwealth.domain.validation.EngineValidation;
import dev.meridianwealth.domain.validation.EngineValidation.BandStat;
import dev.meridianwealth.domain.validation.EngineValidation.HorizonStat;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Validação do motor: o score tem relação com o retorno que veio depois? Resultado em segundo plano; a resposta diz quando ainda está calculando e nunca promete retorno. */
@RestController
@RequestMapping("/api/validation")
public class ValidationController {
    static final String DISCLAIMER = "Mede, no passado, se a nota do motor ordenou os retornos que vieram depois. Não prevê nada: relação passada pode não se repetir, as janelas de retorno se sobrepõem "
            + "(o intervalo já considera isso) e os ativos andam juntos. Ferramenta analítica e educacional; não é recomendação de investimento.";

    public record BandView(String label, double from, double to, int n, Double hitRate, Double hitLow, Double hitHigh, Double meanForward) {}

    public record HorizonView(int horizon, int n, double effectiveN, Double ic, Double icLow, Double icHigh, double baseHitRate, double baseMeanForward, String verdict, String verdictText,
                              List<BandView> bands) {}

    public record StrategyView(double buyScore, double costPerSide, int assets, int beatBuyHold, double meanReturn, double meanBuyHoldReturn, double meanSharpe, double meanBuyHoldSharpe,
                               double meanMaxDrawdown, double meanBuyHoldMaxDrawdown, double meanTrades, double meanExposure) {}

    public record ExcludedView(String symbol, String reason) {}

    public record ValidationView(String status, String computedAt, int assets, int firstBars, int lastBars, List<HorizonView> horizons, StrategyView strategy, List<ExcludedView> excluded,
                                 List<String> assumptions, String disclaimer) {}

    private static final List<String> ASSUMPTIONS = List.of(
            "A nota de cada dia usa só as barras até aquele dia, como o motor ao vivo; o risco macro de hoje não entra, porque não existe o de cada dia passado.",
            "Retorno futuro é o acumulado nas próximas 5, 20 e 60 barras. As janelas se sobrepõem, então o intervalo de 95% vem de um bootstrap em blocos do tamanho da janela, com semente fixa.",
            "Os pesos do motor foram definidos pelo produto, sem ajuste a estes dados: não há parte \"de treino\", e todo o histórico vale como fora da amostra para essas regras.",
            "A estratégia compra quando a nota chega a " + (int) ValidationService.BUY_SCORE + " e sai abaixo disso; a nota de hoje decide a posição de amanhã. Cada troca custa " + ValidationService.COST_PER_SIDE * 100
                    + "% do valor, suposição do produto.",
            "O histórico tem poucos anos e os ativos se movem juntos: o número de observações independentes é bem menor que o de pontos, e vale dizer \"sem evidência\" quando o intervalo inclui zero.");

    private final ValidationService service;

    public ValidationController(ValidationService service) { this.service = service; }

    private static String text(EngineValidation.Verdict v) {
        return switch (v) {
            case POSITIVE_EVIDENCE -> "Há relação positiva entre a nota e o retorno que veio depois, com intervalo de 95% acima de zero. Mesmo assim, é um retrato do passado.";
            case INVERSE_EVIDENCE -> "A relação foi inversa: notas mais altas vieram antes de retornos piores, com intervalo de 95% abaixo de zero.";
            case NO_EVIDENCE -> "Sem evidência: o intervalo de 95% inclui zero, então não dá para afirmar que a nota ordena o retorno futuro neste período.";
            case TOO_FEW -> "Amostra pequena: poucas observações independentes para concluir qualquer coisa.";
        };
    }

    private static double r(double v, int d) {
        double m = Math.pow(10, d);
        return Math.round(v * m) / m;
    }

    private static Double r(Double v, int d) { return v == null ? null : r(v.doubleValue(), d); }

    @GetMapping
    public ValidationView validation() {
        ValidationService.View v = service.view();
        if (v.result() == null) return new ValidationView(v.computing() ? "COMPUTING" : "UNAVAILABLE", null, 0, 0, 0, List.of(), null, List.of(), ASSUMPTIONS, DISCLAIMER);
        ValidationService.Result res = v.result();
        List<HorizonView> hs = res.horizons().stream().map((HorizonStat h) -> new HorizonView(h.horizon(), h.n(), r(h.effectiveN(), 1), r(h.ic(), 3), r(h.icLow(), 3), r(h.icHigh(), 3), r(h.baseHitRate(), 4),
                r(h.baseMeanForward(), 5), h.verdict().name(), text(h.verdict()),
                h.bands().stream().map((BandStat b) -> new BandView(b.band().label(), b.band().from(), Math.min(100, b.band().to()), b.n(), r(b.hitRate(), 4), r(b.hitLow(), 4), r(b.hitHigh(), 4), r(b.meanForward(), 5))).toList()))
                .toList();
        ValidationService.StrategySummary s = res.strategy();
        StrategyView sv = new StrategyView(s.buyScore(), s.costPerSide(), s.assets(), s.beatBuyHold(), r(s.meanReturn(), 4), r(s.meanBuyHoldReturn(), 4), r(s.meanSharpe(), 3), r(s.meanBuyHoldSharpe(), 3),
                r(s.meanMaxDrawdown(), 4), r(s.meanBuyHoldMaxDrawdown(), 4), r(s.meanTrades(), 1), r(s.meanExposure(), 4));
        return new ValidationView("READY", res.computedAt().toString(), res.assets(), res.firstBars(), res.lastBars(), hs, sv, res.excluded().stream().map(x -> new ExcludedView(x.symbol(), x.reason())).toList(),
                ASSUMPTIONS, DISCLAIMER);
    }
}
