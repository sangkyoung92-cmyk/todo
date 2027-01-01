import {today} from './backend/model.mjs'

export function entries(rows,date,local=[]){
 const tasks=new Map(rows.filter(r=>r.type==='task').map(t=>[t.id,t]))
 const feed=[...local]
 for(const r of rows){
   if(r.type==='slot'&&r.done&&today(Date.parse(r.completedAt||r.date))===date){
     const task=tasks.get(r.task)
     if(task)feed.push({type:'done',id:r.id,label:task.title,time:r.completedAt?new Date(Date.parse(r.completedAt)+32400000).toISOString().slice(11,16):r.time})
   }
   if(r.type==='record'&&r.date===date)feed.push({type:'record',id:r.id,label:r.body,private:r.private,time:''})
 }
 return feed.sort((a,b)=>(a.time||'99').localeCompare(b.time||'99'))
}

export function digest(feed,includeMusic=false){
 const count=t=>feed.filter(x=>x.type===t).length
 const lines=['하루 요약 · 완료 일정 '+count('done')+'건']
 for(const [type,title,unit] of [['place','위치 표본','건'],['music','재생','건'],['voice','녹음','구간'],['photo','사진','장']]){
   if(count(type))lines.push(title+' '+count(type)+unit)
 }
 if(includeMusic)for(const item of feed.filter(x=>x.type==='music'))lines.push(item.time+'  '+item.label)
 return lines.join('\n')
}
