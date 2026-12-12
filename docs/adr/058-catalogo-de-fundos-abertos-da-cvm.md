# ADR 058 — Catálogo de fundos abertos da CVM: só cadastro, sem cota

- **Status:** aceito
- **Data:** 2026-12-12
- **Issue:** #153

## Contexto

Fundos de renda fixa e fundos de bancos (BTG, Bradesco, Itaú, Safra, Santander, Caixa...) não apareciam na plataforma: o catálogo de ativos (ADR 034) só cobre o que é negociado em bolsa. Fundo aberto não é negociado em bolsa; o investidor compra e resgata cotas do administrador, e a cota é calculada **uma vez por dia**, publicada pela CVM com 1 a 2 dias úteis de atraso (D+1 ou D+2). Portanto não existe preço em tempo real, e a tela não pode sugerir que existe.

O cadastro antigo da CVM (`cad_fi.csv`) está quase vazio desde a Resolução CVM 175: o registro migrou para `registro_fundo_classe.zip` (arquivos `registro_fundo.csv` e `registro_classe.csv`, ISO-8859-1, separador `;`). O que o investidor compra é a **classe** (CNPJ da classe); gestor e administrador estão no registro do fundo e se ligam à classe por `ID_Registro_Fundo`.

## Decisão

1. **Etapa 1 só de cadastro.** `scripts/build-funds.py` lê o arquivo da CVM e gera `src/main/resources/catalog/funds.tsv` (versionado, determinístico, cerca de 2,7 MB): CNPJ da classe, nome, classificação CVM, classificação Anbima, público-alvo, gestor e administrador. **Nenhuma cota, taxa ou rentabilidade** entra no arquivo.
2. **Filtro do gerador:** `Tipo_Classe` = "Classes de Cotas de Fundos FIF", `Situacao` = "Em Funcionamento Normal", `Exclusivo` diferente de "S" e `Forma_Condominio` aberto ou vazio. Resultado: 11.817 classes (3.844 de renda fixa, 4.960 multimercado, 2.840 de ações, entre outras).
3. **Porta, serviço e controlador no padrão do catálogo de ativos:** `FundsBrowsePort`, `FundsBrowseService` e `GET /api/funds/browse` (`q`, `cls`, `inst`, `page`, `size`). A página é limitada de 0 a 100 mil e o tamanho de 10 a 100, para o deslocamento nunca estourar o inteiro (CodeQL `java/tainted-arithmetic`, como no ADR 034). Cada filtro tem no máximo 60 caracteres.
4. **Busca sem acento e por todas as palavras** no nome, no CNPJ, no gestor e no administrador; quem tem o nome combinando vem primeiro. **Instituição** é uma lista fixa de nomes procurados (BTG, Itaú, Bradesco, Safra, Santander, Caixa, Banco do Brasil, XP, Genial, Sicredi, Vinci), casada por **início de palavra** no gestor ou no administrador, com a contagem de cada uma.
5. **Tela:** visão "Fundos" em Mercados (`fundos.js`, sem build, sem global novo, dentro da CSP existente), com um aviso fixo de que a cota é diária (D+1 ou D+2) e de que cota, taxas e rentabilidade aparecem como "não informado". A lista não abre o fundo: não há dado real para mostrar nesta etapa.

## Fora desta decisão

- **Etapa 2** (histórico de cota contra o CDI, volatilidade e queda máxima) e **etapa 3** (carteira valorizada pela cota). O informe diário da CVM (`inf_diario_fi_AAAAMM.zip`, cerca de 10 MB por mês para todos os fundos) é pesado demais para buscar por requisição no plano gratuito do Render: precisará de outro desenho (pré-cálculo ou ingestão em banco) e de um ADR próprio.
- Taxas de administração e de performance: o registro novo da CVM não as traz.

## Consequências

- O cadastro envelhece: fundo novo ou encerrado só aparece quando o arquivo for regerado (`python -I scripts/build-funds.py <pasta> src/main/resources/catalog/funds.tsv`). A data da geração está no aviso da API e no cabeçalho do arquivo.
- O arquivo é carregado em memória na subida (cerca de 12 mil linhas); a busca é uma varredura linear, suficiente para esse tamanho.
- O texto "não informado" é a regra do projeto (ADR 004): nenhum campo faltante vira zero nem estimativa.
