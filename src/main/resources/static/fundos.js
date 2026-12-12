/* Fundos na página Mercados: navegar o cadastro dos fundos abertos da CVM (renda fixa, multimercado, ações...), com busca por nome, gestor ou administrador, filtro por classe e por instituição, em páginas (GET /api/funds/browse).
   Só cadastro: a cota de fundo aberto é diária (D+1 ou D+2) e esta etapa não tem taxa nem rentabilidade, e a tela diz "não informado" em vez de inventar número.
   Depende de app.js ($, esc, f). Sem global novo. */
(function () {
  const U = {q: '', cls: '', inst: '', page: 0, seq: 0, ready: false, timer: 0};
  const paint = (el, html) => { if (el && el.dataset.h !== html) { el.innerHTML = html; el.dataset.h = html; } };
  const cnpj = s => /^\d{14}$/.test(s) ? s.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5') : s;

  function facets(d) {
    if (U.ready) return;
    U.ready = true;
    $('#fdCls').innerHTML = '<option value="">Todas as classes</option>' + d.classes.map(x => `<option value="${esc(x.value)}">${esc(x.value)} (${f(x.count, 0)})</option>`).join('');
    $('#fdInst').innerHTML = '<option value="">Todas as instituições</option>' + d.institutions.map(x => `<option value="${esc(x.value)}">${esc(x.value)} (${f(x.count, 0)})</option>`).join('');
  }
  async function load() {
    const me = ++U.seq, out = $('#fdList');
    const url = '/api/funds/browse?q=' + encodeURIComponent(U.q) + '&cls=' + encodeURIComponent(U.cls) + '&inst=' + encodeURIComponent(U.inst) + '&page=' + U.page + '&size=50';
    let d;
    try {
      const r = await fetch(url);
      if (me !== U.seq) return;
      if (!r.ok) throw new Error('funds');
      d = await r.json();
    } catch (e) { if (me === U.seq) paint(out, '<li class="mute">Não foi possível ler os fundos agora. Tente de novo em instantes.</li>'); return; }
    if (me !== U.seq) return;
    facets(d);
    const first = d.total ? d.page * d.size + 1 : 0, last = d.page * d.size + d.items.length;
    paint($('#fdSum'), d.total ? `<b class="num">${f(d.total, 0)}</b> fundos${U.q || U.cls || U.inst ? ' com este filtro' : ' no cadastro'}, mostrando <span class="num">${f(first, 0)}</span> a <span class="num">${f(last, 0)}</span>` : 'Nenhum fundo com este filtro. Tente outras palavras.');
    paint(out, d.items.map(x => `<li class="fd-it"><span class="fd-nm">${esc(x.name)}</span><span class="cs-chip">${esc(x.classification || 'Sem classe')}</span><span class="cs-chip cy">${esc(x.audience || 'não informado')}</span>`
      + `<small class="mute">CNPJ ${esc(cnpj(x.cnpj))} · Gestor: ${esc(x.manager || 'não informado')} · Administrador: ${esc(x.administrator || 'não informado')}${x.anbima ? ' · ' + esc(x.anbima) : ''}</small>`
      + '<small class="mute">Cota, taxas e rentabilidade: não informado</small></li>').join(''));
    paint($('#fdPager'), `<button type="button" class="ghost" data-fdp="-1"${d.page <= 0 ? ' disabled' : ''}>Anterior</button><span class="src">Página <span class="num">${f(d.page + 1, 0)}</span> de <span class="num">${f(d.pages, 0)}</span></span><button type="button" class="ghost" data-fdp="1"${d.page + 1 >= d.pages ? ' disabled' : ''}>Próxima</button>`);
  }
  function init() {
    const box = $('#mkFundos'); if (!box || box.dataset.ready) return; box.dataset.ready = '1';
    $('#fdQ').addEventListener('input', () => { clearTimeout(U.timer); U.timer = setTimeout(() => { U.q = $('#fdQ').value.trim(); U.page = 0; load(); }, 250); });
    $('#fdCls').addEventListener('change', () => { U.cls = $('#fdCls').value; U.page = 0; load(); });
    $('#fdInst').addEventListener('change', () => { U.inst = $('#fdInst').value; U.page = 0; load(); });
    box.addEventListener('click', e => {
      const p = e.target.closest('[data-fdp]');
      if (p) { U.page = Math.max(0, U.page + Number(p.dataset.fdp)); load(); const l = $('#fdSum'); if (l && l.scrollIntoView) l.scrollIntoView({block: 'nearest'}); }
    });
    document.addEventListener('click', e => { if (e.target.closest('[data-mkv="fundos"]')) setTimeout(load, 0); });
  }
  init();
})();
