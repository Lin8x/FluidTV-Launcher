/* ---------- apply settings ---------- */
function stars(){let h='',x=7;const r=()=>{x=(x*16807)%2147483647;return x/2147483647};for(let k=0;k<120;k++)h+=`<i style="left:${r()*100}%;top:${r()*100}%;animation-delay:${(r()*3).toFixed(2)}s;transform:scale(${(.4+r()).toFixed(2)})"></i>`;return h}
function bokeh(){let h='',x=3;const r=()=>{x=(x*16807)%2147483647;return x/2147483647};for(let k=0;k<26;k++){const s=40+r()*160;h+=`<i style="left:${r()*100}%;top:${r()*100}%;width:${s}px;height:${s}px;animation-delay:${(-r()*20).toFixed(1)}s;opacity:${(.15+r()*.35).toFixed(2)}"></i>`}return h}
function flakes(n,cls){let h='',x=11;const r=()=>{x=(x*16807)%2147483647;return x/2147483647};for(let k=0;k<n;k++)h+=`<i style="left:${(r()*100).toFixed(1)}%;top:${(r()*100).toFixed(1)}%;animation-delay:${(-r()*12).toFixed(1)}s;transform:scale(${(.5+r()).toFixed(2)})"></i>`;return`<div class="wfx ${cls}">${h}</div>`}
function bgBase(o){const g=(GRADS[o.grad]||GRADS.Aurora);switch(o.type){case'Colour':return`<div class="wb" style="background:${COLS[o.col]||COLS.Midnight}"></div>`;case'Gradient':return`<div class="wb grad" style="background:${g}"></div>`;case'Photo':return o.img?`<div class="wb" style="background:url('${o.img}') center/cover"></div>`:`<div class="wb">${PHOTO('wpg'+Math.round(Math.random()*1e4))}</div>`;case'Your image':return o.img?`<div class="wb" style="background:url('${o.img}') center/cover"></div>`:'<div class="amb"></div>';default:return'<div class="amb"></div>'}}
function bgFx(o){const op=(o.fxop??70)/100,G=(GRADS[o.grad]||GRADS.Aurora).match(/#[0-9a-f]{6}/gi);let h='';switch(o.fx){
 case'Starfield':h=`<div class="wfx stars">${stars()}</div>`;break;
 case'Mesh':h=`<div class="wfx mesh">${[[G[1],'10%','10%',620],[G[2]||G[1],'55%','35%',560],['var(--acc)','25%','60%',420]].map(([c,l,t,s])=>`<div class="blob" style="background:${c};left:${l};top:${t};width:${s}px;height:${s}px"></div>`).join('')}</div>`;break;
 case'Pattern':h=`<div class="wfx" style="background:${PATS[o.pat]}"></div>`;break;
 case'Bokeh':h=`<div class="wfx bokeh">${bokeh()}</div>`;break;
 case'Aurora':h='<div class="wfx aur"><i></i><i></i><i></i></div>';break;
 case'Snow':h=flakes(90,'snow');break;case'Rain':h=flakes(110,'rain');break;
 case'Grid':h='<div class="wfx grid"><i></i></div>';break}
 return h?h.replace('class="wfx','style="opacity:'+op+'" class="wfx'):''}
function wallHTML(o=S.bg){return bgBase(o)+bgFx(o)}
function wallHTML_old(){const b=S.bg;switch(b.type){
 case'Ambient':return'<div class="amb"></div>';case'Solid':return'';
 case'Gradient':return`<div class="wb grad" style="background:${GRADS[b.grad]}"></div>`;
 case'Animated mesh':{const g=GRADS[b.grad].match(/#[0-9a-f]{6}/gi);return`<div class="wb mesh" style="background:${g[0]}">${[[g[1],'10%','10%',620],[g[2]||g[1],'55%','35%',560],['var(--acc)','25%','60%',420]].map(([c,l,t,s])=>`<div class="blob" style="background:${c};left:${l};top:${t};width:${s}px;height:${s}px"></div>`).join('')}</div>`}
 case'Pattern':return`<div class="wb" style="background:${PATS[b.pat]}"></div>`;
 case'Starfield':return`<div class="wb stars" style="background:radial-gradient(ellipse at 70% 20%,#1b2550,#05060a 70%)">${stars()}</div>`;
 case'Photo':return`<div class="wb">${PHOTO('wpg')}</div>`;
 case'Your image':return S.userImg?`<div class="wb" style="background:url('${S.userImg}') center/cover"></div>`:'<div class="amb"></div>';default:return'<div class="amb"></div>'}}
function bgCls(o){const lo=x=>String(x).toLowerCase().replace(/\s+/g,'-');return['wall',o.type=='Photo'?'photo':'',o.type=='Colour'?'solid':'',o.vig&&'vig',o.tint&&'tint',o.grain&&'grn',o.anim!='None'&&S.lite!='On'&&'anim an-'+lo(o.anim)].filter(Boolean).join(' ')}
function apply(){const t=themeNow(),a=ACC[S.acc],dark=t=='dark';tv.dataset.t=t;
 const acc=S.acc==6?look(cur).c2:(dark?a[1]:a[2]);tv.style.setProperty('--acc',acc);
 const v={'--ring':S.accT.ring?'var(--acc)':'var(--tfg)','--sel':S.accT.sel?'var(--acc)':'var(--tfg)','--selfg':S.accT.sel?(dark||S.acc==6?'#07090f':'#fff'):'var(--tbg)','--clk':S.accT.clock?'var(--acc)':'var(--tfg)','--clkh':S.accT.clock?'var(--acc)':'#fff','--rowt':S.accT.rowt?'var(--acc)':'var(--tfg)','--bar':S.accT.bars?'var(--acc)':'var(--tfg)','--tbar':S.accT.bars?'var(--acc)':'#fff','--r':S.radius+'px',
  '--dur':{Fluid:'.34s',Snappy:'.14s',Off:'0s'}[S.anim],'--dur2':{Fluid:'.45s',Snappy:'.18s',Off:'0s'}[S.anim],'--ease':S.anim=='Fluid'?'cubic-bezier(.34,1.45,.55,1)':'cubic-bezier(.2,.8,.2,1)',
  '--sat':S.e.sat/100,'--bri':S.e.bri/100,'--wblur':S.bg.blur+'px','--wsat':S.bg.sat/100,'--wdim':S.bg.dim/100,'--ra':((S.e.rstr??40)/100).toFixed(2),'--glow':S.accT.glow?'1':'0','--pbh':S.pb.h+'px','--pbc':{Accent:'var(--acc)',White:'#fff','App colour':'color-mix(in srgb,var(--tc,#fff) 70%,#fff)',Rainbow:'linear-gradient(90deg,#ff5f6d,#ffc371,#47e891,#3fa7ff,#a98bff)'}[S.pb.col]};
 for(const k in v)tv.style.setProperty(k,v[k]);
 const lo=x=>String(x).toLowerCase().replace(/\s+/g,'-');
 tv.className=['tv','fx-'+lo(S.fx),'nm-'+lo(S.names),'sh-'+lo(S.e.shadow),'st-'+lo(S.e.stroke),'gl-'+lo(S.e.gloss),'duo-'+lo(S.e.duo),'co-'+lo(S.corner),S.e.grain&&'gr',S.e.reflect&&'rf',S.e.inner&&'inset',S.lite=='On'&&'lite',S.anim=='Off'&&'noanim',decoy()&&'isdecoy','pb-'+lo(S.pb.style),'pp-'+lo(S.pb.pos),!S.pb.track&&'notrack'].filter(Boolean).join(' ');
 wall.className=bgCls(S.bg);wall.style.setProperty('--spd',{Slow:1,Medium:.5,Fast:.25}[S.bg.speed]||1);
 wall.innerHTML=wallHTML()+'<div class="wtint"></div><div class="wdim"></div><div class="wvig"></div><div class="wgrn"></div>';
 if(peek)setPeek(false);renderAll();syncCtl()}
/* ---------- input ---------- */
function moveStep(k){
 if(mv.w){const shown=S.wOrder.filter(x=>S.wd[x]=='Home row'),cur_=S.wOrder[mv.ix],p=shown.indexOf(cur_),q=p+(k=='ArrowLeft'?-1:1);
  if(q>=0&&q<shown.length){const j=S.wOrder.indexOf(shown[q]);[S.wOrder[mv.ix],S.wOrder[j]]=[S.wOrder[j],S.wOrder[mv.ix]];mv.ix=j;renderBase(0);const el=stage.querySelector('.wcard.mv');if(el)setF(el)}return}
 const c=listOf(mv.ci),j=mv.ix+(k=='ArrowLeft'?-1:1);if(j>=0&&j<c.length){[c[mv.ix],c[j]]=[c[j],c[mv.ix]];mv.ix=j;renderBase(0);const el=stage.querySelector('.tl.mv');if(el)setF(el)}}
function key(k){const top=layers[layers.length-1];
 if(top&&(top.t=='saver'||top.t=='photo')){pop();return}if(top&&top.t=='boot')return;
 if(peek&&k=='ArrowLeft')return;
 if(peek){setPeek(false);if(k=='ArrowUp'||k=='ArrowDown')move(k);if(k=='Escape'||k=='m'||k=='s'||k=='q'||k=='n'||k=='h'){}else return}
 if(mv){if(k=='ArrowLeft'||k=='ArrowRight')moveStep(k);else if(k=='Enter'||k=='Escape'){mv=null;renderBase(0);toast('Saved')}return}
 const f=root().querySelector('.fo.f');
 if((k=='ArrowLeft'||k=='ArrowRight')&&f&&f.dataset.lr&&LR[f.dataset.lr]){LR[f.dataset.lr](f,k=='ArrowLeft'?-1:1);return}
 if(k.startsWith('Arrow'))return move(k);
 if(k=='Enter'){if(f&&f.dataset.act&&ACT[f.dataset.act])ACT[f.dataset.act](f);return}
 if(k=='Escape')return back();
 const dc=decoy();
 if(k=='m'&&top&&top.t=='settings'&&f&&f.dataset.r!=null&&top.d.s!=null){const r=rowsOf(SEC[top.d.s])[+f.dataset.r];if(canReset(r))resetRows([r],r.l);else toast('This one has no default to go back to');return}
 if(k=='m'){const lf=layers.length&&layers[layers.length-1].el.querySelector('.fo.f');if(lf&&lf.dataset.act=='bkopen'){push('bkmenu',{i:+lf.dataset.v});return}if(dc||layers.length)return;if(f&&f.dataset.w)push('wmenu',{w:f.dataset.w});else if(f&&f.dataset.i&&f.classList.contains('tl'))push('imenu',{i:+f.dataset.i,ci:pci(f.dataset.ci)});else if(f&&f.dataset.act=='fopen'){const n=fm.items[+f.dataset.v];if(n)push('fmenu',{n})}return}
 if(k=='s'){if(!layers.length)openSet();return}
 if(k=='q'){if(dc)return;if(!layers.length)push('qp');return}
 if(k=='n'){if(dc)return;if(!layers.length)push('notif');return}
 if(k=='h'){clearL();mv=null;scr='home';renderBase(1)}}
const KM={ArrowLeft:'ArrowLeft',ArrowRight:'ArrowRight',ArrowUp:'ArrowUp',ArrowDown:'ArrowDown',Enter:'Enter',' ':'Enter',Escape:'Escape',Backspace:'Escape',m:'m',M:'m',s:'s',S:'s',q:'q',Q:'q',h:'h',H:'h',n:'n',N:'n'};
let prevKey=0;vp.addEventListener('keydown',e=>{const k=KM[e.key];if(k){e.preventDefault();const t=performance.now();lastKey=prevKey;prevKey=t;key(k)}});
tv.addEventListener('click',e=>{vp.focus({preventScroll:true});const top=layers[layers.length-1];if(top&&(top.t=='saver'||top.t=='photo')){pop();return}
 if(peek&&k=='ArrowLeft')return;
 if(peek){setPeek(false);restore(stage);return}
 const el=e.target.closest('.fo,[data-act=back]');if(!el)return;if(el.dataset.act=='back'&&!el.classList.contains('fo')){back();return}
 if(!root().contains(el))return;if(mv){key('Enter');return}if(!el.classList.contains('f'))setF(el);if(!el.dataset.foc||el.classList.contains('tl')||el.dataset.foc!='ptab')key('Enter')});
tv.addEventListener('contextmenu',e=>{const el=e.target.closest('.fo.tl[data-i],.fo.wcard');if(el&&root().contains(el)){e.preventDefault();setF(el);key('m')}});
function syncCtl(){const db=$('#decoyBar');if(db)db.hidden=!decoy();document.querySelectorAll('[data-set]').forEach(b=>{const[k,v]=b.dataset.set.split('=');b.classList.toggle('on',String(S[k])==v)});
 const pn=$('#profName');if(pn)pn.textContent=decoy()?'Decoy home':P0.n}
document.querySelectorAll('[data-set]').forEach(b=>b.addEventListener('click',()=>{const[k,v]=b.dataset.set.split('=');S[k]=k=='acc'?+v:v;if(k=='mode')S.preset='Custom';apply();vp.focus({preventScroll:true})}));
document.querySelectorAll('[data-exitdecoy]').forEach(b=>b.addEventListener('click',()=>{clearL();dprev=null;switchTo(D.defProf=='decoy'?'dan':D.defProf);toast('Back to your home screen');vp.focus({preventScroll:true})}));
document.querySelectorAll('[data-pre]').forEach(b=>b.addEventListener('click',()=>{usePreset(b.dataset.pre);vp.focus({preventScroll:true})}));
document.querySelectorAll('[data-jump]').forEach(b=>b.addEventListener('click',()=>{vp.focus({preventScroll:true});const j=b.dataset.jump;mv=null;clearL();if(peek)setPeek(false);
 const J={settings:()=>openSet(),qp:()=>push('qp'),saver:()=>push('saver'),setup:()=>push('setup',{st:0}),boot:boot,lock:()=>push('lock',{pin:'',to:P0.kind=='decoy'?'dan':P0.id}),notif:()=>push('notif'),weather:()=>push('weather'),who:()=>push('who'),
  pop:()=>popNotif(NOTIFS[0]||{g:'chat',c:'#2f8fd8',app:'Messages',t:'Mom',b:'Dinner at 7?'},1),peek:()=>{if(scr!='home'){scr='home';renderBase(1)}setPeek(true)},
  presets:()=>openSec('Presets'),effects:()=>openSec('Effects'),bg:()=>openSec('Background'),privacy:()=>openSec('Privacy'),widgets:()=>openSec('Widgets'),about:()=>{scr='about';renderBase(1)},network:()=>{scr='network';renderBase(1)},
  decoy:()=>{D.decoy=1;dprev={from:P0.kind=='decoy'?'dan':P0.id};switchTo('decoy');toast('Previewing the decoy home. Press Back to return.')}};
 if(J[j])J[j]();else{scr=j;renderBase(1)}}));
document.querySelectorAll('.pad button').forEach(b=>b.addEventListener('click',()=>{vp.focus({preventScroll:true});key(b.dataset.k)}));
const ro=new ResizeObserver(()=>{tv.style.transform=`scale(${vp.clientWidth/1280})`});ro.observe(vp);
setInterval(()=>{document.querySelectorAll('.wclk,.mini,.wbig').forEach(e=>e.textContent=clock())},30000);
setInterval(()=>{const r=(a,b)=>a+Math.random()*(b-a);net.d.push(Math.max(8,Math.min(78,net.d.at(-1)+r(-14,14))));net.d.shift();net.u.push(Math.max(2,Math.min(16,net.u.at(-1)+r(-3,3))));net.u.shift();
 const sp=spark(net.d,'var(--acc)')+spark(net.u,'var(--tmut)');document.querySelectorAll('#nsp,#wsp').forEach(e=>e.innerHTML=sp);
 const d=$('#nd'),u=$('#nu');if(d)d.textContent=(net.d.at(-1)/10).toFixed(1);if(u)u.textContent=(net.u.at(-1)/10).toFixed(1)},1500);
setTimeout(()=>{if(!layers.length&&scr=='home'&&!decoy()&&!D.firstRun)popNotif(NOTIFS[0])},16000);
try{if(localStorage.getItem('fluidtv-onboarded'))D.firstRun=0}catch(e){}
apply();if(D.firstRun)push('setup',{st:0});else startFlow();
window.FT={get S(){return S},get L(){return layers},D,PROF,apply,openSec,push,switchTo,applyPresetTo,go:x=>go(x),setAct,net:x=>{netTab=x}};
