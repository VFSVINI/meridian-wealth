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
  async function ask() {
    const q = $('#pqIn').value.trim(), out = $('#pqOut'), me = ++seq;
    if (q.length < 3) { paint(out, '<p class="dn" role="alert">Escreva uma pergunta com pelo menos 3 letras.</p>'); return; }
    paint(out, '<span class="skel"></span>');
    let d;
    try {
      const r = await fetch('/api/academy/ask?q=' + encodeURIComponent(q));
      if (me !== seq) return;
      if (!r.ok) throw new Error('ask');
      d = await r.json();
    } catch (e) { if (me === seq) paint(out, '<p class="mute">Não foi possível buscar agora. Tente de novo em instantes.</p>'); return; }
    if (me !== seq) return;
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
