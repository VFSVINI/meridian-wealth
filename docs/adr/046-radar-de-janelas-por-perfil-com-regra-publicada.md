# ADR 046 — Radar de janelas por perfil, com a regra publicada

- **Status:** aceito
- **Data:** 2026-11-30
- **Issue:** #115 (item #55 do roadmap)

## Contexto

O protótipo Cosmos pede "quais ativos estão numa boa janela para o meu perfil?": um radar com veredito (favorável, observar, aguardar, fora do perfil), uma nota por ativo, os fatores que a compõem e a regra à vista. É o ponto onde um produto de investimento mais facilmente vira promessa: uma nota de 0 a 100 parece uma recomendação. O projeto não recomenda nem prevê (ADR 004 e o rodapé legal).

## Decisão

1. **Só métricas que o motor já calcula**, de preço e risco: desvio da média (z), RSI, força relativa contra o benchmark, volatilidade e queda máxima, Sharpe e a relação risco e retorno. O protótipo mostrava também P/VP, renda (DY) e momento de 12 meses; **não entram**: não são calculados para todo ativo e uma nota com fatores que existem só para alguns tipos compararia coisas diferentes. A tela diz isso na regra.
2. **Regra pura e pública** (`OpportunityRadar`, no domínio): seis fatores de 0 a 1 com âncoras escritas (por exemplo, RSI 45 vale 1 e 0 ou 90 valem 0), pesos por perfil (conservador pesa o risco; agressivo pesa momento e assimetria) deslocados pelo horizonte (curto prazo pesa força e momento; longo prazo pesa preço e risco), cada conjunto somando 100. Cortes: 65 ou mais é favorável, de 45 a 64 observar, abaixo aguardar. Tudo definição do produto, sem fonte externa, e a API devolve a regra junto com os itens para a tela exibi-la sem recalcular.
3. **Teto de volatilidade por perfil** (25%, 45% e 70% ao ano; o agressivo não tem teto): ativo acima do teto é "fora do perfil", seja qual for a nota, e vem ao final da lista com a nota ainda calculada. Perfil e horizonte mudam o resultado de verdade, e os testes provam isso.
4. **Índices ficam fora** (são referência, não negociáveis, como na taxonomia); quem o motor não consegue avaliar por falta de barras não entra, e a tela mostra quantos foram avaliados.
5. **Linguagem de condições, nunca de previsão:** "leitura de condições, não previsão" no topo, "descreve hoje; não prevê o futuro" em cada detalhe, e "nada é forçado" quando nenhum ativo está em janela favorável.
6. **A tela não recalcula nada:** só desenha a resposta de `GET /api/opportunities`; um teste de contrato trava isso.

## Consequências

- Um teste de domínio já pegou um defeito de desenho: o perfil agressivo no curto prazo zerava o peso do risco; o peso-base do risco desse perfil subiu para 12 e o piso ficou em 2.
- A nota é estável e explicável, mas é tão boa quanto as métricas do motor; um ativo "favorável" pode cair amanhã.
- O histórico de 12 meses das condições do protótipo não foi feito: exigiria recalcular a regra sobre as barras antigas.
