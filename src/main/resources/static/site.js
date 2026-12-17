const $=s=>document.querySelector(s);
const esc=s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
async function api(p,o={}){
  const h={'Content-Type':'application/json'};const t=localStorage.getItem('pw_token');if(t)h.Authorization='Bearer '+t;
  const r=await fetch('/api'+p,{...o,headers:h});
  if(r.status===401&&p.indexOf('/auth')!==0){localStorage.clear();location.href='index.html';throw new Error('Please sign in again')}
  if(!r.ok){let m='Something went wrong. Try again.';try{m=(await r.json()).message||m}catch(e){}throw new Error(m)}
  return r.status===204?null:r.json();
}
function toast(t,bad){const d=document.createElement('div');d.className='toast'+(bad?' bad':'');d.textContent=t;$('#toasts').append(d);setTimeout(()=>d.remove(),4500)}
function ago(t){if(!t)return'not checked yet';const s=Math.max(0,Math.round((Date.now()-new Date(t))/1000));return s<60?s+'s ago':Math.round(s/60)+' min ago'}
function dur(a,b){const m=Math.max(1,Math.round(((b?new Date(b):new Date())-new Date(a))/60000));return m<60?m+' min':Math.floor(m/60)+' h '+m%60+' min'}
function strip(oks){return '<div class="strip" title="Last 60 checks">'+Array.from({length:60},(_,i)=>{const r=oks[i-(60-oks.length)];return `<i class="${r===undefined?'':(r?'g':'r')}"></i>`}).join('')+'</div>'}
function incRows(list){
  return list.length?list.map(i=>`<div class="inc"><div><b>${esc(i.monitorName)}</b><br><small>Started ${new Date(i.startedAt).toLocaleString()}</small></div><span class="tag ${i.resolvedAt?'ok':'live'}">${i.resolvedAt?'Resolved after '+dur(i.startedAt,i.resolvedAt):'Ongoing for '+dur(i.startedAt)}</span></div>`).join(''):'<p style="color:var(--mu)">No incidents yet. Nothing has gone down.</p>';
}
const ECG='<svg class="ecg" viewBox="0 0 800 80" preserveAspectRatio="none" aria-hidden="true"><path class="base" pathLength="1" d="M0 40H220L240 40 255 8 275 72 290 40H520L535 40 550 20 565 60 580 40H800"/><path class="run" pathLength="1" d="M0 40H220L240 40 255 8 275 72 290 40H520L535 40 550 20 565 60 580 40H800"/></svg>';
const FONTS='<link rel="preconnect" href="https://fonts.googleapis.com"><link href="https://fonts.googleapis.com/css2?family=Plus+Jakarta+Sans:wght@400;500;600;700;800&family=JetBrains+Mono:wght@400;600&display=swap" rel="stylesheet">';
