/* Fundos na página Mercados: um ranking de rentabilidade limpo, busca com autocompletar e, ao clicar num fundo, o detalhe com gestor, CNPJ, retornos em 1, 3, 6 e 12 meses e no ano contra o CDI,
   risco, benchmark e a leitura "por que sim, por que talvez não" (GET /api/funds/browse e /api/funds/{cnpj}).
   Os números vêm do informe diário da CVM (cota diária, D+1 ou D+2) e do CDI do Banco Central; a tela diz "não informado" quando a cota não cobre a janela, em vez de inventar número ou mostrar zero.
   Depende de app.js ($, esc, f). Sem global novo. */
(function () {
  const CLASSES = ['Renda Fixa', 'Multimercado', 'Ações', 'Cambial'];
  const U = {q: '', cls: '', inst: '', sort: 'ret12m', holders: 100, page: 0, prof: '', hor: 'YEAR', seq: 0, sseq: 0, ready: false, timer: 0, sug: [], act: -1, cnpj: '', dseq: 0};
  const VERDICT = {FAVORABLE: ['Favorável', 'cy'], WATCH: ['Observar', 'am'], WAIT: ['Aguardar', ''], OUT_OF_PROFILE: ['Fora do perfil', ''], INSUFFICIENT: ['Dados insuficientes', '']};
  const PROFILES = [['CONSERVATIVE', 'Conservador'], ['MODERATE', 'Moderado'], ['BOLD', 'Arrojado'], ['AGGRESSIVE', 'Agressivo']];
  const HORIZONS = [['SHORT', 'Curto prazo'], ['YEAR', 'Cerca de 1 ano'], ['LONG', 'Longo prazo']];
  const WIN = [['1m', '1 mês'], ['3m', '3 meses'], ['6m', '6 meses'], ['12m', '12 meses'], ['ano', 'No ano']];
  const ND = 'não informado';
  const paint = (el, html) => { if (el && el.dataset.h !== html) { el.innerHTML = html; el.dataset.h = html; } };
  const has = v => v !== null && v !== undefined;
  const cnpj = s => /^\d{14}$/.test(s) ? s.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5') : s;
  const br = iso => iso ? iso.slice(8) + '/' + iso.slice(5, 7) + '/' + iso.slice(0, 4) : '';
  const sg = v => (v > 0 ? '+' : v < 0 ? '−' : '') + f(Math.abs(v), 2) + '%';
  const pc = v => has(v) ? sg(v) : ND;
  const tone = v => !has(v) ? '' : v >= 0 ? 'up' : 'dn';
  const money = v => !has(v) ? ND : v >= 1e9 ? 'R$ ' + f(v / 1e9, 2) + ' bi' : v >= 1e6 ? 'R$ ' + f(v / 1e6, 1) + ' mi' : 'R$ ' + f(v, 0);
  const profile = () => U.prof || (typeof SESS !== 'undefined' && SESS && SESS.user && SESS.user.profile) || 'MODERATE';
  const get = async url => { const r = await fetch(url); if (!r.ok) throw new Error(String(r.status)); return r.json(); };
  const q = (extra) => '/api/funds/browse?q=' + encodeURIComponent(U.q) + '&cls=' + encodeURIComponent(U.cls) + '&inst=' + encodeURIComponent(U.inst) + '&sort=' + encodeURIComponent(U.sort)
    + '&holders=' + U.holders + '&profile=' + encodeURIComponent(profile()) + '&horizon=' + encodeURIComponent(U.hor) + '&page=' + U.page + '&size=' + (extra || 25);

  /* ---------- ranking ---------- */
  function chips() {
    paint($('#fdCls'), [['', 'Todas']].concat(CLASSES.map(c => [c, c])).map(([k, l]) => `<button type="button" class="mk-pill" data-fdc="${esc(k)}" aria-pressed="${U.cls === k}">${esc(l)}</button>`).join(''));
  }
  function row(x, i, max) {
    const p = x.perf, y = p && p.returns ? p.returns['12m'] : null, r = y && has(y.fund) ? y.fund : null, v = VERDICT[(x.radar || {}).verdict] || ['', ''];
    const rank = r !== null && (U.sort === 'ret12m' || U.sort === 'sharpe12m' || U.sort === 'mdd12m') ? U.page * 25 + i + 1 : '·';
    const bar = r === null ? '' : `<span class="fd-bar" aria-hidden="true"><i class="${r >= 0 ? 'up' : 'dn'}" style="width:${Math.max(3, Math.min(100, Math.abs(r) / max * 100)).toFixed(1)}%"></i></span>`;
    const cdi = y && has(y.percentOfCdi) ? `<small>${f(y.percentOfCdi, 0)}% do CDI</small>` : '';
    return `<li><button type="button" class="fd-row" data-fdo="${esc(x.cnpj)}"><span class="fd-pos num">${rank}</span>`
      + `<span class="fd-main"><b class="fd-name">${esc(x.name)}</b><small>${esc(x.classification || 'Sem classe')} · ${esc(x.manager || 'gestor ' + ND)}</small></span>`
      + `${bar}<span class="fd-ret"><b class="num ${tone(r)}">${r === null ? ND : sg(r)}</b>${cdi}</span>`
      + `<span class="fd-v">${v[0] ? `<span class="cs-chip ${v[1]}">${v[0]}</span>` : ''}</span></button></li>`;
  }
  function facets(d) {
    if (U.ready) return;
    U.ready = true;
    $('#fdInst').innerHTML = '<option value="">Todas as instituições</option>' + d.institutions.map(x => `<option value="${esc(x.value)}">${esc(x.value)} (${f(x.count, 0)})</option>`).join('');
  }
  async function load() {
    const me = ++U.seq, out = $('#fdRank');
    let d;
    try { d = await get(q()); } catch (e) { if (me === U.seq) paint(out, '<li class="mute">Não foi possível ler os fundos agora. Tente de novo em instantes.</li>'); return; }
    if (me !== U.seq) return;
    facets(d);
    chips();
    const first = d.total ? d.page * d.size + 1 : 0, last = d.page * d.size + d.items.length;
    paint($('#fdSum'), d.total ? `<b class="num">${f(d.total, 0)}</b> fundos${U.q || U.cls || U.inst || U.holders ? ' com este filtro' : ' no cadastro'}, mostrando <span class="num">${f(first, 0)}</span> a <span class="num">${f(last, 0)}</span>` : 'Nenhum fundo com este filtro. Tente outras palavras ou afrouxe o filtro de cotistas.');
    const max = Math.max(1, ...d.items.map(x => { const y = x.perf && x.perf.returns ? x.perf.returns['12m'] : null; return y && has(y.fund) ? Math.abs(y.fund) : 0; }));
    paint(out, d.items.map((x, i) => row(x, i, max)).join(''));
    paint($('#fdPager'), `<button type="button" class="ghost" data-fdp="-1"${d.page <= 0 ? ' disabled' : ''}>Anterior</button><span class="src">Página <span class="num">${f(d.page + 1, 0)}</span> de <span class="num">${f(d.pages, 0)}</span></span><button type="button" class="ghost" data-fdp="1"${d.page + 1 >= d.pages ? ' disabled' : ''}>Próxima</button>`);
    paint($('#fdSrc'), d.source ? esc(d.source) + '. ' + esc(d.disclaimer) + ' A cota é diária, D+1 ou D+2.' : '');
  }

  /* ---------- autocompletar ---------- */
  function closeSug() { U.sug = []; U.act = -1; $('#fdSug').hidden = true; $('#fdQ').setAttribute('aria-expanded', 'false'); $('#fdQ').removeAttribute('aria-activedescendant'); }
  function drawSug() {
    const ul = $('#fdSug'), inp = $('#fdQ');
    if (!U.sug.length) { closeSug(); return; }
    ul.hidden = false; inp.setAttribute('aria-expanded', 'true');
    ul.innerHTML = U.sug.map((x, i) => {
      const y = x.perf && x.perf.returns ? x.perf.returns['12m'] : null, r = y && has(y.fund) ? y.fund : null;
      return `<li role="option" id="fdS${i}" data-fds="${i}" aria-selected="${i === U.act}" class="${i === U.act ? 'on' : ''}"><span class="fd-sn"><b>${esc(x.name)}</b><small>${esc(x.classification || 'Sem classe')} · ${esc(x.manager || ND)}</small></span><span class="num ${tone(r)}">${r === null ? ND : sg(r)}</span></li>`;
    }).join('') + `<li role="option" id="fdS${U.sug.length}" data-fds="all" aria-selected="${U.act === U.sug.length}" class="all${U.act === U.sug.length ? ' on' : ''}">Ver todos os resultados para “${esc(inp.value.trim())}”</li>`;
    if (U.act >= 0) inp.setAttribute('aria-activedescendant', 'fdS' + U.act); else inp.removeAttribute('aria-activedescendant');
  }
  async function suggest(text) {
    const me = ++U.sseq;
    if (text.length < 2) { closeSug(); return; }
    try {
      const d = await get('/api/funds/browse?q=' + encodeURIComponent(text) + '&holders=0&profile=' + encodeURIComponent(profile()) + '&horizon=' + encodeURIComponent(U.hor) + '&page=0&size=10');
      if (me !== U.sseq || $('#fdQ').value.trim() !== text) return;
      U.sug = d.items.slice(0, 8); U.act = -1; drawSug();
    } catch (e) { closeSug(); }
  }

  /* ---------- detalhe ---------- */
  function bars(r) {
    const vals = WIN.flatMap(([k]) => [(r[k] || {}).fund, (r[k] || {}).cdi]).filter(has);
    if (!vals.length) return `<p class="mute">Retornos: ${ND}.</p>`;
    const W = 640, H = 230, top = 28, bot = 190, mx = Math.max(0.5, ...vals), mn = Math.min(0, ...vals), span = mx - mn, Y = v => top + (bot - top) * (1 - (v - mn) / span), z = Y(0), gw = W / WIN.length;
    const grid = [0, 0.5, 1].map(t => { const v = mn + span * t; return `<line x1="0" x2="${W}" y1="${Y(v).toFixed(1)}" y2="${Y(v).toFixed(1)}" class="fd-gl"/>`; }).join('');
    const col = WIN.map(([k, l], i) => {
      const x0 = i * gw + gw * 0.18, bw = gw * 0.26, a = (r[k] || {}).fund, b = (r[k] || {}).cdi;
      const rect = (x, v, cl) => !has(v) ? '' : `<rect x="${x.toFixed(1)}" y="${Math.min(Y(v), z).toFixed(1)}" width="${bw.toFixed(1)}" height="${Math.max(2, Math.abs(Y(v) - z)).toFixed(1)}" rx="4" class="${cl}"/><text x="${(x + bw / 2).toFixed(1)}" y="${(v >= 0 ? Y(v) - 6 : Y(v) + 14).toFixed(1)}" text-anchor="middle" class="fd-vt">${f(v, 1)}</text>`;
      return rect(x0, a, 'fd-b-f' + (has(a) && a < 0 ? ' neg' : '')) + rect(x0 + bw + 6, b, 'fd-b-c') + (has(a) ? '' : `<text x="${(x0 + bw).toFixed(1)}" y="${(z - 8).toFixed(1)}" text-anchor="middle" class="fd-nd">${ND}</text>`) + `<text x="${(i * gw + gw / 2).toFixed(1)}" y="${H - 8}" text-anchor="middle" class="fd-xl">${l}</text>`;
    }).join('');
    return `<svg viewBox="0 0 ${W} ${H}" class="fd-svg" role="img" aria-label="Retorno do fundo e do CDI em 1, 3, 6 e 12 meses e no ano, em percentual">${grid}<line x1="0" x2="${W}" y1="${z.toFixed(1)}" y2="${z.toFixed(1)}" class="fd-z"/>${col}</svg>`
      + '<p class="fd-leg"><span><i class="fd-b-f"></i> Fundo</span><span><i class="fd-b-c"></i> CDI no mesmo período</span></p>';
  }
  function ring(score, verdict) {
    const v = VERDICT[verdict] || ['', ''], R = 38, C = 2 * Math.PI * R, a = score === null ? 0 : score / 100 * C, col = verdict === 'FAVORABLE' ? 'var(--cyan)' : verdict === 'WATCH' ? 'var(--gold)' : 'var(--text-3)';
    return `<svg viewBox="0 0 100 100" class="fd-ring" role="img" aria-label="${score === null ? 'Sem nota: dados insuficientes' : 'Nota ' + score + ' de 100'}"><circle cx="50" cy="50" r="${R}" fill="none" class="fd-trk" stroke-width="8"/>`
      + (score === null ? '' : `<circle cx="50" cy="50" r="${R}" fill="none" stroke="${col}" stroke-width="8" stroke-linecap="round" stroke-dasharray="${a.toFixed(1)} ${(C - a).toFixed(1)}" transform="rotate(-90 50 50)"/>`)
      + `<text x="50" y="56" text-anchor="middle" class="fd-rn">${score === null ? '—' : score}</text></svg>`;
  }
  const tile = (k, v, s) => `<div class="fd-tile"><small>${k}</small><b class="num">${v}</b>${s ? `<span>${s}</span>` : ''}</div>`;
  function detail(d) {
    const x = d.fund, p = x.perf, rk = p && p.risk, rd = x.radar, y = p && p.returns ? p.returns['12m'] : null, v = VERDICT[rd.verdict] || ['', ''];
    const li = a => a.map(t => `<li>${esc(t.text)}</li>`).join('');
    const pills = (list, cur, key) => list.map(([k, l]) => `<button type="button" class="mk-pill" data-fdq="${key}:${k}" aria-pressed="${cur === k}">${l}</button>`).join('');
    const head = `<button type="button" class="ghost fd-back" data-fdb="1">← Voltar ao ranking</button>`
      + `<div class="fd-dh"><div><h3>${esc(x.name)}</h3><p class="fd-chips"><span class="cs-chip">${esc(x.classification || 'Sem classe')}</span><span class="cs-chip cy">${esc(x.audience || ND)}</span>${x.anbima ? `<span class="cs-chip">${esc(x.anbima)}</span>` : ''}</p></div>`
      + `<div class="fd-big"><small>Retorno em 12 meses</small><b class="num ${tone(y && y.fund)}">${y && has(y.fund) ? sg(y.fund) : ND}</b><small>${y && has(y.percentOfCdi) ? 'rendeu ' + f(y.percentOfCdi, 1) + '% do CDI' + (has(y.cdi) ? ' (CDI ' + f(y.cdi, 2) + '%)' : '') : 'comparação com o CDI: ' + ND}</small></div></div>`;
    const meta = `<dl class="fd-meta"><div><dt>CNPJ</dt><dd class="num">${esc(cnpj(x.cnpj))}</dd></div><div><dt>Gestor</dt><dd>${esc(x.manager || ND)}</dd></div><div><dt>Administrador</dt><dd>${esc(x.administrator || ND)}</dd></div>`
      + `<div><dt>Cota${p ? ' de ' + esc(br(p.date)) : ''}</dt><dd class="num">${p && has(p.quota) ? 'R$ ' + f(p.quota, 4) : ND}</dd></div><div><dt>Patrimônio líquido</dt><dd class="num">${p ? money(p.netWorth) : ND}</dd></div><div><dt>Cotistas</dt><dd class="num">${p && has(p.holders) ? f(p.holders, 0) : ND}</dd></div></dl>`;
    const ex = rk && has(rk.excess) ? (rk.excess > 0 ? '+' : rk.excess < 0 ? '−' : '') + f(Math.abs(rk.excess), 2) + ' p.p.' : ND;
    const risk = rk ? `<div class="fd-tiles">${tile('Volatilidade', has(rk.volatility) ? f(rk.volatility, 2) + '% a.a.' : ND, 'oscilação das cotas em 12 meses')}${tile('Queda máxima', has(rk.maxDrawdown) ? f(rk.maxDrawdown, 2) + '%' : ND, 'do pico ao vale em 12 meses')}`
      + `${tile('Sharpe', has(rk.sharpe) ? f(rk.sharpe, 2) : ND, 'retorno acima do CDI por risco')}${tile('Meses positivos', has(rk.positiveMonths) ? rk.positiveMonths + ' de 12' : ND, 'pior mês: ' + (has(rk.worstMonth) ? sg(rk.worstMonth) : ND))}`
      + `${tile('Benchmark', rk.benchmark ? esc(rk.benchmark) : 'não definido', rk.benchmark ? (has(rk.benchmarkReturn) ? f(rk.benchmarkReturn, 2) + '% em 12 meses · fundo ' + ex : 'retorno ' + ND) : 'para esta classe')}</div>` : `<p class="mute">Risco e benchmark de 12 meses: ${ND}.</p>`;
    const why = (rd.whyYes.length ? `<div><p><b>Por que sim</b></p><ul>${li(rd.whyYes)}</ul></div>` : '') + (rd.whyNot.length ? `<div><p><b>Por que talvez não</b></p><ul>${li(rd.whyNot)}</ul></div>` : '');
    const rad = `<div class="fd-radar"><div class="fd-rh">${ring(rd.score, rd.verdict)}<div><p class="fd-rv"><span class="cs-chip ${v[1]}">${v[0]}</span></p><p class="src">${rd.score === null ? 'Dados insuficientes para uma nota.' : 'Nota ' + rd.score + ' de 100 para o perfil e o horizonte escolhidos.'} Descreve as condições dos últimos 12 meses; não prevê o futuro.</p></div></div>`
      + `<div class="fd-sel"><div class="mk-pills" role="group" aria-label="Perfil">${pills(PROFILES, d.profile, 'p')}</div><div class="mk-pills" role="group" aria-label="Horizonte">${pills(HORIZONS, d.horizon, 'h')}</div></div>`
      + `<div class="fd-why">${why || '<p class="mute">Nenhum fator se destaca para um lado nem para o outro.</p>'}</div>`
      + (rd.missing.length ? `<p class="mute">Não informado (fora da nota): ${rd.missing.map(esc).join(', ')}.</p>` : '')
      + (d.rule.volatilityCap != null ? `<p class="src">Teto de volatilidade do perfil ${esc(d.profileLabel.toLowerCase())}: ${f(d.rule.volatilityCap * 100, 0)}% ao ano.</p>` : '') + '</div>';
    return head + meta + `<h4>Rentabilidade contra o CDI</h4>` + bars(p && p.returns ? p.returns : {}) + `<h4>Risco e benchmark</h4>` + risk + `<h4>Leitura das condições</h4>` + rad
      + `<p class="src">${p ? esc(d.source || '') + '. ' : ''}${esc(d.disclaimer)} ${esc(d.notice)}</p>`;
  }
  async function open(id, keep) {
    const me = ++U.dseq, box = $('#fdDetail');
    U.cnpj = id;
    $('#fdBoard').hidden = true; box.hidden = false; closeSug();
    if (!keep) box.innerHTML = '<p class="mute">Carregando o fundo…</p>';
    try {
      const d = await get('/api/funds/' + encodeURIComponent(id) + '?profile=' + encodeURIComponent(profile()) + '&horizon=' + encodeURIComponent(U.hor));
      if (me !== U.dseq) return;
      U.prof = d.profile;
      box.innerHTML = detail(d);
      if (!keep && box.scrollIntoView) box.scrollIntoView({block: 'start'});
    } catch (e) { if (me === U.dseq) box.innerHTML = '<button type="button" class="ghost fd-back" data-fdb="1">← Voltar ao ranking</button><p class="mute">Não foi possível ler este fundo agora. Tente de novo em instantes.</p>'; }
  }
  function back() { U.dseq++; U.cnpj = ''; $('#fdDetail').hidden = true; $('#fdBoard').hidden = false; }

  /* ---------- ligações ---------- */
  function init() {
    const box = $('#mkFundos'); if (!box || box.dataset.ready) return; box.dataset.ready = '1';
    const inp = $('#fdQ');
    inp.addEventListener('input', () => { clearTimeout(U.timer); const t = inp.value.trim(); U.timer = setTimeout(() => suggest(t), 200); });
    inp.addEventListener('keydown', e => {
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
        if (!U.sug.length) return; e.preventDefault();
        const n = U.sug.length + 1; U.act = e.key === 'ArrowDown' ? (U.act + 1) % n : (U.act <= 0 ? n - 1 : U.act - 1); drawSug();
      } else if (e.key === 'Enter') {
        e.preventDefault();
        if (U.act >= 0 && U.act < U.sug.length) open(U.sug[U.act].cnpj);
        else { U.q = inp.value.trim(); U.page = 0; closeSug(); back(); load(); }
      } else if (e.key === 'Escape') closeSug();
    });
    $('#fdSug').addEventListener('mousedown', e => {
      const li = e.target.closest('[data-fds]'); if (!li) return; e.preventDefault();
      if (li.dataset.fds === 'all') { U.q = inp.value.trim(); U.page = 0; closeSug(); back(); load(); } else open(U.sug[Number(li.dataset.fds)].cnpj);
    });
    document.addEventListener('click', e => { if (!e.target.closest('.fd-search')) closeSug(); });
    $('#fdSort').addEventListener('change', () => { U.sort = $('#fdSort').value; U.page = 0; load(); });
    $('#fdInst').addEventListener('change', () => { U.inst = $('#fdInst').value; U.page = 0; load(); });
    $('#fdHold').addEventListener('change', () => { U.holders = Number($('#fdHold').value); U.page = 0; load(); });
    box.addEventListener('click', e => {
      const c = e.target.closest('[data-fdc]'); if (c) { U.cls = c.dataset.fdc; U.page = 0; load(); return; }
      const o = e.target.closest('[data-fdo]'); if (o) { open(o.dataset.fdo); return; }
      if (e.target.closest('[data-fdb]')) { back(); return; }
      const w = e.target.closest('[data-fdq]');
      if (w) { const [k, v] = w.dataset.fdq.split(':'); if (k === 'p') U.prof = v; else U.hor = v; open(U.cnpj, true); return; }
      const p = e.target.closest('[data-fdp]');
      if (p) { U.page = Math.max(0, U.page + Number(p.dataset.fdp)); load(); const l = $('#fdSum'); if (l && l.scrollIntoView) l.scrollIntoView({block: 'nearest'}); }
    });
    document.addEventListener('click', e => { if (e.target.closest('[data-mkv="fundos"]')) setTimeout(load, 0); });
  }
  init();
})();
