import {esc,btn,icon,short} from './views.mjs'
import {scope} from './data.mjs'
import {today,shift} from './backend/model.mjs'
import {entries,digest} from './day-model.mjs'
import {frame} from './forms.mjs'

const plugin=()=>window.Capacitor?.Plugins?.DayJournal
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
 if(plugin())await call('control',{cmd:'stop'})
}
export async function checkMic(){
 if(!plugin())return
 const status=await call('status',{day:today()})
 if(status.active&&!status.paused&&status.modes.includes('voice'))throw Error('하루 녹음을 먼저 일시정지해 주세요')
}

export function mountDay({el,day,rows,show,close,edit,say,draw}){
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
     (x.id?btn('edit',body,x.id,'momentText'):x.key?action('play',body+'<small>원본 열기 ↗</small>','momentText',x.key):'<div class="momentText">'+body+'</div>')+'</div>'
 }
 function render(){
   feed=entries(rows,day,status.items)
   const active=status.active
   const live=active&&!status.paused
   const heading=active?(live?'기록 중':'일시정지 중'):'오늘의 자동 기록'
   const detail=active?Object.keys(fields).filter(k=>status.modes.includes(k)).map(k=>labels[k]).join(' · '):
    native?'필요한 항목만 켜세요. 원본은 이 기기에 남아요.':'Android 앱에서 기록을 시작하면 공유한 요약을 여기서 볼 수 있어요.'
   const controls=active?action(live?'pause':'resume',live?'일시정지':'계속','gold')+action('stop','종료','dim'):
     native?action('settings','항목 선택','gold'):''
   const items=feed.filter(x=>!x.id)
   const stats=['done','music','place','voice','photo'].map(k=>[k,feed.filter(x=>x.type===k).length]).filter(x=>x[1])
   el.innerHTML=bar+'<div class="daylayout"><div class="daytools"><section class="hero recorder '+(live?'live':'')+'"><h2>'+heading+'</h2><p>'+detail+'</p><div class="herobtns">'+controls+'</div></section>'+
    (stats.length?'<section class="summary"><h2>하루 요약</h2>'+stats.map(([k,n])=>'<div class="metric"><span>'+labels[k]+'</span><b>'+n+'</b></div>').join('')+
    action('digest','요약 검토 및 저장','soft')+'<small>저장할 텍스트만 직접 확인해요.</small></section>':'')+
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
    '<p class="consent">주변 사람의 동의를 받고 녹음·촬영이 허용된 장소에서만 켜세요. 화면이 꺼져도 종료 전까지 계속되며 배터리와 저장 공간을 사용해요.</p>'+
    action('start','선택한 항목 기록 시작','primary')))
 }
 async function act(a,id){
   if(!alive()||busy)return
   if(a==='settings')return settings()
   if(a==='note')return edit('record','',{area:'life',date:day})
   if(a==='digest')return edit('record','',{area:'life',date:day,body:digest(feed),private:true})
   if(a==='play')return call('play',{key:id})
   if(a==='access')return call('musicSettings')
   busy=true
   try{
     if(a==='start'){
       const options=Object.fromEntries(Object.keys(fields).map(k=>[k,document.getElementById('take-'+k).checked]))
       if(!Object.values(options).some(Boolean))throw Error('기록할 항목을 선택하세요')
       if(options.music&&!(await call('status',{day})).musicAccess)throw Error('먼저 알림 접근 설정에서 정리노트를 허용하세요')
       await call('begin',options)
       close()
     }else if(a==='clear'){
       if(!confirm(day+' 기기의 사진·녹음·위치·재생 이력을 모두 삭제할까요? 복구할 수 없어요. 저장한 요약은 유지돼요.'))return
       await call('clear',{day})
     }else await call('control',{cmd:a})
     await wait(450)
     await refresh()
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
