/* Oportunidades (item #55): radar de janelas por perfil e horizonte. A conta é do servidor (GET /api/opportunities): seis fatores de preço e risco do motor, pesos do perfil ajustados pelo
   horizonte e teto de volatilidade por perfil, tudo publicado em "Como calculamos". É leitura das condições de hoje, nunca previsão nem recomendação. Aqui só se desenha a resposta.
   Depende de app.js ($, esc, f, openAsset, SESS). Sem global novo. */
(function () {
  const PROFILES = [['CONSERVATIVE', 'Conservador'], ['MODERATE', 'Moderado'], ['BOLD', 'Arrojado'], ['AGGRESSIVE', 'Agressivo']];
  const HORIZONS = [['SHORT', 'Curto prazo'], ['YEAR', 'Cerca de 1 ano'], ['LONG', 'Longo prazo']];
  const VERDICT = {FAVORABLE: ['Favorável', 'cy', '#55d6ff'], WATCH: ['Observar', 'am', '#ffb340'], WAIT: ['Aguardar', '', '#8f9bc4'], OUT_OF_PROFILE: ['Fora do perfil', '', '#6b7599']};
  const CLASSES = [['todos', 'Todos'], ['acoes-br', 'Ações BR'], ['fii', 'FIIs'], ['etf', 'ETFs'], ['acoes-eua', 'Ações EUA'], ['acoes-mundo', 'Ações do mundo'], ['cripto', 'Cripto'], ['cambio', 'Câmbio e commodities']];
  const OP = {profile: null, horizon: 'YEAR', cls: 'todos', pick: null, data: null, at: 0, key: '', busy: false};
  const onPage = () => { const p = document.querySelector('[data-page="oportunidades"]'); return !!p && !p.hidden; };
  const ND = '<span class="gap">não informado</span>';
  const pct = (v, d = 0) => f(v * 100, d) + '%';
  const clsOf = i => i.assetClass === 'Ação' ? (i.region === 'Brasil' ? 'acoes-br' : i.region === 'EUA' ? 'acoes-eua' : 'acoes-mundo') : i.assetClass === 'FII' ? 'fii' : i.assetClass === 'ETF' ? 'etf' : i.assetClass === 'Cripto' ? 'cripto'
    : (i.assetClass === 'Câmbio' || i.assetClass === 'Commodity') ? 'cambio' : 'outros';
  const paint = (el, html) => {
    if (!el || el.dataset.h === html) return;
    const a = document.activeElement; let key = '';
    if (a && el.contains(a) && a.dataset) for (const k of ['opp', 'oph', 'opc', 'ops', 'opa']) if (a.dataset[k] !== undefined) { key = `[data-${k}="${CSS.escape(a.dataset[k])}"]`; break; }
    const top = el.scrollTop; el.innerHTML = html; el.dataset.h = html; el.scrollTop = top;
    if (key) { const n = el.querySelector(key); if (n) n.focus({preventScroll: true}); }
  };
  const items = () => (OP.data ? OP.data.items : []).filter(i => OP.cls === 'todos' || clsOf(i) === OP.cls);

  async function load(force) {
    if (!OP.profile) OP.profile = (typeof SESS !== 'undefined' && SESS && SESS.user && SESS.user.profile) || 'MODERATE';
    const key = OP.profile + '/' + OP.horizon;
    if (OP.busy || (!force && OP.key === key && Date.now() - OP.at < 60000)) return;
    OP.busy = true;
    try {
      const r = await fetch(`/api/opportunities?profile=${OP.profile}&horizon=${OP.horizon}`);
      if (!r.ok) throw new Error('opportunities');
      OP.data = await r.json(); OP.key = key; OP.at = Date.now();
      if (!OP.pick || !OP.data.items.some(i => i.symbol === OP.pick)) OP.pick = (OP.data.items[0] || {}).symbol || null;
    } catch (e) { $('#opMsg').textContent = 'Não foi possível calcular as janelas agora. Tente de novo em instantes.'; }
    finally { OP.busy = false; }
    render();
  }

  function radar(list) {
    const W = 560, H = 380, L = 36, R = 12, T = 12, B = 50, cap = OP.data.rule.volatilityCap, xmax = 0.9, X = v => L + (W - L - R) * Math.min(v, xmax) / xmax, Y = s => T + (H - T - B) * (1 - s / 100);
    const fav = OP.data.rule.favorableFrom, wat = OP.data.rule.watchFrom;
    const bands = `<rect x="${L}" y="${Y(100)}" width="${W - L - R}" height="${Y(fav) - Y(100)}" class="op-b1"/><rect x="${L}" y="${Y(fav)}" width="${W - L - R}" height="${Y(wat) - Y(fav)}" class="op-b2"/><rect x="${L}" y="${Y(wat)}" width="${W - L - R}" height="${Y(0) - Y(wat)}" class="op-b3"/>`
      + `<text x="${L + 6}" y="${Y(100) + 14}" class="op-bl">FAVORÁVEL</text><text x="${L + 6}" y="${Y(fav) + 14}" class="op-bl">OBSERVAR</text><text x="${L + 6}" y="${Y(wat) + 14}" class="op-bl">AGUARDAR</text>`;
    const out = cap == null ? '' : `<rect x="${X(cap)}" y="${T}" width="${W - R - X(cap)}" height="${H - T - B}" class="op-out"/><text x="${W - R - 6}" y="${T + 14}" text-anchor="end" class="op-bl">FORA DO PERFIL</text>`;
    const dots = list.map(i => { const v = VERDICT[i.verdict], pick = i.symbol === OP.pick, cx = X(i.annVol), cy = Y(i.score);
      return `<circle cx="${cx.toFixed(1)}" cy="${cy.toFixed(1)}" r="${pick ? 8 : 5.5}" class="op-d${i.verdict === 'OUT_OF_PROFILE' ? ' out' : ''}${pick ? ' pick' : ''}" fill="${i.verdict === 'OUT_OF_PROFILE' ? 'none' : v[2]}" stroke="${v[2]}" tabindex="0" role="button" data-opp="${esc(i.symbol)}" aria-pressed="${pick}" aria-label="${esc(i.symbol)}: nota ${i.score}, ${v[0].toLowerCase()}, volatilidade ${pct(i.annVol)}"><title>${esc(i.symbol)} · nota ${i.score}</title></circle>`; }).join('');
    const ticks = [0, 0.2, 0.4, 0.6, 0.8].map(v => `<text x="${X(v)}" y="${H - 30}" text-anchor="middle" class="op-tk">${pct(v)}</text>`).join('');
    return `<svg viewBox="0 0 ${W} ${H}" role="group" aria-label="Radar de janelas: cada ponto é um ativo; para cima, melhores condições hoje; para a direita, mais volatilidade. Os cartões e o detalhe trazem os mesmos números em texto.">${bands}${out}${ticks}${dots}`
      + `<text x="${W / 2}" y="${H - 6}" text-anchor="middle" class="op-ax">volatilidade anualizada do ativo →</text><text x="10" y="${H / 2}" text-anchor="middle" transform="rotate(-90 10 ${H / 2})" class="op-ax">condições de hoje (nota) →</text></svg>`;
  }

  const fmt = {
    PRICE: x => `${x.raw >= 0 ? '+' : '−'}${f(Math.abs(x.raw), 1)} desvio-padrão da média`, STRENGTH: x => 'RSI ' + f(x.raw, 0), MOMENTUM: x => `${x.raw >= 0 ? '+' : '−'}${f(Math.abs(x.raw) * 100, 1)} p.p. contra o benchmark`,
    RISK: x => `vol. ${pct(x.raw)} · queda máx. ${pct(x.raw2)}`, RETURN_RISK: x => 'Sharpe ' + f(x.raw, 2), ASYMMETRY: x => 'risco/retorno ' + f(x.raw, 1)
  };
  function detail(list) {
    const i = list.find(x => x.symbol === OP.pick) || list[0]; if (!i) return '<p class="mute">Nenhum ativo com condições calculadas nesta classe agora.</p>';
    const v = VERDICT[i.verdict], R = 38, C = 2 * Math.PI * R, a = i.score / 100 * C, lab = k => (i.factors.find(x => x.key === k) || {}).label;
    const ring = `<svg viewBox="0 0 100 100" class="op-ring" role="img" aria-label="Nota ${i.score} de 100"><circle cx="50" cy="50" r="${R}" fill="none" class="op-trk" stroke-width="8"/><circle cx="50" cy="50" r="${R}" fill="none" stroke="${v[2]}" stroke-width="8" stroke-linecap="round" stroke-dasharray="${a.toFixed(1)} ${(C - a).toFixed(1)}" transform="rotate(-90 50 50)"/><text x="50" y="58" text-anchor="middle" class="op-rv">${i.score}</text></svg>`;
    const bars = i.factors.map(x => `<div class="op-f"><div class="op-fh"><b>${esc(x.label)}</b> <span class="src">${esc(fmt[x.key](x))}</span><span class="src op-w">peso ${x.weight}%</span></div><div class="op-bar" role="img" aria-label="${f(x.score * 100, 0)}% do máximo"><i style="width:${(x.score * 100).toFixed(0)}%"></i></div></div>`).join('');
    return `<div class="op-dh"><p class="gp-k"><span>${esc(i.symbol)} · ${esc(i.name)}</span><span class="cs-chip ${v[1]}">${v[0]}</span></p></div>
      <div class="op-top">${ring}<p class="op-sum">${esc(i.assetClass)} · ${esc(i.region)}. ${i.strongest ? 'Ponto mais forte: ' + esc(lab(i.strongest).toLowerCase()) + '.' : ''} ${i.weakest ? 'Ponto mais fraco: ' + esc(lab(i.weakest).toLowerCase()) + '.' : ''} <b>Descreve hoje; não prevê o futuro.</b>${i.verdict === 'OUT_OF_PROFILE' ? ` Volatilidade de ${pct(i.annVol)} acima do teto de ${pct(OP.data.rule.volatilityCap)} do perfil.` : ''}</p></div>${bars}
      <div class="op-act"><button type="button" class="primary" data-opa="open">Abrir o ativo</button><button type="button" class="ghost" data-opa="sim">Simular</button></div>`;
  }
  function cards(list) {
    const best = list.filter(i => i.verdict === 'FAVORABLE').slice(0, 8);
    if (!best.length) return '<p class="mute">Nenhum ativo em janela favorável para este perfil e horizonte agora. Isso também é uma leitura: nada é forçado.</p>';
    const lab = (i, k) => (i.factors.find(x => x.key === k) || {}).label;
    return best.map(i => `<article class="op-c" data-ops="${esc(i.symbol)}"><div class="op-ch"><h3>${esc(i.symbol)}</h3><span class="cs-chip cy">Favorável</span></div><p class="src">${esc(i.name)} · ${esc(i.assetClass)}</p><b class="op-cn num">${i.score}</b>`
      + `<p class="op-ct">${i.strongest ? 'Forte em ' + esc(lab(i, i.strongest).toLowerCase()) : ''}${i.weakest ? '; fraco em ' + esc(lab(i, i.weakest).toLowerCase()) : ''}.</p><button type="button" class="ghost" data-opp="${esc(i.symbol)}">Ver no radar</button></article>`).join('');
  }
  function rule() {
    const r = OP.data.rule, name = k => (r.factors.find(x => x.key === k) || {}).label;
    return `<p>Cada ativo recebe seis notas de 0 a 1, todas de métricas de preço e risco que o motor já calcula. A nota final é a média delas com os pesos do perfil <b>${esc(OP.data.profileLabel.toLowerCase())}</b>, no horizonte <b>${esc(OP.data.horizonLabel.toLowerCase())}</b>.</p>
      <div class="scroll"><table><thead><tr><th>Fator</th><th>Como vira nota</th><th class="n">Peso</th></tr></thead><tbody>
      ${[['PRICE', 'desvio da média: 2 desvios abaixo vale 1; 2 acima vale 0'], ['STRENGTH', 'RSI: 45 vale 1; 0 ou 90 valem 0'], ['MOMENTUM', 'força contra o benchmark: −20 p.p. vale 0; +20 p.p. vale 1'],
        ['RISK', 'metade pela volatilidade (0 vale 1; 60% vale 0) e metade pela queda máxima (0 vale 1; 50% vale 0)'], ['RETURN_RISK', 'Sharpe: −0,5 vale 0; 2 vale 1'], ['ASYMMETRY', 'relação risco e retorno do motor: 3 ou mais vale 1']]
        .map(([k, t]) => `<tr><td>${esc(name(k))}</td><td>${esc(t)}</td><td class="n num">${r.weights[k]}%</td></tr>`).join('')}</tbody></table></div>
      <p>Veredito: nota de ${r.favorableFrom} ou mais é <b>favorável</b>; de ${r.watchFrom} a ${r.favorableFrom - 1}, <b>observar</b>; abaixo, <b>aguardar</b>. ${r.volatilityCap == null ? 'O perfil agressivo não tem teto de volatilidade.' : `Ativo com volatilidade acima de ${pct(r.volatilityCap)} ao ano fica <b>fora do perfil</b>, qualquer que seja a nota.`}</p>
      <p class="src">Pesos e cortes são definições do produto, sem fonte externa. Fundamentos (preço sobre valor patrimonial, renda) não entram. Nenhum fator sabe o que o preço fará amanhã.</p>`;
  }

  function render() {
    if (!onPage() || !OP.data) return;
    const all = OP.data.items;
    paint($('#opProf'), PROFILES.map(([k, l]) => `<button type="button" class="mk-pill" data-oph="p:${k}" aria-pressed="${OP.profile === k}">${l}</button>`).join(''));
    paint($('#opHor'), HORIZONS.map(([k, l]) => `<button type="button" class="mk-pill" data-oph="h:${k}" aria-pressed="${OP.horizon === k}">${l}</button>`).join(''));
    paint($('#opCls'), CLASSES.map(([k, l]) => { const n = k === 'todos' ? all.length : all.filter(i => clsOf(i) === k).length; return n || k === 'todos' ? `<button type="button" class="mk-pill" data-opc="${k}" aria-pressed="${OP.cls === k}">${l} <small>${n}</small></button>` : ''; }).join(''));
    const list = items();
    if (!list.some(i => i.symbol === OP.pick)) OP.pick = (list[0] || {}).symbol || null;
    paint($('#opRadar'), radar(list)); paint($('#opDet'), detail(list)); paint($('#opCards'), cards(list)); paint($('#opRule'), rule());
    $('#opBest').textContent = OP.data.profileLabel;
    $('#opMsg').textContent = '';
    $('#opCount').textContent = `${list.length} ativos avaliados agora; os que o motor ainda não consegue avaliar (poucos dados) ficam de fora.`;
  }
  document.addEventListener('click', e => {
    const h = e.target.closest('[data-oph]'); if (h) { const [k, v] = h.dataset.oph.split(':'); if (k === 'p') OP.profile = v; else OP.horizon = v; load(true); return; }
    const c = e.target.closest('[data-opc]'); if (c) { OP.cls = c.dataset.opc; render(); return; }
    const p = e.target.closest('[data-opp]'); if (p) { OP.pick = p.dataset.opp; render(); if (p.closest('#opCards')) document.querySelector('#opRadar').scrollIntoView({block: 'center', behavior: 'smooth'}); return; }
    const a = e.target.closest('[data-opa]'); if (a) { if (a.dataset.opa === 'open' && OP.pick && typeof openAsset === 'function') openAsset(OP.pick); else if (a.dataset.opa === 'sim') location.hash = '#/simulador'; }
  });
  document.addEventListener('keydown', e => { if ((e.key === 'Enter' || e.key === ' ') && e.target.matches && e.target.matches('#opRadar [data-opp]')) { e.preventDefault(); e.target.dispatchEvent(new MouseEvent('click', {bubbles: true})); } });
  document.addEventListener('mw-auth', () => { OP.profile = null; if (onPage()) load(true); });
  addEventListener('hashchange', () => { if ((location.hash.match(/^#\/([a-z]+)/) || [])[1] === 'oportunidades') setTimeout(() => load(false), 300); });
  setInterval(() => { if (onPage()) load(true); }, 60000);
  setTimeout(() => { if (onPage()) load(true); }, 1500);
})();
