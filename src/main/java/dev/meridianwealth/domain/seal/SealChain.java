package dev.meridianwealth.domain.seal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Cadeia de selos: cada selo guarda o hash (SHA-256) do conteúdo selado e o hash do selo anterior, e o próprio hash cobre tudo isso. Mudar qualquer selo antigo muda o hash dele e
 * quebra o encadeamento de todos os seguintes, e qualquer pessoa pode recalcular a cadeia só com os campos publicados. Prova que o conteúdo existia na data registrada e que não foi
 * reescrito depois, desde que alguém tenha guardado o hash da ponta; não prova que o conteúdo estava certo.
 */
public final class SealChain {
    public static final String GENESIS = "0".repeat(64);

    public record Seal(long seq, String kind, String at, String payloadHash, String prevHash, String hash) {}

    public record Verification(boolean valid, int checked, Long brokenAtSeq, String reason) {}

    private SealChain() {}

    public static String sha256Hex(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** O texto exato que entra no hash do selo; é o que quem verifica por conta própria precisa reproduzir. */
    public static String preimage(long seq, String kind, String at, String payloadHash, String prevHash) {
        return seq + "|" + kind + "|" + at + "|" + payloadHash + "|" + prevHash;
    }

    /** O próximo selo da cadeia; {@code prev} nulo começa uma cadeia nova. */
    public static Seal next(Seal prev, String kind, String at, String payloadHash) {
        long seq = prev == null ? 1 : prev.seq() + 1;
        String prevHash = prev == null ? GENESIS : prev.hash();
        return new Seal(seq, kind, at, payloadHash, prevHash, sha256Hex(preimage(seq, kind, at, payloadHash, prevHash)));
    }

    /** Recalcula a cadeia inteira, do primeiro ao último selo. */
    public static Verification verify(List<Seal> chain) {
        Seal prev = null;
        int n = 0;
        for (Seal s : chain) {
            long wantSeq = prev == null ? 1 : prev.seq() + 1;
            String wantPrev = prev == null ? GENESIS : prev.hash();
            if (s.seq() != wantSeq) return new Verification(false, n, s.seq(), "sequência fora de ordem ou com buraco");
            if (!wantPrev.equals(s.prevHash())) return new Verification(false, n, s.seq(), "o selo não aponta para o anterior");
            if (!sha256Hex(preimage(s.seq(), s.kind(), s.at(), s.payloadHash(), s.prevHash())).equals(s.hash())) return new Verification(false, n, s.seq(), "o hash não confere com o conteúdo do selo");
            prev = s;
            n++;
        }
        return new Verification(true, n, null, null);
    }
}
