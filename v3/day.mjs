import {esc,btn,icon,short} from './views.mjs'
import {scope} from './data.mjs'
import {today,shift} from './backend/model.mjs'
import {entries,digest} from './day-model.mjs'
import {frame} from './forms.mjs'

const plugin=()=>window.Capacitor?.Plugins?.DayJournal
const pending=uid=>'journal.day.share.'+uid
export async function uploadPending(rows,send){
 const uid=scope()
 if(uid==='practice'||!plugin())return
 const day=localStorage.getItem(pending(uid))
 if(!day)return
 const {active,items}=await call('status',{day})
 if(active||uid!==scope()||localStorage.getItem(pending(uid))!==day)return
 const body=digest(entries(rows,day,items))
 if(items.some(x=>x.type!=='error')&&!rows.some(x=>x.type==='record'&&x.date===day&&x.body===body))
   await send({action:'create',type:'record',data:{area:'life',date:day,body,private:false}})
 if(localStorage.getItem(pending(uid))===day)localStorage.removeItem(pending(uid))
}
const fields={
 place:['위치','약 200m 이동 시 좌표 기록'],
 music:['재생 곡','재생 앱이 알려 주는 제목과 아티스트'],
 voice:['녹음','5분마다 기기에 저장'],
 photo:['사진','시작·재개 직후, 이후 10분마다 후면 촬영']
}
const labels={done:'일정 완료',record:'기록',error:'확인 필요',...Object.fromEntries(Object.entries(fields).map(([k,v])=>[k,v[0]]))}
const wait=ms=>new Promise(resolve=>setTimeout(resolve,ms))
const call=(method,params={})=>plugin()[method]({...params,uid:scope()})
export async function stopDay(){
 if(plugin()){localStorage.removeItem(pending(scope()));await call('control',{cmd:'stop'})}
}
export async function checkMic(){
 if(!plugin())return
 const status=await call('status',{day:today()}).catch(()=>null)
 if(!status)return
 if(status.active&&!status.paused&&status.modes.includes('voice'))throw Error('하루 녹음을 먼저 일시정지해 주세요')
}

export function mountDay({el,day,rows,show,close,edit,say,send}){
 let status={},feed=[],busy=false
 const native=!!plugin()
 const uid=scope()
 const alive=()=>el.isConnected&&uid===scope()
 const action=(a,label,cls='',id='')=>btn('log-'+a,label,id,cls)
 const bar='<div class="daybar">'+btn('day',icon('prev'),shift(day,-1),'','전날')+
   btn('datePicker',short(day)+(day===today()?' · 오늘':''),'','daydate')+
   btn('day',icon('next'),shift(day,1),'','다음 날')+(day===today()?'':btn('now','오늘','','soft'))+
   action('note',icon('plus')+'기록','primary')+'</div>'
 const row=x=>{
   const body='<small>'+labels[x.type]+(x.private?' · 비공개':x.id?'':' · 기기 전용')+'</small><strong>'+esc(x.label)+'</strong>'
   return '<div class="moment '+x.type+'"><time>'+esc(x.time||'종일')+'</time><i></i>'+
     (x.id?btn('edit',body,x.id,'momentText'):x.type==='place'?action('name',body+'<small>장소 이름 지정</small>','momentText',x.coords||x.label):x.key?action('play',body+'<small>원본 열기 ↗</small>','momentText',x.key):'<div class="momentText">'+body+'</div>')+'</div>'
 }
 function render(){
   feed=entries(rows,day,status.items)
   const active=status.active
   const live=active&&!status.paused
   const heading=active?(live?'기록 중':'일시정지 중'):'오늘의 자동 기록'
   const detail=active?Object.keys(fields).filter(k=>status.modes.includes(k)).map(k=>labels[k]).join(' · '):
    native?'필요한 항목만 켜세요. 원본은 이 기기에 남아요.':'Android 앱에서 기록을 시작하면 공유한 요약을 여기서 볼 수 있어요.'
   const controls=active?action(live?'pause':'resume',live?'일시정지':'계속','gold')+action('stop','종료','dim'):
     native?(day===today()?action('settings','항목 선택','gold'):btn('now','오늘로 이동','','gold')):''
   const items=feed.filter(x=>!x.id)
   const stats=['done','music','place','voice','photo'].map(k=>[k,feed.filter(x=>x.type===k).length]).filter(x=>x[1])
   el.innerHTML=bar+'<div class="daylayout"><div class="daytools"><section class="hero recorder '+(live?'live':'')+'"><h2>'+heading+'</h2><p>'+detail+'</p><div class="herobtns">'+controls+'</div>'+(native&&localStorage.getItem(pending(uid))?action('cancel','집계 자동 공유 취소','dim'):'')+'</section>'+
    (stats.length?'<section class="summary"><h2>하루 요약</h2>'+stats.map(([k,n])=>'<div class="metric"><span>'+labels[k]+'</span><b>'+n+'</b></div>').join('')+
    action('digest','요약 검토 및 저장','soft')+(stats.some(([k])=>k==='music')?action('tracks','곡명 포함해 검토'):'')+'<small>검토 화면에서 공개 범위를 선택하세요.</small></section>':'')+
    (items.length&&!active?action('clear','기기에서 이날 원본 삭제','danger'):'')+'</div>'+
    '<section class="card moments"><h2>시간순 기록</h2>'+(feed.map(row).join('')||'<div class="blank">완료한 일정과 하루 기록이 여기에 모여요.<br>'+action('note','첫 기록 남기기','soft')+'</div>')+'</section></div>'
 }
 async function refresh(){
   if(!alive())return
   if(native)status=await call('status',{day})
   if(alive())render()
 }
 function settings(){
   show(frame('하루 기록 시작',Object.entries(fields).map(([k,[name,desc]])=>
    '<label class="source"><input type="checkbox" id="take-'+k+'"><span>'+name+'<small>'+desc+'</small></span></label>').join('')+
    '<small>음악은 알림 접근 허용이 필요해요. 다른 알림 내용은 저장하지 않아요.</small>'+
    (status.musicAccess?'':action('access','알림 접근 설정 열기','soft'))+
    (uid!=='practice'?'<label class="source"><input type="checkbox" id="autoDay"><span>종료 후 오늘 집계 자동 공유<small>오늘 전체 건수만 Firebase에 저장하고 GPT·Claude에 공개해요. 앱으로 돌아오면 전송해요.</small></span></label>':'')+
    '<p class="consent">주변 사람의 동의를 받고 녹음·촬영이 허용된 장소에서만 켜세요. 화면이 꺼져도 종료 전까지 계속되며 배터리와 저장 공간을 사용해요.</p>'+
    action('start','선택한 항목 기록 시작','primary')))
 }
 async function act(a,id){
   if(!alive()||busy)return
   if(a==='settings')return settings()
   if(a==='cancel'){localStorage.removeItem(pending(uid));return refresh()}
   if(a==='note')return edit('record','',{area:'life',date:day})
   if(a==='name'){
     const name=prompt('이 위치 반경 150m에 표시할 이름 · 비우면 이름 삭제','')
     if(name===null)return
     await call('namePlace',{coords:id,name:name.trim().slice(0,50)})
     return refresh()
   }
   if(a==='digest'||a==='tracks')return edit('record','',{area:'life',date:day,body:digest(feed,a==='tracks'),private:true})
   if(a==='play')return call('play',{key:id})
   if(a==='access')return call('musicSettings')
   busy=true
   try{
     if(a==='start'){
       const options=Object.fromEntries(Object.keys(fields).map(k=>[k,document.getElementById('take-'+k).checked]))
       if(!Object.values(options).some(Boolean))throw Error('기록할 항목을 선택하세요')
       if(options.music&&!(await call('status',{day})).musicAccess)throw Error('먼저 알림 접근 설정에서 정리노트를 허용하세요')
       if(localStorage.getItem(pending(uid)))throw Error('이전 요약을 전송한 뒤 시작해 주세요')
       const auto=document.getElementById('autoDay')?.checked
       await call('begin',options)
       if(auto&&alive())localStorage.setItem(pending(uid),day)
       close()
     }else if(a==='clear'){
       if(!confirm(day+' 기기의 사진·녹음·위치·재생 이력을 모두 삭제할까요? 복구할 수 없어요. 저장한 요약과 장소 별칭은 유지돼요.'))return
       await call('clear',{day})
     }else await call('control',{cmd:a})
     await wait(450)
     await refresh()
     if(a==='stop')await send()
   }finally{busy=false}
 }
 render()
 if(native){
   const poll=async()=>{
     if(!alive())return
     try{if(!document.hidden&&!busy&&!document.querySelector('dialog[open]')&&!el.contains(document.activeElement))await refresh()}
     catch(e){say(e.message);return}
     if(alive())setTimeout(poll,5000)
   }
   poll()
 }
 return act
}
