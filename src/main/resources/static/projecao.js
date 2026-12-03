/* Projeção probabilística (Issue #139): para um ativo, faixas de cenários do retorno em 5, 20 e 60 barras (GET /api/forecast/{ativo}) e a calibração dessa projeção sobre o histórico
   de todos os ativos. É projeção, nunca promessa: a tela mostra o quanto o retorno costumava variar e publica quando a faixa ficou estreita demais. Aqui só se desenha a resposta.
   Depende de app.js ($, esc, f). Sem global novo. */
(function () {
  const ND = '<span class="gap">não informado</span>';
  const V = {CALIBRATED: ['Calibrada', 'up'], TOO_NARROW: ['Estreita demais', 'dn'], TOO_WIDE: ['Larga demais', 'am'], TOO_FEW: ['Poucos pontos', '']};
  const paint = (el, html) => { if (el && el.dataset.h !== html) { el.innerHTML = html; el.dataset.h = html; } };
  const pc = v => (v >= 0 ? '+' : '−') + f(Math.abs(v), 1) + '%';
  const px = v => f(v, v >= 100 ? 2 : 3);
  let seq = 0;

  function fan(hs) {
    const W = 560, H = 250, L = 52, T = 14, B = 36, n = hs.length;
    const all = hs.flatMap(h => [h.bands[0].returnPercent, h.bands[4].returnPercent, 0]);
    const lo = Math.min(...all), hi = Math.max(...all), pad = (hi - lo) * 0.08 || 1;
    const Y = v => T + (H - T - B) * (1 - (v - (lo - pad)) / ((hi + pad) - (lo - pad)));
    const col = (W - L - 10) / n;
    const grid = [lo, 0, hi].map(v => `<line x1="${L}" x2="${W - 10}" y1="${Y(v)}" y2="${Y(v)}" class="${v === 0 ? 'fc-zero' : 'va-g'}"/><text x="${L - 6}" y="${Y(v) + 4}" text-anchor="end" class="va-tk">${pc(v)}</text>`).join('');
    const bars = hs.map((h, i) => {
      const x = L + i * col + col / 2, b = h.bands, w = Math.min(54, col * 0.5);
      return `<rect x="${x - w / 2}" y="${Y(b[4].returnPercent)}" width="${w}" height="${Y(b[0].returnPercent) - Y(b[4].returnPercent)}" class="fc-o"><title>80% dos cenários: de ${pc(b[0].returnPercent)} a ${pc(b[4].returnPercent)}</title></rect>`
        + `<rect x="${x - w / 2}" y="${Y(b[3].returnPercent)}" width="${w}" height="${Y(b[1].returnPercent) - Y(b[3].returnPercent)}" class="fc-i"><title>50% dos cenários: de ${pc(b[1].returnPercent)} a ${pc(b[3].returnPercent)}</title></rect>`
        + `<line x1="${x - w / 2}" x2="${x + w / 2}" y1="${Y(b[2].returnPercent)}" y2="${Y(b[2].returnPercent)}" class="fc-m"/><text x="${x}" y="${H - 12}" text-anchor="middle" class="va-tk">${h.horizon} barras</text>`;
    }).join('');
    return `<svg viewBox="0 0 ${W} ${H}" role="img" aria-label="Faixas de cenários do retorno: 80% e 50% dos casos em cada horizonte. A tabela ao lado traz os mesmos números.">${grid}${bars}</svg>`;
  }
  function table(hs) {
    return '<div class="scroll"><table><thead><tr><th>Horizonte</th><th class="n">Pior 10%</th><th class="n">25%</th><th class="n">Mediana</th><th class="n">75%</th><th class="n">Melhor 10%</th></tr></thead><tbody>'
      + hs.map(h => `<tr><td>${h.horizon} barras</td>${h.bands.map(b => `<td class="n num">${pc(b.returnPercent)}<br><small class="mute">${px(b.price)}</small></td>`).join('')}</tr>`).join('') + '</tbody></table></div>';
  }
  function calibration(c) {
    return '<div class="scroll"><table><thead><tr><th>Horizonte</th><th class="n">Pontos de teste</th><th class="n">Intervalo de 80% continha o realizado</th><th>Leitura</th></tr></thead><tbody>'
      + c.coverage.map(x => { const v = V[x.verdict] || ['', '']; return `<tr><td>${x.horizon} barras</td><td class="n num">${f(x.n, 0)}</td><td class="n num">${x.observed80 == null ? ND : f(x.observed80 * 100, 0) + '% (prometido 80%)'}</td><td><span class="cs-chip ${v[1]}">${v[0]}</span> <span class="src">${esc(x.verdictText)}</span></td></tr>`; }).join('')
      + `</tbody></table></div><p class="src">Teste caminhando no tempo: em cada data a faixa é montada só com os dados até ela, nos ${f(c.assets, 0)} ativos acompanhados, e conferida contra o que aconteceu. Aceitamos até ${f(c.tolerance * 100, 0)} pontos de diferença para chamar de calibrada. Os ativos andam juntos, então estes pontos valem menos que o número sugere.</p>`;
  }
  async function load(sym) {
    const out = $('#fcOut'), me = ++seq;
    paint(out, '<span class="skel"></span>');
    let d;
    try {
      const r = await fetch('/api/forecast/' + encodeURIComponent(sym));
      if (me !== seq) return;
      if (r.status === 404) { paint(out, `<p class="mute">Não encontramos dado para ${esc(sym)}. Use um ativo do menu Mercados.</p>`); return; }
      if (!r.ok) throw new Error('forecast');
      d = await r.json();
    } catch (e) { if (me === seq) paint(out, '<p class="mute">Não foi possível projetar agora. Tente de novo em instantes.</p>'); return; }
    if (me !== seq) return;
    let h;
    if (d.status !== 'READY') h = `<p class="mute">Histórico insuficiente para projetar ${esc(d.symbol)}: ${ND}.</p>`;
    else h = `<p class="va-head">${esc(d.symbol)}: último preço <b class="num">${px(d.lastPrice)}</b> em ${new Date(d.lastBarTime).toLocaleDateString('pt-BR')}</p><p class="src">${esc(d.lookbackNote)} As faixas descrevem o quanto o retorno variava, centradas em zero: não extrapolam a alta ou a queda do passado.</p>`
      + `<div class="va-two"><div class="va-svg">${fan(d.horizons)}</div><div>${table(d.horizons)}</div></div>`;
    h += `<section class="va-card"><p class="gp-k"><span>A projeção acerta o que promete?</span></p>${calibration(d.calibration)}</section><p class="src">${esc(d.disclaimer)}</p>`;
    paint(out, h);
  }
  function init() {
    const box = $('#fcBox'); if (!box || box.dataset.ready) return; box.dataset.ready = '1';
    fetch('/api/universe').then(r => r.ok ? r.json() : []).then(u => { $('#fcSyms').innerHTML = (u || []).map(x => `<option value="${esc(x.symbol)}">${esc(x.name || '')}</option>`).join(''); }).catch(() => {});
    const go = () => { const s = $('#fcSym').value.trim().toUpperCase(); if (s.length < 2) { paint($('#fcOut'), '<p class="dn" role="alert">Informe o ativo.</p>'); return; } load(s); };
    $('#fcGo').onclick = go;
    $('#fcSym').addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); go(); } });
    box.addEventListener('click', e => { const b = e.target.closest('[data-fc]'); if (b) { $('#fcSym').value = b.dataset.fc; load(b.dataset.fc); } });
  }
  init();
})();
