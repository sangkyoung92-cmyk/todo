export function splitJournal(date,text){
 const parts=[]
 let rest=text.trim()
 while(rest){
   let end=Math.min(44000,rest.length)
   if(end<rest.length){
     const line=rest.lastIndexOf('\n',end-1)
     if(line>22000)end=line+1
     if(/[\uD800-\uDBFF]/.test(rest[end-1]))end--
   }
   parts.push(rest.slice(0,end))
   rest=rest.slice(end)
 }
 return parts.map((body,i)=>'오롯이 · '+date+' · '+(i+1)+'/'+parts.length+'\n'+body)
}

export async function syncText({uid,read,save,scope,show,frame,dialog}){
 const get=date=>window.Capacitor.nativePromise('RecordVault','journalText',{uid,date})
 const {days}=await get('')
 if(!days.length)throw Error('이 계정에 옮길 글이 없어요')
 if(!confirm(days.length+'일치 오롯이 글을 계정에 저장할까요? 위치, 알림 내용, 받아쓰기와 요약이 PC와 연결된 AI에 공개돼요. 기기 원본 잠금은 복사한 글에 적용되지 않아요.'))return
 let state=await read(),added=0,count=0
 show(frame('오롯이 글 동기화','<p id="syncProgress"></p><small>닫으면 현재 저장 중인 글까지 마쳐요. 다시 실행하면 이어서 진행해요.</small>'))
 const progress=document.getElementById('syncProgress')
 const live=()=>scope()===uid&&dialog.open&&progress.isConnected
 const known=new Set(state.rows.filter(r=>r.type==='record').map(r=>r.date+'|'+r.body))
 try{
   for(const [i,date] of days.entries()){
     if(!live())break
     progress.textContent=(i+1)+' / '+days.length+'일 · '+date+' · '+added+'개 저장'
     const entry=await get(date)
     for(const body of splitJournal(date,entry.text)){
       if(!live())return {state,message:'동기화 중단 · '+added+'개 저장'}
       const key=date+'|'+body
       if(known.has(key))continue
       state=await save({action:'create',type:'record',version:state.version,data:{date,body,area:'life',private:false}})
       known.add(key)
       added++
     }
     count+=entry.count
   }
   return {state,message:live()?count+'건 확인 · 글 '+added+'개 추가':'동기화 중단 · '+added+'개 저장'}
 }catch(e){
   if(live())throw Error(added+'개 저장 후 중단 · '+e.message+' 다시 실행하면 이어서 저장해요.')
   throw e
 }
}
