package dev.meridianwealth.web;

import dev.meridianwealth.application.AcademyService;
import dev.meridianwealth.domain.rag.Bm25Index;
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

/** "Pergunte à Academia": trechos do material próprio com a fonte de cada um. Não gera texto, não inventa número e recusa pedido de recomendação. */
@RestController
@RequestMapping("/api/academy")
public class AcademyController {
    static final String DISCLAIMER = "Conteúdo educacional lido do material do próprio MeridianWealth. Os exemplos numéricos são hipotéticos e nada aqui é recomendação de investimento.";
    static final String REFUSAL = "Eu não indico o que comprar ou vender, nem prevejo preço: isso depende da sua situação e ninguém sabe o que o mercado fará. Posso ajudar a entender os conceitos. Experimente perguntar, por exemplo, "
            + "\"o que é diversificação?\" ou \"como ler o P/VP de um fundo imobiliário?\".";
    static final String NO_MATCH = "Não encontrei isso no material da Academia. Tente outras palavras, ou veja os módulos e o glossário.";

    public record HitView(String id, String kind, String title, String excerpt, String ref, double score, double coverage) {}

    public record AskView(String status, String question, String message, List<HitView> hits, String disclaimer) {}

    private final AcademyService service;

    public AcademyController(AcademyService service) { this.service = service; }

    @GetMapping("/ask")
    public AskView ask(@RequestParam("q") String q) {
        AcademyService.Answer a = service.ask(q);
        String message = switch (a.status()) {
            case REFUSED -> REFUSAL;
            case NO_MATCH -> NO_MATCH;
            case ANSWERED -> "Encontrei " + a.hits().size() + (a.hits().size() == 1 ? " trecho" : " trechos") + " no material, do mais ao menos relevante. O texto abaixo é copiado do material, sem reescrita.";
        };
        return new AskView(a.status().name(), a.question(), message, a.hits().stream().map(AcademyController::view).toList(), DISCLAIMER);
    }

    private static HitView view(Bm25Index.Hit h) {
        return new HitView(h.passage().id(), h.passage().kind(), h.passage().title(), h.excerpt(), h.passage().ref(), h.score(), h.coverage());
    }

    @RestControllerAdvice(assignableTypes = AcademyController.class)
    static class Errors {
        @ExceptionHandler(IllegalArgumentException.class)
        @ResponseStatus(HttpStatus.BAD_REQUEST)
        Map<String, String> bad(IllegalArgumentException e) { return Map.of("error", e.getMessage()); }
    }
}
