# ADR 053 — Selo de data dos resultados do motor com hash encadeado

- **Status:** aceito
- **Data:** 2026-12-03
- **Issue:** #133 (item #66 do roadmap; parte 2 do plano do ADR 051)

## Contexto

A Validação do motor (ADR 049) mostra, com números, que a nota do motor não ordenou o retorno futuro. Resultado de validação é fácil de maquiar depois: basta rodar de novo com outro recorte e guardar o melhor. Para o resultado publicado ser crível, é preciso poder provar que ele existia numa data e não foi reescrito.

## Decisão

1. **Cadeia de selos.** Cada resultado novo da validação recebe um selo: `seq`, tipo, data do servidor, SHA-256 do conteúdo canônico do resultado, hash do selo anterior e o hash do próprio selo, calculado sobre o texto `seq|tipo|data|hash do conteúdo|hash anterior`. O primeiro aponta para 64 zeros. Mudar qualquer selo antigo muda o hash dele e quebra o encadeamento de todos os seguintes; a verificação recalcula a cadeia inteira.
2. **Conteúdo canônico.** Texto estável com os números da validação (ativos, barras, por horizonte: observações, correlação, intervalo, veredito e acerto por faixa; estratégia; ativos excluídos), sem a hora do cálculo. Mesmo resultado, mesmo texto. Resultado igual ao do último selo do mesmo tipo **não gera selo novo** (o cálculo roda de hora em hora e quase sempre repete).
3. **Só acrescenta.** No PostgreSQL (migração V4): chave primária na sequência (duas gravações com a mesma sequência não bifurcam a cadeia), `hash` único, e um gatilho que bloqueia UPDATE e DELETE. Sem banco, a cadeia fica em memória e **recomeça no reinício**; a API e a tela dizem isso.
4. **Público e verificável.** `GET /api/seals` devolve a cadeia (os 50 últimos selos, com a verificação feita sobre todos), o hash da ponta, o selo de gênese e os passos para conferir por conta própria. A página Validação do motor mostra o painel, e uma cadeia quebrada aparece como "cadeia quebrada no selo N", sem eufemismo.
5. **Falha de selar não esconde o resultado.** O selo roda depois do cálculo, e uma exceção dele é engolida: o resultado aparece de qualquer forma.

## O que o selo prova e o que não prova

Prova que o resultado existia na data do servidor e que a cadeia não foi alterada depois, **para quem guardou o hash da ponta**. Sem isso, quem controla o servidor poderia refazer a cadeia inteira e publicar uma nova. Por isso a tela convida a guardar o hash da ponta em lugar que o dono do servidor não controla, e o caminho gratuito para uma prova de data por terceiro é estampar esse hash com o OpenTimestamps (`ots stamp`), que o ancora no Bitcoin. **Não prova que o resultado estava certo**, nem que a data do servidor é a verdadeira.

## O que ficou de fora

- **Âncora automática no Bitcoin (OpenTimestamps) feita pelo servidor.** O calendário do OpenTimestamps recebe o hash por POST binário e devolve uma prova que só se completa horas depois, quando o Bitcoin confirma; a porta HTTP atual só faz GET, e guardar e atualizar provas pendentes é um componente à parte. Fica como evolução, medida antes de prometer.
- **Selo do diário de sinais.** O serviço já aceita outros tipos de selo na mesma cadeia (o tipo faz parte do hash); só a validação é selada hoje.

## Consequências

- A credibilidade do "sem evidência" fica verificável por terceiros, a custo zero.
- Sem banco ligado, a promessa é só de integridade dentro da execução atual.
- Selar a cada mudança de resultado faz a cadeia crescer devagar (a validação só muda quando o histórico muda).
