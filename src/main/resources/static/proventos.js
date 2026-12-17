/* Proventos a receber (ADR 061): aba "Proventos" da Minha Carteira. Lê /api/me/income (histórico real de pagamentos de cada ativo x a quantidade lançada)
   e /api/income/{ativo} para o "e se eu comprar mais?". Sem fonte ou sem pagamento no período o ativo fica como "não informado", nunca zero. Depende de app.js, auth.js e carteira.js. */
const PV={data:null,loading:false,sim:null};
const PV_WIN=[[1,'Próximo mês'],[3,'3 meses'],[6,'6 meses'],[12,'12 meses']];
const pvBrl=v=>v==null?NI:BRL(v);
const pvDate=d=>{const [y,m,x]=String(d).split('-');return `${x}/${m}/${y}`};
const pvMonth=ym=>{const [y,m]=ym.split('-');return ['jan','fev','mar','abr','mai','jun','jul','ago','set','out','nov','dez'][Number(m)-1]+'/'+y.slice(2)};
const pvRange=w=>w&&w.low!=null&&w.high!=null?`<small>faixa ${BRL(w.low)} a ${BRL(w.high)}</small>`:'<small>faixa <span class="gap">não informada</span> (poucos pagamentos)</small>';

async function loadProventos(){
  if(!isLogged()||PV.loading)return;
  PV.loading=true;$('#ctInc').innerHTML='<p class="src" role="status">Buscando o histórico de proventos de cada ativo…</p>';
  try{
    const r=await api('/api/me/income');
    if(!r.ok)throw new Error(await errText(r,'Não foi possível carregar os proventos.'));
    PV.data=await r.json();renderProventos();
  }catch(e){$('#ctInc').innerHTML=`<p class="dn" role="alert">${esc(e.message)}</p>`}
  finally{PV.loading=false}
}

function renderProventos(){
  const d=PV.data,el=$('#ctInc');if(!d)return;
  if(!d.rows.length){el.innerHTML='<h2>Proventos a receber</h2><p class="mute">Lance posições na aba Posições para ver quanto elas devem pagar de dividendos, rendimentos e JCP.</p>';return}
  const w=Object.fromEntries(d.windows.map(x=>[x.months,x]));
  const kpi=PV_WIN.map(([m,t])=>`<article class="ct-kpi"><p>${t}</p><b class="num">${d.withData?BRL(w[m].central):NI}</b>${d.withData?pvRange(w[m]):'<small>nenhum ativo com histórico de proventos</small>'}</article>`).join('');
  const rows=d.rows.filter(r=>r.hasData).sort((a,b)=>Number(b.annualBrl||0)-Number(a.annualBrl||0));
  const none=d.rows.filter(r=>!r.hasData);
  const table=rows.length?`<div class="tbl-wrap"><table class="tbl"><caption class="sr-only">Proventos previstos por ativo</caption><thead><tr><th>Ativo</th><th class="r">Quantidade</th><th>Pagamento</th><th class="r">Yield 12m</th><th class="r">Por cota em 12m</th><th class="r">Em 12 meses</th><th>Próximos</th></tr></thead><tbody>${rows.map(r=>{
    const nx=r.next.slice().sort((a,b)=>a.date<b.date?-1:1).slice(0,3).map(p=>`${pvDate(p.date)} · ${r.currency==='USD'?'US$ ':'R$ '}${f(p.total,2)}`).join('<br>');
    return `<tr><td><b>${esc(r.symbol)}</b><br><small class="mute">${esc(r.label)}</small></td><td class="r num">${f(r.quantity,r.quantity%1?4:0)}</td><td>${esc(r.frequency)}<br><small class="mute">${r.paymentsLast12} em 12 meses</small></td>
      <td class="r num">${r.yieldPercent!=null?f(r.yieldPercent,2)+'%':NI}${r.growthPercent!=null?`<br><small class="${Number(r.growthPercent)>=0?'up':'dn'}">${signed(r.growthPercent,v=>f(v,1)+'%')} vs 12m antes</small>`:''}</td>
      <td class="r num">${r.currency==='USD'?'US$ ':'R$ '}${f(r.perUnit12,4)}</td><td class="r num">${pvBrl(r.annualBrl)}</td><td><small>${nx||NI}</small></td></tr>`}).join('')}</tbody></table></div>`:'<p class="mute">Nenhum ativo da carteira tem histórico de proventos nos últimos 12 meses.</p>';
  const noneHtml=none.length?`<details class="pv-none"><summary>${none.length} posição(ões) sem dado de proventos</summary><ul>${none.map(r=>`<li><b>${esc(r.symbol||r.label)}</b> · ${esc(r.reason)}</li>`).join('')}</ul></details>`:'';
  const opts=d.rows.filter(r=>r.symbol).map(r=>`<option value="${esc(r.symbol)}">${esc(r.symbol)} · tenho ${f(r.quantity,r.quantity%1?4:0)}</option>`).join('');
  el.innerHTML=`<h2>Proventos a receber <span class="cs-chip cy">dado real</span></h2>
    <p class="src">Calculado pelo histórico real de pagamentos de cada ativo (${esc(d.source)}), repetido mês a mês, vezes a quantidade que você lançou. ${d.withData} de ${d.rows.length} posições entram${d.withoutFx?` (${d.withoutFx} sem câmbio para reais, <span class="gap">não informado</span>)`:''}.</p>
    <div class="ct-kpis pv-kpis">${kpi}</div>
    <section class="ct-card"><p class="gp-k"><span>Mês a mês, nos próximos 12 meses</span><span class="cs-chip cy">estimativa pelo histórico</span></p><div id="pvChart" class="echart" style="height:260px" role="img" aria-label="Barras com os proventos esperados em cada um dos próximos 12 meses, em reais"></div>
      <p class="src">Cada barra soma o que cada ativo pagou no mesmo mês do ano passado. Meses sem barra não tiveram pagamento no histórico.</p></section>
    <section class="ct-card"><p class="gp-k"><span>Por ativo</span></p>${table}${noneHtml}</section>
    <section class="ct-card"><p class="gp-k"><span>E se eu comprar mais?</span><span class="cs-chip cy">simulação</span></p>
      <form id="pvForm" class="pv-form" autocomplete="off"><label>Ativo<select id="pvSym">${opts}<option value="__other">Outro ativo…</option></select></label>
        <label id="pvOtherL" hidden>Código<input id="pvOther" maxlength="20" placeholder="ex.: HGLG11, ITUB4"></label>
        <label>Cotas a comprar<input id="pvQty" inputmode="decimal" placeholder="100" value="100"></label><button type="submit" class="primary">Simular</button></form>
      <div id="pvSim" aria-live="polite"></div></section>
    <p class="src">${esc(d.disclaimer)}</p>`;
  drawProventosChart();
}

function drawProventosChart(){
  const d=PV.data,c=chart('pvChart');if(!c||!d)return;
  const k=chartColors(),has=d.months.some(m=>Number(m.central)>0);
  c.setOption({animation:false,grid:{left:62,right:16,top:16,bottom:30},tooltip:{trigger:'axis',formatter:p=>`${esc(p[0].name)}: ${BRL(p[0].value)}`},
    xAxis:{type:'category',data:d.months.map(m=>pvMonth(m.month)),axisLabel:{color:k.mute},axisLine:{lineStyle:{color:k.line}}},
    yAxis:{type:'value',axisLabel:{color:k.mute,formatter:v=>'R$ '+f(v,0)},splitLine:{lineStyle:{color:k.line}}},
    series:[{type:'bar',data:d.months.map(m=>Number(m.central)),itemStyle:{color:k.gold,borderRadius:[4,4,0,0]},label:{show:has,position:'top',color:k.mute,fontSize:11,formatter:p=>p.value>0?f(p.value,0):''}}]},true);
}

async function simulateIncome(e){
  e.preventDefault();
  const out=$('#pvSim');
  let sym=$('#pvSym').value;if(sym==='__other')sym=$('#pvOther').value.trim().toUpperCase();
  const q=String($('#pvQty').value).trim().replace(',','.');
  if(!sym){out.innerHTML='<p class="dn">Informe o código do ativo.</p>';return}
  if(!/^\d{1,12}(\.\d{1,8})?$/.test(q)||Number(q)<=0){out.innerHTML='<p class="dn">Informe uma quantidade válida, maior que zero.</p>';return}
  out.innerHTML='<p class="src">Calculando…</p>';
  const fx=CT.sum&&CT.sum.fx?CT.sum.fx.brlPerUsd:null;
  try{
    const r=await fetch(`/api/income/${encodeURIComponent(sym)}?quantity=${q}${fx?`&fx=${fx}`:''}`);
    if(!r.ok)throw new Error(r.status===404?'Ativo fora do universo da plataforma.':await errText(r,'Não foi possível simular agora.'));
    const s=await r.json();
    if(!s.hasData){out.innerHTML=`<p class="mute"><b>${esc(s.symbol)}</b>: ${esc(s.reason)} Sem dado, sem previsão (<span class="gap">não informado</span>).</p>`;return}
    const W=Object.fromEntries(s.windows.map(x=>[x.months,x])),cur=s.currency==='USD'?'US$ ':'R$ ';
    const held=PV.data.rows.find(r=>r.symbol===sym),total=held?Number(held.quantity)+Number(q):null;
    const cost=held&&held.price!=null?BRL(Number(held.price)*Number(q))+(held.currency==='USD'?' (em dólar: '+cur+f(Number(held.price)*Number(q),2)+')':''):null;
    out.innerHTML=`<div class="ct-hero"><p class="ct-hero-t">${f(q,q.includes('.')?4:0)} cotas de ${esc(s.symbol)} a mais</p>
      <div class="ct-hero-g">${PV_WIN.map(([m,t])=>`<div><span>${t}</span><b class="num">${pvBrl(W[m].central)}</b></div>`).join('')}</div>
      <small>${W[12].low!=null?`Faixa em 12 meses: ${BRL(W[12].low)} a ${BRL(W[12].high)}. `:''}Pagamento ${esc(s.frequency)}${s.yieldPercent!=null?'':''}; histórico real: ${cur}${f(s.perUnit12,4)} por cota nos últimos 12 meses (${s.paymentsLast12} pagamentos).
      ${held?`Você tem ${f(held.quantity,held.quantity%1?4:0)}; com a compra ficaria com ${f(total,total%1?4:0)}.`:''}${cost?` Custo aproximado da compra ao preço de fechamento: ${cost}.`:''}
      ${s.annualBrl==null?' Sem câmbio para converter em reais (<span class="gap">não informado</span>).':''}</small></div>
      <p class="src">Estimativa pela repetição dos pagamentos reais dos últimos 12 meses: não é promessa nem recomendação de compra. Nada é gravado na sua carteira.</p>`;
  }catch(x){out.innerHTML=`<p class="dn" role="alert">${esc(x.message)}</p>`}
}

document.addEventListener('submit',e=>{if(e.target.id==='pvForm')simulateIncome(e)});
document.addEventListener('change',e=>{if(e.target.id==='pvSym')$('#pvOtherL').hidden=e.target.value!=='__other'});
document.getElementById('ctTabs').addEventListener('click',e=>{
  const t=e.target.closest('[data-ctt]');if(!t||t.dataset.ctt!=='proventos')return;
  if(PV.data)drawProventosChart();else loadProventos();
});
document.addEventListener('mw-auth',()=>{PV.data=null;if($('#ctBody').dataset.tab==='proventos')loadProventos()});
new MutationObserver(()=>{if(PV.data&&$('#ctBody').dataset.tab==='proventos')drawProventosChart()}).observe(document.documentElement,{attributes:true,attributeFilter:['data-theme']});
