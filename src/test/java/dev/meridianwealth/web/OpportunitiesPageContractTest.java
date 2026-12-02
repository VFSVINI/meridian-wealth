package dev.meridianwealth.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.meridianwealth.testsupport.StaticPage;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** Oportunidades no visual Cosmos (item #55): o radar só desenha a resposta do servidor, e a tela diz em voz alta que é leitura de condições, nunca previsão. */
class OpportunitiesPageContractTest {

    @Test
    void thePageAsksTheQuestionHasProfileHorizonAndClassFiltersTheRadarTheDetailTheCardsAndThePublishedRule() throws IOException {
        String html = StaticPage.file("index.html");
        assertThat(html).contains("Quais ativos estão numa boa janela para o meu perfil?").contains("id=\"opProf\"").contains("id=\"opHor\"").contains("id=\"opCls\"").contains("id=\"opRadar\"").contains("id=\"opDet\"")
                .contains("id=\"opCards\"").contains("Como calculamos (regra publicada)").contains("href=\"#/perfil\"");
        assertThat(html).contains("Leitura de condições, não previsão.").contains("Nenhum indicador sabe o que o preço fará amanhã").contains("<script src=\"/oportunidades.js\"></script>");
        assertThat(StaticPage.file("app.js")).as("a entrada de navegação deixou de ser 'em breve'").contains("['oportunidades','Oportunidades']").doesNotContain("'item #55'");
    }

    @Test
    void everyNumberComesFromTheServerAndTheRuleShownIsTheOneTheServerPublishes() throws IOException {
        String js = StaticPage.file("oportunidades.js");
        assertThat(js).contains("/api/opportunities?profile=").contains("OP.data.rule").contains("r.weights[k]").contains("r.favorableFrom").contains("r.volatilityCap").doesNotContain("Math.random");
        assertThat(js).as("a tela não recalcula nota nem veredito").doesNotContain("FAVORABLE_FROM");
        assertThat(js).contains("Descreve hoje; não prevê o futuro.").contains("Fundamentos (preço sobre valor patrimonial, renda) não entram").contains("Pesos e cortes são definições do produto, sem fonte externa");
    }

    @Test
    void outOfProfileAndEmptyStatesAreSaidNotHiddenAndTheRadarHasATextAlternative() throws IOException {
        String js = StaticPage.file("oportunidades.js");
        assertThat(js).contains("Fora do perfil").contains("acima do teto").contains("Nenhum ativo em janela favorável para este perfil e horizonte agora").contains("nada é forçado");
        assertThat(js).contains("Radar de janelas: cada ponto é um ativo").contains("Os cartões e o detalhe trazem os mesmos números em texto.").contains("tabindex=\"0\" role=\"button\"").contains("e.key === 'Enter'");
        assertThat(js).as("o redesenho devolve o foco ao mesmo elemento").contains("n.focus({preventScroll: true})").contains("['opp', 'oph', 'opc', 'ops', 'opa']");
        assertThat(StaticPage.file("cosmos.css")).contains(".op-d.out{stroke-dasharray:2 2}");
        assertThat(js).as("no celular os números do eixo e o título do eixo não se sobrepõem").contains("B = 50,").contains("y=\"${H - 30}\" text-anchor=\"middle\" class=\"op-tk\"").contains("y=\"${H - 6}\"");
    }
}
