"""Gera src/main/resources/catalog/funds.tsv a partir do registro de fundos da CVM (Issue de catálogo de fundos, ADR 058).

Fonte (baixada por quem roda o script; o projeto só guarda o resultado compacto):
  https://dados.cvm.gov.br/dados/FI/CAD/DADOS/registro_fundo_classe.zip
  com registro_fundo.csv e registro_classe.csv (ISO-8859-1, separador ';'), regime da Resolução CVM 175.

Filtro: Tipo_Classe 'Classes de Cotas de Fundos FIF', Situacao 'Em Funcionamento Normal', Exclusivo diferente de 'S'
e Forma_Condominio 'Aberto' ou vazio (fundo aberto à entrada e saída de cotistas).

Uso: python -I scripts/build-funds.py <pasta-com-os-csv> <saida.tsv>
Só biblioteca padrão. Saída determinística (ordenada por nome e CNPJ). Só cadastro: nenhum preço, cota, taxa ou rentabilidade.
Colunas: CNPJ da classe (14 dígitos), nome, classificação CVM, classificação Anbima, público-alvo, gestor, administrador.
"""
import csv, re, sys
from pathlib import Path

TYPE, OK_SITUATION = 'Classes de Cotas de Fundos FIF', 'Em Funcionamento Normal'


def clean(s, limit=120):
    s = re.sub(r'\s+', ' ', (s or '').replace('\t', ' ').replace('�', '')).strip()
    return s if len(s) <= limit else s[:limit - 1].rstrip() + '…'


def read(path):
    with open(path, encoding='iso-8859-1', newline='') as fh:
        yield from csv.DictReader(fh, delimiter=';')


def main(src, out):
    src = Path(src)
    funds = {r['ID_Registro_Fundo']: r for r in read(src / 'registro_fundo.csv')}
    rows = {}
    for c in read(src / 'registro_classe.csv'):
        if c['Tipo_Classe'] != TYPE or c['Situacao'] != OK_SITUATION or c['Exclusivo'] == 'S' or c['Forma_Condominio'] not in ('Aberto', ''):
            continue
        cnpj = re.sub(r'\D', '', c['CNPJ_Classe'])
        if len(cnpj) != 14 or not c['Denominacao_Social'].strip():
            continue
        f = funds.get(c['ID_Registro_Fundo'], {})
        rows[cnpj] = (cnpj, clean(c['Denominacao_Social']), clean(c['Classificacao'], 40), clean(c['Classificacao_Anbima'], 60), clean(c['Publico_Alvo'], 30),
                      clean(f.get('Gestor')), clean(f.get('Administrador')))
    ordered = sorted(rows.values(), key=lambda r: (r[1], r[0]))
    with open(out, 'w', encoding='utf-8', newline='\n') as fh:
        fh.write('# Catálogo de fundos abertos da CVM (ADR 058). Gerado por scripts/build-funds.py a partir do registro_fundo_classe.zip da CVM.\n')
        fh.write('# Só cadastro (classes FIF em funcionamento normal, não exclusivas, abertas): nenhum preço, cota, taxa ou rentabilidade.\n')
        fh.write('# cnpj\tnome\tclassificacao\tanbima\tpublico\tgestor\tadministrador\n')
        for r in ordered:
            fh.write('\t'.join(r) + '\n')
    print(len(ordered), 'classes de fundos')


if __name__ == '__main__':
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
