# ADR 049 — Validação do motor: a nota ordenou o retorno que veio depois?

- **Status:** aceito
- **Data:** 2026-12-02
- **Issue:** #123 (item #58 do roadmap)

## Contexto

O motor de timing devolve uma nota de −100 a +100 para cada ativo. Até aqui nenhuma tela respondia à pergunta que importa: **essa nota, no passado, anda junto com o retorno que veio depois?** Responder sem cuidado é fácil de fazer mal: usar o futuro dentro da nota (vazamento), comparar janelas sobrepostas como se fossem independentes, ou publicar só o número bonito. A validação roda sem IA e sem custo: é só conta sobre o histórico que o produto já lê.

## Decisão

1. **Sem vazamento do futuro.** A nota de cada dia é recalculada com o motor real usando só as barras até aquele dia (o benchmark também é cortado na barra). Dois testes provam: mudar as barras posteriores não muda a nota anterior. O risco macro de hoje fica de fora (vale 0), porque o de cada dia passado não existe.
2. **Retorno futuro** = acumulado nas próximas 5, 20 e 60 barras. A medida central é a **correlação de postos de Spearman** (robusta a retornos extremos) entre a nota e esse retorno.
3. **Intervalo de 95% por bootstrap em blocos.** Janelas sobrepostas não são independentes; os blocos têm o tamanho da janela, por ativo, e o número de observações independentes (n / janela) é mostrado. Semente fixa (2026) e 300 reamostragens: o mesmo histórico dá o mesmo resultado. **Exceção à regra de aleatoriedade do ArchUnit** (como o ADR 020 fez para o Monte Carlo): `domain.validation` pode usar gerador com semente, nunca sem.
4. **Veredito conservador.** Intervalo todo acima de zero = relação positiva; todo abaixo = relação inversa; inclui zero = **sem evidência**; menos de 30 observações independentes = amostra pequena. A tela e a API usam essas palavras, sem eufemismo.
5. **Taxa de acerto por faixa de nota** (Vender, Realizar, Neutro, Acumular, Comprar) com intervalo de 95%, sempre ao lado da média geral: uma faixa só diz algo se o intervalo dela fica fora da média.
6. **Estratégia contra comprar e segurar:** comprar quando a nota chega a 40 e sair abaixo disso, com a nota de hoje decidindo a posição de amanhã, custo de 0,1% por troca (suposição do produto, declarada), Sharpe e maior queda ao lado do retorno, porque a estratégia fica fora do mercado quase todo o tempo.
7. **Dado suspeito fica de fora e a tela diz.** Ativo com salto de mais de 50% numa barra (provável desdobramento ou grupamento sem ajuste na fonte) é excluído com o motivo. O XPML11 aparece na fonte com uma barra de +10.198%; sem a exclusão ele sozinho contaminaria o resultado.
8. **Cálculo em segundo plano, com cache de 1 hora.** `GET /api/validation` responde na hora com `COMPUTING` ou `READY`; falha de fonte espera 2 minutos para tentar de novo. A rota não entra no limite curto de rotas pesadas, porque a tela consulta enquanto calcula.

## O que a validação encontrou (histórico real, 35 ativos, 486 a 500 barras diárias)

| Horizonte | Correlação | Intervalo de 95% | Veredito |
|---|---|---|---|
| 5 barras | −0,053 | −0,079 a −0,021 | Relação inversa |
| 20 barras | −0,071 | −0,121 a −0,015 | Relação inversa |
| 60 barras | −0,059 | −0,101 a +0,051 | Sem evidência |

A faixa "Comprar" teve acerto de 42% (5 barras) e 36% (20 barras), abaixo da média geral de cerca de 48% a 50%. A estratégia bateu comprar e segurar em 18 de 35 ativos, com Sharpe médio de −0,10 contra −0,03, mas com maior queda média de 14% contra 37%, por ficar em mercado só 5% do tempo.

**Leitura honesta:** neste período (cerca de dois anos), a nota **não** ordenou o retorno futuro; nos horizontes curtos a relação foi levemente inversa, o que é compatível com o motor ser dominado por indicadores de tendência e reversão à média de curto prazo. Dois anos e ativos que andam juntos são pouco para concluir. O resultado é publicado como está e vira a lista de trabalho para recalibrar o motor, nunca é escondido.

## Consequências

- O produto passa a poder dizer "sem evidência" sobre o próprio motor. Isso custa conforto e compra credibilidade.
- Os pesos do motor foram escolhidos pelo produto, sem ajuste a estes dados; por isso todo o histórico conta como fora da amostra. Se os pesos forem recalibrados com base nesta tela, será preciso separar treino e teste.
- O histórico que a fonte entrega é curto (cerca de dois anos); o número de observações independentes é bem menor que o de pontos.
- Achado tratado à parte: o motor ao vivo também era afetado pelas barras do XPML11. A causa não era desdobramento sem ajuste, e sim três barras com preço 100 vezes menor que depois voltam ao patamar; foi corrigido descartando-as (ADR 054).
