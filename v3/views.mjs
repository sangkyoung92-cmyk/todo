import {today,shift} from './backend/model.mjs'
import {mode,api} from './data.mjs'
export const esc=v=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))
export const days='월화수목금토일'
export const weekday=d=>(new Date(d+'T00:00Z').getUTCDay()+6)%7
export const short=d=>d?Number(d.slice(5,7))+'월 '+Number(d.slice(8))+'일':'미정'
export const names={today:'오늘',calendar:'달력',project:'프로젝트',timeline:'기록'}
export const statuses={todo:'할 일',doing:'진행 중',waiting:'회신 대기',paused:'보류',done:'완료'}
const paths={
 today:'M12 3a9 9 0 1 0 .01 0M12 7v5l3 2',
 calendar:'M4 5h16v16H4zM4 10h16M8 3v4m8-4v4',
 project:'M3 6h7l2 3h9v11H3z',
 timeline:'M5 4h14v16H5zM9 9h6m-6 4h6m-6 4h3',
 search:'M10 3a7 7 0 1 0 .01 0M15 15l6 6',
 plus:'M5 12h14M12 5v14',prev:'M15 6l-6 6 6 6',next:'M9 6l6 6-6 6',
 check:'M5 12l4 4L19 6',history:'M3 11a9 9 0 1 1 2 7M3 5v6h6M12 7v6l4 2',close:'M6 6l12 12M6 18L18 6'
}
export const icon=k=>'<svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="'+paths[k]+'"/></svg>'
export const btn=(a,label,id='',cls='',title='')=>`<button type="button" class="${cls}" data-a="${a}" data-id="${esc(id)}" ${title?'aria-label="'+esc(title)+'" title="'+esc(title)+'"':''}>${label}</button>`
export function view(state,u){
 const byId=new Map(state.rows.map(row=>[row.id,row]))
 const find=id=>byId.get(id)
 const all=type=>state.rows.filter(x=>x.type===type)
 const match=x=>u.area==='all'||x.area===u.area
 const projects=all('project').filter(match)
 const tasks=all('task').filter(match)
 const slots=all('slot').filter(s=>match(find(s.task))).sort((a,b)=>(a.date+(a.time||'99')).localeCompare(b.date+(b.time||'99')))
 const byTask=new Map()
 for(const s of slots){
   if(!byTask.has(s.task))byTask.set(s.task,[])
   byTask.get(s.task).push(s)
 }
 const at=d=>slots.filter(s=>s.date===d)
 const day=u.day, list=at(day), complete=list.filter(x=>x.done).length
 const color=p=>['#3966d5','#cb8236','#258b75','#a25897','#745ac6'][Math.max(0,all('project').indexOf(p))%5]
 const dot=p=>'<i style="background:'+color(p)+'"></i>'
 const nav=Object.entries(names).map(([k,v])=>btn('nav',icon(k)+v,k,k===u.tab?'active':'')).join('')
 const area=['all','work','life'].map((a,i)=>btn('area',['전체','업무','일상'][i],a,a===u.area?'selected':'')).join('')
 const step=btn('datePicker',icon('calendar'),'','','날짜 선택')+btn('prev',icon('prev'),'','','이전')+btn('now','오늘')+btn('next',icon('next'),'','','다음')
 const blank=t=>'<div class="blank">'+t+'</div>'
 const rows=(arr,emptyText='아직 일정이 없어요')=>arr.map(x=>{
   const s=x.type==='slot'?x:null,t=s?find(s.task):x,p=find(t.project),done=s?s.done:t.status==='done'
   const planned=byTask.get(t.id)||[]
   const firstPending=planned.find(x=>!x.done)
   return `<div class="row ${done?'done':''}" ${s?'draggable="true" data-drag="'+s.id+'"':''}>
    ${btn('tick',done?icon('check'):'',x.id,'tick',esc(t.title)+(done?' 완료 취소':' 완료'))}
    ${btn('edit','<strong>'+esc(t.title)+'</strong><small>'+(p?dot(p)+esc(p.title):t.area==='work'?'업무':'일상')+(s&&s.date!==day?' · '+short(s.date):'')+(t.owner?' · '+esc(t.owner):'')+(t.status!=='todo'&&!done?' · '+statuses[t.status]:'')+'</small>',x.id,'grow')}
    ${t.due&&!done?'<small class="'+(t.due<=today()?'urgent':'')+'">'+short(t.due)+' 마감</small>':''}
    ${s?btn('edit',s.time||'종일',s.id,'time'):firstPending?btn('edit',short(firstPending.date)+' · '+planned.filter(x=>x.done).length+'/'+planned.length,firstPending.id,'soft'):planned.length?btn('edit','일정 보기',t.id,'soft'):btn('plan','날짜 지정',t.id,'soft')}
   </div>`
 }).join('')||blank(emptyText)
 const quick=btn('newTask',icon('plus')+'할 일 추가','','primary')
 const heading=`<div class="line"><h1>${short(day)} <span>${days[weekday(day)]}요일</span></h1><div class="steps">${step}</div></div>`
 const start=shift(day,-weekday(day))
 const week=Array.from({length:7},(_,i)=>shift(start,i))
 const strip='<div class="strip">'+week.map((d,i)=>btn('day',days[i]+'<b>'+Number(d.slice(8))+'</b><em>'+at(d).length+'</em>',d,d===day?'focus':'')).join('')+'</div>'
 const relatedNotes=all('note').filter(r=>match(r)&&r.date===day)
 const daily=`<div class="line"><h2>할 일 <span>${complete} / ${list.length}</span></h2>${quick}</div>
 <div class="track"><div style="width:${complete/Math.max(list.length,1)*100}%"></div></div>
 ${rows(list)}
 <form id="quick"><select aria-label="빠른 할 일 분류" name="area"><option value="work">업무</option><option value="life" ${u.area==='life'?'selected':''}>일상</option></select><input name="title" required maxlength="300" aria-label="빠른 할 일" placeholder="할 일 입력 후 Enter"><button>추가</button></form>`
 const records=all('record').filter(match).sort((a,b)=>b.date.localeCompare(a.date)||b.created.localeCompare(a.created))
 const record=r=>btn('edit','<small>'+short(r.date)+' · '+(r.area==='life'?'일상':'업무')+(r.private?' · 비공개':'')+(r.source?' · 자동':'')+'</small><div class="excerpt">'+esc(r.body)+'</div>',r.id,'record')
 const rail=`<aside><div class="line"><h2>날짜 미정</h2><small>${tasks.filter(t=>!byTask.has(t.id)&&t.status!=='done').length}건</small></div>
 ${rows(tasks.filter(t=>!byTask.has(t.id)&&t.status!=='done'),'모든 할 일에 날짜가 있어요')}
 <div class="line"><h2>하루 기록</h2>${btn('newRecord',icon('plus'),'','','기록 추가')}</div>
 ${relatedNotes.map(n=>btn('openNote','↗ '+esc(n.title),n.id,'record')).join('')}${records.filter(r=>r.date===day).map(record).join('')||btn('newRecord','이날의 메모 남기기','','soft')}
 </aside>`
 function calendar(){
   const first=day.slice(0,8)+'01',base=u.month?shift(first,-weekday(first)):start
   const cells=Array.from({length:u.month?42:7},(_,i)=>{
    const d=shift(base,i)
    return `<section data-drop="${d}" class="${d===day?'current':''} ${d.slice(0,7)!==day.slice(0,7)?'muted':''}">
     ${btn('day',Number(d.slice(8)),d,d===today()?'focus':'',d).replace('<button','<button data-weekday="'+days[weekday(d)]+'"')}
     ${at(d).map(s=>`<div draggable="true" data-drag="${s.id}" class="event ${s.done?'done':''}" style="--ink:${color(find(find(s.task).project))}">${btn('tick',s.done?icon('check'):'',s.id,'tick','완료 전환 '+find(s.task).title)}${btn('edit',esc((s.time?s.time+' ':'')+find(s.task).title),s.id,'grow')}</div>`).join('')}
     ${btn('addOn','＋',d,'addOn',d+' 일정 추가')}</section>`
   }).join('')
   return `<div class="line"><h1>${day.slice(0,4)}년 ${Number(day.slice(5,7))}월</h1><div class="steps">${step}</div>
    <div class="seg">${btn('week','주간','',!u.month?'selected':'')+btn('month','월간','',u.month?'selected':'')}</div></div>
    <div class="scroll"><div class="grid ${u.month?'month':''}">${[...days].map(d=>'<b>'+d+'</b>').join('')}${cells}</div></div>
    <div class="split"><div><h3>${short(day)}</h3>${daily}</div>${rail}</div>`
 }
 const noteLink=n=>btn('openNote','<small>'+short(n.date)+(n.private?' · 비공개':'')+'</small><strong>'+esc(n.title)+'</strong>',n.id,'notelink '+(n.id===u.note?'current':''))
 function project(){
   const p=projects.find(r=>r.id===u.project)||projects[0]
   if(!p)return blank('새 프로젝트를 만들어 노트를 모아 보세요')+btn('newProject','프로젝트 만들기','','primary')
   u.project=p.id
   const notes=all('note').filter(n=>n.project===p.id).sort((a,b)=>b.updated.localeCompare(a.updated))
   const n=notes.find(r=>r.id===u.note)||notes[0]
   u.note=n?.id
   const linked=tasks.filter(t=>t.project===p.id)
   return `<div class="line"><h1>${dot(p)+esc(p.title)}</h1>${btn('edit','이름 수정',p.id)}${api?btn('meeting','● 회의 기록','','soft'):''}${btn('newNote','＋ 노트','','primary')}</div>
   <div class="projectbar">${projects.map(x=>btn('project',esc(x.title),x.id,p===x?'soft':'')).join('')}${btn('newProject','＋ 프로젝트')}</div>
   <div class="book"><div class="notes">${notes.map(noteLink).join('')||blank('첫 회의록을 남겨 보세요')}</div><div>
   ${n?`<div class="line"><h2>${esc(n.title)}</h2>${btn('edit','노트 설정',n.id)}</div>
    <textarea id="body" placeholder="회의 내용이나 떠오른 생각을 적어 보세요." aria-label="노트 내용">${esc(n.body)}</textarea>
    <div class="line"><small id="saved">저장됨</small>${n.private?'<small>비공개 노트</small>':btn('extract','선택한 문장 → 할 일','','soft')}${btn('saveNote','저장','','primary')}</div>
    ${n.private?'':n.body.split('\n').map(line=>line.trim()).filter(line=>line.length>3&&line.length<=300&&/확인|요청|전달|제출|회신|검토/.test(line)&&!linked.some(t=>t.note===n.id&&t.quote===line)).slice(0,6).map(line=>btn('suggest','＋ '+esc(line),line,'record')).join('')}
    <h3>이 노트에 연결된 업무</h3>${rows(linked.filter(t=>t.note===n.id),'문장을 선택하면 원문과 연결할 수 있어요')}`:''}
    <div class="line"><h3>프로젝트 전체 업무</h3>${quick}</div>${rows(linked,'등록된 업무가 없어요')}</div></div>`
 }
 const stream=()=>[...records,...all('note').filter(match),...slots.filter(s=>s.done).map(s=>({...s,date:s.completedAt?today(Date.parse(s.completedAt)):s.date}))]
  .sort((a,b)=>b.date.localeCompare(a.date)||b.updated.localeCompare(a.updated)).map(x=>'<div class="stream"><small>'+esc(x.date)+'</small><div>'+(x.type==='record'?record(x):x.type==='note'?noteLink(x):rows([x]))+'</div></div>').join('')
 const overdue=slots.filter(s=>!s.done&&s.date<day)
 const due=tasks.filter(t=>t.status!=='done'&&t.due&&t.due<=day&&!list.some(s=>s.task===t.id))
 const content=u.tab==='today'?heading+strip+'<div class="split"><div>'+daily+(due.length?'<h3>마감 확인</h3>'+rows(due):'')+(overdue.length?'<h3>이전 미완료</h3>'+rows(overdue):'')+'</div>'+rail+'</div>':u.tab==='calendar'?calendar():u.tab==='project'?project():'<div class="line"><h1>기록</h1>'+btn('newRecord','＋ 기록 추가','','primary')+'</div>'+ (stream()||blank('아직 기록이 없어요'))
 return `<nav><div class="logo"><b>✓</b> 정리노트</div><div class="links">${nav}</div>
 <div class="sideprojects"><div class="line"><small>프로젝트</small>${btn('newProject','＋','','','새 프로젝트')}</div>${projects.map(p=>btn('project',dot(p)+esc(p.title),p.id,u.tab==='project'&&u.project===p.id?'active':'')).join('')}</div>
 <footer>${btn('history',icon('history')+'변경 이력')}${btn('account',mode()+' · 설정')}</footer></nav>
 <main><header><div class="seg">${area}</div><div class="actions">${btn('search',icon('search')+'<span>검색　Ctrl K</span>','','','전체 검색')}${btn('history',icon('history'),'','mobile','변경 이력')}${btn('account',mode())}</div></header>
 <article>${content}</article></main>`
}
