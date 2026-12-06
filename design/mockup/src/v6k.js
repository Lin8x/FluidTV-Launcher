/* ---------- v7.2: keep several TVs in sync ---------- */
const SYNC0={tvs:[{id:'a1',n:'Living room',m:'onn 4K Pro',me:1,st:'ok',last:'Just now',v:'7.2',own:['Network','Display and sound']},{id:'b2',n:'Bedroom',m:'onn 4K',st:'ok',last:'2 min ago',v:'7.2',own:['Network','Display and sound','Starts in Kids']},{id:'c3',n:'Kids room',m:'Chromecast with Google TV',st:'off',last:'3 days ago',v:'7.1',pend:14,own:['Network','Display and sound']},{id:'d4',n:'Kitchen',m:'onn 4K',st:'conf',last:'10 min ago',v:'7.2',own:['Network','Display and sound']}],
 syncMode:'Everything',syncConf:'Newest change wins',syncVia:'Server, then backup places',syncLocal:1,
 syncWhat:{'Profiles, PINs and locks':1,'Apps, favourites and order':1,'Layout and look':1,'Widgets':1,'Wallpapers':1,'Continue watching':1,'Other settings':1}};Object.assign(D,CLONE(SYNC0));Object.assign(INIT_D,CLONE(SYNC0));
const SYNCH=[['Bedroom','Moved YouTube to the front of Favourites','2 min ago'],['Living room','Changed the look to Neon','15 min ago'],['Kitchen','Hid Pocket Racer for Kids','10 min ago',1],['Living room','Hid Pocket Racer for Kids','9 min ago',1],['Bedroom','Added the Weather widget','1 h ago'],['Kids room','Changed the Kids PIN','3 days ago']];
const tvSt=t=>t.st=='ok'?'✓ In sync · '+t.last:t.st=='off'?'Offline · '+t.last+(t.pend?' · '+t.pend+' waiting':''):'⚠ Check 1 change';
SEC.push({n:'TVs and sync',g:'remote',s:()=>D.syncMode=='Off'?'Off':D.tvs.length+' TVs · '+D.syncMode.toLowerCase(),r:()=>{const conf=D.tvs.filter(t=>t.st=='conf').length;return[
 N('All your TVs share one sync group. When you change something on one TV, the others get it within seconds through your server, or within a few minutes through a backup place. Everything is end-to-end encrypted with a key only your TVs have.'),
 A('Your TVs','tvs',{v:()=>D.tvs.length+' TVs'+(conf?' · '+conf+' to check':''),h:'See each TV, when it last synced, and what it keeps for itself.'}),
 A('Add another TV','tvadd',{h:'Shows a code. Scan it on the new TV during setup and it copies everything from here.'}),
 A('How sync works','synchow'),
 H('What to sync'),
 Y('D.syncMode','Keep in sync',['Everything','Choose what','Off'],{h:'Everything: every TV looks and works the same. Choose what: pick below.'}),
 ...Object.keys(D.syncWhat).map(k=>({t:'tg',k:'D.syncWhat.'+k,l:k,when:()=>D.syncMode=='Choose what'})),
 T('D.syncLocal','Each TV keeps its own network, display and sound',{h:'Never synced: Wi-Fi and VPN, picture and sound, Home button method, Bluetooth pairings and storage folders. You can mark more on each TV.',when:()=>D.syncMode!='Off'}),
 H('When two TVs change the same thing'),
 Y('D.syncConf','Pick',['Newest change wins','Ask me','This TV wins'],{h:'Changes to different things always merge. This only matters when two TVs change the same thing before they sync. The other version stays in Sync history, so you can undo it.'}),
 H('How changes travel'),
 Y('D.syncVia','Sync through',['Server, then backup places','Server only','Backup places only'],{h:'Your server passes changes on in about a second. A backup place such as a NAS or Google Drive works too: each TV checks it every 2 minutes.'}),
 A('Sync history','synchist',{v:()=>SYNCH.length+' recent'}),
 A('Sync now','syncnow')]}});
GROUPS.find(g=>g.n=='System').secs.splice(GROUPS.find(g=>g.n=='System').secs.indexOf('Backup and server')+1,0,'TVs and sync');
LAY.tvs=l=>{const conf=D.tvs.filter(t=>t.st=='conf').length,off=D.tvs.filter(t=>t.st=='off').length;return`<div class="bkp"><div class="bkh"><div><h2>Your TVs</h2><p>${D.tvs.length} TVs in sync · ${D.syncMode=='Off'?'sync is off':D.syncMode=='Everything'?'everything is shared':'some things are shared'}${off?' · '+off+' offline':''}${conf?` · <b class="lowt">${conf} to check</b>`:''}</p></div><div class="sp"></div><div class="fo chip hi" data-k="tva" data-act="tvadd">＋ Add a TV</div><div class="fo chip" data-k="tvn" data-act="syncnow">Sync now</div><div class="fo chip" data-k="tvx" data-act="back">Done</div></div>
 <div class="bkf"><div class="fo chip ghost" data-k="tvdemo" data-act="tvdemo">Mockup: add 6 sample TVs</div></div>
 <div class="vs bkg"><div class="bkgrid">${D.tvs.map((t,i)=>`<div class="fo bkc tvc${t.st=='off'?' off':''}${t.st=='conf'?' bad':''}" data-k="tv${i}" data-act="tvopen" data-v="${i}"${i?'':' data-def="1"'}><div class="ico">${svg('remote','')}</div><div class="bkt"><b>${esc(t.n)}${t.me?' <small class="me">This TV</small>':''}</b><span>${esc(t.m)} · FluidTV ${t.v}</span><em>${tvSt(t)}</em></div><i class="sd ${t.st}"></i></div>`).join('')}</div><div style="height:80px"></div></div>
 <div class="hint"><span><b>OK</b> details</span><span><b>Back</b> done</span></div></div>`};
LAY.tvinfo=l=>{const t=D.tvs[l.d.i];if(!t)return'';const row=(k,a,tx,v,h,dng)=>`<div class="fo srow${dng?' danger':''}" data-k="ti_${k}" data-act="tvact" data-v="${a}"><span>${tx}${h?`<small>${h}</small>`:''}</span>${v!=null?`<span class="sv">${esc(v)}</span>`:''}</div>`;
 return`<div class="scrim" data-act="back"></div><div class="side"><h3>${esc(t.n)}</h3><p class="sub">${esc(t.m)} · ${tvSt(t)}</p><div class="svs vs">
 ${t.st=='conf'?`<div class="tvconf"><b>Two TVs changed the same thing</b><span>Kitchen and Living room both hid Pocket Racer for Kids, with different time limits. ${D.syncConf=='Ask me'?'Pick one:':'The newest one (Living room, 1 h a day) is in use.'}</span></div>`+row('ka','keepa','Keep Living room\'s: 1 h a day','',null)+row('kb','keepb','Use Kitchen\'s: 30 min a day','',null):''}
 ${t.st=='off'?`<div class="tvconf off"><b>Offline</b><span>${t.pend} changes are waiting. It catches up by itself the next time it is on, and nothing is lost.</span></div>`:''}
 <div class="grp">Only on this TV</div><p class="sub" style="position:static;margin:0 0 8px">These stay on ${esc(t.n)} and are never sent to your other TVs.</p>
 ${t.own.map((x,k)=>`<div class="fo srow" data-k="to${k}" data-act="tvown" data-v="${k}"${k?'':' data-def="1"'}><span>${esc(x)}</span><span class="sv">Remove</span></div>`).join('')}
 ${row('addown','addown','＋ Keep something else only on this TV','',null)}
 <div class="grp">Actions</div>
 ${row('rn','rename','Name',t.n)}
 ${row('sn','sync','Sync now','',null)}
 ${row('cp','copyall','Make all TVs match this one','','Copies this TV\'s setup to every other TV. Their own things above stay.')}
 ${t.me?'':row('cf','copyfrom','Make this TV match '+esc(t.n),'',null)}
 ${t.me?'':row('rm','remove','Remove from your TVs','','It stops syncing right away and gets a new key, so it cannot read new changes.',1)}
 <div style="height:60px"></div></div></div>`};
LAY.tvadd=()=>`<div class="scrim" data-act="back"></div><div class="card" style="width:820px"><h3>Add another TV</h3><p class="sub">On the new TV, install FluidTV and pick <b>Copy from my other TV</b> on the first screen. Then type these six words on it, or scan the code with your phone.</p>
 <div class="tvaddg"><div class="qr">${qr()}</div><div><div class="words">maple · river · seven · lantern · quiet · orbit</div><ol class="steps"><li>The new TV joins your sync group</li><li>It copies profiles, apps, layout and look from here</li><li>It keeps its own network, picture and sound</li><li>From then on, changes go both ways</li></ol><p class="sub" style="position:static">The code works for 10 minutes and only once.</p></div></div>
 <div class="fo btn" data-k="tvok" data-act="tvjoin" data-def="1" style="margin:14px 16px 0">Mockup: a new TV joins</div></div>`;
LAY.synchow=()=>`<div class="scrim" data-act="back"></div><div class="card" style="width:900px"><h3>How sync works</h3><div class="howg">
 <div class="howv"><div class="hs">${svg('shield','')}<span>Server or backup place</span><small>Only sees locked files</small></div>${['Living room','Bedroom','Kitchen'].map((n,k)=>`<div class="ht t${k}">${svg('remote','')}<span>${n}</span></div><i class="hl l${k}"></i>`).join('')}<b class="pk"></b></div>
 <ul class="obinfo"><li>${svg('lock','')}<span><b>One key, only on your TVs</b>Each change is encrypted on the TV before it leaves. Your server, NAS or Google Drive only stores locked files.</span></li>
 <li>${svg('layers','')}<span><b>Small changes, not whole backups</b>Each TV writes its own list of changes, like "moved YouTube first". TVs never overwrite each other's files.</span></li>
 <li>${svg('bolt','')}<span><b>Fast with a server, fine without</b>About a second through your server. Every 2 minutes through a backup place. An offline TV catches up when it is back.</span></li>
 <li>${svg('undo','')}<span><b>No lost changes</b>Changes to different things merge. If two TVs change the same thing, the newest wins and the other is kept in Sync history.</span></li></ul></div></div>`;
LAY.synchist=()=>`<div class="scrim" data-act="back"></div><div class="side"><h3>Sync history</h3><p class="sub">Changes from all your TVs, newest first</p><div class="svs vs">${SYNCH.map(([tv,w,tm,c],k)=>`<div class="fo srow" data-k="sh${k}" data-act="toast" data-msg="Undone on all TVs: ${esc(w)}"${k?'':' data-def="1"'}><span>${esc(w)}<small>${esc(tv)} · ${tm}${c?' · same thing changed on two TVs':''}</small></span><span class="sv">Undo</span></div>`).join('')}<div style="height:60px"></div></div></div>`;
Object.assign(ACT,{tvs:()=>push('tvs'),tvadd:()=>push('tvadd'),synchow:()=>push('synchow'),synchist:()=>push('synchist'),
 syncnow:()=>{D.tvs.forEach(t=>{if(t.st=='ok')t.last='Just now'});layers.forEach(y=>renderLayer(y));toast('Synced with '+D.tvs.filter(t=>t.st!='off').length+' TVs. '+(D.tvs.some(t=>t.st=='off')?'Offline TVs catch up when they are back.':''))},
 tvopen:el=>push('tvinfo',{i:+el.dataset.v}),
 tvdemo:()=>{const N=['Office','Guest room','Basement','Garage','Grandma\'s','Cabin'];N.forEach((n,k)=>D.tvs.push({id:'x'+k,n,m:['onn 4K','onn 4K Pro','Chromecast with Google TV'][k%3],st:k==3?'off':'ok',last:k==3?'2 weeks ago':(k+3)+' min ago',v:'7.2',pend:k==3?52:0,own:['Network','Display and sound']}));layers.forEach(y=>renderLayer(y));toast('Added 6 sample TVs')},
 tvjoin:()=>{pop();D.tvs.push({id:'n'+D.tvs.length,n:'New TV '+(D.tvs.length+1),m:'onn 4K',st:'ok',last:'Just now',v:'7.2',own:['Network','Display and sound']});layers.forEach(y=>renderLayer(y));toast('New TV joined and copied your setup')},
 tvown:el=>{const l=layers[layers.length-1],t=D.tvs[l.d.i],x=t.own.splice(+el.dataset.v,1)[0];renderLayer(l);toast(x+' now syncs with your other TVs')},
 tvact:el=>{const l=layers[layers.length-1],t=D.tvs[l.d.i],v=el.dataset.v,re=()=>layers.forEach(y=>renderLayer(y));
  if(v=='keepa'||v=='keepb'){t.st='ok';t.last='Just now';re();return toast(v=='keepa'?'Kept Living room\'s. All TVs now use it.':'Using Kitchen\'s on all TVs.')}
  if(v=='addown')return push('choice',{t:'Keep only on '+t.n,sub:'Pick something this TV keeps for itself',opts:[['Starts in a profile','Which profile opens when it turns on','user'],['Favourites','Its own Favourites row','star'],['Wallpaper','Its own background','image'],['Widgets','Its own widgets','layers'],['Screensaver','Its own screensaver','moon']].filter(o=>!t.own.includes(o[0])),cur:'',cb:x=>{t.own.push(x);re()}});
  if(v=='rename')return push('kb',{t:'Name this TV',v:t.n,cb:x=>{if(x.trim())t.n=x.trim();re()}});
  if(v=='sync'){t.last='Just now';if(t.st!='off')t.st='ok';re();return toast(t.st=='off'?t.n+' is offline. It will catch up when it is on.':'Synced')}
  if(v=='copyall')return toast('All '+D.tvs.length+' TVs now match '+t.n+'. Undo in Sync history.');
  if(v=='copyfrom')return toast('This TV now matches '+t.n+'. Undo in Sync history.');
  if(v=='remove'){const i=l.d.i;D.tvs.splice(i,1);pop();re();return undoable(t.n+' removed from your TVs',()=>{D.tvs.splice(i,0,t);re()})}}});
