package dev.meridianwealth.domain.rag;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AdviceGuardTest {
    @Test void refusesRequestsForRecommendationOrForecastRegardlessOfCaseAccentsAndPunctuation() {
        assertThat(AdviceGuard.isAdviceRequest("Devo comprar Petrobras agora?")).isTrue();
        assertThat(AdviceGuard.isAdviceRequest("DEVO  VENDER, minhas ações!!")).isTrue();
        assertThat(AdviceGuard.isAdviceRequest("O bitcoin vai subir amanhã?")).isTrue();
        assertThat(AdviceGuard.isAdviceRequest("Vale a pena comprar esse FII")).isTrue();
        assertThat(AdviceGuard.isAdviceRequest("me recomenda algo")).isTrue();
    }

    @Test void everyPublishedPatternIsItselfRefused() {
        assertThat(AdviceGuard.patterns()).allSatisfy(pt -> assertThat(AdviceGuard.isAdviceRequest(pt)).as(pt).isTrue());
    }

    @Test void educationalQuestionsAndNullAreNotRefused() {
        assertThat(AdviceGuard.isAdviceRequest("O que é um fundo imobiliário?")).isFalse();
        assertThat(AdviceGuard.isAdviceRequest("Como comprar um fundo imobiliário na prática?")).isFalse();
        assertThat(AdviceGuard.isAdviceRequest("O que é vender a descoberto?")).isFalse();
        assertThat(AdviceGuard.isAdviceRequest(null)).isFalse();
        assertThat(AdviceGuard.isAdviceRequest("")).isFalse();
    }
}
