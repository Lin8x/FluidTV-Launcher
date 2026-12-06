/* ---------- Files: a full file manager for the FluidTV folder ---------- */
const FK={image:['image','#0d3a5c','#2fa6e8','Photo'],video:['film','#2b1650','#8c4dff','Video'],audio:['note','#4a1d0f','#f2763a','Music'],doc:['doc','#4a3a0f','#d9b42b','Document'],dir:['folder','#2a3242','#6b7891','Folder'],apk:['android','#173a2a','#36b37e','App installer'],bak:['shield','#16245e','#3f6cff','Backup']};
const fF=(n,t,mb,d,nw)=>({n,t,mb,d,nw}),fD=(n,kids,d,id)=>({n,t:'dir',kids,d:d==null?1:d,id});
const FSROOT=fD('FluidTV',[
 fD('',[fD('Beach trip 2026',[fF('IMG_0412.jpg','image',4.1,2),fF('IMG_0413.jpg','image',3.8,2),fF('IMG_0420.jpg','image',4.4,2),fF('Sunset.mp4','video',212,2)],2),fF('Game night clip.mp4','video',1200,1,1),fF('Lo-fi mix.mp3','audio',86,1,1),fD('Steam screenshots',[fF('hollow_path_01.png','image',2.2,5),fF('hollow_path_02.png','image',2.4,5)],5),fF('Recipe.pdf','doc',2.4,3),fF('Kids movie.mkv','video',3800,9),fF('NewPipe.apk','apk',11,4)],1,'fromPc'),
 fD('',[fF('Screenshot 6:42 PM.png','image',2.1,0,1),fF('Hollow Path recording.mp4','video',640,1)],1,'toPc'),
 fD('',[fF('IMG_2041.jpg','image',3.2,0,1),fF('IMG_2042.jpg','image',3.0,0),fF('Voice note.m4a','audio',1.4,2)],0,'phone'),
 fD('',[fF('Screenshot 2026-12-05.png','image',1.9,0)],0,'shots'),
 fD('',[fF('fluidtv-2026-12-05.fluidbak','bak',38,0),fF('fluidtv-2026-12-04.fluidbak','bak',37,1)],0,'backups')]);
const fm={path:[FSROOT],sel:null,clip:null,sort:'Name',view:'Grid',items:[]};
const fName=n=>n.id?D.stDir[n.id]:n.n;
const fSize=n=>n.t=='dir'?fCount(n)+' items':n.mb>=1000?(n.mb/1000).toFixed(1)+' GB':n.mb>=1?Math.round(n.mb)+' MB':Math.round(n.mb*1000)+' KB';
const fCount=n=>n.kids.length;const fBytes=n=>n.t=='dir'?n.kids.reduce((s,k)=>s+fBytes(k),0):n.mb;
const fWhen=d=>d==0?'Today':d==1?'Yesterday':d+' days ago';
const fDir=()=>fm.path[fm.path.length-1];
function fSorted(dir){const a=[...dir.kids];const by={Name:(x,y)=>fName(x).localeCompare(fName(y)),Newest:(x,y)=>x.d-y.d,Size:(x,y)=>fBytes(y)-fBytes(x),Type:(x,y)=>(x.t).localeCompare(y.t)||fName(x).localeCompare(fName(y))}[fm.sort];a.sort((x,y)=>(x.t=='dir')===(y.t=='dir')?by(x,y):x.t=='dir'?-1:1);return a}
function fThumb(n){const k=FK[n.t]||FK.doc;return`<div class="th" style="background:linear-gradient(145deg,${k[2]},${k[1]})">${svg(k[0])}${n.nw?'<em>New</em>':''}${fm.sel?`<i class="fck${fm.sel.has(n)?' on':''}">${fm.sel.has(n)?'✓':''}</i>`:''}${fm.clip&&fm.clip.op=='cut'&&fm.clip.items.includes(n)?'<i class="fcut">Moving</i>':''}</div>`}
SCR.shared=()=>{const dir=fDir(),items=fSorted(dir);fm.items=items;const crumbs=[D.stRoot,...fm.path.slice(1).map(fName)];
 const places=FSROOT.kids.map(n=>`<div class="fo srow fpl${fm.path[1]===n?' cur':''}" data-k="fp_${n.id}" data-act="fplace" data-v="${n.id}">${svg(n.id=='backups'?'shield':n.id=='phone'?'phone':n.id=='shots'?'image':'folder','')}<span>${esc(fName(n))}</span><small>${fCount(n)}</small></div>`).join('');
 const used=FSROOT.kids.reduce((s,k)=>s+fBytes(k),0)/1000;
 const tools=fm.sel?[[`${fm.sel.size} selected`,'noop',1],['Select all','fselall'],['Copy','fclip','copy'],['Move','fclip','cut'],['Delete','fdel'],['Done','fdone']]
  :fm.clip?[[`${fm.clip.op=='cut'?'Move':'Copy'} ${fm.clip.items.length} here`,'fpaste',null,1],['Cancel','fclipx']]
  :[['New folder','fnew'],['Select','fselect'],['Sort: '+fm.sort,'fsort'],['View: '+fm.view,'fview'],['Send to PC…','toast','Pick a file, then Menu › Send to PC']];
 const grid=items.length?(fm.view=='Grid'?`<div class="grid fgrid">${items.map((n,k)=>`<div class="fo file fmi${fm.sel&&fm.sel.has(n)?' sel':''}" data-k="fi${k}_${esc(fName(n))}" data-act="fopen" data-v="${k}"${k?'':' data-def="1"'}>${fThumb(n)}<div class="fn">${esc(fName(n))}</div><div class="fm">${n.t=='dir'?fSize(n):(FK[n.t]||FK.doc)[3]+' · '+fSize(n)}</div></div>`).join('')}</div>`
  :`<div class="flist">${items.map((n,k)=>`<div class="fo frow${fm.sel&&fm.sel.has(n)?' sel':''}" data-k="fi${k}_${esc(fName(n))}" data-act="fopen" data-v="${k}"${k?'':' data-def="1"'}><div class="fic" style="background:${(FK[n.t]||FK.doc)[2]}">${svg((FK[n.t]||FK.doc)[0],'')}</div>${fm.sel?`<i class="fck${fm.sel.has(n)?' on':''}">${fm.sel.has(n)?'✓':''}</i>`:''}<b>${esc(fName(n))}${n.nw?' <em>New</em>':''}</b><span>${n.t=='dir'?'Folder':(FK[n.t]||FK.doc)[3]}</span><span>${fSize(n)}</span><span>${fWhen(n.d)}</span></div>`).join('')}</div>`)
  :`<div class="fempty">${svg('folder','')}<b>This folder is empty</b><span>${fm.clip?'Press Up, then OK on '+(fm.clip.op=='cut'?'Move':'Copy')+' here.':'Send files from your PC or phone, or make a new folder.'}</span></div>`;
 return`<div class="hdr"><h2>Files</h2><p class="crumb">${crumbs.map((c,k)=>`<span${k==crumbs.length-1?' class="last"':''}>${esc(c)}</span>`).join('<i>›</i>')}</p></div><div class="stat">${topWidgets()}</div>
 <div class="fside"><div class="fo srow fpl${fm.path.length==1?' cur':''}" data-k="fp_root" data-act="fplace" data-v="">${svg('home','')}<span>All files</span></div>${places}<div class="fo srow fpl" data-k="fp_usb" data-act="toast" data-msg="Plug in a USB drive and it shows up here">${svg('box','')}<span>USB drive</span><small>none</small></div>
 <div class="fsto"><span>${used.toFixed(1)} GB used · 9.6 GB free</span><div class="bar"><i style="width:${Math.min(95,used/14*100)}%"></i></div><span>${D.share=='Off'?'Sync is off':'Synced with MY-PC · up to date'}</span></div></div>
 <div class="ftool" data-rid="ftool">${tools.map(([t,a,v,hi],k)=>`<div class="fo chip${hi?' hi':''}${a=='noop'&&v===1?' stat_':''}" data-k="ft${k}_${a}" data-act="${a}"${!items.length&&k==0?' data-def="1"':''}${v&&v!==1?` data-v="${v}" data-msg="${esc(String(v))}"`:''}>${esc(t)}</div>`).join('')}</div>
 <div class="vs fmain">${grid}<div style="height:120px"></div></div>
 <div class="hint"><span><b>OK</b> ${fm.sel?'select':'open'}</span><span><b>Menu</b> copy, move, rename, delete</span><span><b>Back</b> ${fm.sel?'stop selecting':fm.path.length>1?'up a folder':'home'}</span></div>`};
if(!G.home)G.home=P+'"M14 58L60 18l46 40M28 48v56h64V48" fill="none" stroke="currentColor" stroke-width="10" stroke-linejoin="round" stroke-linecap="round"/>';
function fR(){renderBase(0)}
function fUniq(dir,name){let n=name,i=2;const has=x=>dir.kids.some(k=>fName(k)==x);if(!has(n))return n;const m=name.match(/^(.*?)(\.[^.]+)?$/);while(has(n=`${m[1]} (${i})${m[2]||''}`))i++;return n}
const fClone=n=>n.t=='dir'?{...n,id:undefined,n:fName(n),kids:n.kids.map(fClone)}:{...n,nw:0};
const fInside=(a,b)=>a===b||(a.t=='dir'&&a.kids.some(k=>fInside(k,b)));
const fParent=(n,d=FSROOT)=>d.kids.includes(n)?d:d.kids.filter(k=>k.t=='dir').map(k=>fParent(n,k)).find(Boolean);
Object.assign(ACT,{
 fplace:el=>{const id=el.dataset.v;fm.path=id?[FSROOT,FSROOT.kids.find(k=>k.id==id)]:[FSROOT];fm.sel=null;fR()},
 fopen:el=>{const n=fm.items[+el.dataset.v];if(!n)return;if(fm.sel){fm.sel.has(n)?fm.sel.delete(n):fm.sel.add(n);fR();return}
  if(n.t=='dir'){fm.path.push(n);n.nw=0;fR();const f=stage.querySelector('.fmi,.frow');if(f)setF(f,stage,1);return}n.nw=0;
  toast('Opening '+fName(n)+({image:' in Photos',video:' in Video Player',audio:' in Podcasts',doc:' in the PDF viewer',apk:'. Android will ask before installing it',bak:'. Restore it from Settings › Backup'}[n.t]||''))},
 fselect:()=>{fm.sel=new Set();fR();toast('OK ticks files. Then choose Copy, Move or Delete')},fselall:()=>{fm.items.forEach(n=>fm.sel.add(n));fR()},fdone:()=>{fm.sel=null;fR()},
 fclip:el=>{const items=fm.sel?[...fm.sel]:[];if(!items.length)return toast('Tick some files first');fm.clip={op:el.dataset.v,items,from:fDir()};fm.sel=null;fR();toast('Open the folder you want, then choose '+(el.dataset.v=='cut'?'Move':'Copy')+' here')},
 fclipx:()=>{fm.clip=null;fR()},
 fpaste:()=>{const c=fm.clip,dir=fDir();if(dir===FSROOT)return toast('Pick a folder first, like '+D.stDir.fromPc);if(c.items.some(n=>fInside(n,dir)))return toast('A folder cannot go inside itself');
  if(c.op=='cut'&&c.from===dir){fm.clip=null;fR();return toast('Already here')}
  const added=c.items.map(n=>{const x=c.op=='cut'?n:fClone(n);if(c.op=='cut'){c.from.kids=c.from.kids.filter(k=>k!==n);if(n.id){x.n=fName(n);delete x.id}}x.n=fUniq(dir,fName(x));dir.kids.push(x);return x});
  const from=c.from,op=c.op;fm.clip=null;fR();undoable((op=='cut'?'Moved ':'Copied ')+added.length+(added.length==1?' item':' items'),()=>{dir.kids=dir.kids.filter(k=>!added.includes(k));if(op=='cut')from.kids.push(...added)})},
 fdel:()=>{const items=fm.sel?[...fm.sel]:[];if(!items.length)return toast('Tick some files first');fDelete(items)},
 fnew:()=>push('kb',{t:'New folder name',v:'',cb:v=>{const dir=fDir();if(dir===FSROOT)return toast('Open a folder first');const n=fD(fUniq(dir,v.trim()||'New folder'),[],0);dir.kids.push(n);fR();toast('Made '+n.n)}}),
 fsort:()=>{const o=['Name','Newest','Size','Type'];fm.sort=o[(o.indexOf(fm.sort)+1)%o.length];fR()},
 fview:()=>{fm.view=fm.view=='Grid'?'List':'Grid';fR()},
 fm:el=>{const l=layers[layers.length-1],n=l.d.n,v=el.dataset.v;pop();
  if(v=='open'){const k=fm.items.indexOf(n);ACT.fopen({dataset:{v:k}})}else if(v=='sel'){fm.sel=new Set([n]);fR()}
  else if(v=='copy'||v=='cut'){fm.clip={op:v,items:[n],from:fDir()};fR();toast('Open the folder you want, then choose '+(v=='cut'?'Move':'Copy')+' here')}
  else if(v=='ren'){push('kb',{t:'Rename',v:fName(n),cb:t=>{t=t.trim();if(!t)return;if(n.id)D.stDir[n.id]=t;else n.n=fUniq(fDir(),t);fR();toast('Renamed to '+t)}})}
  else if(v=='pc')toast('Sending '+fName(n)+' to MY-PC › '+D.stDir.toPc);else if(v=='phone')toast('Sent '+fName(n)+' to Your phone');
  else if(v=='info')push('finfo',{n});else if(v=='del')fDelete([n])}});
function fDelete(items){const dir=fDir();if(items.some(n=>n.id))return toast('Main folders can be renamed but not deleted');const old=[...dir.kids];dir.kids=dir.kids.filter(k=>!items.includes(k));fm.sel=null;fR();
 undoable('Deleted '+(items.length==1?fName(items[0]):items.length+' items'),()=>{dir.kids=old})}
LAY.fmenu=l=>{const n=l.d.n;const o=[['Open','open'],['Select','sel'],['Copy','copy'],['Move','cut'],['Rename','ren'],['Send to PC','pc'],['Send to phone','phone'],['Details','info'],...(n.id?[]:[['Delete','del']])];
 return`<div class="scrim" data-act="back"></div><div class="card"><h3>${esc(fName(n))}</h3><p class="sub">${n.t=='dir'?'Folder · '+fSize(n):(FK[n.t]||FK.doc)[3]+' · '+fSize(n)}</p>${o.map(([t,a],j)=>`<div class="fo srow${a=='del'?' danger':''}" data-k="fmn${j}" data-act="fm" data-v="${a}"${j?'':' data-def="1"'}>${t}</div>`).join('')}</div>`};
LAY.finfo=l=>{const n=l.d.n,path=[D.stRoot,...fm.path.slice(1).map(fName),fName(n)].join('/');
 return`<div class="scrim" data-act="back"></div><div class="card"><h3>Details</h3><p class="sub">${esc(fName(n))}</p>${[['Kind',n.t=='dir'?'Folder':(FK[n.t]||FK.doc)[3]],['Size',n.t=='dir'?fSize(n)+' · '+(fBytes(n)>=1000?(fBytes(n)/1000).toFixed(1)+' GB':Math.round(fBytes(n))+' MB'):fSize(n)],['Changed',fWhen(n.d)],['Where',path],['Synced','With MY-PC'+(D.share=='Off'?' (sync is off)':'')]].map(([a,b])=>`<div class="srow"><span>${a}</span><span class="sv" style="max-width:300px;text-align:right;overflow-wrap:anywhere">${esc(b)}</span></div>`).join('')}<div class="fo btn" data-k="fiok" data-act="back" data-def="1" style="margin:12px 16px 0;display:inline-flex">Done</div></div>`};
function fBack(){if(scr!='shared')return false;if(fm.sel){fm.sel=null;fR();return true}if(fm.clip&&fm.path.length==1){fm.clip=null;fR();return true}if(fm.path.length>1){const was=fm.path.pop();fR();const k=fm.items.indexOf(was);const f=stage.querySelector(`[data-act="fopen"][data-v="${k}"]`);if(f)setF(f,stage,1);return true}return false}
/* ---------- permissions, screen recording ---------- */
const PERMS=[['home','Accessibility','Makes the Home button open FluidTV, and the Hold Menu shortcut for screenshots.'],['usage','Usage access','Continue row, recently used apps and data used per app.'],['notif','Notification access','Shows your apps\' notifications on the home screen.'],['overlay','Display over other apps','Notification pop-ups and the panic shortcut while another app is open.'],['files','Photos, videos and files','The Files app, photo frame and your own wallpapers.'],['bt','Nearby devices','Bluetooth devices and their battery in the Bluetooth widget.'],['install','Install unknown apps','Installs FluidTV updates and .apk files you open in Files. Android still asks every time.'],['vpn','VPN','Secure connection through Tor or your own VPN. Only asked when you turn it on.']];
let recOn=0,recT0=0,recIv=null;const recTime=()=>{const s=Math.floor((Date.now()-recT0)/1000);return Math.floor(s/60)+':'+String(s%60).padStart(2,'0')};
function recStart(){recOn=1;recT0=Date.now();let el=document.getElementById('recind');if(!el){el=document.createElement('div');el.id='recind';el.className='recind';tv.appendChild(el)}const t=()=>{el.innerHTML=`<i></i>REC ${recTime()}`};t();recIv=setInterval(t,1000);renderAll();toast('Recording. Stop it from the quick panel or Settings › Screenshots and recording')}
function recStop(){const dur=recTime();recOn=0;clearInterval(recIv);const el=document.getElementById('recind');if(el)el.remove();const dir=FSROOT.kids.find(k=>k.id=='shots');const n='Recording '+clock().replace(/\s/g,'')+'.mp4';dir.kids.unshift(fF(n,'video',48,0,1));renderAll();toast('Saved '+n+' ('+dur+') to Files › '+D.stDir.shots)}
LAY.reccheck=()=>`<div class="scrim" data-act="back"></div><div class="card"><h3>Start recording?</h3><p class="sub">This is Android's own question. FluidTV will capture everything on the screen${D.recAudio=='TV sound'?' and the TV sound':''}, in ${D.recQ}. Paid streams show as black.</p><div class="fo srow" data-k="rc0" data-act="recgo" data-def="1">Start now</div><div class="fo srow" data-k="rc1" data-act="back">Cancel</div></div>`;
Object.assign(ACT,{recgo:()=>{clearL();if(D.recCount){let n=3;const tick=()=>{if(n==0){recStart();return}toast('Recording in '+n);n--;setTimeout(tick,700)};tick()}else recStart()}});
/* ---------- Bluetooth list ---------- */
LAY.btlist=()=>{const L=[...D.bt].sort((a,b)=>a.bat-b.bat);return`<div class="scrim" data-act="back"></div><div class="side"><h3>Bluetooth</h3><p class="sub">${L.length} connected · lowest battery first</p><div class="svs vs">${L.map((x,k)=>`<div class="fo btrow" data-k="bt${k}" data-act="toast" data-msg="${esc(x.n)} · ${x.kind} · ${x.bat}% battery"${k?'':' data-def="1"'}><div class="ico">${svg(x.g,'')}</div><div><b>${esc(x.n)}</b><small>${x.kind}${x.bat<=20?' · charge soon':''}</small><i><u class="${x.bat<=20?'low':''}" style="width:${x.bat}%"></u></i></div><span class="${x.bat<=20?'lowt':''}">${x.bat}%</span></div>`).join('')}
 <div class="fo srow" data-k="btadd" data-act="toast" data-msg="Opening Android Settings › Bluetooth. Home brings you back.">${svg('bt','')} Pair a new device</div><div class="fo srow" data-k="btnet" data-act="btnet">See them in Network › Devices</div><div class="fo srow" data-k="btset" data-act="opensec" data-v="Widgets">Widget settings</div><div style="height:60px"></div></div></div>`};
Object.assign(ACT,{btnet:()=>{netTab=2;clearL();go('network');const r=stage.querySelector('[data-k="nd0"]');if(r)setF(r,stage,1)}});
/* ---------- generic choice card ---------- */
LAY.choice=l=>{const d=l.d;return`<div class="scrim" data-act="back"></div><div class="card" style="width:560px"><h3>${esc(d.t)}</h3><p class="sub">${esc(d.sub||'')}</p><div class="chs">${d.opts.map(([v,desc,g],k)=>`<div class="fo cho${v==d.cur?' cur':''}" data-k="ch${k}" data-act="chpick" data-v="${esc(v)}"${v==d.cur?' data-def="1"':''}>${g?svg(g,''):''}<div><b>${esc(v)}${v==d.cur?' <em>Current</em>':''}</b><span>${esc(desc)}</span></div></div>`).join('')}</div></div>`};
Object.assign(ACT,{chpick:el=>{const l=layers[layers.length-1],cb=l.d.cb;pop();cb(el.dataset.v)}});
Object.assign(ACT,{opensec:el=>{clearL();openSec(el.dataset.v)}});
/* ---------- backup places ---------- */
const BKG={'Fluid server':'shield',SFTP:'key',FTP:'updown',FTPS:'updown',WebDAV:'globe','SMB (Windows share)':'grid','S3-compatible':'cloud',Nextcloud:'globe','Google Drive':'cloud','USB drive':'box','Folder on this TV':'folder'};
const BKC={'Fluid server':'Your server','USB drive':'On this TV','Folder on this TV':'On this TV','S3-compatible':'Cloud','Google Drive':'Cloud',Nextcloud:'Cloud'};
const bkCat=b=>BKC[b.type]||'Network';
const bkNet=b=>PORTS[b.type]!=null;
const bkWhere=b=>b.type=='USB drive'||b.type=='Folder on this TV'?b.folder:b.type=='Google Drive'?(b.user||'Not signed in')+' · '+b.folder:(b.host||'No address yet')+(bkNet(b)&&b.port!=PORTS[b.type]?':'+b.port:'');
function bkNow(){const on=D.bks.filter(b=>b.on);if(!on.length)return toast('Turn on at least one backup place first');on.forEach(b=>{if(b.st!='fail'){b.last='Just now';b.st='ok'}});renderAll();const bad=on.filter(b=>b.st=='fail');toast('fluidtv backup (1.8 MB, encrypted) sent to '+(on.length-bad.length)+' of '+on.length+' places'+(bad.length?'. '+bad[0].name+' failed: check its settings':''))}
const BKF=['All','On','Off','Failing','Your server','Network','Cloud','On this TV'];
LAY.bkplaces=l=>{const f=l.d.f,L=D.bks.map((b,i)=>[b,i]).filter(([b])=>f=='All'||(f=='On'&&b.on)||(f=='Off'&&!b.on)||(f=='Failing'&&b.on&&b.st=='fail')||bkCat(b)==f);
 const on=D.bks.filter(b=>b.on).length,bad=D.bks.filter(b=>b.on&&b.st=='fail').length;
 return`<div class="bkp"><div class="bkh"><div><h2>Backup places</h2><p>${D.bks.length} places · ${on} on${bad?` · <b class="lowt">${bad} failing</b>`:''} · every backup goes to all that are on</p></div><div class="sp"></div><div class="fo chip hi" data-k="bka" data-act="bkadd">＋ Add a place</div><div class="fo chip" data-k="bkn" data-act="bknow2">Back up now</div><div class="fo chip" data-k="bkx" data-act="back">Done</div></div>
 <div class="bkf" data-rid="bkf">${BKF.map((x,k)=>{const n=x=='All'?D.bks.length:D.bks.filter(b=>(x=='On'&&b.on)||(x=='Off'&&!b.on)||(x=='Failing'&&b.on&&b.st=='fail')||bkCat(b)==x).length;return n||x=='All'?`<div class="fo chip${x==f?' cur':''}" data-k="bkf${k}" data-act="bkfilt" data-v="${x}">${x} <small>${n}</small></div>`:''}).join('')}<div class="fo chip ghost" data-k="bkdemo" data-act="bkdemo">Mockup: add 40 sample places</div></div>
 <div class="vs bkg"><div class="bkgrid">${L.map(([b,i],k)=>`<div class="fo bkc${b.on?'':' off'}${b.on&&b.st=='fail'?' bad':''}" data-k="bkc${i}" data-act="bkopen" data-v="${i}"${k?'':' data-def="1"'}><div class="ico">${svg(BKG[b.type]||'box','')}</div><div class="bkt"><b>${esc(b.name)}</b><span>${esc(b.type)} · ${esc(bkWhere(b))}</span><em>${b.on?(b.st=='fail'?'⚠ '+esc(b.last):'✓ '+esc(b.last)):'Off'}</em></div><i class="tg${b.on?' on':''}"></i></div>`).join('')||'<p class="sub">Nothing here with this filter.</p>'}</div><div style="height:80px"></div></div>
 <div class="hint"><span><b>OK</b> edit</span><span><b>Menu</b> on/off, back up, test, copy, remove</span><span><b>Back</b> done</span></div></div>`};
LAY.bkadd=()=>`<div class="scrim" data-act="back"></div><div class="card" style="width:860px"><h3>Add a backup place</h3><p class="sub">Pick what kind. You can add as many of each as you like.</p><div class="bkty">${Object.keys(PORTS).map((t,k)=>`<div class="fo bkn" data-k="bt${k}" data-act="bknew" data-v="${esc(t)}"${k?'':' data-def="1"'}>${svg(BKG[t]||'box','')}<b>${esc(t)}</b><span>${{'Fluid server':'Your own FluidTV server','Folder on this TV':'A folder in Files','USB drive':'A plugged-in drive','Google Drive':'Sign in with Google',Nextcloud:'Your own cloud','S3-compatible':'B2, Wasabi, MinIO, AWS'}[t]||(PORTS[t]?'Port '+PORTS[t]:'')}</span></div>`).join('')}</div></div>`;
LAY.bkedit=l=>{const b=D.bks[l.d.i];if(!b)return'';const net=bkNet(b);const row=(k,t,v,a,h)=>`<div class="fo srow" data-k="be_${k}" data-act="bke" data-v="${a}"><span>${t}${h?`<small>${h}</small>`:''}</span><span class="sv">${esc(v)}</span></div>`;
 return`<div class="scrim" data-act="back"></div><div class="side"><h3>${esc(b.name)}</h3><p class="sub">${esc(b.type)} · ${b.on?(b.st=='fail'?'last try failed':'last backup '+esc(b.last)):'off'}</p><div class="svs vs">
 <div class="fo srow" data-k="be_on" data-act="bke" data-v="on" data-def="1"><span>Use this place</span><span class="tg${b.on?' on':''}"></span></div>
 ${row('name','Name',b.name,'f:name')}${row('type','Kind',b.type,'type','OK changes it')}
 ${b.type=='Google Drive'?row('acct','Google account',b.user||'Sign in','gsign'):''}
 ${net?row('host','Address',b.host||'Not set','f:host')+row('port','Port',b.port+(b.port==PORTS[b.type]?' (default)':' (custom)'),'f:port')+(b.type=='Fluid server'?'':row('user','Username',b.user||'Not set','f:user')+row('auth','Sign in with',b.auth||'Password','auth')+row('pass',b.auth=='SSH key'?'SSH key':b.auth=='App token'?'Token':'Password',b.pass?'Saved':'Not set','f:pass')):''}
 ${b.type=='Fluid server'?'':row('folder','Folder',b.folder||'/','f:folder')}
 <div class="grp">Actions</div>${row('test','Test connection','','test')}${row('now','Back up here now','','now')}${row('dup','Make a copy of this place','','dup')}
 <div class="fo srow danger" data-k="be_rm" data-act="bke" data-v="rm"><span>Remove this place</span></div><div style="height:60px"></div></div></div>`};
LAY.bkmenu=l=>{const b=D.bks[l.d.i];return`<div class="scrim" data-act="back"></div><div class="card"><h3>${esc(b.name)}</h3><p class="sub">${esc(b.type)}</p>${[[b.on?'Turn off':'Turn on','on'],['Back up here now','now'],['Test connection','test'],['Edit','edit'],['Make a copy','dup'],['Remove','rm']].map(([t,a],j)=>`<div class="fo srow${a=='rm'?' danger':''}" data-k="bm${j}" data-act="bkm" data-v="${a}"${j?'':' data-def="1"'}>${t}</div>`).join('')}</div>`};
function bkDo(i,a,l){const b=D.bks[i];
 if(a=='on'){b.on=b.on?0:1;if(b.on&&b.st=='off')b.st='ok';toast(b.name+(b.on?' is on':' is off'))}
 else if(a=='test'){if(b.st=='fail'){toast(b.name+': could not sign in. Check the token or password')}else toast(b.name+': connected'+(bkNet(b)?' to '+b.host+':'+b.port:'')+', folder is writable')}
 else if(a=='now'){if(b.st=='fail')return toast(b.name+': backup failed. Test the connection to see why');b.last='Just now';b.st='ok';toast('Backed up to '+b.name)}
 else if(a=='dup'){const c={...b,name:b.name+' copy',last:'Never',st:b.on?'ok':'off'};D.bks.splice(i+1,0,c);toast('Made '+c.name)}
 else if(a=='rm'){const old=[...D.bks];D.bks.splice(i,1);if(l&&l.t=='bkedit')pop();undoable('Removed '+b.name,()=>{D.bks=old})}
 else if(a=='edit'){push('bkedit',{i});return}
 layers.forEach(x=>renderLayer(x))}
Object.assign(ACT,{
 bkfilt:el=>{const l=layers.find(x=>x.t=='bkplaces');l.d.f=el.dataset.v;renderLayer(l)},
 bkopen:el=>push('bkedit',{i:+el.dataset.v}),
 bknow2:()=>{bkNow();layers.forEach(x=>renderLayer(x))},
 bkadd:()=>push('bkadd'),
 bknew:el=>{const t=el.dataset.v;pop();D.bks.push({type:t,name:t=='Fluid server'?'FluidTV server '+(D.bks.filter(b=>b.type==t).length+1):t=='USB drive'?'USB drive':t=='Folder on this TV'?'Folder in Files':'New '+t,host:'',port:PORTS[t],user:'',auth:t=='Google Drive'?'Google':'Password',pass:'',folder:t=='Folder on this TV'?D.stRoot+'/'+D.stDir.backups:'/FluidTV',on:1,last:'Never',st:'ok'});
  if(!layers.find(x=>x.t=='bkplaces'))push('bkplaces',{f:'All'});else layers.forEach(x=>renderLayer(x));push('bkedit',{i:D.bks.length-1});toast('Added. Fill in the details, then Test connection')},
 bkdemo:()=>{const T=Object.keys(PORTS),N=['Office NAS','Mum\'s house','Work share','Old laptop','Cloud box','Garage Pi','Offsite','Backup disk'];for(let k=0;k<40;k++){const t=T[k%T.length];D.bks.push({type:t,name:N[k%N.length]+' '+(k+1),host:bkNet({type:t})?'host'+(k+1)+'.local':'',port:PORTS[t],user:'me',auth:'Password',pass:'x',folder:'/FluidTV',on:k%3?1:0,last:k%3?(k%7?'Today':'Failed 3 h ago'):'Never',st:k%3?(k%7?'ok':'fail'):'off'})}layers.forEach(x=>renderLayer(x));toast('Added 40 sample places to try the list')},
 bkm:el=>{const l=layers[layers.length-1],i=l.d.i;pop();bkDo(i,el.dataset.v)},
 bke:el=>{const l=layers[layers.length-1],i=l.d.i,b=D.bks[i],v=el.dataset.v;
  if(v.startsWith('f:')){const f=v.slice(2);push('kb',{t:{name:'Name',host:'Address (like nas.local or 192.168.1.20)',port:'Port',user:'Username',pass:b.auth=='SSH key'?'SSH key name':b.auth=='App token'?'Token':'Password',folder:'Folder'}[f],v:f=='pass'?'':String(b[f]??''),num:f=='port',mask:f=='pass',url:f=='host',cb:x=>{x=x.trim();if(f=='port')b.port=+x||PORTS[b.type];else if(x||f!='name')b[f]=x;layers.forEach(y=>renderLayer(y))}});return}
  if(v=='type'){const T=Object.keys(PORTS);b.type=T[(T.indexOf(b.type)+1)%T.length];b.port=PORTS[b.type];layers.forEach(y=>renderLayer(y));return}
  if(v=='auth'){const A_=['Password','SSH key','App token'];b.auth=A_[(A_.indexOf(b.auth)+1)%A_.length];renderLayer(l);return}
  if(v=='gsign'){b.user='you@gmail.com';toast('Signed in. FluidTV can only see its own folder in your Drive');renderLayer(l);return}
  bkDo(i,v,l)}});
