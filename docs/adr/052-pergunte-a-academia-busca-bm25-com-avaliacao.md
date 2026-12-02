# ADR 052 — Pergunte à Academia: busca BM25 sobre o material próprio, com avaliação rotulada

- **Status:** aceito
- **Data:** 2026-12-02
- **Issue:** #129 (item #59 do roadmap)

## Contexto

O roadmap pedia um assistente "Pergunte à Academia" sobre o material próprio (26 capítulos e o glossário), com IA gratuita atrás de uma porta, só texto público, cache, cota e degradação honesta. Sem chave de provedor e sem custo, a parte generativa não pode ser entregue de forma verificável agora; a parte de recuperação pode, e é a que decide se uma resposta será fiel.

## Decisão

1. **Recuperação por palavras (BM25), sem modelo e sem rede.** Texto normalizado (sem acento, minúsculas, sem palavras de ligação, singular e infinitivo simples), título com peso 3, parâmetros clássicos (k1 = 1,5; b = 0,75). Determinística: mesma pergunta, mesma resposta. Fica no domínio (`domain.rag`), com o corpus atrás de uma porta (`CorpusPort`) e a leitura do JSON da Academia e do glossário na infraestrutura.
2. **A resposta é extrativa.** A tela mostra até duas frases copiadas do trecho, a fonte (capítulo ou entrada do glossário, com link) e o peso da busca. Nada é reescrito e nenhum número é inventado. Uma porta de IA generativa pode ser encaixada depois sem mudar o contrato; hoje ela não existe, então não há cota por usuário a aplicar além do limite por IP que todas as rotas já têm.
3. **Três desfechos de primeira classe.** *Recusa* para pedido de recomendação ou previsão ("devo comprar", "vai subir"), por uma lista publicada de expressões, antes de qualquer busca; erra para o lado de recusar. *Não encontrei* quando o melhor trecho cobre pouco da pergunta (por contagem e por peso), ou quando metade ou mais das palavras da pergunta não existe em nenhum trecho. *Trechos* nos demais casos.
4. **Cache** das últimas 200 perguntas (por palavras normalizadas), com limite, para um visitante não encher a memória.
5. **Avaliação com perguntas rotuladas à mão** (`src/test/resources/rag/eval.json`: 30 de resposta, 8 de recusa, 5 fora do material e 2 que não devem ser recusadas), no `mvn verify`.

## Resultado medido (material real, 26 capítulos + 64 entradas do glossário)

| Medida | BM25 | Linha de base (contar palavras em comum) |
|---|---|---|
| Acerto no 1º resultado | 0,87 | n/d |
| Acerto nos 3 primeiros | 0,97 | n/d |
| MRR | 0,906 | 0,811 |
| Recusa de pedido de recomendação | 8 de 8 | n/d |
| "Não encontrei" fora do material | 5 de 5 | n/d |

O limite do teste fica abaixo do medido (acerto nos 3 primeiros ≥ 0,90; MRR ≥ 0,85) e o BM25 não pode perder para a linha de base. O ajuste das regras de cobertura foi feito olhando estas mesmas 45 perguntas, então os números são otimistas para perguntas novas; o conjunto serve para impedir regressão, não como estimativa de generalização.

**Falha conhecida e registrada:** "O que é bitcoin e como funcionam as criptomoedas?" cai em "não encontrei", porque o material usa outras palavras para o mesmo assunto. É o limite de uma busca por palavras: sinônimos e paráfrases não casam.

## Embeddings: não entram nesta etapa

A comparação com embeddings pedida no roadmap exige um modelo (um serviço pago ou um modelo local de centenas de megabytes), o que quebra "sem custo" e o tamanho da imagem do deploy gratuito. O caso acima é exatamente o que embeddings resolveriam; fica como item futuro, medido nas mesmas perguntas, e só entra se ganhar da busca por palavras o suficiente para pagar o custo.

## Consequências

- O assistente nunca erra por inventar: só devolve texto que já está no material revisado.
- Perguntas com palavras que o material não usa não são respondidas, mesmo que o assunto esteja lá.
- A regra de recusa é uma lista: pedidos escritos de outro jeito podem passar, e então recebem trechos educativos, nunca uma indicação.
