# ADR 056 — Projeção probabilística com teste de calibração

- **Status:** aceito
- **Data:** 2026-12-03
- **Issue:** #139

## Contexto

A ideia do produto inclui projetar, não só descrever. A validação do motor (ADR 049) mostrou que a **nota** não ordenou o retorno futuro, então a nota não pode ser vendida como previsão. Mas uma projeção **probabilística** é outra coisa e pode ser testada no que ela afirma: um intervalo de 80% deveria conter o retorno realizado em cerca de 80% dos casos. Isso permite prever com honestidade: projetar faixas e publicar o quanto elas acertaram.

## Decisão

1. **Faixas, nunca um preço único.** Para cada ativo e para 5, 20 e 60 barras, os percentis 10, 25, 50, 75 e 90 do retorno, tirados da distribuição **empírica** dos retornos de `h` barras do próprio ativo numa janela de 252 barras que termina na última barra conhecida (sem supor curva normal: as caudas gordas entram). Interpolação linear entre as ordens, mínimo de 60 retornos na janela, e nada é projetado se a janela tem fechamento não positivo.
2. **Centrada em zero.** A média da janela é removida, para a alta ou a queda do passado não virar projeção. Medido: sem isso, a mediana do PETR4 em 60 barras saía +17%, que a tela leria como promessa de alta; com isso, a calibração também melhora (80% em 20 barras: de 69% para 73%; em 60 barras: de 54% para 57%).
3. **Calibração caminhando no tempo.** Em cada data, a faixa é montada só com os dados até ela e conferida contra o retorno realizado das `h` barras seguintes (pontos de teste a `h` barras de distância, para não se sobreporem em cada ativo), somando todos os ativos acompanhados. A cobertura dos intervalos de 50% e de 80% é publicada na tela.
4. **Veredito sobre o intervalo de 80%:** calibrada (cobertura dentro de 5 pontos de proporção de 80%, limite inclusivo), estreita demais (subestima o risco), larga demais (superestima) ou poucos pontos (menos de 100). A tolerância é fixa porque os ativos andam juntos e os pontos de teste valem menos do que o número sugere; a tela diz isso.
5. **Rótulo:** "projeção, não promessa", centrada em zero, descreve quanto o retorno variava e não para onde o preço vai. `GET /api/forecast/{ativo}`; ativo desconhecido responde 404; histórico curto responde `INSUFFICIENT` com a lista de horizontes vazia.

## O que a calibração encontrou (36 ativos, histórico real de cerca de dois anos)

| Horizonte | Pontos de teste | Intervalo de 80% continha o realizado | Leitura |
|---|---|---|---|
| 5 barras | 1.756 | 76% | Calibrada |
| 20 barras | 431 | 73% | Estreita demais |
| 60 barras | 143 | 57% | Estreita demais |

**Leitura honesta:** em horizontes curtos a faixa histórica descreve bem o risco; em horizontes longos ela **subestima** o risco, porque a volatilidade muda de regime e a janela de um ano não enxerga o que vem depois. Quem lê o horizonte de 60 barras deve tratar a faixa como o piso da incerteza. Poucos anos de histórico e ativos correlacionados fazem os pontos de 20 e 60 barras valerem menos do que o número sugere.

## O que ficou de fora

- Modelos mais ricos (volatilidade que muda no tempo, como GARCH, ou escalonamento pela volatilidade recente): são o caminho natural para corrigir o "estreita demais" e devem ser aceitos **só se** passarem neste mesmo teste de calibração.
- Projeção para a carteira: já existe o Monte Carlo (ADR 020); a calibração dele fica como item futuro.
- Previsão do preço central: a mediana é zero por construção; nenhum modelo aqui afirma direção.

## Consequências

- O produto passa a projetar e a dizer, com número, quando a projeção erra para menos.
- Qualquer modelo novo tem a barra pública a superar: a calibração desta tela.
