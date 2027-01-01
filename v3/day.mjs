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
 place:['위치','약 200m 이동 시 좌표 기록'],
 voice:['녹음','5분마다 기기에 저장'],
 photo:['사진','시작·재개 직후, 이후 10분마다 후면 촬영']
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
 if(status.active&&status.modes.includes('voice'))throw Error('자동 녹음을 먼저 종료해 주세요')
}

export async function captureStatus(day){
 if(!plugin())return null
 const status=await call('status',{day})
 status.pending=!!localStorage.getItem(pending(scope()))
 return status
}

let capturing=false
export async function captureAction(a,id,{day,rows,status,show,close,edit,refresh}){
 if(!plugin()||!status)return
 const uid=scope()
 if(a==='settings'){
   show(frame('자동 기록 시작',Object.entries(fields).map(([key,[name,desc]])=>
     '<label class="source"><input type="checkbox" id="take-'+key+'"><span>'+name+'<small>'+desc+'</small></span></label>').join('')+
     '<label class="source"><input type="checkbox" id="autoDay"><span>종료 후 오늘 집계 자동 공유<small>앱으로 돌아오면 완료 일정과 자동 기록 건수만 계정에 저장하고 연결된 AI에 공개해요.</small></span></label>'+
     '<p class="consent">녹음과 촬영은 주변 사람의 동의를 받고 시작하세요. 화면이 꺼져도 알림에서 종료할 때까지 계속됩니다.</p>'+
     btn('log-start','선택한 항목 기록 시작','','primary')))
   return
 }
 if(a==='digest')return edit('record','',{area:'life',date:day,body:digest(entries(rows,day,status.items)),private:true})
 if(a==='play')return call('play',{key:id})
 if(capturing)throw Error("자동 기록 상태를 변경하고 있어요. 잠시 후 다시 눌러 주세요.")
 capturing=true
 try{
   if(a==='start'){
     if(day!==today())throw Error('오늘 날짜에서 시작해 주세요')
     if(localStorage.getItem(pending(uid)))throw Error('이전 집계 공유를 완료한 뒤 시작해 주세요')
     const options=Object.fromEntries(Object.keys(fields).map(k=>[k,document.getElementById('take-'+k).checked]))
     if(!Object.values(options).some(Boolean))throw Error('기록할 항목을 선택하세요')
     const auto=document.getElementById('autoDay').checked
     await call('begin',options)
     if(auto&&uid===scope())localStorage.setItem(pending(uid),day)
     close()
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
     await call('control',{cmd:a})
   }
   await wait(450)
   if(uid===scope())await refresh()
 }finally{capturing=false}
}
