# ADR 051 — Blockchain: dados on-chain somente leitura e, depois, selo de data

- **Status:** aceito (parte 1 entregue; parte 2 é o item #66)
- **Data:** 2026-12-02
- **Issue:** #127 (item #65 do roadmap)

## Contexto

Surgiu a pergunta de como e se blockchain entra no projeto. A resposta combinada foi: só onde agrega, sem enfeite. Blockchain para guardar dados do app, token, NFT ou login descentralizado não resolve nenhum problema que o produto tenha, e executar operação ou DeFi pelo app quebra as regras do projeto (nunca executar trade, nunca recomendar, repositório público, risco de custódia e de regulação).

## Decisão

1. **Parte 1 (este item): dados on-chain somente leitura na página Cripto.** Oferta das stablecoins atreladas ao dólar (total, variação em 7 dias, as seis maiores com variação de 24 h, 7 e 30 dias) e valor depositado (TVL) das oito maiores redes, lidos do DeFiLlama (público, sem chave) atrás de uma porta (`OnChainPort`), como as demais fontes. Cache de 1 hora, último dado bom se a fonte falha, espera de 2 minutos antes de tentar de novo, e "não informado" quando falta dado: uma variação sem ponto de comparação é nula, nunca zero.
2. **O total e a variação do total são honestos sobre o que somam.** O total soma todas as moedas atreladas ao dólar com circulante informado; a variação em 7 dias compara só as moedas que têm a semana anterior informada, para uma moeda nova não inflar o número.
3. **Sem carteira, sem chave, sem operação.** A tela diz isso. Mostrar o saldo de um endereço colado pelo usuário ficou de fora desta etapa: o endereço público identifica a pessoa e exigiria decidir a política de LGPD antes.
4. **Parte 2 (item #66, ainda não feito): selo de data.** Publicar o hash encadeado dos resultados da Validação do motor e do diário de sinais, para provar que não foram reescritos depois. Primeiro o hash encadeado verificável por qualquer pessoa; a âncora em cadeia pública (OpenTimestamps no Bitcoin, gratuito) só como prova de data por um terceiro.

## O que fica de fora de propósito

Guardar dado do app on-chain, token ou NFT, login por carteira, execução de operação ou DeFi, e qualquer dado on-chain como entrada do motor (não há evidência de que ajudaria, e a Validação do motor mostrou que nem a nota atual funciona).

## Consequências

- O DeFiLlama é gratuito e sem garantia de disponibilidade; fonte fora do ar vira "sem dado agora", não erro na tela.
- O total de stablecoins inclui centenas de moedas pequenas: a soma é da fonte, e a tela mostra quantas entraram.
- Preço do gás da rede Ethereum ficou de fora porque exigiria uma chamada POST de JSON-RPC, que a porta HTTP atual não faz; pode entrar depois.
