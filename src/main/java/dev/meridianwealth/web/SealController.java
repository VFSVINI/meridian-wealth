package dev.meridianwealth.web;

import dev.meridianwealth.application.SealService;
import dev.meridianwealth.domain.seal.SealChain;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Selos de data dos resultados do motor: a cadeia publicada, a verificação e como conferir por conta própria. Prova a data e a integridade, não que o resultado estava certo. */
@RestController
@RequestMapping("/api/seals")
public class SealController {
    static final int LAST = 50;
    static final List<String> HOW_TO_VERIFY = List.of(
            "Cada selo tem o hash SHA-256 do texto \"seq|tipo|data|hash do conteúdo|hash do selo anterior\" (campos separados por barra vertical, sem espaços).",
            "O primeiro selo aponta para 64 zeros. Recalcule o hash de cada selo e confira se o campo \"prevHash\" do seguinte é o hash do anterior: qualquer alteração antiga quebra todos os seguintes.",
            "Para provar a data a um terceiro, guarde o hash da ponta (campo \"head\") em algum lugar que você não controla, por exemplo estampando-o com OpenTimestamps (ots stamp), que o ancora no Bitcoin sem custo.",
            "O selo prova que o resultado existia nesta data e não foi reescrito. Não prova que o resultado estava certo, e a cadeia em memória recomeça se o servidor reiniciar sem banco.");

    public record SealView(long seq, String kind, String at, String payloadHash, String prevHash, String hash) {}

    public record VerificationView(boolean valid, int checked, Long brokenAtSeq, String reason) {}

    public record SealsView(int count, String head, VerificationView verification, boolean truncated, List<SealView> seals, List<String> howToVerify, String genesis) {}

    private final SealService service;

    public SealController(SealService service) { this.service = service; }

    @GetMapping
    public SealsView seals() {
        SealService.Snapshot s = service.snapshot();
        List<SealChain.Seal> all = s.seals();
        List<SealChain.Seal> last = all.subList(Math.max(0, all.size() - LAST), all.size());
        SealChain.Verification v = s.verification();
        return new SealsView(all.size(), s.head(), new VerificationView(v.valid(), v.checked(), v.brokenAtSeq(), v.reason()), all.size() > LAST,
                last.stream().map(x -> new SealView(x.seq(), x.kind(), x.at(), x.payloadHash(), x.prevHash(), x.hash())).toList(), HOW_TO_VERIFY, SealChain.GENESIS);
    }
}
