/* ---------- engine ---------- */
function root(){return layers.length?layers[layers.length-1].el:stage}
function keyOf(r){if(r===stage)return baseK[scr];const l=layers.find(x=>x.el===r);return l&&l.k}
function storeK(r,k){if(r===stage)baseK[scr]=k;else{const l=layers.find(x=>x.el===r);if(l)l.k=k}}
function setF(el,r=root(),inst){r.querySelectorAll('.fo.f').forEach(e=>e.classList.remove('f'));if(!el)return;el.classList.add('f');storeK(r,el.dataset.k);
 const row=el.closest('[data-rid]');if(row)rowMem[row.dataset.rid]=el.dataset.k;vis_(el,inst);const h=el.dataset.foc;if(h&&FOC[h])FOC[h](el);if(el.closest('.wgv,.hav'))setTimeout(wgArrows,380)}
function wgArrows(){document.querySelectorAll('.wgv,.hav').forEach(v=>{v.classList.toggle('ol',v.scrollLeft>2);v.classList.toggle('or',v.scrollLeft+v.clientWidth<v.scrollWidth-2)})}
function restore(r,inst=1){const k=keyOf(r);const el=(k&&r.querySelector(`[data-k="${CSS.escape(k)}"]`))||r.querySelector('.fo[data-def]')||r.querySelector('.tl.fo')||r.querySelector('.fo');setF(el,r,inst)}
function rel(el,sc){let x=0,y=0,e=el;while(e&&e!==sc){x+=e.offsetLeft;y+=e.offsetTop;e=e.offsetParent}return{x,y}}
function vis_(el,inst){const beh=inst||S.anim=='Off'||performance.now()-lastKey<150?'instant':'smooth';for(let sc=el.parentElement;sc&&sc!==tv;sc=sc.parentElement){
 if(sc.classList.contains('hs')){const p=rel(el,sc),pad=70,w=el.offsetWidth;let t=sc.scrollLeft;if(p.x-t<pad)t=p.x-pad;else if(p.x+w-t>sc.clientWidth-pad)t=p.x+w-sc.clientWidth+pad;if(t!==sc.scrollLeft)sc.scrollTo({left:Math.max(0,t),behavior:beh})}
 if(sc.classList.contains('vs')){let tgt=el.closest('.row')||el;if(!sc.contains(tgt))tgt=el;const p=rel(tgt,sc),h=tgt.offsetHeight,pad=20;let t=sc.scrollTop;if(sc.classList.contains('snap')&&tgt.classList.contains('row')){t=p.y;sc.classList.toggle('scr',t>0);if(t!==sc.scrollTop)sc.scrollTo({top:Math.max(0,t),behavior:beh});continue}if(p.y-t<pad)t=p.y-pad;else if(p.y+h-t>sc.clientHeight-pad)t=p.y+h-sc.clientHeight+pad;if(t!==sc.scrollTop)sc.scrollTo({top:Math.max(0,t),behavior:beh})}}}
function move(dir){const r=root(),c=r.querySelector('.fo.f');if(!c){restore(r);return}
 const a=c.getBoundingClientRect(),ax=a.left+a.width/2,ay=a.top+a.height/2,H=dir=='ArrowLeft'||dir=='ArrowRight',sg=dir=='ArrowRight'||dir=='ArrowDown'?1:-1;let best=null,bs=1e9;
 const scope=!H&&c.closest('.vs');const pool=[...r.querySelectorAll('.fo')];const inScope=scope?pool.filter(e=>scope.contains(e)):[];
 const pick=list=>{const cs=[];list.forEach(e=>{if(e===c||!e.offsetParent)return;const b=e.getBoundingClientRect(),bx=b.left+b.width/2,by=b.top+b.height/2;const pr=(H?bx-ax:by-ay)*sg;if(pr<=4)return;if(H&&!(b.top<a.bottom-6&&b.bottom>a.top+6))return;if(!H&&b.top<a.bottom-14&&b.bottom>a.top+14&&Math.abs(by-ay)<a.height*.5)return;
  const edge=H?0:(sg>0?b.top-a.bottom:a.top-b.bottom);cs.push({e,pr,cr:Math.abs(H?by-ay:bx-ax),edge})});if(!cs.length)return null;
  if(H){let bb=null,bsc=1e9;cs.forEach(o=>{const v=o.pr+o.cr*3;if(v<bsc){bsc=v;bb=o.e}});return bb}
  const near=Math.min(...cs.map(o=>Math.max(o.edge,-40)));const band=cs.filter(o=>Math.max(o.edge,-40)<=near+36);band.sort((x,y)=>x.cr-y.cr);return band[0].e};
 best=(inScope.length&&pick(inScope))||(scope&&sg>0&&inScope.length>1?null:pick(pool));
 if(best&&!H){const row=best.closest('[data-rid]'),cr=c.closest('[data-rid]');if(row&&row!==cr&&rowMem[row.dataset.rid]){const m=row.querySelector(`[data-k="${CSS.escape(rowMem[row.dataset.rid])}"]`);if(m)best=m}}
 if(!best&&dir=='ArrowLeft'&&!layers.length&&scr=='home'&&S.peek&&!decoy()){setPeek(true);return}
 if(best)setF(best,r)}
let peekEl=null;function setPeek(on){peek=on;stage.classList.toggle('peek',on);if(on){peekEl=stage.querySelector('.fo.f');if(peekEl)peekEl.classList.remove('f');setAB('color-mix(in srgb,var(--acc) 35%,#000)','#000',1)}else if(peekEl&&stage.contains(peekEl)){setF(peekEl,stage,1);hero(+peekEl.dataset.i,peekEl)}}
function renderBase(anim){setTimeout(wgArrows,0);stage.classList.remove('onw');const cls=`scr m-${S.mode.toLowerCase()}${anim&&S.anim!='Off'?' enter':''}`;stage.innerHTML=`<div class="${cls}">${SCR[scr]()}</div>`;restore(stage);if(scr=='home'){const f=stage.querySelector('.fo.f');if(!f||!f.dataset.i)hero(cur)}if(dprev)stage.insertAdjacentHTML('beforeend',`<div class="dpbar">${dprev.edit?'Editing the decoy home':'Previewing the decoy home'} · Back returns to your settings</div>`)}
function renderLayer(l){if(l.drawn)l.el.classList.add('re');l.el.innerHTML=LAY[l.t](l);l.drawn=1;restore(l.el)}
function renderAll(){renderBase(0);layers.forEach(renderLayer)}
function push(t,d={}){const el=document.createElement('div');el.className='layer';lay.appendChild(el);const l={t,d,el,k:null};layers.push(l);renderLayer(l);return l}
function pop(){const l=layers.pop();if(l){l.el.remove();if(l.d.onpop)l.d.onpop()}const f=root().querySelector('.fo.f');if(f){const h=f.dataset.foc;if(h&&FOC[h])FOC[h](f)}}
function clearL(){while(layers.length){const l=layers.pop();l.el.remove()}}
function go(s){if(s=='settings'){openSet();return}if(decoy()&&['notif','network','monitor','phone','who'].includes(s)){if(s=='who')ACT.decoyexit();return}if(s=='notif'){push('notif');return}if(s=='sleep'){push('saver');return}if(s=='who'){push('who');return}scr=s;renderBase(1)}
function openSet(){if(layers.some(l=>l.t=='settings'))return;push('settings',{g:null,s:null})}
function uninstall(i){const where=S.cats.filter(c=>!c.smart&&c.it.includes(i)).map(c=>[c,c.it.indexOf(i)]),pin=S.pins.indexOf(i);where.forEach(([c])=>c.it=c.it.filter(x=>x!==i));if(pin>=0)S.pins.splice(pin,1);S.hidden.push(i);renderAll();undoable((I[i].src=='android'?'Uninstalled ':'Removed ')+nm(i),()=>{where.forEach(([c,k])=>c.it.splice(k,0,i));if(pin>=0)S.pins.splice(pin,0,i);S.hidden=S.hidden.filter(x=>x!==i)})}
function dpExit(){const f=dprev.from;dprev=null;clearL();switchTo(f);openSec('Decoy mode');toast('Back to your own home')}
function back(){if(dprev&&!layers.length&&scr=='home'&&!mv){dpExit();return}if(undo&&Date.now()-undo.t<5000){const u=undo;undo=null;u.fn();renderAll();toast('Undone');return}
 if(mv){mv=null;renderBase(0);toast('Saved');return}const l=layers[layers.length-1];
 if(l){if(l.t=='settings'&&l.d.s!=null){const s=l.d.s;l.d.s=null;l.k='sec'+s;renderLayer(l);return}if(l.t=='settings'&&l.d.g!=null){const g=l.d.g;l.d.g=null;l.k='grp'+g;renderLayer(l);return}
  if(l.t=='setup'&&l.d.o&&l.d.o.pq){ACT.ob({dataset:{v:'pdeny'}});return}if(l.t=='setup'&&l.d.st>0){l.d.st--;l.k=null;renderLayer(l);return}if((l.t=='lock'&&!l.d.cancel)||l.t=='boot'||(l.t=='who'&&l.d.start)||(l.t=='setup'))return;
  if(l.t=='apppick'&&!l.d.one){const d=l.d;pop();d.cb(d.sel);return}pop();return}
 if(fBack())return;if(scr!='home'){scr='home';renderBase(1);return}
 const r=stage.querySelector('.tl.fo');if(r)setF(r,stage)}
function switchTo(id,quiet){const p=PROF.find(x=>x.id==id);if(!p)return;P0=p;S=p.S;scr='home';pCat=0;baseK={};rowMem={};mv=null;apply()}
/* ---------- focus hooks ---------- */
const WDESC={profile:'OK opens Who\'s watching? to switch profile',clock:'OK opens quick settings',notif:'OK opens your notifications',weather:'OK opens the full forecast',network:'OK opens the network monitor',playing:'OK goes back to what is playing',cal:'OK shows today\'s events',system:'OK opens the system monitor',pc:'OK wakes your PC',backup:'OK shows the last backup',photo:'OK starts the photo slideshow',vpn:'OK opens the network monitor',bt:'How many Bluetooth devices are connected, and any with a low battery. OK lists them all'};
const FOC={wc(el){const k=el.dataset.w;stage.classList.add('onw');const hk=$('#hk'),ht=$('#ht'),hd=$('#hd'),hp=$('#hp');if(hk)hk.textContent='Widget';if(ht)ht.textContent=WID[k]?WID[k][0]:'';if(hd)hd.textContent=WDESC[k]||'';if(hp)hp.style.display='none';const hb=stage.querySelector('.hbg');if(hb)hb.style.background='';const pb=$('#pbk');if(pb)pb.style.background='';setAB('color-mix(in srgb,var(--acc) 55%,#000)','color-mix(in srgb,var(--acc) 20%,#000)')},item(el){const i=+el.dataset.i;cur=i;stage.classList.remove('onw');hero(i,el)},ptab(el){const k=+el.dataset.c;if(k!==pCat){pCat=k;stage.querySelectorAll('.ptab').forEach((e,j)=>e.classList.toggle('cur',j==k));$('#prow').innerHTML=prow();const c=homeCats()[k];stage.classList.toggle('onw',!c);if(c)hero(c.it[0]);else{const p_=$('#hp');if(p_)p_.style.visibility='hidden';$('#hk').textContent='Widgets';$('#ht').textContent='Your widgets';$('#hd').textContent='Press Down to reach them. Menu on a widget moves it or changes where it sits.'}}},
 cm(el){const k=+el.dataset.c;if(k!==cmCat){cmCat=k;const keep=baseK.cats;renderBase(0);baseK.cats=keep;restore(stage)}}};
let abT=0,abV=null,lastKey=0;function setAB(a,b,now){abV=[a,b];clearTimeout(abT);const go_=()=>{[wall,stage,lay].forEach(e=>{e.style.setProperty('--a',abV[0]);e.style.setProperty('--b',abV[1])})};if(now||performance.now()-lastKey>220)requestAnimationFrame(go_);else abT=setTimeout(go_,160)}
function hero(i,el){if(i==null||!I[i])return;const it=I[i],L=look(i);{const hp_=document.getElementById('hp');if(hp_)hp_.style.visibility=''}const glow=S.accT.glow?['var(--acc)','color-mix(in srgb,var(--acc) 40%,#000)']:[L.c2,L.c1];setAB(glow[0],glow[1]);
 if(S.acc==6)tv.style.setProperty('--acc',L.c2);if(scr!='home')return;
 const ht=$('#ht');if(ht)ht.textContent=nm(i);const hk=$('#hk');if(hk){hk.textContent=it.k;$('#hd').textContent=it.d||'';const hp=$('#hp');hp.style.display=S.bars!='Off'&&it.p?'':'none';hp.firstChild.style.width=(it.p||0)+'%'}
 const hb=stage.querySelector('.hbg');if(hb)hb.style.background=L.img?`linear-gradient(90deg,#000c,#0004),url("${L.img}") center/cover`:'';
 const pb=$('#pbk');if(pb&&(!el||el.closest('#prow'))){pb.style.background=L.img?`url("${L.img}") center/cover`:'';$('#pob').textContent=it.go?'Open '+nm(i):'Open'}}
/* ---------- actions ---------- */
function launch(i,el){const it=I[i];if(it.go){if(it.go=='settings')openSet();else{clearL();go(it.go)}return}
 if(it.src=='photo'){push('photo',{src:it.img});return}
 const L=look(i),r=el?el.getBoundingClientRect():null,t=tv.getBoundingClientRect(),sc=t.width/1280;
 const sp_=document.createElement('div');sp_.className='splash oa-'+String(S.openAnim||'Grow from tile').toLowerCase().replace(/\s+/g,'-');if(S.openAnim=='None'||S.openAnim=='Android default')sp_.classList.add('oa-off');sp_.style.cssText=`background:${L.img?`url("${L.img}") center/cover`:`linear-gradient(145deg,${L.c2},${L.c1})`};--x:${r?(r.left-t.left+r.width/2)/sc:640}px;--y:${r?(r.top-t.top+r.height/2)/sc:360}px`;sp_.innerHTML=L.img?'':svg(L.g,'');tv.appendChild(sp_);
 setTimeout(()=>sp_.remove(),S.anim=='Off'?300:1200);toast(`${nm(i)} opens here through ${it.v}. Home brings you back.`)}
function addPhoto(){push('catpick',{t:'Add a photo to…',sub:'Then pick the image and move it where you want it',cb:ci=>pickImage((u,name)=>{const i=I.push({n:name||'Photo',k:'Photo',g:'image',c1:'#222',c2:'#555',d:'Your photo. OK shows it full screen.',v:'Photo viewer',src:'photo',img:u})-1;
 if(ci=='new'){S.cats.push({n:'Photos',it:[]});ci=S.cats.length-1}S.cats[ci].it.unshift(i);scr='home';mv={ci,ix:0};renderAll();toast('Placed at the front of '+S.cats[ci].n+'. Left and right to move it, OK when done.')})})}
function popNotif(n,force){if(!n||decoy()||(!force&&(S.dnd||!S.pops))){if(force&&S.dnd)toast('Do not disturb is on, so it went straight to Notifications');return}
 const p=document.createElement('div');p.className='npop';p.innerHTML=`<div class="ico" style="background:${n.c}">${svg(n.g,'')}</div><div><small>${esc(n.app)}</small><b>${S.hideNotif?'New notification':esc(n.t)}</b><span>${S.hideNotif?'Press Up, then OK on the bell':esc(n.b)}</span></div>`;tv.appendChild(p);
 setTimeout(()=>p.classList.add('out'),4200);setTimeout(()=>p.remove(),4600)}
const ACT={
open:el=>launch(+el.dataset.i,el),noop:()=>{},back:()=>back(),toast:el=>toast(el.dataset.msg),
go:el=>{clearL();go(el.dataset.go)},sbtn:el=>{const v=el.dataset.v;if(v=='settings')openSet();else go(v)},who:()=>decoy()?ACT.decoyexit():push('who'),
doc:el=>push('doc',{v:el.dataset.v}),tourgo:()=>setAct('tour'),srcqr:()=>push('srcqr'),wopen:el=>{const k=el.dataset.v;({bt:()=>push('btlist'),profile:()=>decoy()?ACT.decoyexit():push('who'),settings:()=>openSet(),notif:()=>push('notif'),weather:()=>push('weather'),network:()=>go('network'),vpn:()=>go('network'),clock:()=>push('qp'),system:()=>go('monitor'),pc:()=>toast('Wake-on-LAN sent to MY-PC'),backup:()=>toast('Backed up 2 min ago, encrypted on this TV first'),playing:()=>toast('Opens Podcasts'),cal:()=>toast('Game night, today at 8:00 PM'),photo:()=>push('saver')})[k]()},
imenu:el=>push('imenu',{i:+el.dataset.i,ci:pci(el.dataset.ci)}),
popen:()=>launch(cur,stage.querySelector(`[data-k="p${cur}"]`)),
pmenu:()=>{const c=homeCats()[pCat];push('imenu',{i:cur,ci:c?c.ci:''})},
af:el=>{aF=el.dataset.v;renderBase(0)},sort:()=>{const o=['A to Z','Recently added','Most used'];aSort=o[(o.indexOf(aSort)+1)%3];renderBase(0)},
addweb:()=>push('kb',{t:'Website address',v:'https://',cb:v=>{if(v.length>9){const i=I.push({n:v.replace(/^https?:\/\//,'').split('/')[0],k:'Web app',g:'globe',c1:'#0d3a5c',c2:'#2fa6e8',d:'A website, full screen.',v:'Web',src:'web'})-1;const w=S.cats.find(c=>/web/i.test(c.n));if(w)w.it.push(i);renderAll();toast('Added '+v)}else toast('Type an address first')}}),
sht:el=>{shTab=+el.dataset.v;renderBase(0)},file:el=>toast('Opening '+el.dataset.n+' on the TV'),
clean:()=>toast('Cleared 3 cached apps · 212 MB freed'),
proc:el=>{const i=+el.dataset.i;const k=S.bgKeep.indexOf(i);if(k<0){S.bgKeep.push(i);toast(nm(i)+' will keep running in the background')}else{S.bgKeep.splice(k,1);toast(nm(i)+' stopped')}renderBase(0)},
phset:el=>{const k=el.dataset.v;D.ph[k]=D.ph[k]?0:1;renderBase(0)},
ntab:el=>{netTab=+el.dataset.v;renderBase(0)},nsec:()=>{setSec(!D.sec);apply()},nvia:()=>{D.via=D.via=='Tor'?'My VPN':'Tor';setSec(1);apply()},ntog:el=>{const k=el.dataset.v;D[k]=D[k]?0:1;if(k!='killsw')netMsg(k);apply()},
nblock:el=>{const i=+el.dataset.i;D.netBlock[i]=!D.netBlock[i];renderBase(0);toast(nm(i)+(D.netBlock[i]?' blocked from the internet':' allowed again'))},
nset:el=>{const v=el.dataset.v;if(v.startsWith('t:'))return toast(v.slice(2));const C={ipMode:['DHCP','Static'],dns:['Private','Ad-blocking','Off'],proxy:['None','Manual','Auto (PAC)']};if(C[v]){const o=C[v];D[v]=o[(o.indexOf(D[v])+1)%o.length]}else if(v=='sec'){setSec(!D.sec)}else{D[v]=D[v]?0:1}apply()},
aset:el=>{const v=el.dataset.v;if(v=='channel')D.channel=D.channel=='Stable'?'Beta':'Stable';else D.autoUpd=D.autoUpd?0:1;renderBase(0)},
sec:el=>{const l=layers[layers.length-1];l.d.s=+el.dataset.s;l.k=null;renderLayer(l)},grp:el=>{const l=layers[layers.length-1];l.d.g=+el.dataset.g;l.k=null;renderLayer(l)},
set:el=>{const l=layers[layers.length-1],r=rowsOf(SEC[l.d.s])[+el.dataset.r];if(r.t=='act')setAct(r.a);else setChange(r,1)},
advt:()=>{S.adv=S.adv?0:1;renderAll()},secreset:()=>{const l=layers[layers.length-1],s=SEC[l.d.s];resetRows(rowsOf(s).filter(r=>canReset(r)&&shown(r)),s.n)},
ssearch:()=>push('kb',{t:'Search settings',v:'',cb:q=>{if(q.trim())push('sres',{q:q.trim()})}}),
sgo:el=>{pop();const l=layers.find(x=>x.t=='settings');l.d.s=+el.dataset.s;l.d.g=grpOf(l.d.s);const r=rowsOf(SEC[l.d.s])[+el.dataset.r];if(!S.adv&&r&&r.adv)S.adv=1;l.k='s'+el.dataset.r;renderAll()},
dpexit:()=>dpExit(),spick:el=>{const p=PROF.find(x=>x.id==el.dataset.v);if(p===P0)return toast('You are on '+p.n);const go_=()=>{stage.classList.add('swap');setTimeout(()=>{switchTo(p.id);const a=stage.querySelector(`[data-k="sa${p.id}"]`);if(a)setF(a,stage,1);stage.classList.remove('swap');toast('Switched to '+p.n)},160)};if(p.kind=='owner'&&p.lock&&D.lockOn!='Off'){push('lock',{pin:'',to:p.id,cancel:1,after:()=>go_()});return}go_()},defl:el=>{pop();D.isDef=1;toast({pick:'FluidTV is now your launcher. Home opens it.',gtv:'Home button now opens FluidTV. Turn on the ADB step to hide the stock launcher too.',adb:'Opens the guide at fluidtv.local/adb on your computer'}[el.dataset.v]);renderAll()},
 ai:el=>{const v=el.dataset.v,i=layers[layers.length-1].d.i;if(v=='open'){clearL();launch(i)}else if(v=='cache')toast('Cache cleared for '+nm(i));else if(v=='stop')toast(nm(i)+' stopped (needs the one-time ADB setup)');else if(v=='icon'){pop();push('icon',{i})}else if(v=='un'){clearL();uninstall(i)}},
 bsearch:()=>push('kb',{url:1,t:'Search '+D.br.engine+' or type an address',v:'',cb:q=>{if(q.trim())toast('Searching '+D.br.engine+' for "'+q.trim()+'"')}}),
 usearch:()=>push('kb',{t:'Search apps, settings and the web',v:'',cb:q=>{if(q.trim())push('usr',{q:q.trim()})}}),
 decoyexit:()=>{clearL();push('lock',{pin:'',to:D.defProf,cancel:1,exitDecoy:1})},
pickp:el=>{const p=PROF.find(x=>x.id==el.dataset.v);if(p.kind=='owner'&&p.lock&&D.lockOn!='Off'){push('lock',{pin:'',to:p.id,cancel:1,fromWho:1});return}clearL();switchTo(p.id);toast('Hi, '+p.n);afterLogin()},
apsel:el=>{const l=layers[layers.length-1],d=l.d;if(el.dataset.v=='off'){pop();d.cb(null);return}const i=+el.dataset.i;if(d.one){pop();d.cb(i);return}const k=d.sel.indexOf(i);d.sel=k<0?[...d.sel,i]:d.sel.filter(x=>x!==i);renderLayer(l)},
cpick:el=>{const l=layers[layers.length-1],v=el.dataset.v;pop();l.d.cb(v=='new'?'new':+v)},
wm:el=>{const l=layers[layers.length-1],k=l.d.w,v=el.dataset.v;pop();
 if(v=='open')ACT.wopen({dataset:{v:k}});else if(v=='move'){mv={w:1,ix:S.wOrder.indexOf(k)};renderBase(0);toast('Moving: left and right, OK when done')}else if(v=='top'){S.wd[k]='Top bar';apply()}else if(v=='row'){S.wd[k]='Home row';apply()}else if(v=='off'){const old=S.wd[k];S.wd[k]='Off';apply();undoable(WID[k][0]+' removed from home',()=>{S.wd[k]=old;apply()})}else openSec('Widgets')},
im:el=>{const l=layers[layers.length-1],{i,ci}=l.d,v=el.dataset.v;const C=typeof ci=='number'?S.cats[ci]:null;
 if(v=='info'){pop();push('appinfo',{i});return}if(v=='un'){pop();uninstall(i);return}if(v=='span'){const o=S.ov[i]=S.ov[i]||{},opts=['Normal','Wide','Big'];o.span=opts[(opts.indexOf(o.span||'Normal')+1)%3];if(o.span=='Normal')delete o.span;renderAll();return}
 if(v=='more'){l.d.more=1;l.k=null;renderLayer(l);return}if(v=='open'){pop();launch(i)}else if(v=='pin'){const k=S.pins.indexOf(i);k<0?S.pins.unshift(i):S.pins.splice(k,1);pop();renderBase(0);toast(k<0?nm(i)+' added to favourites':'Removed from favourites')}
 else if(v=='icon'){pop();push('icon',{i})}else if(v=='move'){pop();mv={ci,ix:listOf(ci).indexOf(i)};renderBase(0);toast('Moving: left and right to place it, OK when done')}
 else if(v=='rm'){const old=[...C.it];C.it=C.it.filter(x=>x!==i);pop();renderBase(0);undoable('Removed from '+C.n,()=>{C.it=old})}
 else if(v=='hiderow'){C.off=1;pop();renderBase(0);undoable('Hid '+C.n+'. Bring it back from Categories',()=>{C.off=0})}
 else if(v=='delrow'){S.cats.splice(ci,1);pop();renderBase(0);undoable('Removed the '+C.n+' row',()=>{S.cats.splice(ci,0,C)})}
 else if(v=='addcat'){pop();push('addcat',{i})}
 else if(v=='auto'){S.auto=i;pop();toast(nm(i)+' will open when the TV turns on')}else if(v=='keep'){pop();ACT.proc({dataset:{i}})}
 else if(v=='hide'){const k=S.hidden.indexOf(i);k<0?S.hidden.push(i):S.hidden.splice(k,1);pop();renderBase(0);if(k<0)undoable('Hidden. Find it in All apps › Hidden',()=>{S.hidden=S.hidden.filter(x=>x!==i)});else toast('Back on the home screen')}
 else if(v=='nblock'){pop();D.netBlock[i]=1;toast(nm(i)+' blocked from the internet. Undo in Network › Apps.')}else{pop();toast('Android asks to confirm the uninstall')}},
cmenu:el=>push('cmenu',{c:+el.dataset.c}),
cm:el=>{const l=layers[layers.length-1],c=l.d.c,v=el.dataset.v;pop();const cats=S.cats;
 if(v=='ren')push('kb',{t:'Rename category',v:cats[c].n,cb:t=>{if(t.trim())cats[c].n=t.trim();renderBase(0)}});
 else if(v=='up'||v=='down'){const j=c+(v=='up'?-1:1);if(j>=0&&j<cats.length){[cats[c],cats[j]]=[cats[j],cats[c]];cmCat=j;baseK.cats='c'+j;renderBase(0)}}
 else if(v=='off'){cats[c].off=!cats[c].off;renderBase(0)}else{const n=cats.splice(c,1)[0];cmCat=Math.max(0,c-1);baseK.cats='c'+cmCat;renderBase(0);undoable('Removed '+n.n,()=>{cats.splice(c,0,n)})}},
newcat:()=>push('newcat'),gocats:()=>{clearL();go('cats')},addphoto:()=>addPhoto(),
nc:el=>{const k=+el.dataset.v;pop();const T_=[null,['Recently added',[21,15,13]],['All Steam games',[0,1,2,3]],['Emulators',[4,5,6,7]],['Most played',[0,9,4,8]]][k];
 if(!T_)push('kb',{t:'Name the new category',v:'',cb:t=>{S.cats.push({n:t.trim()||'New category',it:[]});cmCat=S.cats.length-1;baseK.cats='c'+cmCat;renderBase(0);toast('Added. Fill it from Categories.')}});
 else{S.cats.push({n:T_[0],it:T_[1],smart:T_[0]});cmCat=S.cats.length-1;baseK.cats='c'+cmCat;renderBase(0);toast('Added '+T_[0])}},
picker:()=>{const c=S.cats[cmCat];push('apppick',{t:'Apps in '+c.n,sub:'Tick what belongs in this category',sel:[...c.it],sys:1,cb:v=>{c.it=v;renderBase(0)}})},
ac:el=>{const l=layers[layers.length-1],c=S.cats[+el.dataset.v],i=l.d.i,k=c.it.indexOf(i);k<0?c.it.push(i):c.it.splice(k,1);renderLayer(l);renderBase(0)},
ie:el=>{const l=layers[layers.length-1],i=l.d.i,[a,v]=el.dataset.v.split(':');const o=S.ov[i]=S.ov[i]||{};
 if(a=='ren'){push('kb',{t:'Rename '+nm(i),v:nm(i),cb:t=>{if(t.trim())o.n=t.trim();renderAll()}});return}
 if(a=='img'){pickImage(u=>{o.img=u;renderAll()});return}if(a=='clrimg'){delete o.img;renderAll();return}if(a=='lt'){push('kb',{t:'Text on the tile (leave empty for none)',v:o.lt||'',cb:t=>{if(t.trim())o.lt=t.trim();else delete o.lt;renderAll()}});return}if(a=='pack'){toast('Icon packs install like apps. Pick one and every icon can use it, or just this one.');return}
 if(a=='reset')delete S.ov[i];else if(a=='st'){o.st=v=='Default'?undefined:v;delete o.img}else if(a=='sw'){o.c1=SW[v][0];o.c2=SW[v][1];delete o.img}else if(a=='g'){o.g=v;delete o.img}else if(a=='art')o.art=v;renderAll()},
key:el=>{const l=layers[layers.length-1],v=el.dataset.v;if(v=='ok'){const d=l.d;pop();d.cb(d.v);return}if(v=='sym'){l.d.sym=!l.d.sym;renderLayer(l);return}if(v=='shift'){l.d.cap=!l.d.cap;renderLayer(l);return}if(v=='bs')l.d.v=l.d.v.slice(0,-1);else if(l.d.v.length<(l.d.max||(l.d.num?12:200)))l.d.v+=v;renderLayer(l)},
q:el=>{const v=el.dataset.v;if(v.startsWith('t:'))return toast(v.slice(2));if(v=='x:shot'){clearL();setTimeout(()=>setAct('shot'),250);return}if(v=='x:rec'){if(recOn){recStop();return}clearL();push('reccheck');return}
 if(v=='sound'||v=='sleep'){const o=v=='sound'?['TV speakers','Soundbar','Headphones']:['Off','30 min','1 hour','2 hours'],s=el.querySelector('span');s.textContent=o[(o.indexOf(s.textContent)+1)%o.length];return}
 if(v=='sec'){setSec(!D.sec);apply();return}if(v=='dnd'){S.dnd=S.dnd?0:1;apply();return}
 clearL();if(v=='lock')push('lock',{pin:'',to:P0.id});else go(v)},
dnd:()=>{S.dnd=S.dnd?0:1;apply()},
nopen:el=>{const k=+el.dataset.v,n=NOTIFS[k];NOTIFS.splice(k,1);if(n.go){clearL();go(n.go)}else renderAll();toast(n.a)},
nclear:()=>{const old=NOTIFS;NOTIFS=[];renderAll();undoable('Cleared',()=>{NOTIFS=old})},
lkkey:el=>{const l=layers[layers.length-1],d=l.d,v=el.dataset.v;if(v=='ok')return ACT.pin({dataset:{v:'OK'}},l);if(v=='sym'){d.sym=!d.sym}else if(v=='shift'){d.cap=!d.cap}else if(v=='bs'){d.pin=d.pin.slice(0,-1)}else if(d.pin.length<64){d.pin+=v}d.err=0;d.msg='';renderLayer(l)},
pin:(el,L_)=>{const l=L_||layers[layers.length-1],d=l.d,v=el.dataset.v;if(v=='⌫')d.pin=d.pin.slice(0,-1);else if(v!='OK'&&d.pin.length<(D.pinType=='PIN'?12:64))d.pin+=v;d.err=0;d.msg='';
 if(v=='OK'&&d.pin.length){if(d.pin==D.pin){if(d.after){clearL();d.after();return}clearL();switchTo(d.exitDecoy||d.fromWho?d.to:(P0.kind=='decoy'?D.defProf:P0.id));toast('Unlocked');if(d.boot)afterLogin();return}
  if(D.decoy&&d.pin==D.decoyPin){clearL();switchTo('decoy');return}d.pin='';d.err=1;d.msg='Wrong '+pwName()+', try again'}if(layers.includes(l))renderLayer(l)},
su:el=>{const l=layers[layers.length-1],v=el.dataset.v;if(v.startsWith('mode:')){S.mode=v.slice(5);apply()}
 if(v=='prof1'){PROF[1].hidden=1;PROF[2].hidden=1;D.showPicker=0}if(v=='prof3'){PROF[1].hidden=0;PROF[2].hidden=0;D.showPicker=1}
 if(v=='done'||v=='restore'){D.firstRun=0;try{localStorage.setItem('fluidtv-onboarded','1')}catch(e){}clearL();renderAll();toast(l.d.tour?'Tour finished':v=='restore'?'Restored your layout from the server':'Welcome home. Press Up for the top bar, Menu on any tile for options.');return}
 if(v=='permall'){const todo=PERMS.filter(p=>!D.ob[p[0]]);let i=0;const step=()=>{if(i>=todo.length){l.k=null;renderLayer(l);toast('All set. Everything FluidTV needs is allowed.');return}D.ob[todo[i][0]]=1;D.perm[todo[i][0]]=1;i++;l.k='o0';renderLayer(l);setTimeout(step,260)};step();return}
 if(v=='pin'){push('kb',{t:'Choose a PIN · 1 to 12 digits',v:'',num:1,max:12,cb:v=>{if(v.length>=1){D.pin=v;D.pinType='PIN'}D.lockOn='On start';D.pinKey=1;toast('PIN set. Your data is now also protected by it.');l.d.st++;renderLayer(l)}});return}
 if(v=='phone'){const pl=push('pair',{});setTimeout(()=>{if(layers.includes(pl)){pl.d.ok=1;renderLayer(pl)}},2500)}l.d.st++;l.k=null;renderLayer(l)}};
const LR={set:(el,d)=>{const l=layers[layers.length-1];const r=rowsOf(SEC[l.d.s])[+el.dataset.r];if(r.t!='act')setChange(r,d)}};
function boot(){clearL();const l=push('boot');setTimeout(()=>{if(!layers.includes(l))return;pop();startFlow()},1500)}
function startFlow(){if(D.firstRun){push('setup',{st:0});return}
 if(D.decoy&&D.startDecoy){switchTo('decoy');afterLogin();return}
 const ps=PROF.filter(p=>!p.hidden);if(D.showPicker&&ps.length>1){switchTo(D.defProf);push('who',{start:1});return}
 switchTo(D.defProf);if(D.lockOn=='On start'&&P0.lock)push('lock',{pin:'',to:P0.id,boot:1});else afterLogin()}
function afterLogin(){if(S.auto!=null)setTimeout(()=>launch(S.auto),300)}
