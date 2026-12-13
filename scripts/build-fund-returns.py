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

Risco e benchmark (ADR 060), só da janela de 12 meses, só com cotas reais:
  - volatilidade anualizada (desvio-padrão dos retornos entre cotas seguidas x raiz de 252), queda máxima (maior queda do pico ao vale) e Sharpe = (retorno do fundo - CDI) / volatilidade (vazio com volatilidade abaixo de 0,5% ao ano), todos em 12 meses; exigem ao menos 180 cotas na janela;
  - meses positivos e pior mês: 12 retornos mensais calculados de 13 cotas reais (fim, fim - 1 mês, ... fim - 12 meses, cada uma com a tolerância de 7 dias); sem as 13 cotas o campo fica vazio;
  - benchmark por classe: Ações -> Ibovespa (^BVSP, fechamento, Yahoo Finance), Cambial -> dólar PTAX de venda (Olinda do BCB), FMP-FGTS e sem classe -> nenhum, as demais -> CDI;
    retorno do benchmark entre a cota inicial e a final do fundo (último fechamento em ou antes de cada data, no máximo 5 dias antes).

Uso: python -I scripts/build-fund-returns.py <pasta-dos-zips> <funds.tsv> <saida.tsv>
A pasta recebe os zips que faltarem (14 meses terminando no mês corrente). Só biblioteca padrão. Saída determinística (ordenada por CNPJ).
Colunas: cnpj, data da última cota, cota, patrimônio líquido (R$), cotistas, e para 1m, 3m, 6m, 12m e ano: retorno % do fundo e CDI % do mesmo período.
"""
import csv, io, json, math, re, sys, time, urllib.request, zipfile
from bisect import bisect_right
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal, ROUND_HALF_UP
from pathlib import Path

BASE = 'https://dados.cvm.gov.br/dados/FI/DOC/INF_DIARIO/DADOS/inf_diario_fi_%s.zip'
TOLERANCE, MONTHS_BACK = 7, 14
WINDOWS = ['1m', '3m', '6m', '12m', 'ano']
Q = Decimal('0.0001')


def fetch(url, timeout=60):
    """urlopen com User-Agent de navegador (o BCB devolve 503 ao Python puro nos servidores do GitHub) e 6 tentativas com espera crescente."""
    req = url if isinstance(url, urllib.request.Request) else urllib.request.Request(url)
    if not req.has_header('User-agent'):
        req.add_header('User-Agent', 'Mozilla/5.0 (compatible; MeridianWealth/0.2)')
    for attempt in range(6):
        try:
            return urllib.request.urlopen(req, timeout=timeout)
        except Exception:
            if attempt == 5:
                raise
            time.sleep(15 * (attempt + 1))


def fetch_json(url):
    """JSON de uma API instável (o BCB às vezes responde 502, 503 ou uma página HTML): repete a chamada inteira, leitura e interpretação, até 6 vezes."""
    for attempt in range(6):
        try:
            with fetch(url) as r:
                return json.load(r)
        except Exception:
            if attempt == 5:
                raise
            time.sleep(15 * (attempt + 1))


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
        with fetch(BASE % ym, 120) as r, open(p, 'wb') as fh:
            fh.write(r.read())
    return p


def cdi_series(first, last):
    url = 'https://api.bcb.gov.br/dados/serie/bcdata.sgs.12/dados?formato=json&dataInicial=%s&dataFinal=%s' % (first.strftime('%d/%m/%Y'), last.strftime('%d/%m/%Y'))
    rows = fetch_json(url)
    days = sorted((date(int(x['data'][6:]), int(x['data'][3:5]), int(x['data'][:2])), Decimal(x['valor'])) for x in rows)
    dates = [d for d, _ in days]
    acc = [Decimal(1)]
    for _, v in days:
        acc.append(acc[-1] * (1 + v / 100))
    return dates, acc


def yahoo_series(symbol, first, last):
    t0, t1 = int(time.mktime((first - timedelta(days=10)).timetuple())), int(time.mktime((last + timedelta(days=3)).timetuple()))
    req = urllib.request.Request('https://query1.finance.yahoo.com/v8/finance/chart/%s?period1=%d&period2=%d&interval=1d' % (symbol, t0, t1), headers={'User-Agent': 'Mozilla/5.0'})
    res = fetch_json(req)['chart']['result'][0]
    pts = {}
    for ts, c in zip(res['timestamp'], res['indicators']['quote'][0]['close']):
        if c is not None and c > 0:
            pts[datetime.fromtimestamp(ts + res['meta'].get('gmtoffset', 0), timezone.utc).date()] = Decimal(str(c))
    return sorted(pts), [pts[d] for d in sorted(pts)]


def ptax_series(first, last):
    f = lambda d: d.strftime('%m-%d-%Y')
    url = ("https://olinda.bcb.gov.br/olinda/servico/PTAX/versao/v1/odata/CotacaoDolarPeriodo(dataInicial=@dataInicial,dataFinalCotacao=@dataFinalCotacao)"
           "?@dataInicial='%s'&@dataFinalCotacao='%s'&$format=json&$select=cotacaoVenda,dataHoraCotacao&$top=10000") % (f(first - timedelta(days=10)), f(last + timedelta(days=3)))
    rows = fetch_json(url)['value']
    pts = {date.fromisoformat(x['dataHoraCotacao'][:10]): Decimal(str(x['cotacaoVenda'])) for x in rows}
    return sorted(pts), [pts[d] for d in sorted(pts)]


def quote_on(s, ds, target):
    """Última cota em ou antes de target, no máximo TOLERANCE dias antes; nula se não houver."""
    i = bisect_right(ds, target) - 1
    return s[ds[i]][0] if i >= 0 and (target - ds[i]).days <= TOLERANCE else None


def level_at(series, d, tol=5):
    dates, vals = series
    i = bisect_right(dates, d) - 1
    return vals[i] if i >= 0 and (d - dates[i]).days <= tol else None


def bench_return(series, start, end):
    a, b = level_at(series, start), level_at(series, end)
    return None if a is None or b is None else (b / a - 1) * 100


def benchmark_of(classification):
    if classification == 'Ações':
        return 'ibov'
    if classification == 'Cambial':
        return 'usd'
    if classification in ('', 'FMP-FGTS'):
        return 'none'
    return 'cdi'


def risk(quotas, ret12, cdi12):
    """Volatilidade anualizada, queda máxima (%) e Sharpe de 12 meses; vazio sem 180 cotas."""
    if len(quotas) < 180 or ret12 is None or cdi12 is None:
        return None, None, None
    rets = [float(b / a - 1) for a, b in zip(quotas, quotas[1:])]
    mean = sum(rets) / len(rets)
    vol = math.sqrt(sum((r - mean) ** 2 for r in rets) / (len(rets) - 1)) * math.sqrt(252)
    peak, mdd = quotas[0], Decimal(0)
    for q in quotas:
        peak = max(peak, q)
        mdd = max(mdd, (peak - q) / peak)
    sharpe = float(ret12 - cdi12) / 100 / vol if vol >= 0.005 else None  # volatilidade quase nula: Sharpe sem sentido
    return Decimal(vol * 100), mdd * 100, None if sharpe is None else Decimal(sharpe)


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
    catalog = {}
    for l in open(funds, encoding='utf-8'):
        if l.strip() and not l.startswith('#'):
            f = l.rstrip('\n').split('\t')
            catalog[f[0]] = f[2]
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
    bench = {}
    for kind, load in (('ibov', lambda: yahoo_series('%5EBVSP', first, full)), ('usd', lambda: ptax_series(first, full))):
        try:
            bench[kind] = load()
        except Exception as e:  # fonte do benchmark fora do ar: os fundos dessa classe ficam sem benchmark ("nao informado"), o resto segue
            print('benchmark', kind, 'indisponivel:', e, file=sys.stderr)
            bench[kind] = ([], [])
    rows = []
    for c in sorted(series):
        s = series[c]
        ds = sorted(s)
        end = ds[-1]
        if (full - end).days > TOLERANCE:
            continue
        q_end, pl, nc = s[end]
        pos = {d: i for i, d in enumerate(ds)}
        fields, extra = [], ['', '', '', '', '', benchmark_of(catalog[c]), '']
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
                    if w == '12m':
                        vol, mdd, sharpe = risk([s[d][0] for d in ds[i:]], ret, base)
                        extra[0], extra[1], extra[2] = pct(vol), pct(mdd), pct(sharpe)
                        pts = [quote_on(s, ds, shift(end, k)) for k in range(13)]
                        if all(p is not None for p in pts):
                            monthly = [pts[k] / pts[k + 1] - 1 for k in range(12)]
                            extra[3], extra[4] = str(sum(1 for m in monthly if m > 0)), pct(min(monthly) * 100)
                        kind = extra[5]
                        b = base if kind == 'cdi' else bench_return(bench[kind], start, end) if kind in bench else None
                        extra[6] = pct(b)
            fields += [pct(ret), pct(base) if ret is not None else '']
        rows.append((c, end.isoformat(), format(q_end.normalize(), 'f'), pl.split('.')[0], nc, *fields, *extra))
    with open(out, 'w', encoding='utf-8', newline='\n') as fh:
        fh.write('# Cota e rentabilidade dos fundos do catalogo (ADR 059). Gerado por scripts/build-fund-returns.py do informe diario da CVM (INF_DIARIO) e do CDI do BCB (SGS 12).\n')
        fh.write('# Ultima data completa do informe: %s. CDI de cada janela = acumulado do SGS 12 entre a cota inicial (exclusive) e a final (inclusive). Campo vazio = nao informado.\n' % full.isoformat())
        fh.write('# cnpj\tdata\tcota\tpl\tcotistas\t' + '\t'.join('ret%s\tcdi%s' % (w, w) for w in WINDOWS) + '\tvol12m\tmdd12m\tsharpe12m\tposm12m\tworstm12m\tbench\tbench12m\n')
        for r in rows:
            fh.write('\t'.join(r) + '\n')
    print(len(rows), 'fundos com cota recente, de', len(series), 'com cota;', 'ultima data completa', full)


if __name__ == '__main__':
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:])
