/* Stress test (item #35): como a carteira de hoje teria passado por crises reais. A conta é do servidor (POST /api/stress): para cada janela, a variação real de cada ativo, a variação real do
   dólar nos ativos em dólar e a cobertura (ativo que não existia na época fica de fora, dito). É retrato do passado, nunca previsão. Aqui só se desenha a resposta.
   Depende de app.js ($, esc, f, universe, isLogged, api, openLogin, BRL de carteira.js). Sem global novo. */
(function () {
  const ST = {rows: [], skipped: 0, source: null, data: null, pick: null, busy: false, loaded: false};
  const ND = '<span class="gap">não informado</span>';
  const onPage = () => { const p = document.querySelector('[data-page="stress"]'); return !!p && !p.hidden; };
  const money = v => (v < 0 ? '−' : '') + 'R$ ' + f(Math.abs(Number(v)), 0);
  const pct = (v, d = 1) => (Number(v) >= 0 ? '+' : '−') + f(Math.abs(Number(v)), d) + '%';
  const cls = v => (Number(v) < 0 ? 'dn' : 'up');
  const date = s => new Date(s + 'T12:00:00').toLocaleDateString('pt-BR');
  const paint = (el, html) => {
    if (!el || el.dataset.h === html) return;
    const a = document.activeElement; let key = '';
    if (a && el.contains(a) && a.dataset) for (const k of ['sts', 'str', 'stx']) if (a.dataset[k] !== undefined) { key = `[data-${k}="${CSS.escape(a.dataset[k])}"]`; break; }
    el.innerHTML = html; el.dataset.h = html;
    if (key) { const n = el.querySelector(key); if (n) n.focus({preventScroll: true}); }
  };

  async function loadSaved() {
    if (typeof isLogged !== 'function' || !isLogged()) return false;
    try {
      const r = await api('/api/me/portfolio');
      if (!r.ok) return false;
      const s = await r.json();
      const rows = [], by = new Map();
      s.positions.forEach(l => { const p = l.position; if (p.symbol && l.currentValueBrl != null && Number(l.currentValueBrl) > 0) by.set(p.symbol, (by.get(p.symbol) || 0) + Number(l.currentValueBrl)); });
      by.forEach((v, k) => rows.push({symbol: k, value: v.toFixed(2)}));
      ST.skipped = s.positions.length - s.positions.filter(l => l.position.symbol && l.currentValueBrl != null && Number(l.currentValueBrl) > 0).length;
      if (!rows.length) return false;
      ST.rows = rows.slice(0, 30); ST.source = 'saved';
      return true;
    } catch (e) { return false; }
  }

  async function run() {
    if (ST.busy) return;
    const rows = ST.rows.filter(r => r.symbol && Number(r.value) > 0);
    if (!rows.length) { $('#stMsg').textContent = 'Informe ao menos um ativo com valor, ou entre para usar a sua carteira salva.'; return; }
    ST.busy = true; $('#stMsg').textContent = 'Buscando o histórico real de cada ativo (a primeira vez leva alguns segundos)…'; $('#stRun').disabled = true;
    try {
      const r = await fetch('/api/stress', {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify({positions: rows.map(x => ({symbol: x.symbol, valueBrl: String(x.value)}))})});
      const d = await r.json();
      if (!r.ok) throw new Error(d.error || 'Não foi possível calcular agora.');
      ST.data = d; if (!ST.pick || !d.scenarios.some(s => s.id === ST.pick)) ST.pick = (d.scenarios.slice().sort((a, b) => a.impactPercent - b.impactPercent)[0] || {}).id;
      $('#stMsg').textContent = '';
    } catch (e) { $('#stMsg').textContent = e.message; }
    finally { ST.busy = false; $('#stRun').disabled = false; }
    render();
  }

  function rowsHtml() {
    const opts = universe.filter(u => u.assetClass !== 'Índice' && u.assetClass !== 'Câmbio').map(u => `<option value="${esc(u.symbol)}">${esc(u.symbol)} · ${esc(u.name)}</option>`).join('');
    return ST.rows.map((r, i) => `<div class="st-row"><select data-str="${i}" aria-label="Ativo ${i + 1}">${opts.replace(`value="${esc(r.symbol)}"`, `value="${esc(r.symbol)}" selected`)}</select>`
      + `<input data-stx="${i}" type="number" min="0" step="0.01" inputmode="decimal" value="${esc(r.value)}" placeholder="Valor em R$" aria-label="Valor em reais do ativo ${i + 1}"><button type="button" class="ghost" data-sts="del:${i}" aria-label="Remover o ativo ${i + 1}">Remover</button></div>`).join('');
  }

  function cards(d) {
    const worst = Math.min(...d.scenarios.map(s => Number(s.impactPercent))), scale = Math.max(Math.abs(worst), 1);
    return d.scenarios.map(s => { const imp = Number(s.impactPercent), on = s.id === ST.pick, cov = Number(s.coveredPercent);
      return `<button type="button" class="st-c${on ? ' on' : ''}" data-sts="pick:${esc(s.id)}" aria-pressed="${on}"><span class="st-cn">${esc(s.name)}</span><span class="st-cd">${date(s.from)} a ${date(s.to)}</span>`
        + `<b class="num ${cls(imp)}">${pct(imp)}</b><span class="num ${cls(imp)}">${money(s.impactBrl)}</span><span class="st-bar" aria-hidden="true"><i class="${cls(imp)}" style="width:${Math.min(100, Math.abs(imp) / scale * 100).toFixed(0)}%"></i></span>`
        + `<span class="st-cov${cov < 99.5 ? ' part' : ''}">${cov < 99.5 ? 'cobertura ' + f(cov, 0) + '% da carteira' : 'toda a carteira coberta'}</span></button>`; }).join('');
  }

  function detail(d) {
    const s = d.scenarios.find(x => x.id === ST.pick) || d.scenarios[0]; if (!s) return '';
    const imp = Number(s.impactPercent), cov = Number(s.coveredPercent), max = Math.max(...s.positions.map(p => Math.abs(Number(p.impactBrl))), 1);
    const refs = s.references.map(r => `<li><span>${esc(r.label)}</span><b class="num ${r.returnPercent == null ? '' : cls(r.returnPercent)}">${r.returnPercent == null ? ND : pct(r.returnPercent)}</b><small>${r.currency === 'USD' ? 'em dólar' : 'em reais'}</small></li>`).join('');
    const rows = s.positions.map(p => p.returnPercent == null
      ? `<tr class="st-miss"><td>${esc(p.label)}</td><td class="n num">${money(p.valueBrl)}</td><td colspan="2">${ND}: ${esc(p.missing)}</td></tr>`
      : `<tr><td>${esc(p.label)}</td><td class="n num">${money(p.valueBrl)}</td><td class="n num ${cls(p.returnPercent)}">${pct(p.returnPercent)}</td><td class="n"><span class="num ${cls(p.impactBrl)}">${money(p.impactBrl)}</span><span class="st-bar sm" aria-hidden="true"><i class="${cls(p.impactBrl)}" style="width:${(Math.abs(Number(p.impactBrl)) / max * 100).toFixed(0)}%"></i></span></td></tr>`).join('');
    return `<h3>${esc(s.name)}</h3><p class="st-desc">${esc(s.description)}</p>
      <p class="st-sum">Com os valores de hoje, a carteira teria ${imp < 0 ? 'perdido' : 'ganhado'} <b class="num ${cls(imp)}">${money(Math.abs(Number(s.impactBrl)))} (${pct(imp)})</b> sobre o total${cov < 99.5 ? `; olhando só os ${f(cov, 0)}% que têm dado nessa janela, a variação teria sido <b class="num ${cls(s.impactPercentOfCovered)}">${pct(s.impactPercentOfCovered)}</b>` : ''}.
      ${s.usdReturnPercent == null ? '' : `O dólar variou <b class="num ${cls(s.usdReturnPercent)}">${pct(s.usdReturnPercent)}</b> no período e entra na conta dos ativos em dólar.`}</p>
      <div class="scroll"><table><thead><tr><th>Ativo</th><th class="n">Valor hoje</th><th class="n">Variação na janela</th><th class="n">Impacto</th></tr></thead><tbody>${rows}</tbody></table></div>
      <p class="sh-k">Para comparar</p><ul class="st-refs">${refs}</ul>`;
  }

  function render() {
    if (!onPage() || typeof universe === 'undefined') return;
    const hasRows = ST.rows.length > 0;
    paint($('#stRows'), hasRows ? rowsHtml() : '<p class="mute">Nenhum ativo informado ainda.</p>');
    $('#stSrc').textContent = ST.source === 'saved' ? `Usando a sua carteira salva (${ST.rows.length} ativo${ST.rows.length === 1 ? '' : 's'}${ST.skipped ? `; ${ST.skipped} posição(ões) sem ativo de mercado ficam de fora` : ''}). Você pode ajustar os valores abaixo sem mudar a carteira.` : 'Informe os ativos e os valores em reais. Nada é gravado.';
    const d = ST.data;
    if (!d) { paint($('#stCards'), '<p class="mute">Rode o stress test para ver as cinco janelas.</p>'); paint($('#stDet'), ''); return; }
    const w = d.scenarios.slice().sort((a, b) => a.impactPercent - b.impactPercent)[0];
    paint($('#stWorst'), `<p class="st-wl">Pior janela para esta carteira: <b>${esc(w.name)}</b>, <b class="num ${cls(w.impactPercent)}">${pct(w.impactPercent)}</b> (${money(w.impactBrl)}).</p>${d.unknownSymbols.length ? `<p class="src">Ativos não reconhecidos e ignorados: ${esc(d.unknownSymbols.join(', '))}.</p>` : ''}`);
    paint($('#stCards'), cards(d)); paint($('#stDet'), detail(d));
    $('#stNote').textContent = d.disclaimer;
  }

  document.addEventListener('click', e => {
    const b = e.target.closest('[data-sts]'); if (!b) return;
    const [k, v] = b.dataset.sts.split(':');
    if (k === 'pick') { ST.pick = v; render(); }
    else if (k === 'del') { ST.rows.splice(Number(v), 1); ST.source = 'manual'; render(); }
    else if (k === 'add') { ST.rows.push({symbol: (universe.find(u => u.assetClass === 'Ação') || universe[0]).symbol, value: ''}); ST.source = 'manual'; render(); }
    else if (k === 'run') run();
    else if (k === 'saved') loadSaved().then(ok => { if (ok) { render(); run(); } else if (typeof isLogged === 'function' && !isLogged()) openLogin(); else $('#stMsg').textContent = 'Sua carteira não tem posição com ativo de mercado e valor em reais.'; });
  });
  document.addEventListener('change', e => {
    const i = e.target.dataset && (e.target.dataset.str ?? e.target.dataset.stx); if (i === undefined) return;
    if (e.target.dataset.str !== undefined) ST.rows[Number(i)].symbol = e.target.value; else ST.rows[Number(i)].value = e.target.value;
    ST.source = 'manual';
  });
  async function boot() {
    if (!ST.loaded) { ST.loaded = true; if (await loadSaved()) { render(); run(); return; } }
    render();
  }
  document.addEventListener('mw-auth', () => { ST.loaded = false; ST.data = null; if (onPage()) boot(); });
  addEventListener('hashchange', () => { if ((location.hash.match(/^#\/([a-z]+)/) || [])[1] === 'stress') setTimeout(boot, 400); });
  setTimeout(() => { if (onPage()) boot(); }, 1500);
})();
