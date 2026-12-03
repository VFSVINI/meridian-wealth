/* Catálogo na página Mercados (Issue #141): navegar todos os ativos negociados na B3 e nos EUA, com filtro por classe, bolsa e texto, em páginas (GET /api/catalog/browse).
   A lista traz só o cadastro (símbolo, nome, classe, bolsa, setor); a cotação e o sinal aparecem quando o ativo é aberto, que então passa a ser acompanhado sob demanda.
   Depende de app.js ($, esc, f, openAsset, select, go). Sem global novo. */
(function () {
  const EX = {B3: 'B3 (Brasil)', NYSE: 'EUA (NYSE e Nasdaq)'};
  const C = {q: '', cls: '', ex: '', page: 0, seq: 0, ready: false, timer: 0};
  const paint = (el, html) => { if (el && el.dataset.h !== html) { el.innerHTML = html; el.dataset.h = html; } };

  function facets(d) {
    if (C.ready) return;
    C.ready = true;
    $('#ctCls').innerHTML = '<option value="">Todas as classes</option>' + d.classes.map(x => `<option value="${esc(x.value)}">${esc(x.value)} (${f(x.count, 0)})</option>`).join('');
    $('#ctEx').innerHTML = '<option value="">Todas as bolsas</option>' + d.exchanges.map(x => `<option value="${esc(x.value)}">${esc(EX[x.value] || x.value)} (${f(x.count, 0)})</option>`).join('');
  }
  async function load() {
    const me = ++C.seq, out = $('#ctList');
    const url = '/api/catalog/browse?q=' + encodeURIComponent(C.q) + '&cls=' + encodeURIComponent(C.cls) + '&exchange=' + encodeURIComponent(C.ex) + '&page=' + C.page + '&size=50';
    let d;
    try {
      const r = await fetch(url);
      if (me !== C.seq) return;
      if (!r.ok) throw new Error('browse');
      d = await r.json();
    } catch (e) { if (me === C.seq) paint(out, '<li class="mute">Não foi possível ler o catálogo agora. Tente de novo em instantes.</li>'); return; }
    if (me !== C.seq) return;
    facets(d);
    const first = d.total ? d.page * d.size + 1 : 0, last = d.page * d.size + d.items.length;
    paint($('#ctSum'), d.total ? `<b class="num">${f(d.total, 0)}</b> ativos${C.q || C.cls || C.ex ? ' com este filtro' : ' no catálogo'}, mostrando <span class="num">${f(first, 0)}</span> a <span class="num">${f(last, 0)}</span>` : 'Nenhum ativo com este filtro. Tente outras palavras.');
    paint(out, d.items.map(x => `<li><button type="button" class="ct-it" data-cto="${esc(x.symbol)}"><span class="ct-sym">${esc(x.symbol)}</span><span class="ct-nm">${esc(x.name)}</span>`
      + `<span class="cs-chip">${esc(x.assetClass)}</span><span class="cs-chip cy">${esc(EX[x.exchange] || x.exchange)}</span><small class="mute">${esc(x.sector)}${x.tracked ? ' · já acompanhado' : ''}</small></button></li>`).join(''));
    paint($('#ctPager'), `<button type="button" class="ghost" data-ctp="-1"${d.page <= 0 ? ' disabled' : ''}>Anterior</button><span class="src">Página <span class="num">${f(d.page + 1, 0)}</span> de <span class="num">${f(d.pages, 0)}</span></span><button type="button" class="ghost" data-ctp="1"${d.page + 1 >= d.pages ? ' disabled' : ''}>Próxima</button>`);
  }
  function init() {
    const box = $('#mkCatalogo'); if (!box || box.dataset.ready) return; box.dataset.ready = '1';
    $('#ctQ').addEventListener('input', () => { clearTimeout(C.timer); C.timer = setTimeout(() => { C.q = $('#ctQ').value.trim(); C.page = 0; load(); }, 250); });
    $('#ctCls').addEventListener('change', () => { C.cls = $('#ctCls').value; C.page = 0; load(); });
    $('#ctEx').addEventListener('change', () => { C.ex = $('#ctEx').value; C.page = 0; load(); });
    box.addEventListener('click', e => {
      const p = e.target.closest('[data-ctp]');
      if (p) { C.page = Math.max(0, C.page + Number(p.dataset.ctp)); load(); const l = $('#ctSum'); if (l && l.scrollIntoView) l.scrollIntoView({block: 'nearest'}); return; }
      const o = e.target.closest('[data-cto]');
      if (o) { const s = o.dataset.cto; openAsset(s).then(ok => { if (ok) { select(s); go('cockpit'); } }); }
    });
    document.addEventListener('click', e => { if (e.target.closest('[data-mkv="catalogo"]')) setTimeout(load, 0); });
  }
  init();
})();
