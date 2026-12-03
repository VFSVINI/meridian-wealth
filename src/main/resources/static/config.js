/* Configurações e boas-vindas (item #56): preferências deste aparelho (tema, movimento), o que fica guardado aqui, a versão no ar e os três passos de boas-vindas.
   Nada sai do navegador. Depende de app.js ($, esc). Sem global novo. */
(function () {
  const LOCAL = [['mw-theme', 'Tema (escuro ou claro)'], ['mw-motion', 'Movimento reduzido'], ['mw-nav', 'Menu recolhido ou aberto'], ['mw-alerts', 'Alertas criados'], ['mw-academia', 'Progresso da Academia'], ['mw-onboarded', 'Boas-vindas já vistas']];
  const get = k => { try { return localStorage.getItem(k); } catch (e) { return null; } };
  const set = (k, v) => { try { localStorage.setItem(k, v); } catch (e) { /* sem armazenamento: vale só nesta visita */ } };
  const del = k => { try { localStorage.removeItem(k); } catch (e) { /* idem */ } };
  const R = document.documentElement;
  const applyMotion = v => { if (v === 'reduce') R.dataset.motion = 'reduce'; else delete R.dataset.motion; };
  applyMotion(get('mw-motion'));

  function drawConfig() {
    const p = document.querySelector('[data-page="config"]'); if (!p || p.hidden) return;
    const theme = R.dataset.theme === 'ivory' ? 'ivory' : 'dark', motion = get('mw-motion') === 'reduce';
    const sys = matchMedia('(prefers-reduced-motion:reduce)').matches;
    const keys = LOCAL.filter(([k]) => get(k) !== null);
    const html = `<section class="cf-card"><p class="gp-k"><span>Aparência</span></p>
      <div class="cf-row"><div><b>Tema</b><p class="src">Escuro (padrão) ou Ivory, claro e de alto contraste.</p></div><div class="cf-seg" role="group" aria-label="Tema"><button type="button" class="${theme === 'dark' ? 'on' : ''}" data-cf="theme:dark" aria-pressed="${theme === 'dark'}">Escuro</button><button type="button" class="${theme === 'ivory' ? 'on' : ''}" data-cf="theme:ivory" aria-pressed="${theme === 'ivory'}">Ivory</button></div></div>
      <div class="cf-row"><div><b>Reduzir movimento</b><p class="src">Para as estrelas, a viagem entre páginas e as animações dos gráficos.${sys ? ' Seu sistema já pede movimento reduzido, e isso é respeitado de qualquer jeito.' : ''}</p></div><div class="cf-seg" role="group" aria-label="Movimento"><button type="button" class="${!motion ? 'on' : ''}" data-cf="motion:full" aria-pressed="${!motion}">Normal</button><button type="button" class="${motion ? 'on' : ''}" data-cf="motion:reduce" aria-pressed="${motion}">Reduzido</button></div></div></section>
      <section class="cf-card"><p class="gp-k"><span>Guardado neste aparelho</span></p><p class="src">Só preferências e coisas que você criou aqui. Não vão para o servidor e somem se você limpar os dados do navegador.</p>
      ${keys.length ? '<ul class="cf-ul">' + keys.map(([k, l]) => `<li><span>${esc(l)}</span><button type="button" class="ghost" data-cf="del:${k}" aria-label="Apagar: ${esc(l)}">Apagar</button></li>`).join('') + '</ul><button type="button" class="ghost" data-cf="delall:0">Apagar tudo e recomeçar</button>' : '<p class="mute">Nada guardado ainda.</p>'}</section>
      <section class="cf-card"><p class="gp-k"><span>Sua conta e seus dados</span></p><p class="src">Exportar, corrigir ou excluir os dados da conta (LGPD) fica em <a href="#/privacidade">Privacidade e termos</a>. O perfil de investidor se refaz em <a href="#/perfil">Perfil</a>.</p></section>
      <section class="cf-card"><p class="gp-k"><span>Ajuda</span></p><button type="button" class="ghost" data-cf="tour:0">Rever as boas-vindas</button> <span class="src" id="cfVer"></span></section>`;
    const el = $('#cfBody'); if (el.dataset.h !== html) { el.innerHTML = html; el.dataset.h = html; loadVersion(); }
  }
  function loadVersion() {
    fetch('/actuator/info').then(r => r.ok ? r.json() : null).then(i => { const c = i && i.git && i.git.commit && i.git.commit.id; const v = $('#cfVer'); if (v && c) v.textContent = 'Versão no ar: ' + String(c).slice(0, 7); }).catch(() => {});
  }
  document.addEventListener('click', e => {
    const b = e.target.closest('[data-cf]'); if (!b) return;
    const [a, v] = b.dataset.cf.split(':');
    if (a === 'theme') { R.dataset.theme = v; set('mw-theme', v); }
    else if (a === 'motion') { if (v === 'reduce') set('mw-motion', 'reduce'); else del('mw-motion'); applyMotion(v); }
    else if (a === 'del') { del(v); if (v === 'mw-motion') applyMotion(null); }
    else if (a === 'delall') { LOCAL.forEach(([k]) => del(k)); applyMotion(null); }
    else if (a === 'tour') { tour(); return; }
    drawConfig();
  });
  addEventListener('hashchange', () => { if ((location.hash.match(/^#\/([a-z]+)/) || [])[1] === 'config') setTimeout(drawConfig, 200); });
  setTimeout(drawConfig, 1500);

  /* ---------- boas-vindas: três passos, uma vez, dispensável ---------- */
  const STEPS = [
    ['Dados reais, sem enfeite', 'Tudo aqui vem de fonte pública: cotações, juros do Banco Central, relatórios da CVM. Quando um dado falta, a tela escreve "não informado" em vez de mostrar zero.'],
    ['Ferramenta para entender, não para obedecer', 'O motor dá uma nota que descreve as condições de hoje, e as projeções mostram faixas de cenários possíveis, nunca certezas. Nada aqui é recomendação. A página Validação do motor mostra, com números, quando a nota ou a projeção não funcionou.'],
    ['Comece pelo seu perfil', 'Responda sete perguntas e o MeridianWealth compara a sua carteira com o que combina com você. Dá para pular e voltar quando quiser, em Configurações.']];
  function tour() {
    if (document.getElementById('obDlg')) return;
    let i = 0; const back = document.activeElement;
    const d = document.createElement('div'); d.id = 'obDlg'; d.className = 'ob'; d.setAttribute('role', 'dialog'); d.setAttribute('aria-modal', 'true'); d.setAttribute('aria-labelledby', 'obT');
    const key = e => { if (e.key === 'Escape') close(); };
    const close = () => { set('mw-onboarded', '1'); d.remove(); document.removeEventListener('keydown', key); if (back && back.focus) back.focus({preventScroll: true}); };
    const draw = () => {
      const s = STEPS[i], last = i === STEPS.length - 1;
      d.innerHTML = `<div class="ob-c"><p class="eyebrow">Passo ${i + 1} de ${STEPS.length}</p><h2 id="obT">${esc(s[0])}</h2><p>${esc(s[1])}</p><div class="ob-a"><button type="button" class="ghost" data-ob="skip">Pular</button><button type="button" class="primary" data-ob="${last ? 'end' : 'next'}">${last ? 'Fazer meu perfil' : 'Próximo'}</button></div></div>`;
      const b = d.querySelector('.primary'); if (b) b.focus({preventScroll: true});
    };
    d.addEventListener('click', e => { const b = e.target.closest('[data-ob]'); if (!b) return; if (b.dataset.ob === 'next') { i++; draw(); } else { close(); if (b.dataset.ob === 'end') location.hash = '#/perfil'; } });
    document.addEventListener('keydown', key); document.body.appendChild(d); draw();
  }
  setTimeout(() => { if (get('mw-onboarded') === null && (location.hash === '' || location.hash === '#/' || location.hash === '#/home')) tour(); }, 2500);
})();
