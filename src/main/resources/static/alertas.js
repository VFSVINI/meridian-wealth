/* Alertas e calendário (item #56): prazos reais de divulgação (CVM, via /api/reports) e alertas de nota ou preço guardados só neste aparelho.
   Avaliados a cada minuto enquanto o app está aberto: não há e-mail nem push, e a tela diz isso. Depende de app.js ($, esc, f). Sem global novo. */
(function () {
  const KEY = 'mw-alerts', KINDS = {scoreGte: ['nota do motor chegar a', 'pts'], scoreLte: ['nota do motor cair a', 'pts'], priceGte: ['preço chegar a', ''], priceLte: ['preço cair a', '']};
  const S = {alerts: [], cal: null};
  const ND = '<span class="gap">não informado</span>';
  const read = () => { try { const a = JSON.parse(localStorage.getItem(KEY) || '[]'); return Array.isArray(a) ? a.filter(x => x && KINDS[x.kind] && typeof x.symbol === 'string' && Number.isFinite(x.value)).slice(0, 30) : []; } catch (e) { return []; } };
  const save = () => { try { localStorage.setItem(KEY, JSON.stringify(S.alerts)); } catch (e) { /* sem armazenamento: fica só nesta visita */ } };
  const onPage = () => { const p = document.querySelector('[data-page="alertas"]'); return !!p && !p.hidden; };
  const paint = (el, html) => { if (el && el.dataset.h !== html) { el.innerHTML = html; el.dataset.h = html; } };
  const days = iso => Math.round((new Date(iso + 'T12:00:00') - new Date(new Date().toISOString().slice(0, 10) + 'T12:00:00')) / 86400000);

  async function loadCal() {
    try { const r = await fetch('/api/reports'); if (!r.ok) throw new Error('reports'); S.cal = await r.json(); } catch (e) { S.cal = null; }
    renderCal();
  }
  function renderCal() {
    const el = $('#alCal'); if (!el) return;
    if (!S.cal) { paint(el, '<p class="mute">Não foi possível ler o calendário agora. Tente de novo em instantes.</p>'); return; }
    const rows = S.cal.filter(x => x.nextDeadline).sort((a, b) => a.nextDeadline.deadline.localeCompare(b.nextDeadline.deadline));
    if (!rows.length) { paint(el, '<p class="mute">Nenhum prazo em aberto nos ativos cobertos.</p>'); return; }
    paint(el, '<div class="scroll"><table><thead><tr><th>Prazo máximo</th><th>Ativo</th><th>Relatório</th><th class="n">Faltam</th></tr></thead><tbody>' + rows.map(x => {
      const d = days(x.nextDeadline.deadline), cls = d < 0 ? 'dn' : d <= 15 ? 'am' : '';
      return `<tr><td class="num">${esc(x.nextDeadline.deadline)}</td><td><b>${esc(x.symbol)}</b> <span class="mute">${esc(x.name)}</span></td><td>${esc(x.nextDeadline.periodicityLabel)} ${esc(x.nextDeadline.label)}</td><td class="n"><span class="cs-chip ${cls}">${d < 0 ? 'vencido há ' + (-d) + ' d' : d === 0 ? 'hoje' : d + ' d'}</span></td></tr>`;
    }).join('') + '</tbody></table></div><p class="src">Prazo máximo da regra da CVM; a empresa pode divulgar antes. Fonte: dados abertos da CVM, curados e versionados.</p>');
  }

  const fmt = a => { const k = KINDS[a.kind]; return `${esc(a.symbol)}: avisar quando a ${k[0]} <b class="num">${f(a.value, a.kind.startsWith('score') ? 0 : 2)}${k[1] ? ' ' + k[1] : ''}</b>`; };
  function renderList() {
    const el = $('#alList'); if (!el) return;
    if (!S.alerts.length) { paint(el, '<p class="mute">Nenhum alerta criado. Crie um acima.</p>'); return; }
    paint(el, '<ul class="al-ul">' + S.alerts.map((a, i) => {
      const cur = a.last; let st = ND;
      if (cur) st = `agora: ${a.kind.startsWith('score') ? f(cur.score, 0) + ' pts' : f(cur.price, 2)} <span class="mute">(${esc(cur.at)})</span>`;
      return `<li class="${a.fired ? 'fired' : ''}"><span>${fmt(a)}<br><small class="mute">${st}</small></span>${a.fired ? '<span class="cs-chip am">disparou</span>' : '<span class="cs-chip">vigiando</span>'}<button type="button" class="ghost" data-alx="${i}" aria-label="Remover alerta ${esc(a.symbol)}">Remover</button></li>`;
    }).join('') + '</ul>');
  }

  async function check() {
    if (!S.alerts.length) return;
    const syms = [...new Set(S.alerts.map(a => a.symbol))], res = {};
    await Promise.all(syms.map(async s => { try { const r = await fetch('/api/assessment/' + encodeURIComponent(s)); if (r.ok) res[s] = await r.json(); } catch (e) { /* sem dado: o alerta fica "não informado" */ } }));
    const at = new Date().toLocaleTimeString('pt-BR', {hour: '2-digit', minute: '2-digit'});
    S.alerts.forEach(a => {
      const d = res[a.symbol]; if (!d) return;
      a.last = {score: d.score, price: d.price, at};
      const v = a.kind.startsWith('score') ? d.score : d.price;
      const hit = a.kind.endsWith('Gte') ? v >= a.value : v <= a.value;
      if (hit && !a.fired) { a.fired = true; notify(a); } else if (!hit && a.fired) a.fired = false;
    });
    save(); renderList();
    const n = S.alerts.filter(a => a.fired).length;
    const b = $('#alBadge'); if (b) b.textContent = n ? `${n} disparado${n > 1 ? 's' : ''}` : '';
  }
  function notify(a) {
    try { if ('Notification' in window && Notification.permission === 'granted') new Notification('MeridianWealth', {body: fmt(a).replace(/<[^>]+>/g, '')}); } catch (e) { /* o aviso fica na tela */ }
  }

  function draw() {
    const p = document.querySelector('[data-page="alertas"]'); if (!p || p.dataset.ready) return; p.dataset.ready = '1';
    $('#alForm').innerHTML = `<label>Ativo<input id="alSym" list="alSyms" autocomplete="off" placeholder="ex.: PETR4" maxlength="20"></label><datalist id="alSyms"></datalist>
      <label>Avisar quando<select id="alKind">${Object.entries(KINDS).map(([k, v]) => `<option value="${k}">${v[0]}</option>`).join('')}</select></label>
      <label>Valor<input id="alVal" inputmode="decimal" placeholder="ex.: 40" maxlength="14"></label><button type="button" class="primary" id="alAdd">Criar alerta</button>`;
    fetch('/api/universe').then(r => r.ok ? r.json() : []).then(u => { $('#alSyms').innerHTML = (u || []).map(x => `<option value="${esc(x.symbol)}">${esc(x.name || '')}</option>`).join(''); }).catch(() => {});
    $('#alAdd').onclick = async () => {
      const sym = $('#alSym').value.trim().toUpperCase(), kind = $('#alKind').value, val = Number($('#alVal').value.replace(',', '.')), msg = $('#alMsg');
      if (!sym) { msg.textContent = 'Informe o ativo.'; return; }
      if (!$('#alVal').value.trim() || !Number.isFinite(val) || (kind.startsWith('price') && val <= 0)) { msg.textContent = 'Informe um valor válido.'; return; }
      if (S.alerts.length >= 30) { msg.textContent = 'Limite de 30 alertas neste aparelho.'; return; }
      const r = await fetch('/api/assessment/' + encodeURIComponent(sym)).catch(() => null);
      if (!r || !r.ok) { msg.textContent = 'Não encontramos dado para ' + sym + '. Use um ativo do menu Mercados.'; return; }
      msg.textContent = ''; S.alerts.push({symbol: sym, kind, value: val, fired: false, last: null}); save(); renderList(); check();
    };
    $('#alEnable').onclick = async () => {
      try { const r = await Notification.requestPermission(); $('#alMsg').textContent = r === 'granted' ? 'Avisos do navegador ligados enquanto o app estiver aberto.' : 'Sem permissão: os alertas aparecem só aqui na tela.'; } catch (e) { $('#alMsg').textContent = 'Este navegador não oferece avisos.'; }
    };
    if (!('Notification' in window)) $('#alEnable').hidden = true;
    document.addEventListener('click', e => { const b = e.target.closest('[data-alx]'); if (b) { S.alerts.splice(Number(b.dataset.alx), 1); save(); renderList(); } });
  }
  function show() { draw(); renderList(); loadCal(); check(); }
  S.alerts = read();
  addEventListener('hashchange', () => { if ((location.hash.match(/^#\/([a-z]+)/) || [])[1] === 'alertas') setTimeout(show, 200); });
  setInterval(() => { check(); if (onPage()) loadCal(); }, 60000);
  setTimeout(() => { if (onPage()) show(); else check(); }, 1500);
})();
