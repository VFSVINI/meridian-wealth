"""Gera src/main/resources/catalog/fund-returns.tsv: cota, patrimônio e rentabilidade dos fundos do catálogo, comparada ao CDI (ADR 059).

Fontes (baixadas por quem roda o script; o projeto só guarda o resultado compacto):
  informe diário da CVM  https://dados.cvm.gov.br/dados/FI/DOC/INF_DIARIO/DADOS/inf_diario_fi_AAAAMM.zip  (colunas CNPJ_FUNDO_CLASSE, DT_COMPTC, VL_QUOTA, VL_PATRIM_LIQ, NR_COTST)
  CDI diário do Banco Central, SGS 12 (% ao dia)  https://api.bcb.gov.br/dados/serie/bcdata.sgs.12/dados

Regras (só dado real, nunca preencher falta):
  - só linhas da própria classe (ID_SUBCLASSE vazio): classe com subclasses de cotas diferentes não tem uma cota única, então fica sem retorno;
  - o fim da janela é a última cota do fundo, que precisa ser de até 7 dias antes da última data completa do informe (senão o fundo está sem cota recente e fica de fora);
  - o início de cada janela (1m, 3m, 6m, 12m, ano) é a última cota do fundo em ou antes da data-alvo e no máximo 7 dias antes dela; sem essa cota o campo fica vazio;
  - salto de cota entre duas observações seguidas fora de 0,5x a 2x (grupamento ou desdobramento) invalida a janela: campo vazio;
  - CDI da mesma janela: produto de (1 + taxa diária) dos dias com taxa depois do início até o fim (inclusive), em Decimal; vazio se o SGS não cobre a janela.

Uso: python -I scripts/build-fund-returns.py <pasta-dos-zips> <funds.tsv> <saida.tsv>
A pasta recebe os zips que faltarem (14 meses terminando no mês corrente). Só biblioteca padrão. Saída determinística (ordenada por CNPJ).
Colunas: cnpj, data da última cota, cota, patrimônio líquido (R$), cotistas, e para 1m, 3m, 6m, 12m e ano: retorno % do fundo e CDI % do mesmo período.
"""
import csv, io, json, re, sys, urllib.request, zipfile
from bisect import bisect_right
from datetime import date, timedelta
from decimal import Decimal, ROUND_HALF_UP
from pathlib import Path

BASE = 'https://dados.cvm.gov.br/dados/FI/DOC/INF_DIARIO/DADOS/inf_diario_fi_%s.zip'
TOLERANCE, MONTHS_BACK = 7, 14
WINDOWS = ['1m', '3m', '6m', '12m', 'ano']
Q = Decimal('0.0001')


def shift(d, months):
    y, m = divmod(d.year * 12 + d.month - 1 - months, 12)
    m += 1
    for day in (d.day, 30, 29, 28):
        try:
            return date(y, m, day)
        except ValueError:
            continue


def months_list(today):
    out, y, m = [], today.year, today.month
    for _ in range(MONTHS_BACK):
        out.append('%04d%02d' % (y, m))
        m -= 1
        if m == 0:
            y, m = y - 1, 12
    return sorted(out)


def fetch_zip(folder, ym):
    p = folder / ('inf_diario_fi_%s.zip' % ym)
    if not p.exists():
        with urllib.request.urlopen(BASE % ym, timeout=120) as r, open(p, 'wb') as fh:
            fh.write(r.read())
    return p


def cdi_series(first, last):
    url = 'https://api.bcb.gov.br/dados/serie/bcdata.sgs.12/dados?formato=json&dataInicial=%s&dataFinal=%s' % (first.strftime('%d/%m/%Y'), last.strftime('%d/%m/%Y'))
    with urllib.request.urlopen(url, timeout=60) as r:
        rows = json.load(r)
    days = sorted((date(int(x['data'][6:]), int(x['data'][3:5]), int(x['data'][:2])), Decimal(x['valor'])) for x in rows)
    dates = [d for d, _ in days]
    acc = [Decimal(1)]
    for _, v in days:
        acc.append(acc[-1] * (1 + v / 100))
    return dates, acc


def cdi_return(cdi, start, end):
    dates, acc = cdi
    if not dates or start < dates[0] - timedelta(days=4) or end > dates[-1] + timedelta(days=4):
        return None
    lo, hi = bisect_right(dates, start), bisect_right(dates, end)  # dias com taxa em (start, end]
    return (acc[hi] / acc[lo] - 1) * 100


def pct(x):
    return '' if x is None else str(x.quantize(Q, ROUND_HALF_UP))


def main(folder, funds, out):
    folder = Path(folder)
    catalog = {l.split('\t', 1)[0] for l in open(funds, encoding='utf-8') if l.strip() and not l.startswith('#')}
    series = {}  # cnpj -> {data: (cota, pl, cotistas)}
    for ym in months_list(date.today()):
        try:
            zf = zipfile.ZipFile(fetch_zip(folder, ym))
        except Exception as e:  # mês ainda não publicado
            print('sem', ym, e, file=sys.stderr)
            continue
        with zf, io.TextIOWrapper(zf.open(zf.namelist()[0]), encoding='iso-8859-1', newline='') as fh:
            for r in csv.DictReader(fh, delimiter=';'):
                if r['ID_SUBCLASSE']:
                    continue
                c = re.sub(r'\D', '', r['CNPJ_FUNDO_CLASSE'])
                if c not in catalog:
                    continue
                try:
                    q, d = Decimal(r['VL_QUOTA']), date.fromisoformat(r['DT_COMPTC'])
                except Exception:
                    continue
                if q <= 0:
                    continue
                series.setdefault(c, {})[d] = (q, r['VL_PATRIM_LIQ'].strip(), r['NR_COTST'].strip())
    # última data completa: a mais recente em que ao menos metade das classes com cota tem linha
    count = {}
    for s in series.values():
        for d in s:
            count[d] = count.get(d, 0) + 1
    full = max(d for d, n in count.items() if n >= len(series) * 0.5)
    first = min(count)
    cdi = cdi_series(first - timedelta(days=15), full + timedelta(days=5))
    rows = []
    for c in sorted(series):
        s = series[c]
        ds = sorted(s)
        end = ds[-1]
        if (full - end).days > TOLERANCE:
            continue
        q_end, pl, nc = s[end]
        pos = {d: i for i, d in enumerate(ds)}
        fields = []
        for w in WINDOWS:
            target = date(end.year - 1, 12, 31) if w == 'ano' else shift(end, int(w[:-1]) if w != '12m' else 12)
            i = bisect_right(ds, target) - 1
            ret = base = None
            if i >= 0 and (target - ds[i]).days <= TOLERANCE and ds[i] < end:
                start = ds[i]
                span = [s[d][0] for d in ds[i:]]
                if all(Decimal('0.5') <= b / a <= 2 for a, b in zip(span, span[1:])):
                    ret = (q_end / s[start][0] - 1) * 100
                    base = cdi_return(cdi, start, end)
            fields += [pct(ret), pct(base) if ret is not None else '']
        rows.append((c, end.isoformat(), format(q_end.normalize(), 'f'), pl.split('.')[0], nc, *fields))
    with open(out, 'w', encoding='utf-8', newline='\n') as fh:
        fh.write('# Cota e rentabilidade dos fundos do catalogo (ADR 059). Gerado por scripts/build-fund-returns.py do informe diario da CVM (INF_DIARIO) e do CDI do BCB (SGS 12).\n')
        fh.write('# Ultima data completa do informe: %s. CDI de cada janela = acumulado do SGS 12 entre a cota inicial (exclusive) e a final (inclusive). Campo vazio = nao informado.\n' % full.isoformat())
        fh.write('# cnpj\tdata\tcota\tpl\tcotistas\t' + '\t'.join('ret%s\tcdi%s' % (w, w) for w in WINDOWS) + '\n')
        for r in rows:
            fh.write('\t'.join(r) + '\n')
    print(len(rows), 'fundos com cota recente, de', len(series), 'com cota;', 'ultima data completa', full)


if __name__ == '__main__':
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:])
