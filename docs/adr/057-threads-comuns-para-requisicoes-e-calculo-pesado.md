# ADR 057 — Requisições em threads comuns e cálculo pesado fora das threads virtuais

- **Status:** aceito (substitui a escolha de ligar as threads virtuais no Spring)
- **Data:** 2026-12-11
- **Issue:** #151

## Contexto

Em 11/12/2026 o Render mandou o e-mail "Server failure detected: HTTP health check failed (timed out after 5 seconds)", cinco minutos depois de o serviço subir. A suspeita inicial era CPU curta do plano gratuito. A medição local, com a JVM limitada a 1 CPU (`-XX:ActiveProcessorCount=1`, como no Render), mostrou outra coisa: enquanto a **Validação do motor** calculava (cerca de 9 s), o teste de saúde chegou a levar **6,84 s** (máximo), com média de 1 s. Mesmo numa CPU rápida.

Causa: `spring.threads.virtual.enabled: true` fazia o Tomcat atender cada requisição numa **thread virtual**. Threads virtuais rodam em poucos threads portadores (tantos quanto as CPUs; 1 no Render) e **não são interrompidas** no meio de uma conta. A validação rodava em threads virtuais também (uma por ativo), então as contas ocupavam o único portador e as requisições, inclusive o teste de saúde, ficavam na fila.

## Decisão

1. **Requisições em threads comuns** (`spring.threads.virtual.enabled: false`). O sistema operacional reparte a CPU entre elas e o cálculo, e o teste de saúde responde mesmo no meio de uma conta.
2. **Cálculo da validação em threads comuns, daemon e de menor prioridade:** uma thread de coordenação (`validation-compute`) e, no máximo, 2 trabalhadores (e nunca mais que as CPUs), em vez de uma thread virtual por ativo.
3. **O que continua virtual:** a busca de históricos e cotações, que passa quase todo o tempo esperando a rede (onde thread virtual vale a pena).
4. Um teste impede a volta da configuração e outro garante que a coordenação e os trabalhadores da validação não são virtuais.

## Resultado medido (1 CPU, mesma máquina, mesmo roteiro)

| | Antes | Depois |
|---|---|---|
| Teste de saúde durante a validação (máximo) | 6,84 s | 0,03 s |
| Validação (tempo total) | 8,7 s | 9,2 s |

A conta fica um pouco mais lenta e o servidor deixa de parar.

## Consequências

- Cada requisição agora ocupa uma thread comum (limite padrão do Tomcat: 200). Para o tráfego esperado isso basta; se algum dia houver milhares de conexões simultâneas esperando fornecedores externos, a decisão volta à mesa.
- Contas pesadas de requisição (Monte Carlo, stress) também deixam de prender portadores compartilhados.
- Lição: a medição contrariou a hipótese ("CPU pequena"): o gargalo era a forma de agendar o trabalho.
