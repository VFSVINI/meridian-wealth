package dev.meridianwealth.domain.seal;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.domain.seal.SealChain.Seal;
import dev.meridianwealth.domain.seal.SealChain.Verification;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SealChainTest {
    private static List<Seal> chain(int n) {
        List<Seal> out = new ArrayList<>();
        Seal prev = null;
        for (int i = 1; i <= n; i++) {
            prev = SealChain.next(prev, "VALIDATION", "2026-12-0" + i + "T12:00:00Z", SealChain.sha256Hex("conteudo " + i));
            out.add(prev);
        }
        return out;
    }

    @Test void sha256MatchesTheKnownVectors() {
        assertThat(SealChain.sha256Hex("")).isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        assertThat(SealChain.sha256Hex("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(SealChain.sha256Hex("ação")).hasSize(64).isEqualTo(SealChain.sha256Hex("ação")).isNotEqualTo(SealChain.sha256Hex("acao"));
    }

    @Test void theFirstSealPointsToGenesisAndEachNextOnePointsToThePrevious() {
        List<Seal> c = chain(3);
        assertThat(c.get(0).seq()).isEqualTo(1);
        assertThat(c.get(0).prevHash()).isEqualTo(SealChain.GENESIS).isEqualTo("0".repeat(64));
        assertThat(c.get(1).prevHash()).isEqualTo(c.get(0).hash());
        assertThat(c.get(2).prevHash()).isEqualTo(c.get(1).hash());
        assertThat(c.get(2).seq()).isEqualTo(3);
        assertThat(c).extracting(Seal::hash).doesNotHaveDuplicates();
    }

    @Test void theHashCoversEveryFieldAndIsReproducibleFromThePublishedPreimage() {
        Seal s = chain(1).get(0);
        assertThat(s.hash()).isEqualTo(SealChain.sha256Hex(SealChain.preimage(s.seq(), s.kind(), s.at(), s.payloadHash(), s.prevHash())));
        assertThat(SealChain.preimage(7, "K", "T", "P", "V")).isEqualTo("7|K|T|P|V");
        String base = s.hash();
        assertThat(SealChain.next(null, "OUTRO", s.at(), s.payloadHash()).hash()).isNotEqualTo(base);
        assertThat(SealChain.next(null, s.kind(), "2026-01-01T00:00:00Z", s.payloadHash()).hash()).isNotEqualTo(base);
        assertThat(SealChain.next(null, s.kind(), s.at(), SealChain.sha256Hex("outro")).hash()).isNotEqualTo(base);
        assertThat(SealChain.next(null, s.kind(), s.at(), s.payloadHash()).hash()).as("mesmos campos, mesmo hash").isEqualTo(base);
    }

    @Test void anIntactChainVerifiesAndAnEmptyOneToo() {
        Verification v = SealChain.verify(chain(5));
        assertThat(v.valid()).isTrue();
        assertThat(v.checked()).isEqualTo(5);
        assertThat(v.brokenAtSeq()).isNull();
        assertThat(v.reason()).isNull();
        assertThat(SealChain.verify(List.of()).valid()).isTrue();
        assertThat(SealChain.verify(List.of()).checked()).isZero();
    }

    @Test void changingAnyFieldOfAnOldSealBreaksTheChainAtThatSeal() {
        List<Seal> c = chain(4);
        Seal s = c.get(1);
        List<Seal> tampered = new ArrayList<>(c);
        tampered.set(1, new Seal(s.seq(), s.kind(), s.at(), SealChain.sha256Hex("reescrito"), s.prevHash(), s.hash()));
        Verification v = SealChain.verify(tampered);
        assertThat(v.valid()).isFalse();
        assertThat(v.brokenAtSeq()).isEqualTo(2L);
        assertThat(v.checked()).isEqualTo(1);
        assertThat(v.reason()).contains("hash não confere");
        tampered.set(1, new Seal(s.seq(), s.kind(), "2020-01-01T00:00:00Z", s.payloadHash(), s.prevHash(), s.hash()));
        assertThat(SealChain.verify(tampered).brokenAtSeq()).isEqualTo(2L);
    }

    @Test void rewritingASealAndItsHashStillBreaksTheNextOneBecauseItPointsToTheOldHash() {
        List<Seal> c = chain(3);
        Seal forged = SealChain.next(c.get(0), "VALIDATION", c.get(1).at(), SealChain.sha256Hex("falsificado"));
        List<Seal> tampered = new ArrayList<>(c);
        tampered.set(1, forged);
        Verification v = SealChain.verify(tampered);
        assertThat(v.valid()).isFalse();
        assertThat(v.brokenAtSeq()).isEqualTo(3L);
        assertThat(v.reason()).contains("não aponta para o anterior");
    }

    @Test void gapsReorderingAndWrongFirstSealAreDetected() {
        List<Seal> c = chain(3);
        Verification gap = SealChain.verify(List.of(c.get(0), c.get(2)));
        assertThat(gap.valid()).isFalse();
        assertThat(gap.brokenAtSeq()).isEqualTo(3L);
        assertThat(gap.reason()).contains("sequência");
        assertThat(SealChain.verify(List.of(c.get(1), c.get(0))).valid()).isFalse();
        Verification noGenesis = SealChain.verify(List.of(c.get(1), c.get(2)));
        assertThat(noGenesis.valid()).isFalse();
        assertThat(noGenesis.brokenAtSeq()).isEqualTo(2L);
        Seal wrongGenesis = new Seal(1, "K", "T", "P", "1".repeat(64), SealChain.sha256Hex(SealChain.preimage(1, "K", "T", "P", "1".repeat(64))));
        assertThat(SealChain.verify(List.of(wrongGenesis)).reason()).contains("não aponta para o anterior");
    }
}
