# ADR 048 — SOLID só onde dói, e as regras que travam o resultado

- **Status:** aceito
- **Data:** 2026-12-01
- **Issue:** #121 (item #57 do roadmap, Milestone 9)

## Contexto

O `MarketService` tinha 435 linhas e juntava responsabilidades com razões diferentes para mudar: o estado e o snapshot publicado, o acompanhamento de ativos sob demanda, o diário de sinais, o alinhamento do benchmark e o backtest com cache. A cadeia de provedores de histórico era uma lista de lambdas dentro do `LiveMarketData`. O objetivo do item era SOLID **sem mudar comportamento**, com os testes e o ArchUnit como rede de segurança, e "só onde dói hoje": interface para tudo piora o código.

## Decisão

**Aplicado**
1. **Responsabilidade única:** do `MarketService` saíram `TrackedSet` (o conjunto de acompanhados com teto e a regra de quem sai primeiro), `SignalJournal` (último sinal por ativo, mudança e gravação, com falha do banco virando aviso), `CachedBacktests` (backtest com a chave pela versão dos dados) e `BenchmarkAlignment` (no domínio, função pura). A classe caiu para 373 linhas e manteve a **mesma API pública** como fachada: nenhum consumidor mudou, e os 17 testes do serviço passaram sem alteração.
2. **Inversão de dependência:** o `TimingEngine` chega por construtor (o construtor antigo continua e usa o motor padrão).
3. **Aberto para extensão:** `HistorySource` é a estratégia das fontes de histórico (brapi, Yahoo, Stooq, Frankfurter), numa lista ordenada. Acrescentar uma fonte é escrever uma classe e pô-la na lista.
4. **Construtor curto:** o `AuthService` tinha nove parâmetros; os dois limitadores de login viraram o `LoginLimiters`.
5. **Regras do ArchUnit** que travam isso: sem ciclos entre os assuntos do domínio, sem ciclos entre os assuntos da aplicação (carteira, risco, perfil de conta e privacidade; o pacote `port` fica de fora porque as portas citam os tipos de cada assunto), no máximo 20 métodos públicos num caso de uso e no máximo 8 parâmetros no construtor de classes do domínio e da aplicação (records e enums ficam de fora: o construtor é a lista de campos de um dado).

**Avaliado e não feito (de propósito)**
- **Quebrar o `MarketDataPort` em quatro portas pequenas** (catálogo, histórico, cotação ao vivo e macro): hoje só o `MarketService` o consome e ele usa as quatro capacidades. Dividir agora criaria quatro interfaces sem um segundo cliente, o que é especulação. A divisão passa a valer quando surgir um consumidor que precise de menos (por exemplo, o agente do item #60 lendo só cotação).
- **Reagrupar `domain`, `application` e `web` em pacotes por assunto:** mover centenas de arquivos mudaria quase todo import e todo teste sem ganho de comportamento, e já existem subpacotes onde há volume (carteira, risco, perfil, Monte Carlo, Stress). A regra de ciclos entre assuntos garante a direção das dependências sem a mudança.
- **Registro único de classes de ativo:** há dois `switch` pelo texto da classe (em `AssetType` e no leitor de relatórios) e nenhum deles cresce; um registro é indireção sem dor.

## Consequências

- Cada peça extraída tem teste próprio (a regra de eviction, a mudança de sinal e o esquecimento, a chave do backtest, o alinhamento por fuso, a ordem e a aplicação de cada fonte de histórico).
- Os tetos do ArchUnit (20 métodos, 8 parâmetros) são limites de hoje: sobem só com decisão registrada.
- O `MarketService` continua grande (373 linhas): o estado mutável e a publicação do snapshot são um só assunto e não foram separados à força.
