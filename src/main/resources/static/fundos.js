/* Fundos na página Mercados: navegar os fundos abertos da CVM (renda fixa, multimercado, ações...), com busca por nome, gestor ou administrador, filtro por classe e por instituição, ordenação por retorno em 12 meses, em páginas (GET /api/funds/browse).
   Cota, patrimônio e rentabilidade vêm do informe diário da CVM (cota diária, D+1 ou D+2) e o CDI do Banco Central; a tela diz "não informado" quando a cota não cobre a janela, em vez de inventar número ou mostrar zero.
   Depende de app.js ($, esc, f). Sem global novo. */
(function () {
  const U = {q: '', cls: '', inst: '', sort: '', prof: '', hor: 'YEAR', page: 0, seq: 0, ready: false, timer: 0};
  const paint = (el, html) => { if (el && el.dataset.h !== html) { el.innerHTML = html; el.dataset.h = html; } };
  const cnpj = s => /^\d{14}$/.test(s) ? s.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5') : s;

  const br = iso => iso ? iso.slice(8) + '/' + iso.slice(5, 7) + '/' + iso.slice(0, 4) : '';
  const pc = v => v === null || v === undefined ? 'não informado' : (v > 0 ? '+' : '') + f(v, 2) + '%';
  const money = v => v === null || v === undefined ? 'não informado' : 'R$ ' + f(v, 0);
  const VERDICT = {FAVORABLE: ['Favorável', 'cy'], WATCH: ['Observar', 'am'], WAIT: ['Aguardar', ''], OUT_OF_PROFILE: ['Fora do perfil', ''], INSUFFICIENT: ['Dados insuficientes', '']};
  const num = (v, d, s) => v === null || v === undefined ? 'não informado' : f(v, d) + (s || '');
  function riskLine(k) {
    if (!k) return '<small class="mute">Risco e benchmark de 12 meses: não informado</small>';
    const ex = k.excess === null || k.excess === undefined ? 'não informado' : (k.excess > 0 ? '+' : '') + f(k.excess, 2) + ' p.p.';
    const bench = k.benchmark ? `${esc(k.benchmark)}: <b class="num">${num(k.benchmarkReturn, 2, '%')}</b> (fundo ${ex})` : 'sem benchmark definido para esta classe';
    return `<small class="fd-pf"><span>Volatilidade: <b class="num">${num(k.volatility, 2, '%')}</b></span><span>Queda máxima: <b class="num">${num(k.maxDrawdown, 2, '%')}</b></span><span>Sharpe: <b class="num">${num(k.sharpe, 2)}</b></span>`
      + `<span>Meses positivos: <b class="num">${k.positiveMonths === null || k.positiveMonths === undefined ? 'não informado' : k.positiveMonths + ' de 12'}</b></span><span>Pior mês: <b class="num">${num(k.worstMonth, 2, '%')}</b></span><span>Benchmark ${bench}</span></small>`;
  }
  function radar(r) {
    if (!r) return '';
    const v = VERDICT[r.verdict] || ['', ''];
    const li = a => a.map(x => `<li>${esc(x.text)}</li>`).join('');
    const sum = r.score === null ? 'Dados insuficientes para uma nota' : `Nota <b class="num">${r.score}</b> de 100`;
    const miss = r.missing.length ? `<p class="mute">Não informado (fora da nota): ${r.missing.map(esc).join(', ')}.</p>` : '';
    const body = (r.whyYes.length ? `<p><b>Por que sim</b></p><ul>${li(r.whyYes)}</ul>` : '') + (r.whyNot.length ? `<p><b>Por que talvez não</b></p><ul>${li(r.whyNot)}</ul>` : '')
      + (!r.whyYes.length && !r.whyNot.length ? '<p class="mute">Nenhum fator se destaca para um lado nem para o outro.</p>' : '') + miss;
    return `<details class="fd-an"><summary><span class="cs-chip ${v[1]}">${v[0]}</span> ${sum} para o perfil e o horizonte escolhidos</summary>${body}</details>`;
  }
  function perf(p) {
    if (!p) return '<small class="mute">Cota, patrimônio e rentabilidade: não informado (o fundo não tem cota recente no informe da CVM)</small>';
    const r = p.returns || {}, y = r['12m'] || {}, pct = y.percentOfCdi === null || y.percentOfCdi === undefined ? 'não informado' : 'rendeu ' + f(y.percentOfCdi, 1) + '% do CDI';
    const cell = (k, label) => `<span>${label}: <b class="num">${pc((r[k] || {}).fund)}</b></span>`;
    return `<small class="fd-pf"><span>12 meses: <b class="num">${pc(y.fund)}</b></span><span>${pct}${y.cdi === null || y.cdi === undefined ? '' : ' (CDI ' + f(y.cdi, 2) + '%)'}</span>${cell('ano', 'No ano')}${cell('6m', '6 meses')}${cell('3m', '3 meses')}${cell('1m', '1 mês')}</small>`
      + `<small class="mute">Cota de ${esc(br(p.date))}: ${p.quota === null ? 'não informado' : 'R$ ' + f(p.quota, 4)} · Patrimônio: ${money(p.netWorth)} · Cotistas: ${p.holders === null ? 'não informado' : f(p.holders, 0)}</small>` + riskLine(p.risk);
  }
  function facets(d) {
    if (U.ready) return;
    U.ready = true;
    $('#fdCls').innerHTML = '<option value="">Todas as classes</option>' + d.classes.map(x => `<option value="${esc(x.value)}">${esc(x.value)} (${f(x.count, 0)})</option>`).join('');
    $('#fdInst').innerHTML = '<option value="">Todas as instituições</option>' + d.institutions.map(x => `<option value="${esc(x.value)}">${esc(x.value)} (${f(x.count, 0)})</option>`).join('');
  }
  const profile = () => U.prof || (typeof SESS !== 'undefined' && SESS && SESS.user && SESS.user.profile) || 'MODERATE';
  async function load() {
    const me = ++U.seq, out = $('#fdList');
    const url = '/api/funds/browse?q=' + encodeURIComponent(U.q) + '&sort=' + encodeURIComponent(U.sort) + '&profile=' + encodeURIComponent(profile()) + '&horizon=' + encodeURIComponent(U.hor) + '&cls=' + encodeURIComponent(U.cls) + '&inst=' + encodeURIComponent(U.inst) + '&page=' + U.page + '&size=50';
    let d;
    try {
      const r = await fetch(url);
      if (me !== U.seq) return;
      if (!r.ok) throw new Error('funds');
      d = await r.json();
    } catch (e) { if (me === U.seq) paint(out, '<li class="mute">Não foi possível ler os fundos agora. Tente de novo em instantes.</li>'); return; }
    if (me !== U.seq) return;
    facets(d);
    const first = d.total ? d.page * d.size + 1 : 0, last = d.page * d.size + d.items.length;
    paint($('#fdSum'), d.total ? `<b class="num">${f(d.total, 0)}</b> fundos${U.q || U.cls || U.inst ? ' com este filtro' : ' no cadastro'}, mostrando <span class="num">${f(first, 0)}</span> a <span class="num">${f(last, 0)}</span>` : 'Nenhum fundo com este filtro. Tente outras palavras.');
    paint(out, d.items.map(x => `<li class="fd-it"><span class="fd-nm">${esc(x.name)}</span><span class="cs-chip">${esc(x.classification || 'Sem classe')}</span><span class="cs-chip cy">${esc(x.audience || 'não informado')}</span>`
      + `<small class="mute">CNPJ ${esc(cnpj(x.cnpj))} · Gestor: ${esc(x.manager || 'não informado')} · Administrador: ${esc(x.administrator || 'não informado')}${x.anbima ? ' · ' + esc(x.anbima) : ''}</small>`
      + perf(x.perf) + radar(x.radar) + '</li>').join(''));
    if (!$('#fdProf').value) $('#fdProf').value = d.profile;
    paint($('#fdSrc'), d.source ? esc(d.source) + '. ' + esc(d.disclaimer) + ' A cota é diária, D+1 ou D+2.' : '');
    paint($('#fdPager'), `<button type="button" class="ghost" data-fdp="-1"${d.page <= 0 ? ' disabled' : ''}>Anterior</button><span class="src">Página <span class="num">${f(d.page + 1, 0)}</span> de <span class="num">${f(d.pages, 0)}</span></span><button type="button" class="ghost" data-fdp="1"${d.page + 1 >= d.pages ? ' disabled' : ''}>Próxima</button>`);
  }
  function init() {
    const box = $('#mkFundos'); if (!box || box.dataset.ready) return; box.dataset.ready = '1';
    $('#fdQ').addEventListener('input', () => { clearTimeout(U.timer); U.timer = setTimeout(() => { U.q = $('#fdQ').value.trim(); U.page = 0; load(); }, 250); });
    $('#fdCls').addEventListener('change', () => { U.cls = $('#fdCls').value; U.page = 0; load(); });
    $('#fdProf').addEventListener('change', () => { U.prof = $('#fdProf').value; U.page = 0; load(); });
    $('#fdHor').addEventListener('change', () => { U.hor = $('#fdHor').value; U.page = 0; load(); });
    $('#fdSort').addEventListener('change', () => { U.sort = $('#fdSort').value; U.page = 0; load(); });
    $('#fdInst').addEventListener('change', () => { U.inst = $('#fdInst').value; U.page = 0; load(); });
    box.addEventListener('click', e => {
      const p = e.target.closest('[data-fdp]');
      if (p) { U.page = Math.max(0, U.page + Number(p.dataset.fdp)); load(); const l = $('#fdSum'); if (l && l.scrollIntoView) l.scrollIntoView({block: 'nearest'}); }
    });
    document.addEventListener('click', e => { if (e.target.closest('[data-mkv="fundos"]')) setTimeout(load, 0); });
  }
  init();
})();
