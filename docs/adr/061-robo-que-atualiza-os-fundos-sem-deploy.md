# ADR 061 — Robô que atualiza os fundos sozinho, sem deploy

- **Status:** aceito
- **Data:** 2026-12-12
- **Issue:** #159

## Contexto

Os ADRs 058 a 060 guardam o cadastro (`funds.tsv`) e os números (`fund-returns.tsv`) como arquivos versionados no jar. Eram uma foto manual: cota, retorno e risco ficavam parados na data da última geração, e o fundo novo ou encerrado só mudava na tela depois de alguém rodar os scripts, abrir PR e fazer deploy (o Render tem `autoDeploy: false`). O produto precisa seguir o mercado sem trabalho manual. Os limites: a CVM publica a cota com 1 a 2 dias úteis de atraso (D+1 ou D+2), o informe diário pesa cerca de 150 MB para 14 meses (impossível no heap de ~280 MB do Render gratuito) e o projeto não guarda credencial nenhuma.

## Decisão

1. **O robô é um workflow do GitHub** (`.github/workflows/atualizar-fundos.yml`), de terça a sábado às 06:30 em Brasília (e sob demanda): baixa o registro de fundos da CVM, roda `scripts/build-funds.py` e `scripts/build-fund-returns.py` (informe diário, CDI, Ibovespa e dólar), **confere** os arquivos (mais de 10 mil fundos, mais de 5 mil com cota, 22 colunas por linha, data do informe com no máximo 10 dias) e só então os publica.
2. **Publicação na branch `data`**, um único commit órfão com `catalog/funds.tsv` e `catalog/fund-returns.tsv`, sobrescrito a cada rodada (sem histórico acumulado, o repositório não cresce). Não há PR, merge, deploy nem segredo: o workflow usa só o `GITHUB_TOKEN` da própria execução, com `contents: write`. Falhou a conferência ou uma fonte obrigatória (registro da CVM, informe, CDI): o job falha, nada é publicado e o dono recebe o aviso do GitHub. Se só a fonte do benchmark (Yahoo ou PTAX) cair, os fundos dessa classe ficam sem benchmark ("não informado") e o resto segue.
3. **O servidor traz os dados sozinho** (`FundsRefresher`): 30 s depois do boot e a cada 6 horas, baixa os dois arquivos de `raw.githubusercontent.com/VFSVINI/meridian-wealth/data/catalog/` (repositório público; endereço configurável por `meridianwealth.funds.data-url`; desligável por `meridianwealth.funds.refresh.enabled`), monta um retrato novo e **troca o retrato inteiro de uma vez** (`volatile`), nunca um arquivo de cada data. Teto de 8 MB por arquivo.
4. **Falha nunca piora a tela.** Fonte fora do ar, HTTP diferente de 200, arquivo cortado, linha inválida, menos de 10 mil fundos, menos de 5 mil com cota, data ausente ou **mais velha que a atual**: o retrato anterior (no começo, o do jar) continua. Data igual é aceita (cotas do mesmo dia reprocessadas).
5. **O selo diz a verdade:** "Dados até DD/MM/AAAA, CVM (informe diário) e Banco Central (CDI), atualização automática diária". A data é a do último informe completo; o atraso D+1 ou D+2 da CVM continua valendo e continua avisado.

## Fora desta decisão

- **Tempo real:** fundo aberto não tem preço em tempo real; o melhor possível é a cota do último dia útil que a CVM já publicou. Aplicativo de bolsa (ações, cripto) segue seus próprios provedores ao vivo.
- Guardar as séries diárias em banco (Neon) para consultas por período e gráficos: obra maior, fica para quando a composição (CDA) e os gráficos pedirem.
- O jar continua levando uma foto (a da última mudança do código): vale no primeiro minuto de um boot e se a branch `data` ainda não existir.

## Consequências

- Depois do primeiro uso do workflow (Actions > atualizar-fundos > Run workflow, para não esperar a manhã seguinte), não há mais geração manual nem deploy para os dados dos fundos. O Render precisa alcançar `raw.githubusercontent.com`; sem alcançar, fica o retrato do jar.
- O servidor confia no conteúdo da branch `data` do próprio repositório: quem tem permissão de escrita nele já controla o código, então o risco não aumenta, mas por isso a validação rejeita arquivos fora do formato e o servidor só lê dados, nunca executa nada deles.
- O ADR 059 dizia "atualização manual"; vale a regra deste ADR. Os scripts continuam executáveis à mão para quem quiser reproduzir.
- O workflow depende de três fontes públicas (CVM, Banco Central e Yahoo Finance) e não foi executado em ambiente do GitHub antes do merge: a primeira execução manual é o teste real, e o resultado fica registrado na Issue #159.
