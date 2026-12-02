package dev.meridianwealth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.meridianwealth.domain.rag.Bm25Index.Passage;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class AcademyServiceTest {
    private static final List<Passage> P = List.of(new Passage("a", "CHAPTER", "Juros compostos", "Juros compostos são juros sobre juros. O tempo multiplica o efeito.", "#/academia/m1/a"),
            new Passage("b", "CHAPTER", "Diversificação", "Diversificar é não colocar tudo no mesmo ativo.", "#/academia/m1/b"));

    private static AcademyService service(AtomicInteger loads) {
        return new AcademyService(() -> {
            loads.incrementAndGet();
            return P;
        });
    }

    @Test void answersWithPassagesRefusesAdviceAndAdmitsWhenItDoesNotKnow() {
        AcademyService s = service(new AtomicInteger());
        assertThat(s.ask("O que são juros compostos?").status()).isEqualTo(AcademyService.Status.ANSWERED);
        assertThat(s.ask("O que são juros compostos?").hits().get(0).passage().id()).isEqualTo("a");
        assertThat(s.ask("Devo comprar ações agora?").status()).isEqualTo(AcademyService.Status.REFUSED);
        assertThat(s.ask("Devo comprar ações agora?").hits()).isEmpty();
        assertThat(s.ask("Qual a capital da França?").status()).isEqualTo(AcademyService.Status.NO_MATCH);
    }

    @Test void refusalComesBeforeAnySearchAndTheIndexIsBuiltOnceOnDemand() {
        AtomicInteger loads = new AtomicInteger();
        AcademyService s = service(loads);
        s.ask("Vai subir amanhã?");
        assertThat(loads.get()).as("recusar não precisa do material").isZero();
        s.ask("juros compostos");
        s.ask("diversificação");
        assertThat(loads.get()).isEqualTo(1);
        assertThat(s.passages()).isEqualTo(2);
    }

    @Test void theSameQuestionIsCachedAndKeepsTheAskedText() {
        AcademyService s = service(new AtomicInteger());
        AcademyService.Answer first = s.ask("juros compostos");
        AcademyService.Answer again = s.ask("Juros Compostos?");
        assertThat(again.hits()).isEqualTo(first.hits());
        assertThat(again.question()).isEqualTo("Juros Compostos?");
    }

    @Test void rejectsEmptyShortAndTooLongQuestions() {
        AcademyService s = service(new AtomicInteger());
        assertThatThrownBy(() -> s.ask(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.ask("  ab ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.ask("x".repeat(AcademyService.MAX_QUESTION + 1))).isInstanceOf(IllegalArgumentException.class);
        assertThat(s.ask("x".repeat(AcademyService.MAX_QUESTION)).status()).isEqualTo(AcademyService.Status.NO_MATCH);
    }

    @Test void theCacheIsBoundedSoAVisitorCannotFillTheMemory() {
        AcademyService s = service(new AtomicInteger());
        for (int i = 0; i < AcademyService.CACHE * 3; i++) s.ask("pergunta numero " + i + " sobre juros");
        assertThat(s.ask("juros compostos").status()).isEqualTo(AcademyService.Status.ANSWERED);
    }
}
