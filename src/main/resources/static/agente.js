/* Pergunte aos dados (item #60): o agente consulta as ferramentas do sistema (sinal e cotação de um ativo, taxas do Banco Central) e devolve cada número com fonte e horário,
   mais a lista das consultas feitas (GET /api/agent/ask). Sem IA: o planejamento é por regras publicadas. Aqui só se desenha a resposta; o que a fonte não informou aparece como
   "não informado". Depende de app.js ($, esc). Sem global novo. */
(function () {
  const ND = '<span class="gap">não informado</span>';
  const paint = (el, html) => { if (el && el.dataset.h !== html) { el.innerHTML = html; el.dataset.h = html; } };
  let seq = 0;
  const when = v => { if (!v) return ND; const d = new Date(v); return isNaN(d) ? esc(v) : (v.length <= 10 ? d.toLocaleDateString('pt-BR', {timeZone: 'UTC'}) : d.toLocaleString('pt-BR')); };

  function step(s, i) {
    const head = `<p class="gp-k"><span>Consulta ${i + 1}: ${esc(s.query)}</span><span class="cs-chip ${s.ok ? 'up' : 'dn'}">${s.ok ? 'feita' : 'sem dado'}</span></p>`;
    if (s.note) return `<article class="ag-step">${head}<p class="mute">${esc(s.note)}</p></article>`;
    return `<article class="ag-step">${head}<div class="scroll"><table><thead><tr><th>Número</th><th class="n">Valor</th><th>Fonte</th><th>Horário da fonte</th></tr></thead><tbody>`
      + s.facts.map(f => `<tr><td>${esc(f.label)}</td><td class="n num">${f.value === 'não informado' ? ND : esc(f.value)}</td><td>${esc(f.source)}</td><td>${when(f.asOf)}</td></tr>`).join('') + '</tbody></table></div></article>';
  }
  /* uma nova tentativa quando o servidor não responde (plano gratuito acordando) e uma mensagem para cada tipo de erro, em vez de um "não foi possível" único */
  async function fetchJson(url) {
    for (let attempt = 0; attempt < 2; attempt++) {
      try {
        const r = await fetch(url);
        if (r.ok) return {ok: true, data: await r.json()};
        if (r.status === 429) return {ok: false, msg: 'Muitas perguntas em pouco tempo. Aguarde um minuto e tente de novo.'};
        if (r.status === 400) { let m = 'Pergunta inválida.'; try { m = (await r.json()).error || m; } catch (e) { /* corpo sem JSON */ } return {ok: false, msg: m}; }
        if (r.status < 500 || attempt === 1) return {ok: false, msg: 'O servidor respondeu com erro (' + r.status + '). Tente de novo em instantes.'};
      } catch (e) {
        if (attempt === 1) return {ok: false, msg: 'Sem conexão com o servidor. Ele pode estar acordando (plano gratuito): tente de novo em alguns segundos.'};
      }
      await new Promise(res => setTimeout(res, 2500));
    }
    return {ok: false, msg: 'Não foi possível consultar agora. Tente de novo em instantes.'};
  }
  async function ask() {
    const q = $('#agIn').value.trim(), out = $('#agOut'), me = ++seq;
    if (q.length < 3) { paint(out, '<p class="dn" role="alert">Escreva uma pergunta com pelo menos 3 letras.</p>'); return; }
    paint(out, '<span class="skel"></span>');
    const res = await fetchJson('/api/agent/ask?q=' + encodeURIComponent(q));
    if (me !== seq) return;
    if (!res.ok) { paint(out, `<p class="pq-msg pq-none" role="status">${esc(res.msg)}</p>`); return; }
    const d = res.data;
    const cls = d.status === 'REFUSED' ? 'pq-refuse' : d.status === 'ANSWERED' ? 'pq-ok' : 'pq-none';
    paint(out, `<p class="pq-msg ${cls}" role="status">${esc(d.message)}</p>${d.steps.map(step).join('')}<p class="src">${esc(d.disclaimer)}</p>`);
  }
  function init() {
    const box = $('#agBox'); if (!box || box.dataset.ready) return; box.dataset.ready = '1';
    $('#agGo').onclick = ask;
    $('#agIn').addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); ask(); } });
    box.addEventListener('click', e => { const b = e.target.closest('[data-ag]'); if (b) { $('#agIn').value = b.dataset.ag; ask(); } });
  }
  init();
})();
