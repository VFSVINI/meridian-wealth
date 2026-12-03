/* Validação do motor (item #58): o score do motor tem relação com o retorno que veio depois? A conta é do servidor (GET /api/validation, em segundo plano): a nota de cada barra usa só as
   barras até ela, o intervalo de 95% vem de um bootstrap em blocos e o veredito é conservador. Aqui só se desenha a resposta, inclusive quando o resultado é incômodo ou "sem evidência".
   Depende de app.js ($, esc, f). Sem global novo. */
(function () {
  const VD = {POSITIVE_EVIDENCE: ['Relação positiva', 'up'], NO_EVIDENCE: ['Sem evidência', 'am'], INVERSE_EVIDENCE: ['Relação inversa', 'dn'], TOO_FEW: ['Amostra pequena', '']};
  const VA = {data: null, seals: null, pick: 20, timer: 0, loaded: false};
  const ND = '<span class="gap">não informado</span>';
  const onPage = () => { const p = document.querySelector('[data-page="validacao"]'); return !!p && !p.hidden; };
  const pct = (v, d = 1) => (v == null ? ND : (v >= 0 ? '+' : '−') + f(Math.abs(v) * 100, d) + '%');
  const pc0 = v => (v == null ? ND : f(v * 100, 0) + '%');
  const paint = (el, html) => {
    if (!el || el.dataset.h === html) return;
    const a = document.activeElement; let key = '';
    if (a && el.contains(a) && a.dataset && a.dataset.vah !== undefined) key = `[data-vah="${CSS.escape(a.dataset.vah)}"]`;
    el.innerHTML = html; el.dataset.h = html;
    if (key) { const n = el.querySelector(key); if (n) n.focus({preventScroll: true}); }
  };

  async function load() {
    try {
      const r = await fetch('/api/validation');
      if (!r.ok) throw new Error('validation');
      VA.data = await r.json();
    } catch (e) { $('#vaMsg').textContent = 'Não foi possível carregar a validação agora. Tente de novo em instantes.'; return; }
    try { const sr = await fetch('/api/seals'); VA.seals = sr.ok ? await sr.json() : null; } catch (e) { VA.seals = null; }
    VA.loaded = true; $('#vaMsg').textContent = '';
    render();
    clearTimeout(VA.timer);
    if (VA.data.status !== 'READY' && onPage()) VA.timer = setTimeout(load, 3000);
  }

  /* intervalo de confiança do IC sobre o eixo de −0,3 a +0,3, com a linha do zero */
  function icBar(h) {
    if (h.ic == null || h.icLow == null || h.icHigh == null) return '<p class="mute">Sem número: ' + ND + '.</p>';
    const W = 300, H = 46, X = v => 10 + (W - 20) * (Math.max(-0.3, Math.min(0.3, v)) + 0.3) / 0.6;
    return `<svg viewBox="0 0 ${W} ${H}" class="va-ic" role="img" aria-label="Correlação ${f(h.ic, 3)}, intervalo de 95% de ${f(h.icLow, 3)} a ${f(h.icHigh, 3)}"><line x1="10" x2="${W - 10}" y1="22" y2="22" class="va-ax"/>`
      + `<line x1="${X(0)}" x2="${X(0)}" y1="8" y2="36" class="va-zero"/><line x1="${X(h.icLow)}" x2="${X(h.icHigh)}" y1="22" y2="22" class="va-ci"/><line x1="${X(h.icLow)}" x2="${X(h.icLow)}" y1="16" y2="28" class="va-ci"/><line x1="${X(h.icHigh)}" x2="${X(h.icHigh)}" y1="16" y2="28" class="va-ci"/>`
      + `<circle cx="${X(h.ic)}" cy="22" r="5" class="va-pt"/><text x="${X(0)}" y="45" text-anchor="middle" class="va-tk">0</text></svg>`;
  }
  function horizonCard(h) {
    const v = VD[h.verdict] || ['', ''], on = h.horizon === VA.pick;
    return `<button type="button" class="va-c${on ? ' on' : ''}" data-vah="${h.horizon}" aria-pressed="${on}"><span class="va-ch">${h.horizon} barras à frente</span><b class="num">${h.ic == null ? ND : (h.ic >= 0 ? '+' : '−') + f(Math.abs(h.ic), 3)}</b>`
      + `<span class="src">correlação de postos entre a nota e o retorno que veio depois</span>${icBar(h)}<span class="cs-chip ${v[1]}">${v[0]}</span><p class="va-vt">${esc(h.verdictText)}</p>`
      + `<span class="src">${f(h.n, 0)} observações, cerca de ${f(h.effectiveN, 0)} independentes</span></button>`;
  }
  function bands(h) {
    const W = 560, H = 230, L = 40, B = 46, T = 14, n = h.bands.length, bw = (W - L - 10) / n, maxY = 0.8, Y = v => T + (H - T - B) * (1 - v / maxY);
    const grid = [0, 0.25, 0.5, 0.75].map(v => `<line x1="${L}" x2="${W - 10}" y1="${Y(v)}" y2="${Y(v)}" class="va-g"/><text x="${L - 6}" y="${Y(v) + 4}" text-anchor="end" class="va-tk">${f(v * 100, 0)}%</text>`).join('');
    const base = `<line x1="${L}" x2="${W - 10}" y1="${Y(h.baseHitRate)}" y2="${Y(h.baseHitRate)}" class="va-base"/><text x="${W - 12}" y="${Y(h.baseHitRate) - 5}" text-anchor="end" class="va-bl">média geral ${f(h.baseHitRate * 100, 0)}%</text>`;
    const bars = h.bands.map((b, i) => { const x = L + i * bw + bw * 0.2, w = bw * 0.6;
      if (b.hitRate == null) return `<text x="${x + w / 2}" y="${H - B + 16}" text-anchor="middle" class="va-tk">sem dados</text>`;
      const cx = x + w / 2;
      return `<rect x="${x}" y="${Y(b.hitRate)}" width="${w}" height="${Y(0) - Y(b.hitRate)}" class="va-bar"><title>${esc(b.label)}: ${pc0(b.hitRate)} de acerto em ${b.n} observações</title></rect>`
        + `<line x1="${cx}" x2="${cx}" y1="${Y(b.hitLow)}" y2="${Y(b.hitHigh)}" class="va-wh"/><line x1="${cx - 6}" x2="${cx + 6}" y1="${Y(b.hitLow)}" y2="${Y(b.hitLow)}" class="va-wh"/><line x1="${cx - 6}" x2="${cx + 6}" y1="${Y(b.hitHigh)}" y2="${Y(b.hitHigh)}" class="va-wh"/>`; }).join('');
    const labels = h.bands.map((b, i) => `<text x="${L + i * bw + bw / 2}" y="${H - B + 30}" text-anchor="middle" class="va-tk">${esc(b.label.split(' (')[0])}</text>`).join('');
    return `<svg viewBox="0 0 ${W} ${H}" role="img" aria-label="Taxa de acerto por faixa de nota, com o intervalo de 95%. A tabela ao lado traz os mesmos números.">${grid}${base}${bars}${labels}</svg>`;
  }
  function bandTable(h) {
    return `<div class="scroll"><table><thead><tr><th>Faixa da nota</th><th class="n">Observações</th><th class="n">Acerto</th><th class="n">Intervalo de 95%</th><th class="n">Retorno médio depois</th></tr></thead><tbody>`
      + h.bands.map(b => `<tr><td>${esc(b.label)}</td><td class="n num">${f(b.n, 0)}</td><td class="n num">${pc0(b.hitRate)}</td><td class="n num">${b.hitLow == null ? ND : pc0(b.hitLow) + ' a ' + pc0(b.hitHigh)}</td><td class="n num">${pct(b.meanForward, 2)}</td></tr>`).join('')
      + `</tbody></table></div><p class="src">Acerto = o ativo subiu nas barras seguintes. Compare com a média geral de ${pc0(h.baseHitRate)}: uma faixa só diz algo se o intervalo dela fica claramente fora da média. O retorno médio é sensível a poucos casos extremos.</p>`;
  }
  function strategy(s) {
    if (!s || !s.assets) return '<p class="mute">Sem ativos com histórico suficiente: ' + ND + '.</p>';
    const row = (l, a, b, fmt) => `<tr><td>${l}</td><td class="n num">${fmt(a)}</td><td class="n num">${fmt(b)}</td></tr>`;
    return `<p class="va-sum">Comprar quando a nota chega a <b>${f(s.buyScore, 0)}</b> e sair abaixo disso, com custo de <b>${f(s.costPerSide * 100, 1)}%</b> por troca, bateu comprar e segurar em <b class="num">${s.beatBuyHold} de ${s.assets}</b> ativos.</p>
      <div class="scroll"><table><thead><tr><th>Média dos ativos</th><th class="n">Estratégia da nota</th><th class="n">Comprar e segurar</th></tr></thead><tbody>${row('Retorno no período', s.meanReturn, s.meanBuyHoldReturn, v => pct(v, 1))}${row('Sharpe', s.meanSharpe, s.meanBuyHoldSharpe, v => f(v, 2))}
      ${row('Maior queda', s.meanMaxDrawdown, s.meanBuyHoldMaxDrawdown, v => pc0(Math.abs(v)))}${row('Trocas de posição', s.meanTrades, null, v => (v == null ? '—' : f(v, 1)))}${row('Tempo no mercado', s.meanExposure, 1, v => pc0(v))}</tbody></table></div>
      <p class="src">A estratégia fica fora do mercado a maior parte do tempo; por isso o retorno e o risco não são comparáveis diretamente. Compare o Sharpe e a maior queda.</p>`;
  }

  function sealPanel() {
    const s = VA.seals;
    if (!s) return '<section class="va-card"><p class="gp-k"><span>Selo de data</span></p><p class="mute">Selos: ' + ND + ' agora.</p></section>';
    const last = s.seals.length ? s.seals[s.seals.length - 1] : null;
    const chip = s.verification.valid ? '<span class="cs-chip up">cadeia íntegra</span>' : '<span class="cs-chip dn">cadeia quebrada no selo ' + esc(s.verification.brokenAtSeq) + '</span>';
    return `<section class="va-card"><p class="gp-k"><span>Selo de data</span>${chip}</p>
      <p class="src">Cada resultado novo desta validação recebe um selo: o hash (SHA-256) do resultado, a data do servidor e o hash do selo anterior. Mudar um resultado antigo quebra todos os selos seguintes. Prova a data e que nada foi reescrito, não que o resultado estava certo.</p>
      ${last ? `<p class="va-sum">${f(s.count, 0)} selo${s.count > 1 ? 's' : ''}; o último é de <b>${new Date(last.at).toLocaleString('pt-BR')}</b>.</p><p class="va-hash"><span class="src">Hash da ponta da cadeia (guarde-o para provar a data a alguém)</span><code>${esc(s.head)}</code></p>` : '<p class="mute">Nenhum selo ainda: o primeiro sai quando a validação terminar de calcular.</p>'}
      <details><summary>Como conferir por conta própria</summary><ul class="va-as">${s.howToVerify.map(x => `<li>${esc(x)}</li>`).join('')}</ul></details></section>`;
  }
  function render() {
    const d = VA.data; if (!d || !onPage()) return;
    if (d.status !== 'READY') {
      paint($('#vaBody'), `<div class="va-wait"><span class="skel"></span><p class="mute">${d.status === 'COMPUTING' ? 'Refazendo a nota do motor em cada dia do histórico de cada ativo. A primeira vez leva alguns segundos; esta tela atualiza sozinha.' : 'A validação não está disponível agora. Tente de novo em instantes.'}</p></div>`);
      return;
    }
    const h = d.horizons.find(x => x.horizon === VA.pick) || d.horizons[0];
    const worst = d.horizons.map(x => x.verdict);
    const headline = worst.includes('INVERSE_EVIDENCE') ? 'Resultado incômodo: em parte dos horizontes, notas mais altas vieram antes de retornos piores.'
      : worst.every(v => v === 'NO_EVIDENCE' || v === 'TOO_FEW') ? 'Neste período, não há evidência de que a nota ordene o retorno futuro.' : 'Há relação positiva em pelo menos um horizonte, mas ela é um retrato do passado.';
    paint($('#vaBody'), `<p class="va-head">${esc(headline)}</p><p class="src">${d.assets} ativos, de ${d.firstBars} a ${d.lastBars} barras diárias de histórico real. Calculado em ${new Date(d.computedAt).toLocaleString('pt-BR')}.</p>
      <div class="va-cards">${d.horizons.map(horizonCard).join('')}</div>
      <section class="va-card"><p class="gp-k"><span>Taxa de acerto por faixa de nota</span><span class="cs-chip">${h.horizon} barras à frente</span></p><div class="va-two"><div class="va-svg">${bands(h)}</div><div>${bandTable(h)}</div></div></section>
      <section class="va-card"><p class="gp-k"><span>Estratégia da nota contra comprar e segurar</span></p>${strategy(d.strategy)}</section>
      ${d.excluded.length ? `<section class="va-card"><p class="gp-k"><span>Ativos deixados de fora</span></p><ul class="va-ex">${d.excluded.map(x => `<li><b>${esc(x.symbol)}</b> ${esc(x.reason)}</li>`).join('')}</ul><p class="src">A fonte de preços entregou um salto que não é retorno (provável desdobramento ou grupamento sem ajuste). Esse ativo distorceria a validação, então ficou de fora.</p></section>` : ''}
      ${sealPanel()}
      <section class="va-card"><p class="gp-k"><span>Como medimos</span></p><ul class="va-as">${d.assumptions.map(a => `<li>${esc(a)}</li>`).join('')}</ul></section>`);
    $('#vaNote').textContent = d.disclaimer;
  }
  document.addEventListener('click', e => { const b = e.target.closest('[data-vah]'); if (b) { VA.pick = Number(b.dataset.vah); render(); } });
  addEventListener('hashchange', () => { if ((location.hash.match(/^#\/([a-z]+)/) || [])[1] === 'validacao') setTimeout(load, 300); });
  setInterval(() => { if (onPage() && VA.data && VA.data.status === 'READY') load(); }, 300000);
  setTimeout(() => { if (onPage()) load(); }, 1500);
})();
