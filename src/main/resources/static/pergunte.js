/* Pergunte à Academia (item #59): uma pergunta em português, trechos do próprio material com a fonte de cada um (GET /api/academy/ask). A busca é por palavras e roda no servidor;
   o texto mostrado é copiado do material, sem reescrita e sem número inventado. Recusa pedido de recomendação e diz "não encontrei" quando o material não cobre.
   Depende de app.js ($, esc). Sem global novo. */
(function () {
  const KIND = {CHAPTER: 'Capítulo', GLOSSARY: 'Glossário'};
  const paint = (el, html) => { if (el && el.dataset.h !== html) { el.innerHTML = html; el.dataset.h = html; } };
  let seq = 0;

  function link(h) {
    return h.kind === 'GLOSSARY' ? `<button type="button" class="linkish" data-g="${esc(h.id.replace(/^g:/, ''))}">Abrir no glossário</button>` : `<a href="${esc(h.ref)}">Abrir o capítulo</a>`;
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
    const q = $('#pqIn').value.trim(), out = $('#pqOut'), me = ++seq;
    if (q.length < 3) { paint(out, '<p class="dn" role="alert">Escreva uma pergunta com pelo menos 3 letras.</p>'); return; }
    paint(out, '<span class="skel"></span>');
    const res = await fetchJson('/api/academy/ask?q=' + encodeURIComponent(q));
    if (me !== seq) return;
    if (!res.ok) { paint(out, `<p class="pq-msg pq-none" role="status">${esc(res.msg)}</p>`); return; }
    const d = res.data;
    const cls = d.status === 'REFUSED' ? 'pq-refuse' : d.status === 'NO_MATCH' ? 'pq-none' : 'pq-ok';
    let h = `<p class="pq-msg ${cls}" role="status">${esc(d.message)}</p>`;
    h += d.hits.map(x => `<article class="pq-hit"><p class="gp-k"><span>${esc(x.title)}</span><span class="cs-chip">${esc(KIND[x.kind] || x.kind)}</span></p><p class="pq-ex">“${esc(x.excerpt)}”</p><p class="src">${link(x)} · peso da busca ${esc(x.score)} · cobre ${Math.round(x.coverage * 100)}% das palavras</p></article>`).join('');
    h += `<p class="src">${esc(d.disclaimer)}</p>`;
    paint(out, h);
  }
  function init() {
    const box = $('#pqBox'); if (!box || box.dataset.ready) return; box.dataset.ready = '1';
    $('#pqGo').onclick = ask;
    $('#pqIn').addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); ask(); } });
    box.addEventListener('click', e => { const b = e.target.closest('[data-pq]'); if (b) { $('#pqIn').value = b.dataset.pq; ask(); } });
  }
  init();
})();
