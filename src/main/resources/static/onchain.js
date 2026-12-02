/* Dados on-chain (item #65): oferta de stablecoins em dólar e TVL por rede, lidos pelo servidor de uma fonte pública (GET /api/crypto/onchain). Somente leitura.
   Aqui só se desenha a resposta; o que a fonte não traz aparece como "não informado". Depende de app.js ($, esc, f). Sem global novo. */
(function () {
  const ND = '<span class="gap">não informado</span>';
  const onPage = () => { const p = document.querySelector('[data-page="cripto"]'); return !!p && !p.hidden; };
  const paint = (el, html) => { if (el && el.dataset.h !== html) { el.innerHTML = html; el.dataset.h = html; } };
  const big = v => v >= 1e12 ? 'US$ ' + f(v / 1e12, 2) + ' tri' : v >= 1e9 ? 'US$ ' + f(v / 1e9, 1) + ' bi' : 'US$ ' + f(v / 1e6, 0) + ' mi';
  const chg = v => v == null ? ND : `<span class="num ${v > 0 ? 'up' : v < 0 ? 'dn' : ''}">${v >= 0 ? '+' : '−'}${f(Math.abs(v) * 100, 2)}%</span>`;

  async function load() {
    let d;
    try { const r = await fetch('/api/crypto/onchain'); if (!r.ok) throw new Error('onchain'); d = await r.json(); } catch (e) { paint($('#ocBody'), '<p class="mute">Não foi possível ler os dados on-chain agora. Tente de novo em instantes.</p>'); return; }
    const s = d.stablecoins, cs = d.chains, miss = d.unavailable || [];
    let h = '';
    if (s) {
      h += `<div class="oc-kpi"><span class="src">Stablecoins em dólar em circulação</span><b class="num">${big(s.totalUsd)}</b><small>${chg(s.totalChange7d)} em 7 dias · ${f(s.count, 0)} moedas somadas</small></div>`;
      h += '<div class="scroll"><table><thead><tr><th>Stablecoin</th><th>Lastro</th><th class="n">Em circulação</th><th class="n">24 h</th><th class="n">7 dias</th><th class="n">30 dias</th></tr></thead><tbody>'
        + s.top.map(x => `<tr><td><b>${esc(x.symbol)}</b> <span class="mute">${esc(x.name)}</span></td><td>${x.mechanism ? esc(x.mechanism) : ND}</td><td class="n num">${big(x.supplyUsd)}</td><td class="n">${chg(x.change1d)}</td><td class="n">${chg(x.change7d)}</td><td class="n">${chg(x.change30d)}</td></tr>`).join('') + '</tbody></table></div>';
    } else h += `<p class="mute">Stablecoins: ${ND} agora.</p>`;
    if (cs && cs.length) {
      const max = cs[0].tvlUsd;
      h += '<p class="gp-k" style="margin-top:var(--s4)"><span>Valor depositado (TVL) por rede</span></p><ul class="oc-bars">'
        + cs.map(c => `<li><span>${esc(c.name)}${c.token ? ' <small class="mute">' + esc(c.token) + '</small>' : ''}</span><i style="--w:${(c.tvlUsd / max * 100).toFixed(1)}%" aria-hidden="true"></i><b class="num">${big(c.tvlUsd)}</b></li>`).join('') + '</ul>';
    } else h += `<p class="mute">TVL por rede: ${ND} agora.</p>`;
    h += `<p class="src">Fonte: ${esc(d.source)}, lido em ${new Date(d.asOf).toLocaleString('pt-BR')}. ${miss.length ? 'Sem dado agora: ' + esc(miss.join(', ')) + '. ' : ''}TVL é o valor em dólar depositado em protocolos, não o preço de nenhuma moeda.</p>`;
    paint($('#ocBody'), h);
    $('#ocNote').textContent = d.notice;
  }
  addEventListener('hashchange', () => { if ((location.hash.match(/^#\/([a-z]+)/) || [])[1] === 'cripto') setTimeout(load, 300); });
  setInterval(() => { if (onPage()) load(); }, 600000);
  setTimeout(() => { if (onPage()) load(); }, 1500);
})();
