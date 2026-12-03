# ADR 054 — Barras com defeito da fonte são descartadas, nunca preenchidas

- **Status:** aceito
- **Data:** 2026-12-03
- **Issue:** #135

## Contexto

A validação do motor (ADR 049) achou o XPML11 com uma variação de +10.198% numa barra e o tratou como provável desdobramento sem ajuste, excluindo o ativo. Olhando a série da Yahoo, o defeito é outro: **três barras seguidas com fechamento perto de 1,07** entre pregões a cerca de 110, **inclusive no preço ajustado** (`adjclose`), e sem nenhum evento de desdobramento na resposta. O preço volta ao patamar três barras depois. O motor ao vivo tratava isso como retorno de −99% e +10.000%, distorcendo volatilidade, queda máxima e a nota desse ativo.

## Decisão

1. **`CandleGlitches.clean`** (domínio) descarta uma barra quando o fechamento sai do patamar anterior em mais de 50% e **volta** a um patamar a menos de 50% do anterior em até 10 barras; todas as barras do trecho fora do patamar saem.
2. **Só descarta, nunca preenche nem interpola** (ADR 004): a série fica com uma lacuna de três pregões em vez de três preços inventados.
3. **Mudança de patamar que não volta** (desdobramento ou grupamento sem ajuste de verdade) é mantida como veio e vira o novo patamar: nesse caso a série inteira é suspeita e a decisão cabe a quem consome (a validação do motor continua deixando esse ativo de fora, com o motivo na tela).
4. A limpeza roda no ponto único de leitura do gráfico da Yahoo (`YahooClient.parseChart`), então vale para o histórico do motor, o gráfico e o stress test. Cada descarte gera um aviso no log com o símbolo.

## Consequências

- O XPML11 volta a ter volatilidade e queda máxima de mercado no motor ao vivo. O teste usa a resposta real gravada da Yahoo.
- Uma queda ou alta real de mais de 50% numa barra que se desfaça em até 10 barras seria descartada por engano. Em barras diárias isso é implausível para os ativos cobertos, e o limiar está publicado e testado.
- Defeito no **fim** da série (sem barras depois para mostrar a volta) não pode ser distinguido de mudança real e é mantido.
- A causa é da fonte; se a Yahoo corrigir, a regra deixa de agir sozinha.
