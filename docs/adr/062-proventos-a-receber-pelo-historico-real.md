# ADR 062 — Proventos a receber: previsão pela repetição do histórico real de pagamentos

- **Status:** aceito
- **Data:** 2026-12-17
- **Issue:** #164

## Contexto

O usuário quer lançar o que tem e ver quanto cada ativo deve pagar de dividendos, rendimentos e JCP no mês, no trimestre, no semestre e no ano, e quanto mais receberia se comprasse mais cotas. Regra do projeto (ADR 004): só dado real, "não informado" nunca vira zero, nada é inventado. Medido em 2026-12-17: o endpoint de gráfico da Yahoo que o projeto já usa devolve, com `events=div`, o histórico de dividendos por cota de ações e fundos imobiliários (HGLG11 e outros FIIs: 24 pagamentos mensais em 2 anos; PETR4: 5 pagamentos em 12 meses, entre dividendos e JCP; AAPL: 4 por ano), sem chave e sem custo novo.

## Decisão

1. **Fonte única e real:** `YahooClient.dividends` (5 anos, barra mensal, `events=div`), atrás da porta `DividendHistoryPort`, com cache de 12 h (o passado não muda e a carteira consulta vários ativos de uma vez). A data é a da Yahoo (ex-dividendo); o dinheiro cai alguns dias depois, e a tela diz isso.
2. **Regra de previsão pública, sem modelo escondido (`IncomeForecast`, domínio puro):** a agenda dos próximos 12 meses repete os pagamentos dos últimos 12 meses, cada um um ano depois. Respeita a sazonalidade (ações pagam em meses específicos, FIIs todo mês) e não inventa crescimento. A faixa usa o menor e o maior pagamento dos últimos 12 meses e só existe com 3 ou mais pagamentos; com menos, a tela diz "faixa não informada". A frequência (mensal, trimestral, semestral, anual, irregular) sai da contagem de pagamentos. A variação contra os 12 meses anteriores só aparece quando o histórico cobre 23 meses ou mais.
3. **Sem dado, sem previsão:** ativo sem código de mercado (Tesouro, CDB, fundo da CVM), sem fonte que respondeu ou sem pagamento nos últimos 12 meses aparece com o motivo e fica fora dos totais; o painel diz quantas posições entram e quantas não.
4. **Moeda:** posição em BRL entra como está; posição em USD usa o PTAX que a carteira já usa; outra moeda ou câmbio ausente deixa o valor em reais como "não informado".
5. **API:** `GET /api/me/income` (carteira do usuário logado) e `GET /api/income/{símbolo}?quantity=&fx=` (simulação de uma quantidade de qualquer ativo do universo, sem login, sem gravar nada). Valores em `BigDecimal`, 2 casas; o aviso (passado não garante futuro, valores brutos, sem imposto, datas ex-dividendo) vem na resposta.
6. **Tela:** aba "Proventos" em Minha Carteira: quatro totais (próximo mês, 3, 6 e 12 meses, cada um com a faixa), barras dos próximos 12 meses, tabela por ativo (quantidade, frequência, yield de 12 meses quando há cotação, valor por cota, total e próximos pagamentos), lista das posições sem dado e o simulador "e se eu comprar mais?".

## Fora desta decisão

- Imposto (JCP 15% na fonte, retenção nos EUA): o aviso informa, a conta não desconta.
- Previsão por modelo (crescimento, reajuste, regime de caixa dos FIIs) e dados de fundos da CVM (rendimento por cota fora da Yahoo).
- Data de pagamento oficial (a fonte só traz a ex-dividendo).

## Consequências

- Uma chamada à Yahoo por ativo da carteira na primeira consulta de cada 12 h, em segundo plano e pelo mesmo limitador da Yahoo; falha ou limite vira "sem dado" para aquele ativo, nunca erro da tela.
- A previsão é tão boa quanto a regularidade do ativo: quem mudou a política de distribuição vai errar a faixa, e o aviso diz isso.
