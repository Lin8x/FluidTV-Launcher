/* ---------- state ---------- */
const $=s=>document.querySelector(s),tv=$('#tv'),vp=$('#vp'),stage=$('#stage'),wall=$('#wall'),lay=$('#layers');
let scr='home',layers=[],baseK={},cur=0,pCat=0,cmCat=1,aF='All',aSort='A to Z',shTab=0,netTab=0,mv=null,tt,undo=null,rowMem={},peek=false,dprev=null;
const esc=s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[c]);
const nm=i=>(S.ov[i]&&S.ov[i].n)||I[i].n;
const decoy=()=>P0.kind=='decoy';
const vis=i=>(!decoy()||ZS().cats.some(c=>!c.smart&&c.it.includes(i)))&&!(I[i].go=='browser'&&!D.br.on)&&!S.hidden.includes(i)&&(P0.kind!='guest'||!D.guestHidden.includes(i))&&(P0.kind!='kids'||['android','web','mine','photo'].includes(I[i].src));
const listOf=ci=>ci==='pin'?S.pins:S.cats[ci].it;
const pci=v=>v===''||v==null?'':v==='pin'?'pin':+v;
function homeCats(){const out=[];
 if(P0.kind=='guest'){out.push({n:'Apps',ci:'g',it:I.map((x,i)=>i).filter(i=>vis(i)&&!I[i].go&&I[i].src!='photo')});return out}
 if(S.pinRow&&S.pins.length){const it=S.pins.filter(vis);if(it.length)out.push({n:'Favourites',it,ci:'pin',pinned:1})}
 S.cats.forEach((c,ci)=>{const it=c.it.filter(vis);if(!c.off&&it.length&&(S.cont||c.smart!='Recently used'))out.push({...c,ci,it})});return out}
const toast=s=>{const t=$('#toast');t.textContent=s;t.classList.add('on');clearTimeout(tt);tt=setTimeout(()=>t.classList.remove('on'),2800)};
const undoable=(msg,fn)=>{undo={fn,t:Date.now()};toast(msg+' · Press Back within 5 seconds to undo')};
const themeNow=()=>S.theme=='Auto'?((h=>h>=7&&h<19)(new Date().getHours())?'light':'dark'):S.theme.toLowerCase();
const clock=()=>new Date().toLocaleTimeString([],{hour:'numeric',minute:'2-digit',hour12:!S.h24});
const today=()=>new Date().toLocaleDateString([],{weekday:'long',month:'long',day:'numeric'});
const imgIn=$('#imgIn');let imgCb=null;
imgIn.addEventListener('change',()=>{const f=imgIn.files[0];if(f&&imgCb){imgCb(URL.createObjectURL(f),f.name.replace(/\.[^.]+$/,''))}imgIn.value='';imgCb=null});
function pickImage(cb){imgCb=cb;try{imgIn.click()}catch(e){toast('Your browser blocked the file picker')}}
/* ---------- tiles ---------- */
function look(i){const o=S.ov[i]||{},it=I[i];return{g:o.g||it.g,c1:o.c1||it.c1,c2:o.c2||it.c2,st:o.st||S.icon,art:o.art||'None',img:o.img||it.img}}
function artBg(i){const L=look(i);if(L.img)return`background:url("${L.img}") center/cover`;
 const pat={None:'',Stripes:'repeating-linear-gradient(135deg,#ffffff14 0 14px,transparent 14px 28px),',Burst:'radial-gradient(circle at 75% 20%,#ffffff40,transparent 45%),',Waves:'radial-gradient(120% 60% at 50% 120%,#0005 40%,transparent 41%),radial-gradient(120% 60% at 50% 140%,#0004 40%,transparent 41%),',Dots:'radial-gradient(#ffffff22 2px,transparent 2.5px) 0 0/14px 14px,',Mesh:'radial-gradient(at 20% 20%,#ffffff35,transparent 50%),radial-gradient(at 80% 80%,#0005,transparent 50%),'}[L.art]||'';
 if(L.st=='Tinted')return`background:${pat}linear-gradient(145deg,color-mix(in srgb,var(--acc) 72%,#000),color-mix(in srgb,var(--acc) 22%,#000))`;
 if(L.st=='Mono')return`background:${pat}var(--card2);color:var(--tfg)`;
 if(L.st=='Glass')return`background:${pat}color-mix(in srgb,${L.c2} 20%,transparent);color:${L.c2};-webkit-backdrop-filter:blur(10px);backdrop-filter:blur(10px)`;
 if(L.st=='Outline')return`background:${pat}transparent;color:${L.c2};box-shadow:inset 0 0 0 3px ${L.c2}`;
 if(L.st=='Pastel')return`background:${pat}linear-gradient(145deg,color-mix(in srgb,${L.c2} 45%,#fff),color-mix(in srgb,${L.c2} 70%,#fff));color:${L.c1}`;
 return`background:${pat}linear-gradient(145deg,${L.c2},${L.c1})`}
function tile(i,o={}){const L=look(i),it=I[i];let[w,h]=o.wh||DIM[S.shape][S.size];const sp_=(S.ov[i]||{}).span;if(!o.static&&sp_=='Wide')w=w*2+28;else if(!o.static&&sp_=='Big'){w=Math.round(w*1.5);h=Math.round(h*1.5)}
 const pg=it.p&&o.prog&&(S.bars=='Everywhere'||(S.bars=='Continue row only'&&o.cont))?`<div class="pg" style="--tc:${L.c2}"><i style="width:${it.p}%"></i>${S.pb.pct?`<b class="pgt">${it.p}%</b>`:''}</div>`:'';
 const lt=(S.ov[i]||{}).lt;const lb=lt?`<div class="lb lt">${esc(lt)}</div>`:o.lb?`<div class="lb">${esc(nm(i))}</div>`:'';
 const moving=mv&&!mv.w&&o.ci!=null&&o.ci!==''&&mv.ci===o.ci&&listOf(mv.ci)[mv.ix]===i;
 return`<div class="${o.static?'':'fo '}tl${o.big?' big':''}${moving?' mv':''}${o.static?' static':''}" data-k="${o.key||'t'+o.ci+'_'+i}" data-i="${i}" data-ci="${o.ci??''}" data-act="${o.act||'open'}" data-foc="${o.foc||'item'}" style="width:${w}px;height:${h}px"><div class="art" style="${artBg(i)}">${L.img?'':svg(L.g)}<i class="fxs"></i><i class="fxd"></i><i class="fxg"></i>${lb}</div>${pg}<div class="nm">${esc(nm(i))}</div></div>`}
/* ---------- widgets ---------- */
const net={d:[22,30,26,40,62,55,30,22,48,70,66,40,28,35,44,52],u:[4,6,5,8,10,6,4,5,7,9,6,5,4,6,5,7]};
function spark(a,c,max=80){const pts=a.map((v,k)=>`${(k*(200/(a.length-1))).toFixed(1)},${(38-v/max*34).toFixed(1)}`).join(' ');return`<polyline points="${pts}" fill="none" stroke="${c}" stroke-width="2.5" vector-effect="non-scaling-stroke" stroke-linejoin="round"/>`}
function wTop(k){const t=S.unit=='°F'?'52°':'11°';
 const c={bt:D.bt.length?(()=>{const low=D.bt.filter(x=>x.bat<=20).sort((a,b)=>a.bat-b.bat);const one=D.bt.length==1?D.bt[0]:null;return`${svg('bt','')}${one?`<span class="btd">${svg(one.g,'')}${one.bat}%</span>`:`<span>${D.bt.length}</span>`}${!one&&low.length?`<span class="btd low">${svg(low[0].g,'')}${low[0].bat}%</span>`:''}`})():'',profile:`<i class="pav" style="background:${P0.c}">${P0.kind=='guest'?svg('user',''):esc(P0.n[0])}</i>${esc(P0.n)}`,clock:`<span class="mini">${clock()}</span>`,notif:NOTIFS.length&&!S.dnd?`${svg('bell','')}${NOTIFS.length}`:`${svg('bell','')}`,weather:`${svg('cloud','')}${t}`,network:`${svg('updown','')}${(net.d.at(-1)/10).toFixed(1)} Mb/s`,
  playing:`${svg('note','')}Lo-fi Mornings`,cal:`${svg('cal','')}Game night 8 PM`,system:`${svg('pulse','')}23% CPU`,pc:`<i class="dt"></i>PC online`,backup:`<i class="dt"></i>Backed up`,photo:`${svg('image','')}Photos`,vpn:D.sec?`${svg(D.tor?'onion':'shield','')}${esc(secName())}`:''}[k];
 if(!c)return'';return`<div class="fo cw${k=='clock'?' ck':''}" data-k="w_${k}" data-act="wopen" data-v="${k}">${c}</div>`}
const DSAFE=['clock','weather','photo','bt'];const wOK=k=>!decoy()||DSAFE.includes(k);
function topWidgets(cls='',skip){if(decoy()&&S.wd.clock=='Off')return'';const ks=S.wOrder.filter(k=>S.wd[k]=='Top bar'&&k!=skip&&k!='clock'&&wOK(k));return`<div class="wg ${cls}" data-rid="wtop"><div class="wgv hs"><div class="wgs">${ks.map(wTop).join('')}</div></div>${S.wd.clock=='Top bar'?wTop('clock'):''}<div class="fo cw gear" data-k="w_search" data-act="usearch" title="Search">${svg('search','')}</div><div class="fo cw gear" data-k="w_settings" data-act="wopen" data-v="settings" title="Settings">${svg('gear','')}</div></div>`}
function wCard(k,st){const t=S.unit=='°F'?['52°','58°','44°']:['11°','14°','7°'];const n=NOTIFS[0];
 const np=PROF.filter(p=>!p.hidden).length;const body={bt:D.bt.length?`<div class="wbt"><div class="wsm btn_">${D.bt.length} connected${D.bt.some(x=>x.bat<=20)?' · <b class="lowt">'+D.bt.filter(x=>x.bat<=20).length+' low</b>':''}</div>${[...D.bt].sort((a,b)=>a.bat-b.bat).slice(0,2).map(x=>`<div>${svg(x.g,'')}<span>${esc(x.n)}</span><b>${x.bat}%</b><i><u class="${x.bat<=20?'low':''}" style="width:${x.bat}%"></u></i></div>`).join('')}</div>`:`<div class="wmid">Nothing connected</div><div class="wsm">Shows here when a Bluetooth device connects</div>`,profile:`<div class="wprof"><i class="pav big" style="background:${P0.c}">${P0.kind=='guest'?svg('user',''):esc(P0.n[0])}</i><div><div class="wmid">${esc(P0.n)}</div><div class="wsm">${np} profiles · OK to switch</div></div></div>`,weather:`<div class="wbig">${t[0]}</div><div class="wsm">Cloudy · H ${t[1]} L ${t[2]}</div>`,notif:`<div class="wbig">${NOTIFS.length}</div><div class="wsm">${n&&!S.hideNotif?esc(n.t+': '+n.b):'New notifications'}</div>`,
  network:`<div class="wsm">↓ ${(net.d.at(-1)/10).toFixed(1)} Mb/s · ↑ ${(net.u.at(-1)/10).toFixed(1)} Mb/s</div><svg viewBox="0 0 200 40" preserveAspectRatio="none" class="wsp" id="wsp">${spark(net.d,'var(--acc)')}${spark(net.u,'var(--tmut)')}</svg><div class="wsm">${D.sec?'Through '+esc(secName()):'Home 5G'}</div>`,
  playing:`<div class="wmid">Lo-fi Mornings</div><div class="wsm">Podcasts · 12 min left</div><div class="hpg" style="width:100%"><i style="width:62%"></i></div>`,cal:`<div class="wmid">Game night</div><div class="wsm">Today · 8:00 PM</div>`,
  system:`<div class="wmid">23% CPU · 1.2 GB</div><div class="wsm">54°C · 6 apps running</div>`,pc:`<div class="wmid">MY-PC online</div><div class="wsm">OK to wake and stream</div>`,backup:`<div class="wmid">Backed up</div><div class="wsm">2 min ago · encrypted</div>`,
  clock:`<div class="wbig">${clock()}</div><div class="wsm">${today()}</div>`,photo:`<div class="wph">${PHOTO('wpf')}</div>`,vpn:`<div class="wmid">${D.sec?esc(secName()):'Off'}</div><div class="wsm">${D.killsw?'Kill switch on':'Kill switch off'}</div>`}[k];
 return`<div class="fo wcard${k=='photo'?' ph':''}${mv&&mv.w&&S.wOrder[mv.ix]==k?' mv':''}" data-k="wc_${k}" data-act="wopen" data-foc="wc" data-v="${k}" data-w="${k}"${st?` style="${st}"`:''}><div class="wt">${svg(WID[k][1],'')}${WID[k][0]}</div>${body}</div>`}
function widgetRow(pad,st){const ks=S.wOrder.filter(k=>S.wd[k]=='Home row'&&wOK(k));if(!ks.length)return'';
 return`<section class="row" data-rid="wrow">${S.rowt?'<div class="rt">Widgets</div>':''}<div class="hs" style="${pad||''}"><div class="trk" style="gap:20px">${ks.map(k=>wCard(k,st)).join('')}</div></div></section>`}
