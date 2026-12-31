import {today} from './backend/model.mjs'

const kst=new Intl.DateTimeFormat('ko-KR',{timeZone:'Asia/Seoul',hour:'2-digit',minute:'2-digit',hourCycle:'h23'})

export function scheduleRows(rows){
  const tasks=new Map(rows.filter(r=>r.type==='task'&&!r.private).map(r=>[r.id,r]))
  const events=[]
  for(const slot of rows){
    if(slot.type!=='slot'||slot.private)continue
    const task=tasks.get(slot.task)
    if(!task)continue
    const area=task.area==='work'?'업무':'일상'
    const status=slot.done?'완료':'예정'
    const completed=slot.done&&slot.completedAt?new Date(slot.completedAt):null
    const dated=completed&&Number.isFinite(+completed)
    const date=dated?today(+completed):slot.date
    const time=dated?kst.format(completed):slot.time||''
    const planned=date===slot.date?'':' ('+slot.date+' 예정)'
    events.push({id:slot.id,date,time,label:area+' · '+status+' · '+task.title+planned})
  }
  return events
}

export function haruDraft(rows,result){
  if(result.type==='task')return {type:'task',id:'',seed:{title:result.text,area:'life'}}
  if(result.type!=='record')return
  const prefix='[하루 시간순 기록]\n'
  const existing=rows.find(r=>r.type==='record'&&r.date===result.day&&(r.body||'').startsWith(prefix))
  return {type:'record',id:existing?.id||'',seed:{area:existing?.area||'life',date:result.day,
    private:existing?.private||false,body:prefix+result.text}}
}
