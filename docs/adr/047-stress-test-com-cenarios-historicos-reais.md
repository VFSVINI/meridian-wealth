# ADR 047 — Stress test com cenários históricos reais

- **Status:** aceito
- **Data:** 2026-12-01
- **Issue:** #119 (item #35 do roadmap, absorvido pelo #56)

## Contexto

O roadmap pedia "stress testing com cenários históricos reais". Um stress test costuma ser feito com choques inventados ("e se tudo cair 20%?"), o que contraria o ADR 004. O que dá para fazer com honestidade é mostrar o que **realmente aconteceu** com cada ativo em janelas de crise passadas e aplicar isso aos valores de hoje.

## Decisão

1. **Cinco janelas reais**, com datas escolhidas pelo produto: crise financeira global (12/09/2008 a 09/03/2009), taper tantrum (21/05 a 24/06/2013), delação da JBS (17 a 18/05/2017), crash da COVID-19 (19/02 a 23/03/2020) e alta de juros e inflação (03/01 a 12/10/2022). As variações de referência (S&P 500 em dólar e Ibovespa em reais) **saem das próprias séries**, não da memória: o teste de integração com dados reais conferiu, por exemplo, S&P 500 em −46,0% na crise de 2008, −34,1% na COVID e Ibovespa em −8,8% no dia da JBS.
2. **Variação de cada ativo = fechamento do fim da janela sobre o do começo**, lido da série real (Yahoo, diário). Vale o último fechamento até 7 dias antes da data (feriado e fim de semana); além disso a série não cobre a data. Ativo em dólar recebe também a **variação real do câmbio** na janela: `(1 + r) × (1 + câmbio) − 1`; sem a série do câmbio ele fica de fora em vez de ser convertido por palpite.
3. **Cobertura em vez de chute:** ativo que não existia na época (um FII criado em 2010 numa janela de 2008, o Bitcoin antes de 2014), ou sem série, **fica de fora e a tela diz**; a resposta traz a cobertura (percentual da carteira com dado), o impacto sobre o total e o impacto sobre a parte coberta, para um não ser confundido com o outro.
4. **Impacto aplicado ao valor de hoje:** o percentual da janela multiplica o valor atual em reais de cada posição. É "o que aconteceria com a carteira de hoje se cada ativo repetisse o que fez", não "o que a sua carteira perdeu".
5. **O passado não muda:** a série de cada ativo (de 14 dias antes da primeira janela a 14 dias depois da última) é buscada uma vez e guardada (no máximo 150 séries, a mais antiga sai primeiro: o catálogo tem milhares de símbolos e um visitante poderia pedi-los um a um até encher a memória); falha da fonte é lembrada só por 10 minutos (no máximo 1.000 lembranças). Rota de cálculo pesado, com o limite curto de 10 por minuto por IP (como o Monte Carlo): a primeira consulta de uma carteira pode fazer até 30 chamadas à Yahoo.
6. **Linguagem:** "retrato do passado, não uma previsão"; a carteira vem na requisição, não é gravada nem registrada em log.
7. **Dado histórico por data de pregão no fuso da bolsa** (a Yahoo marca a barra na abertura, que em UTC cai no dia anterior em Tóquio e Sydney).

## Consequências

- Só vale para ativos com símbolo de mercado (universo curado ou catálogo); posições "por tipo" (Tesouro, LCI, fundos sem cotação) ficam de fora e a tela conta quantas.
- A fonte é a Yahoo, gratuita e sem garantia de série completa para todo ativo; ausência vira "sem dado nessa janela".
- Janelas curtas dependem do fechamento exato do dia: um erro de um dia na série mudaria o resultado.
