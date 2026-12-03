# ADR 055 — Pergunte aos dados: agente com ferramentas, sem IA, com fonte em cada número

- **Status:** aceito
- **Data:** 2026-12-03
- **Issue:** #137 (item #60 do roadmap)

## Contexto

O roadmap pedia um agente que chama as APIs existentes, cita fonte e horário de cada número, mostra as consultas feitas e recusa recomendação. O ponto de um agente com ferramentas é que **o modelo não responde de memória: ele consulta**, e dá para auditar o que consultou. Sem chave de provedor e sem custo, não há modelo de linguagem a usar; o que dá para entregar, e que é a parte que decide a confiabilidade, é o desenho: ferramentas, plano visível e proveniência.

## Decisão

1. **Planejador por regras publicadas** (`domain.agent.AgentPlanner`), sem modelo: ativo citado (por símbolo ou pela primeira palavra do nome, se única e com 4 letras ou mais) chama a ferramenta de sinal e cotação, no máximo três por pergunta, na ordem em que aparecem; palavra de juros, inflação ou câmbio oficial (Selic, CDI, IPCA, inflação, juros, PTAX, dólar, câmbio, Copom) chama as taxas do Banco Central. Pergunta sem nenhuma pista não chama nada. O contrato (pergunta e índice de símbolos para chamadas) permite trocar o planejador por um modelo depois sem mudar o resto.
2. **Duas ferramentas, as que o sistema já tem** (`AgentService`): sinal e cotação de um ativo (preço, nota do motor, sinal, classe de risco, RSI, volatilidade anualizada, queda máxima, Sharpe) e taxas oficiais (Selic, CDI anualizado, IPCA em 12 meses, dólar PTAX).
3. **Cada número vem com a fonte e o horário**: a fonte e o selo de atraso do provedor, o horário da cotação; nas taxas, a série do Banco Central (por exemplo, "BCB/SGS 432") e a data de referência. O que a fonte não trouxe aparece como "não informado", nunca zero.
4. **As consultas feitas são a resposta.** A tela mostra, para cada consulta, a ferramenta, o que foi pedido e a tabela de números. O agente **não calcula nada novo, não interpreta e não prevê**; só formata o que a ferramenta devolveu.
5. **Três desfechos além da resposta:** *recusa* de pedido de recomendação ou previsão (a mesma regra publicada do "Pergunte à Academia", antes de qualquer ferramenta), *sem ferramenta* (diz o que sabe consultar) e *sem dado* (as fontes não responderam).
6. **Carteira do usuário não é ferramenta.** Os dados da carteira só entrariam com consentimento claro e uma ferramenta que respeitasse a autenticação; esta etapa não implementa isso e a tela não pede nada pessoal.
7. Pergunta de 3 a 200 caracteres; fora disso, 400. A rota herda o limite por IP de todas as rotas da API.

## Avaliação

Os testes cobrem a escolha de ferramenta (símbolo, nome, ordem, limite de três, palavras com e sem acento, palavra dentro de outra não casa), a proveniência de todos os números, o "não informado", o ativo sem dado, a recusa sem chamar ferramenta e a pergunta sem ferramenta, com um ativo e dados sintéticos de teste (nunca no produto).

## O que ficou de fora

- **Modelo de linguagem.** Sem chave e sem custo; e, com ele, o risco de inventar passaria a ser o problema principal, o que pede avaliação própria (fidelidade da resposta às consultas) antes de entrar.
- **Perguntas de comparação e de cálculo** ("qual rende mais?", "quanto fica em um ano?"): exigiriam interpretar a pergunta e calcular, e o agente só mostra o que as ferramentas devolvem.
- **Outras ferramentas** (composição de FII, correlação, stress): o planejador tem como acrescentar, uma de cada vez, com as mesmas regras de fonte e horário.

## Consequências

- Pergunta escrita de outro jeito ("e a inflação?") funciona pelas palavras da lista; perguntas fora dela caem em "sem ferramenta", com a lista do que o agente sabe fazer.
- O agente é só um roteador transparente: o valor dele é a auditabilidade, não a esperteza.
