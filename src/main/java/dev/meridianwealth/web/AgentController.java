package dev.meridianwealth.web;

import dev.meridianwealth.application.AgentService;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** "Pergunte aos dados": consulta as ferramentas que o sistema já tem e devolve cada número com fonte e horário, mais a lista das consultas feitas. Sem IA, sem previsão e sem recomendação. */
@RestController
@RequestMapping("/api/agent")
public class AgentController {
    static final String DISCLAIMER = "Os números vêm direto das fontes citadas, sem cálculo novo nem previsão. Ferramenta analítica e educacional; não é recomendação de investimento.";
    static final String REFUSAL = "Eu não indico o que comprar ou vender, nem prevejo preço. Posso mostrar os números que o sistema tem, com a fonte de cada um: pergunte, por exemplo, \"qual o sinal da PETR4?\" ou \"quanto está a Selic?\".";
    static final String NO_TOOL = "Eu só sei consultar o sinal e a cotação de um ativo do sistema e as taxas oficiais do Banco Central (Selic, CDI, IPCA e dólar PTAX). Cite um ativo, como PETR4 ou Bitcoin, ou pergunte pela Selic.";
    static final String NO_DATA = "Consultei as fontes, mas não há dado agora para responder. Tente de novo em instantes.";
    static final String ANSWERED = "Estas foram as consultas feitas. Cada número traz a fonte e o horário de onde veio; o que a fonte não informou aparece como \"não informado\".";
    static final List<String> TOOLS = List.of("Sinal e cotação de um ativo (nota do motor, risco, RSI, volatilidade, queda máxima, Sharpe)", "Juros e inflação do Banco Central (Selic, CDI, IPCA e dólar PTAX)");

    public record FactView(String label, String value, String source, String asOf) {}

    public record StepView(String tool, String query, boolean ok, String note, List<FactView> facts) {}

    public record AskView(String status, String question, String message, List<StepView> steps, List<String> tools, String disclaimer) {}

    private final AgentService service;

    public AgentController(AgentService service) { this.service = service; }

    @GetMapping("/ask")
    public AskView ask(@RequestParam("q") String q) {
        AgentService.Answer a = service.ask(q);
        String message = switch (a.status()) {
            case REFUSED -> REFUSAL;
            case NO_TOOL -> NO_TOOL;
            case NO_DATA -> NO_DATA;
            case ANSWERED -> ANSWERED;
        };
        List<StepView> steps = a.steps().stream().map(s -> new StepView(s.tool(), s.query(), s.ok(), s.note(), s.facts().stream().map(f -> new FactView(f.label(), f.value(), f.source(), f.asOf())).toList())).toList();
        return new AskView(a.status().name(), a.question(), message, steps, TOOLS, DISCLAIMER);
    }

    @RestControllerAdvice(assignableTypes = AgentController.class)
    static class Errors {
        @ExceptionHandler(IllegalArgumentException.class)
        @ResponseStatus(HttpStatus.BAD_REQUEST)
        Map<String, String> bad(IllegalArgumentException e) { return Map.of("error", e.getMessage()); }
    }
}
