import {btn} from './views.mjs'
import {scope} from './data.mjs'
import {today} from './backend/model.mjs'
import {entries,digest} from './day-model.mjs'
import {frame} from './forms.mjs'

const plugin=()=>scope()!=='practice'&&globalThis.Capacitor?.isPluginAvailable?.('DayJournal')
const pending=uid=>'journal.day.share.'+uid
export async function uploadPending(rows,send){
 const uid=scope()
 if(capturing||uid==='practice'||!plugin())return
 const day=localStorage.getItem(pending(uid))
 if(!day)return
 const {active,items,locked}=await call('status',{day})
 if(locked||active||uid!==scope()||localStorage.getItem(pending(uid))!==day)return
 if(!items.length){localStorage.removeItem(pending(uid));return}
 const body=digest(entries(rows,day,items))
 if(items.some(x=>x.type!=='error')&&!rows.some(x=>x.type==='record'&&x.date===day&&x.body===body))
   await send({action:'create',type:'record',data:{area:'life',date:day,body,private:false}})
 if(localStorage.getItem(pending(uid))===day)localStorage.removeItem(pending(uid))
}
const fields={
 voice:['녹음','5분마다 기기에 저장'],
 video:['영상 촬영','후면 카메라 · 소리는 녹음으로 별도 저장'],
 photo:['사진','시작할 때 한 장, 이후 10분마다'],
 place:['위치','약 200m 이동 시 기록']
}
const wait=ms=>new Promise(resolve=>setTimeout(resolve,ms))
const call=(method,params={})=>window.Capacitor.nativePromise('DayJournal',method,{...params,uid:scope()})
export async function stopDay(){
 if(plugin()){localStorage.removeItem(pending(scope()));await call('control',{cmd:'stop'})}
}
export async function checkMic(){
 if(!plugin())return
 const status=await call('status',{day:today()}).catch(()=>null)
 if(!status)return
 if(status.active&&(status.modes+status.scheduled).includes('voice'))throw Error('자동 녹음을 먼저 종료해 주세요')
}

export async function captureStatus(day){
 if(!plugin())return null
 const status=await call('status',{day})
 status.pending=!!localStorage.getItem(pending(scope()))
 return status
}

const preference=uid=>'journal.capture.'+uid
const keys=Object.keys(fields)
const checked=()=>Object.fromEntries(keys.map(k=>[k,document.getElementById('take-'+k).checked]))
export function rememberChecks(){
 const key=preference(scope())
 const previous=JSON.parse(localStorage.getItem(key)||'{}')
 localStorage.setItem(key,JSON.stringify({...previous,...checked()}))
}
export function captureSheet(status,options,expand=false){
 const active=status.modes||''
 const schedule=status.scheduled||''
 const lines=keys.map(key=>{
   const [name,desc]=fields[key],running=active.includes(key)
   return '<div class="capture-row"><label><input type="checkbox" id="take-'+key+'" '+(options[key]?'checked':'')+'><span>'+name+
     '<small>'+(running?(status.paused?'일시정지':'기록 중')+' · ':'')+(schedule.includes(key)?'예약됨 · ':'')+desc+'</small></span></label>'+
     btn(running?'log-remove':'log-one',running?'중지':'시작',key,running?'danger':'soft')+'</div>'
 }).join('')
 return frame('기록 시작','<div id="captureSheet"><small>체크한 항목은 함께 시작하거나 예약할 수 있어요.</small>'+lines+
   '<p class="consent">주변 사람의 동의를 받고 시작하세요. 화면이 꺼져도 기록되며 알림창에서 종료할 수 있어요.</p>'+
   (status.paused?btn('log-resume','기록 계속','','primary'):btn('log-start','선택한 항목 함께 시작','','primary'))+
   '<details '+(expand?'open':'')+'><summary>자동 기록 시간 '+(schedule?status.from+' ~ '+status.to:'설정')+'</summary>'+
   '<div class="weekpick">'+[...'월화수목금토일'].map((d,i)=>'<label><input type="checkbox" name="weekdays" value="'+(i+1)+'" '+(((schedule&&status.weekdays)||options.weekdays||'1234567').includes(String(i+1))?'checked':'')+'><span>'+d+'</span></label>').join('')+'</div>'+
   '<div class="pair"><label>시작<input type="time" id="from" value="'+(status.from||options.from||'09:00')+'"></label>'+
   '<label>종료<input type="time" id="to" value="'+(status.to||options.to||'18:00')+'"></label></div>'+
   '<small>예약을 저장하면 체크한 항목이 선택한 요일의 이 시간에 기록돼요. 현재 시간대에 해당하면 바로 시작해요. 전체 종료나 재부팅 후에는 다시 예약해 주세요.</small>'+
   btn('log-schedule',schedule?'예약 변경':'예약 저장','','soft')+(schedule?btn('log-unschedule','예약 끄기','','danger'):'')+'</details>'+
   '<details><summary>기타 설정</summary><label class="source"><input type="checkbox" id="autoDay"><span>이번 일괄 기록 종료 후 건수 공유<small>완료 일정과 자동 기록 건수만 연결된 AI에 공개해요.</small></span></label>'+
   '</details></div>')
}
let capturing=false
export async function captureAction(a,id,{day,rows,status,show,close,edit,refresh}){
 if(!plugin())return
 if(!status)status=await captureStatus(day)
 const uid=scope()
 const load=()=>JSON.parse(localStorage.getItem(preference(uid))||'{}')
 if(a==='settings'||a==='timer'){
   const current=await captureStatus(day)
   if(current.locked)throw Error('기기 기록 잠금을 먼저 해제해 주세요')
   show(captureSheet(current,load(),a==='timer'))
   return
 }
 if(a==='digest')return edit('record','',{area:'life',date:day,body:digest(entries(rows,day,status.items)),private:true})
 if(a==='play')return call('play',{key:id})
 if(capturing)throw Error("자동 기록 상태를 변경하고 있어요. 잠시 후 다시 눌러 주세요.")
 capturing=true
 try{
   const sheet=document.getElementById('captureSheet')
   const prefs=sheet?{...checked(),weekdays:[...sheet.querySelectorAll('input[name=weekdays]:checked')].map(x=>x.value).join(''),from:document.getElementById('from').value,to:document.getElementById('to').value}:null
   if(prefs)localStorage.setItem(preference(uid),JSON.stringify(prefs))
   if(['start','one','schedule'].includes(a)){
     const current=await captureStatus(day)
     if(current.paused)throw Error('일시정지를 먼저 풀어 주세요')
     if(!current.active&&current.pending)throw Error('이전 집계 공유를 완료한 뒤 시작해 주세요')
     const options=a==='one'?{[id]:true}:checked()
     if(!keys.some(k=>options[k]))throw Error('기록할 항목을 선택하세요')
     if(a==='schedule'){
       if(!prefs.weekdays)throw Error('요일을 선택하세요')
       if(!prefs.from||!prefs.to||prefs.from===prefs.to)throw Error('시작과 종료 시간을 다르게 입력해 주세요')
       Object.assign(options,{schedule:true,weekdays:prefs.weekdays,from:prefs.from,to:prefs.to})
     }else{
       for(const key of keys)if(current.modes?.includes(key))delete options[key]
       if(!keys.some(k=>options[k]))throw Error('이미 기록 중이에요')
     }
     const auto=a==='start'&&document.getElementById('autoDay').checked
     await call('begin',options)
     if(auto&&uid===scope())localStorage.setItem(pending(uid),today())
     if(a==='start'||a==='schedule')close()
   }else if(a==='cancel'){
     localStorage.removeItem(pending(uid))
   }else if(a==='name'){
     const name=prompt('반경 150m에 표시할 이름 · 비우면 이름 삭제','')
     if(name===null)return
     await call('namePlace',{coords:id,name:name.trim().slice(0,50)})
   }else if(a==='clear'){
     if(!confirm(day+' 자동 기록으로 모은 사진·녹음·위치를 기기에서 삭제할까요? 복구할 수 없어요.'))return
     await call('clear',{day})
   }else{
     await call('control',{cmd:a,key:id})
   }
   await wait(450)
   if(uid===scope()){
     await refresh()
     if(sheet?.closest('dialog[open]')){
       const next=await captureStatus(day)
       if(sheet.closest('dialog[open]'))show(captureSheet(next,prefs,a==='unschedule'))
     }
   }
 }finally{capturing=false}
}
