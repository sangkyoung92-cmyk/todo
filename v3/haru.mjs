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

export function dayItems(rows,day,feed,area='all'){
  const visible=rows.filter(r=>area==='all'||r.area===area||r.type==='slot')
  const items=scheduleRows(visible).filter(e=>e.date===day).map(e=>({
    time:e.time,title:e.label,id:e.id,action:'edit',kind:'일정'
  }))
  for(const r of visible){
    if(r.date!==day)continue
    if(r.type==='record'||r.type==='note'){
      const note=r.type==='note'
      const created=Date.parse(r.created)
      const linked=!note&&items.find(x=>{
        if(x.kind!=='일정')return false
        const slot=visible.find(s=>s.id===x.id)
        const task=visible.find(t=>t.id===slot.task)
        return slot.done&&task.area===r.area&&r.body.startsWith('['+task.title+']\n')
      })
      items.push({kind:note?'노트':'기록',action:note?'openNote':'edit',id:r.id,
        title:note?r.title:r.body,private:r.private,
        time:linked?linked.time:Number.isFinite(created)&&today(created)===day?kst.format(created):''})
    }
  }
  const targets={'사진':'photos','영상':'video','녹음':'recordings','위치':'places'}
  if(feed?.day===day){
    const labels={voice:'녹음',photo:'사진',place:'위치',error:'확인 필요'}
    for(const x of feed.capture?.items||[]){
      if(!labels[x.type])continue
      const place=x.type==='place'
      items.push({time:x.time,title:place&&!x.coords?'위치 이름 지정':x.label,kind:labels[x.type],
        action:place?'log-name':x.key?'log-play':'retryFeed',id:place?x.coords||x.label:x.key,local:true})
    }
    for(const e of feed.events){
      items.push({...e,action:'haru',id:targets[e.kind]||'timeline',local:true,
        nextDay:today(e.at)>day})
    }
  }
  return items.sort((a,b)=>Number(!!a.nextDay)-Number(!!b.nextDay)||(a.time||'99').localeCompare(b.time||'99'))
}

export function dayText(rows,day,feed){
  const lines=[]
  if(feed.mood)lines.push('마음 · '+feed.mood)
  for(const item of dayItems(rows,day,feed)){
    if(!item.local&&item.kind!=='일정')continue
    const when=(item.nextDay?'익일 ':'')+(item.time||'시간 미정')
    lines.push(when+'  '+item.title+(item.memo?'\n'+item.memo:''))
  }
  return lines.join('\n\n')
}
