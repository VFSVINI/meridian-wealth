# ADR 059 — Rentabilidade dos fundos contra o CDI: pré-cálculo offline de cotas reais

- **Status:** aceito
- **Data:** 2026-12-12
- **Issue:** #155

## Contexto

A etapa 1 (ADR 058) mostra o cadastro dos fundos abertos da CVM sem cota. A etapa 2 traz a rentabilidade e a compara com o CDI. A fonte é o informe diário da CVM (`inf_diario_fi_AAAAMM.zip`). Medido em 2026-12-12 nos 14 meses de 2025-11 a 2026-12:

- **Tamanho:** de 10 a 12 MB por mês (cerca de 150 MB de zips, 7,0 milhões de linhas, 28.147 CNPJs); o mês corrente vem parcial. Isso é pesado demais para ler por requisição ou guardar em memória nos cerca de 280 MB de heap do Render gratuito.
- **Colunas reais:** `TP_FUNDO_CLASSE;CNPJ_FUNDO_CLASSE;ID_SUBCLASSE;DT_COMPTC;VL_TOTAL;VL_QUOTA;VL_PATRIM_LIQ;CAPTC_DIA;RESG_DIA;NR_COTST` (a data é `DT_COMPTC`, o CNPJ vem formatado, a codificação é ISO-8859-1 e o separador é `;`).
- **Casamento com o catálogo:** o CNPJ do informe, sem pontuação, é o CNPJ da classe do `funds.tsv`: 11.796 das 11.817 classes aparecem no informe; 11.304 têm ao menos uma cota na janela e 11.061 têm cota até 7 dias antes da última data completa.
- **Subclasses:** 203.871 linhas têm `ID_SUBCLASSE` e repetem o CNPJ da classe com cotas diferentes (689 classes do catálogo). Uma classe com subclasses não tem cota única.
- **Atraso:** a data mais recente (2026-12-10) tinha só 35 linhas; a última data completa (mais da metade das classes) era 2026-12-09.

## Decisão

1. **Pré-cálculo offline, versionado.** `scripts/build-fund-returns.py` (só biblioteca padrão) baixa os 14 meses do informe e o CDI diário do BCB (SGS 12) e grava `src/main/resources/catalog/fund-returns.tsv` (1,3 MB, ordenado por CNPJ): data da última cota, cota, patrimônio líquido, cotistas e, para 1m, 3m, 6m, 12m e no ano, o retorno do fundo e o CDI do mesmo período. Nenhuma série diária vai para o repositório nem para a memória.
2. **Só cota real, nunca preencher falta.** Só entram linhas da própria classe (`ID_SUBCLASSE` vazio): classe com subclasses fica sem retorno. O fim da janela é a última cota do fundo, que precisa ser de até 7 dias antes da última data completa. O início de cada janela é a última cota em ou antes da data-alvo e no máximo 7 dias antes dela (no ano, a do último dia útil de dezembro); sem essa cota o campo fica vazio, e vazio é "não informado", nunca zero. Um salto entre duas cotas seguidas fora de 0,5x a 2x (grupamento ou desdobramento) invalida a janela.
3. **CDI calculado no script, não em runtime.** Cada fundo tem janelas com datas próprias (a cota mais recente de cada um), então o CDI do mesmo período é o produto de `1 + taxa diária` do SGS 12 dos dias entre a cota inicial (exclusive) e a final (inclusive), em `Decimal`, gravado no arquivo ao lado do retorno. O servidor não chama o BCB para isto, e a data e a fonte ficam no cabeçalho do arquivo. A tela só mostra "rendeu X% do CDI" quando retorno e CDI existem e o CDI é positivo (`Ret.percentOfCdi`, `BigDecimal`).
4. **Backend:** `FundsBrowsePort.Row` ganha `perf` (nulo quando o fundo não tem cota recente). `GET /api/funds/browse` passa a devolver `perf` (data, cota, patrimônio, cotistas e, por janela, `fund`, `cdi` e `percentOfCdi`), `asOf` e `source` ("Dados até DD/MM/AAAA, CVM (informe diário) e Banco Central (CDI), atualização manual"), e aceita `sort=ret12m` (maior retorno primeiro; fundo sem retorno vai para o fim). `sort` só aceita vazio ou `ret12m`; os limites de página e filtro da etapa 1 não mudam (CodeQL). O arquivo é lido na subida, mas só o texto da linha de cada fundo fica em memória; ele é interpretado para a fatia pedida (no máximo 100 por página).
5. **Tela:** na visão Fundos, cada fundo mostra retorno em 12 meses, quanto do CDI rendeu, retornos no ano, 6, 3 e 1 mês, data da cota, patrimônio e cotistas, "não informado" onde faltar, o selo de data e o aviso de que rentabilidade passada não garante rentabilidade futura e de que a cota é D+1 ou D+2.

## Fora desta decisão

- Carteira valorizada pela cota (etapa 3), volatilidade, queda máxima e taxas.
- Atualização automática: o arquivo é regerado à mão (`python -I scripts/build-fund-returns.py <pasta-dos-zips> src/main/resources/catalog/funds.tsv src/main/resources/catalog/fund-returns.tsv`).

## Consequências

- Os retornos envelhecem até a próxima geração; o selo "dados até DD/MM/AAAA" e a data da cota de cada fundo mostram a idade.
- Cobertura medida na geração: de 11.817 classes, 11.061 têm cota recente e têm retorno em 12 meses 10.181; as demais mostram "não informado".
- Retorno bruto de cota não desconta imposto nem come-cotas; a tela não o apresenta como ganho líquido.
- Nada de rede em runtime além do que já existia; o arquivo novo soma 1,3 MB ao pacote.
