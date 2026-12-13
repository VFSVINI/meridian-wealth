# ADR 060 — Risco, benchmark por classe e radar de janelas dos fundos

- **Status:** aceito
- **Data:** 2026-12-12
- **Issue:** #157

## Contexto

A etapa 2 (ADR 059) mostra o retorno do fundo contra o CDI. Quem analisa um fundo olha também o risco que correu para entregar esse retorno, o índice certo para comparar (o CDI não serve para um fundo de ações) e o porte do fundo. Os outros ativos da plataforma já têm um radar de janelas (`OpportunityRadar`, item #55): leitura das condições de hoje por perfil e horizonte, com regra pública, sem prever preço e sem recomendar. Fundos precisam do mesmo tratamento, só com dado real.

## Decisão

1. **Risco de 12 meses, pré-calculado offline.** `scripts/build-fund-returns.py` passa a gravar, no mesmo `fund-returns.tsv` (agora 1,8 MB), sete colunas por fundo: volatilidade anualizada (desvio-padrão dos retornos entre cotas seguidas vezes a raiz de 252), queda máxima (maior queda do pico ao vale), Sharpe contra o CDI (`(retorno - CDI) / volatilidade`), meses positivos (de 12), pior mês, o código do benchmark e o retorno dele na janela do fundo. Só entra cota real: a volatilidade, a queda e o Sharpe exigem 180 cotas na janela; os meses exigem as 13 cotas de fim, fim - 1 mês, ..., fim - 12 meses (cada uma a até 7 dias da data-alvo). O Sharpe fica vazio com volatilidade abaixo de 0,5% ao ano (a razão explodiria sem sentido). Campo faltando é "não informado", nunca zero.
2. **Benchmark por classe (regra pública).** Ações: Ibovespa (`^BVSP`, fechamento, Yahoo Finance). Cambial: dólar PTAX de venda (Olinda do BCB, o mesmo serviço do `BcbClient`). FMP-FGTS e fundo sem classe: nenhum (comparar não representa o fundo). As demais, entre elas renda fixa e multimercado: CDI (SGS 12). O retorno do benchmark é medido entre a primeira e a última cota usadas no retorno do fundo, com o último fechamento em ou antes de cada data (no máximo 5 dias antes). **O IPCA ficou de fora:** é mensal e não casa com as janelas diárias de cada fundo sem inventar interpolação, e a série do SGS não respondeu no momento da medição. Fundos indexados à inflação usam o CDI, e a tela diz qual benchmark foi usado.
3. **Radar de fundos no domínio** (`FundRadar`, no formato do `OpportunityRadar`). Cinco fatores de 0 a 1: retorno contra o benchmark (-10 p.p. vale 0, 0 vale 0,5, +10 p.p. vale 1), risco (metade volatilidade, metade queda máxima, 30% vale 0), Sharpe (-0,5 vale 0, 2 vale 1), consistência (70% meses positivos, 30% pior mês) e porte (patrimônio de R$ 1 mi a R$ 1 bi e cotistas de 10 a 10 mil, em escala logarítmica). Pesos por perfil (conservador pesa o risco; agressivo pesa o excesso sobre o benchmark), ajustados pelo horizonte, cada linha somando 100. Veredito: nota de 65 ou mais é favorável, de 45 a 64 observar, abaixo aguardar. **Fora do perfil** quando a volatilidade passa do teto (conservador 5%, moderado 12%, arrojado 25%, agressivo sem teto), seja qual for a nota.
4. **Sem dado, sem nota.** Fator sem dado sai da conta (nunca vira zero): os pesos dos presentes são refeitos para somar 100. Se os presentes pesarem menos de 50 pontos, o veredito é **dados insuficientes** e não há nota. Cada fator nítido vira uma frase com o número real, em "por que sim" (nota de 0,6 para cima) ou "por que talvez não" (0,4 para baixo); o fator que ficou de fora é listado como "não informado".
5. **API.** `GET /api/funds/browse` ganha `profile` e `horizon` (mesmos valores do radar de ativos) e devolve, por fundo, `perf.risk` (inclusive o excesso sobre o benchmark em p.p.) e `radar`; ordena também por `sharpe12m` (maior primeiro) e `mdd12m` (menor queda primeiro), com quem não tem a métrica no fim. Novo `GET /api/funds/{cnpj}` (14 dígitos; 400 se inválido, 404 se não está no catálogo) devolve o fundo com a regra pública (pesos, teto, cortes). O aviso diz que é leitura de condições, que rentabilidade passada não garante futura e que não é ordem nem recomendação. Os limites de página e de filtro da etapa 1 não mudam (CodeQL).
6. **Tela.** Na visão Fundos: seletores de perfil (o do usuário logado por padrão) e horizonte, as novas ordenações, uma linha de risco e benchmark por fundo e um `<details>` com o veredito, a nota e os dois lados.

## Fora desta decisão

- Composição da carteira (arquivo CDA da CVM): é a etapa seguinte, com pré-cálculo próprio para não pesar no heap do Render.
- Taxas de administração e performance; IPCA como benchmark; qualquer recomendação de compra ou venda.

## Consequências

- Os números envelhecem até a próxima geração manual (`python -I scripts/build-fund-returns.py <pasta-dos-zips> src/main/resources/catalog/funds.tsv src/main/resources/catalog/fund-returns.tsv`); a data aparece no selo e na cota de cada fundo. O script depende de três fontes públicas (CVM, BCB e Yahoo Finance) e repete a chamada de rede até 4 vezes.
- Os pesos, tetos e cortes são decisão do produto, publicados no código e no endpoint; não são calibrados por backtest. A tela os apresenta como leitura de condições, não como previsão.
- Fundo com poucos cotistas ou pouco patrimônio pode ter nota alta em retorno e risco; o fator de porte e a razão "fundo pequeno ou concentrado" sinalizam isso, mas não o excluem.
