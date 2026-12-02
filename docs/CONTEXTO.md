# Como o MeridianWealth pensa

O [README](../README.md) diz **o que** o sistema faz e os [ADRs](adr/README.md) registram cada decisão isolada. Esta página responde a outra pergunta: **por que o sistema é como é**. Reúne as decisões que mais pesam, em ordem de importância, com o que cada uma custa e como é verificada.

Tudo aqui vem dos ADRs, do README e de [`architecture.md`](architecture.md). Cada seção aponta para a origem.

---

## O problema que o sistema resolve

Um investidor brasileiro lida com muitos tipos de ativo (ações, FIIs, Tesouro, crédito privado, cripto, câmbio), cada um com sua fonte, seu horário de pregão e seu atraso. A maioria das ferramentas mistura tudo em um número só e esconde de onde ele veio.

O MeridianWealth parte do contrário: **cada número diz de onde veio, de quando é e o que não se sabe**. O produto é analítico e educacional. Não executa ordens e não é recomendação financeira.

## As decisões que mais pesam

### 1. Nenhum dado inventado ([ADR 004](adr/004-dados-reais-e-procedencia.md))

Esta é a regra que organiza todas as outras.

- **Nenhum preço sintético no produto.** Simuladores existem só em `src/test`.
- **A falta de dado é um estado, não um erro escondido.** O caminho é: provedores reais, depois o último dado real gravado (rotulado com data e hora), depois **sem dado**. O ativo sem dado responde `503` e a tela diz "sem dado em tempo real".
- **Toda cotação traz procedência:** fonte, horário na origem, selo de atraso (tempo real, ~15 min, fechamento, último dado gravado) e próxima atualização prevista.
- **Projeção é outra coisa.** Backtest, Monte Carlo e stress test levam o rótulo "projeção" e nunca aparecem como cotação.

**Como é verificada:** o ArchUnit proíbe classes de produção com `Simulat`, `Synthetic` ou `Fake` no nome e proíbe `Random` e `ThreadLocalRandom` fora do jitter do retry.

**O que custa:** a tela muitas vezes mostra menos do que um concorrente mostraria. Um ativo sem fonte confiável fica vazio em vez de "completado".

### 2. Dinheiro é `BigDecimal`, estatística é `double` ([ADR 002](adr/002-precisao-financeira.md))

| Uso | Tipo | Exemplos |
|---|---|---|
| Estatística, indicadores, sinais, projeções | `double` | RSI, MACD, volatilidade, Sharpe, VaR, correlação, Monte Carlo |
| Dinheiro e contabilidade | `BigDecimal` | preço de execução, preço médio, quantidade, custos, saldo, IR, câmbio aplicado |

Regras que seguem dessa escolha: valores monetários viajam em objetos de valor (`Money`, `Quantity`, `Rate`), nunca como `BigDecimal` solto; construção por `String`, nunca `new BigDecimal(double)`; comparação por `compareTo`; escala e arredondamento (`HALF_EVEN`) explícitos.

**O que custa:** mais código nas bordas, porque cada conversão entre os dois mundos é explícita.

### 3. A arquitetura é uma regra que o build faz cumprir

- **Hexagonal estrita** ([ADR 001](adr/001-arquitetura-hexagonal.md)). O `domain` só conhece o JDK. A `application` não conhece Spring nem Jackson nem a infraestrutura. A `web` não conhece a `infrastructure`. O `ArchitectureTest` (ArchUnit) roda a cada `mvn verify`.
- **Monólito modular, não microsserviços** ([ADR 016](adr/016-monolito-modular-e-observabilidade.md)). As fronteiras entre módulos de negócio são verificadas por teste (`ModuleBoundariesTest`) e um ciclo quebra o build. O ADR escreve **quando** um serviço seria extraído (carga diferente, equipe própria, isolamento de falha ou de segurança). O candidato natural é a ingestão de mercado. **Carteira e livro ficam juntos**, porque a posição e a entrada do livro mudam na mesma transação, e separá-los trocaria uma garantia do banco por consistência eventual.
- **SOLID só onde dói** ([ADR 048](adr/048-solid-so-onde-doi-e-regras-de-arquitetura.md)). O ADR registra o que foi feito e, de propósito, também o que foi **avaliado e não feito**: quebrar o `MarketDataPort` em quatro interfaces, reagrupar centenas de arquivos por assunto e criar um registro único de classes de ativo. Em todos, o custo superava o ganho naquele momento.

**O que custa:** um teste de arquitetura quebra quando alguém "só quer chamar uma classe". É o propósito.

### 4. A carteira é um livro, não uma planilha ([ADR 015](adr/015-livro-de-movimentacoes-idempotencia-e-apoio-ao-ir.md), [ADR 014](adr/014-carteira-persistida-preco-medio-e-bloqueio-otimista.md))

- **Livro append-only.** Compra, venda, ajuste e baixa viram entradas imutáveis. Um gatilho do PostgreSQL bloqueia `UPDATE`. A posição é a **dobra do livro** e muda na **mesma transação** que grava a entrada: se uma falha, as duas se desfazem.
- **Idempotência.** O mesmo pedido repetido não aplica duas vezes (`Idempotency-Key`).
- **Câmbio nunca estimado.** Em operação em dólar, o câmbio é o informado (nota de corretagem) ou o PTAX do Banco Central; sem nenhum dos dois, a operação é recusada, nunca estimada.
- **Preço médio exato** com `BigDecimal` e **bloqueio otimista por versão**: conflito responde `409` e nenhuma atualização se perde.
- **Apoio ao IR com a base legal citada**, dizendo às claras o que não é apurado.

### 5. Segurança com a menor superfície possível ([ADR 013](adr/013-autenticacao-jwt-google-e-defesas-de-borda.md))

- **Sem Spring Security.** A API é stateless com bearer, então CSRF, sessão e formulário de login não se aplicam. A autenticação é um filtro pequeno sobre bibliotecas auditadas (Nimbus JOSE e BCrypt).
- **Access token de 15 minutos** (só HS256, confere emissor, audiência e expiração) e **refresh token opaco com rotação e detecção de reuso**: um token já consumido que reaparece revoga a família inteira.
- **Senha:** BCrypt custo 12, política no estilo NIST 800-63B, e o erro de login não diz se falhou o e-mail ou a senha.
- **Sem segredo padrão:** sem `MW_JWT_SECRET`, o segredo é aleatório por partida, com aviso.

### 6. Provedores falham, e o sistema espera isso ([`architecture.md`](architecture.md))

Cada chamada externa passa por rate limit local, **circuit breaker** (abre após 4 falhas e sonda de novo em 60 s) e retry com **backoff exponencial e jitter** (erro 5xx e timeout repetem; 4xx não repete nem abre o circuito). Há failover entre fontes (Yahoo, Stooq, Frankfurter, Finnhub, brapi e outras) e, no cripto, entre bolsas (Binance, com Coinbase e Kraken de reserva, [ADR 005](adr/005-stream-cripto-com-failover.md)).

### 7. O sistema mede a si mesmo e diz quando não funciona

Esta é a parte mais incomum do projeto.

- **Validação do motor** ([ADR 049](adr/049-validacao-do-motor-sem-ia-e-sem-custo.md)). O sistema pergunta "a nota do motor ordenou o que veio depois?". Refaz a nota de cada dia usando só as barras até aquele dia (**sem vazamento do futuro**, provado por teste) e mede a correlação de postos de Spearman com os retornos seguintes, com **intervalo de 95% por bootstrap em blocos**. O veredito é conservador: relação positiva, **sem evidência**, relação inversa ou amostra pequena. Na primeira medição real, a nota teve relação levemente **inversa** em 5 e 20 barras e nenhuma evidência em 60, e isso foi escrito sem eufemismo.
- **Teste de mutação** ([ADR 022](adr/022-testes-de-persistencia-em-conteiner-e-mutacao.md)). O domínio é submetido ao PIT, com **85% dos mutantes mortos** e meta de 80% imposta pela CI. No caminho, o teste achou **dois defeitos reais**, como um beta que devolvia números gigantes quando o benchmark estava quase parado.
- **Monte Carlo reprodutível** ([ADR 020](adr/020-monte-carlo-reprodutivel-e-excecao-a-aleatoriedade.md)). A aleatoriedade é proibida no produto, com **uma exceção estreita**: `SplittableRandom` com semente explícita, só em `domain.montecarlo`. A mesma entrada dá sempre a mesma projeção, e a saída lista os limites (valores nominais, sem impostos, sem inflação).

## O que o sistema não faz

- Não executa ordens e não dá recomendação.
- Não estima o que não sabe: sem dado, mostra "sem dado"; sem câmbio, recusa a operação.
- Não vira microsserviços antes de um gatilho real.
- Não promete que a nota do motor acerta: publica quando ela não acerta.

## Mapa de leitura

| Se você quer entender... | Comece por |
|---|---|
| Por que nada é simulado | [ADR 004](adr/004-dados-reais-e-procedencia.md) |
| As fronteiras entre as camadas | [ADR 001](adr/001-arquitetura-hexagonal.md) e [`architecture.md`](architecture.md) |
| Dinheiro e arredondamento | [ADR 002](adr/002-precisao-financeira.md) |
| Como a carteira nunca perde um lançamento | [ADR 015](adr/015-livro-de-movimentacoes-idempotencia-e-apoio-ao-ir.md) |
| Autenticação | [ADR 013](adr/013-autenticacao-jwt-google-e-defesas-de-borda.md) |
| Como a qualidade é medida | [ADR 049](adr/049-validacao-do-motor-sem-ia-e-sem-custo.md) e [ADR 022](adr/022-testes-de-persistencia-em-conteiner-e-mutacao.md) |
| Roadmap, regras e dívidas técnicas | [`PROJETO.md`](PROJETO.md) |
| Todas as decisões | [`adr/`](adr/README.md) (52 ADRs) |
