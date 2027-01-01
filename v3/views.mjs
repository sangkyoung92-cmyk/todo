import {dayItems} from './haru.mjs'
import {today,shift} from './backend/model.mjs'
import {mode,api,scope} from './data.mjs'
export const esc=v=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))
export const days='월화수목금토일'
export const weekday=d=>(new Date(d+'T00:00Z').getUTCDay()+6)%7
export const short=d=>d?Number(d.slice(5,7))+'월 '+Number(d.slice(8))+'일':'미정'
export const names={today:'오늘',calendar:'달력',project:'프로젝트',timeline:'기록'}
export const statuses={todo:'할 일',doing:'진행 중',waiting:'회신 대기',paused:'보류',done:'완료'}
const paths={
 trash:'M3 6h18M9 6V3h6v3m-10 0 1 15h12l1-15M10 10v7M14 10v7',
 today:'M12 3a9 9 0 1 0 .01 0M12 7v5l3 2',
 calendar:'M4 5h16v16H4zM4 10h16M8 3v4m8-4v4',
 project:'M3 6h7l2 3h9v11H3z',
 timeline:'M5 4h14v16H5zM9 9h6m-6 4h6m-6 4h3',
 search:'M10 3a7 7 0 1 0 .01 0M15 15l6 6',
 plus:'M5 12h14M12 5v14',prev:'M15 6l-6 6 6 6',next:'M9 6l6 6-6 6',
 settings:'M4 7h10m4 0h2M4 17h2m4 0h10M16 5v4M8 15v4',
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
 const color=p=>['#5672a8','#a87a3a','#5b8478','#8a5f80','#6b649c'][Math.max(0,all('project').indexOf(p))%5]
 const dot=p=>'<i style="background:'+color(p)+'"></i>'
 const nav=Object.entries(names).map(([k,v])=>btn('nav',icon(k)+v,k,k===u.tab?'active':'')).join('')
 const area=['all','work','life'].map((a,i)=>btn('area',['전체','업무','일상'][i],a,a===u.area?'selected':'')).join('')
 const step=btn('prev',icon('prev'),'','','이전')+btn('now','오늘')+btn('next',icon('next'),'','','다음')
 const areas='<div class="seg" role="group" aria-label="분류">'+area+'</div>'
 const native=globalThis.Capacitor?.isPluginAvailable?.('Haru')
 const tools='<div class="actions">'+((u.tab==='today'||u.tab==='timeline')&&day!==today()?btn('now','오늘로','','soft'):'')+btn('search',icon('search')+'<span>검색</span>','','search','전체 검색')+btn('account',scope()==='practice'?mode():icon('settings'),'','mobile',mode()+' · 설정')+'</div>'
 const top=(title,controls='',cls='')=>'<header class="top '+cls+'">'+title+controls+tools+'</header>'
 const next=list.find(x=>!x.done)
 const blank=t=>'<div class="blank">'+t+'</div>'
 const trash=s=>btn('trash',icon('trash'),s.id,'trash',find(s.task).title+' · '+s.date+' 이 일정만 삭제')
 const rows=(arr,emptyText='아직 일정이 없어요')=>arr.map(x=>{
   const s=x.type==='slot'?x:null,t=s?find(s.task):x,p=find(t.project),done=s?s.done:t.status==='done'
   const planned=byTask.get(t.id)||[]
   const firstPending=planned.find(x=>!x.done)
   const late=t.due&&!done?' <span class="due '+(t.due<=today()?'urgent':'')+'">'+(t.due===today()?'오늘':short(t.due))+' 마감</span>':''
   const plan=s?(!done&&s.date<today()?btn('move','오늘로',s.id+'|'+today(),'soft'):'')
     :firstPending?btn('edit',short(firstPending.date)+' · '+planned.filter(x=>x.done).length+'/'+planned.length,firstPending.id,'soft')
     :planned.length?btn('edit','일정 보기',t.id,'soft')
     :done?'':btn('plan',icon('calendar'),t.id,'',t.title+' 날짜 지정')+btn('doToday','오늘 하기',t.id,'soft')
   return `<div class="row ${plan?'planned':''} ${done?'done':''} ${s&&s===next?'next':''}" ${s?'draggable="true" data-drag="'+s.id+'"':''}>
    ${s?btn('edit',s.time||'종일',s.id,'time'):''}
    ${btn('tick','<span>'+(done?icon('check'):'')+'</span>',x.id,'tick',t.title+(done?' 완료 취소':' 완료'))}
    ${btn('edit','<strong>'+esc(t.title)+'</strong><small>'+(p?dot(p)+esc(p.title):t.area==='work'?'업무':'일상')+(s&&s.date!==day?' · '+short(s.date):'')+(t.owner?' · '+esc(t.owner):'')+(t.status!=='todo'&&!done?' · '+statuses[t.status]:'')+late+'</small>',x.id,'grow')}
    ${s?trash(s):''}
    ${plan?'<div class="plan">'+plan+'</div>':''}
   </div>`
 }).join('')||blank(emptyText)
 const quick=btn('newTask',icon('plus')+'할 일 추가','','primary')
 const start=shift(day,-weekday(day))
 const week=Array.from({length:7},(_,i)=>shift(start,i))
 const strip='<div class="strip">'+btn('prev',icon('prev'),'','','이전 주')+week.map((d,i)=>btn('day',days[i]+'<b>'+Number(d.slice(8))+'</b><em class="'+(at(d).some(x=>!x.done)?'has':'')+'"></em>',d,d===day?'focus':d===today()?'now':'',short(d)+' '+days[i]+'요일, 일정 '+at(d).length+'건')).join('')+btn('next',icon('next'),'','','다음 주')+'</div>'
 const dayTitle='<h1>'+btn('datePicker',short(day)+' '+days[weekday(day)]+'요일','','','')+'</h1>'
 const heading=top(dayTitle,strip,'daytop')
 const isToday=day===today()
 function focus(){
   if(!next)return '<section class="hero"><h2>'+(list.length?'할 일을 모두 마쳤어요':isToday?'오늘은 비어 있어요':'비어 있는 날이에요')+'</h2>'+(list.length?'':'<p>할 일을 적으면 여기에 먼저 보여요</p>')+'</section>'
   const t=find(next.task),p=find(t.project)
   return '<section class="hero" aria-label="다음 할 일"><p>'+(isToday?'다음 할 일':'이날 할 일')+' <b>'+(next.time||'종일')+'</b></p><h2>'+btn('edit',esc(t.title),next.id)+'</h2><p>'+(p?esc(p.title):t.area==='work'?'업무':'일상')+(t.due?', '+(t.due===today()?'오늘':short(t.due))+' 마감':'')+'</p><div class="herobtns">'+btn('tick',icon('check')+'완료',next.id,'gold')+btn('move',isToday?'내일로':'다음 날로',next.id+'|'+shift(day,1),'dim')+'</div></section>'
 }
 const relatedNotes=all('note').filter(r=>match(r)&&r.date===day)
 const daily=(filter='')=>`<section class="card"><div class="line"><h2>${isToday?'오늘 일정':'일정'}</h2>${filter}<small>${list.length-complete}개 남음</small></div>
 ${rows(list)}
 <div class="quickbar"><form id="quick">${u.area==='all'?'<select aria-label="빠른 할 일 분류" name="area"><option value="work">업무</option><option value="life">일상</option></select>':'<input type="hidden" name="area" value="'+esc(u.area)+'">'}<input name="title" required maxlength="300" autocomplete="off" aria-label="빠른 할 일" placeholder="3시 자료 전달">${btn('detail','자세히','','','자세히 입력해서 추가')}<button class="add" aria-label="할 일 추가">${icon('plus')}</button></form></div></section>`
 const records=all('record').filter(match).sort((a,b)=>b.date.localeCompare(a.date)||b.created.localeCompare(a.created))
 const record=r=>btn('edit','<small>'+short(r.date)+' · '+(r.area==='life'?'일상':'업무')+(r.private?' · 비공개':'')+(r.source?' · 자동':'')+'</small><div class="excerpt">'+esc(r.body)+'</div>',r.id,'record')
 const loose=tasks.filter(t=>!byTask.has(t.id)&&t.status!=='done')
 const ofDay=records.filter(r=>r.date===day)
 const memo=ofDay.filter(r=>!r.source&&!r.body.startsWith('하루 요약 ·')&&!(r.body||'').startsWith('[하루 시간순 기록]\n')).at(-1)
 const rail=`<aside><section class="loose"><h2>날짜 없는 일</h2>
 ${rows(loose,'모두 날짜가 있어요')}</section>
 <section><div class="line"><h2><label for="memo">${isToday?'오늘 기록':'하루 기록'}</label></h2>${memo?.private?'<small>비공개</small>':''}<small id="saved"></small>${memo?btn('edit','설정',memo.id,'','기록 설정')+btn('newRecord',icon('plus'),'','','기록 추가'):''}</div>
 <div id="dayShortcuts"></div>
 <textarea id="memo" data-record="${memo?.id||''}" data-day="${day}" maxlength="60000" placeholder="떠오른 생각이나 있었던 일">${esc(memo?.body)}</textarea>
 ${relatedNotes.map(n=>btn('openNote',icon('timeline')+esc(n.title),n.id,'related')).join('')}${ofDay.filter(r=>r!==memo).map(record).join('')}
 </section></aside>`
 function calendar(){
   const first=day.slice(0,8)+'01',base=u.month?shift(first,-weekday(first)):start
   const cells=Array.from({length:u.month?42:7},(_,i)=>{
    const d=shift(base,i)
    return `<section data-drop="${d}" class="${d===day?'current':''} ${d.slice(0,7)!==day.slice(0,7)?'muted':''}">
     ${btn('day',Number(d.slice(8)),d,d===today()?'focus':'',d).replace('<button','<button data-weekday="'+days[weekday(d)]+'"')}
     ${at(d).map(s=>`<div draggable="true" data-drag="${s.id}" class="event ${s.done?'done':''}" style="--ink:${color(find(find(s.task).project))}">${btn('tick','<span>'+(s.done?icon('check'):'')+'</span>',s.id,'tick','완료 전환 '+find(s.task).title)}${btn('edit',esc((s.time?s.time+' ':'')+find(s.task).title),s.id,'grow')}${trash(s)}</div>`).join('')}
     ${btn('addOn','＋',d,'addOn',d+' 일정 추가')}</section>`
   }).join('')
   return `${top('<h1>'+btn('datePicker',day.slice(0,4)+'년 '+Number(day.slice(5,7))+'월')+'</h1>','<div class="steps">'+step+'</div><div class="seg">'+btn('week','주간','',!u.month?'selected':'')+btn('month','월간','',u.month?'selected':'')+'</div>'+areas)}
    <div class="scroll"><div class="grid ${u.month?'month':''}">${[...days].map(d=>'<b>'+d+'</b>').join('')}${cells}</div></div>
    <h2 class="picked">${short(day)} ${days[weekday(day)]}요일</h2><div class="split"><div>${daily()}</div>${rail}</div>`
 }
 const noteLink=n=>btn('openNote','<small>'+short(n.date)+(n.private?' · 비공개':'')+'</small><strong>'+esc(n.title)+'</strong>',n.id,'notelink '+(n.id===u.note?'current':''))
 function project(){
   const p=projects.find(r=>r.id===u.project)||projects[0]
   if(!p)return top('<h1>프로젝트</h1>',areas)+blank('새 프로젝트를 만들어 노트를 모아 보세요')+btn('newProject','프로젝트 만들기','','primary')
   u.project=p.id
   const notes=all('note').filter(n=>n.project===p.id).sort((a,b)=>b.updated.localeCompare(a.updated))
   const n=notes.find(r=>r.id===u.note)||notes[0]
   u.note=n?.id
   const linked=tasks.filter(t=>t.project===p.id)
   return `${top('<h1>'+dot(p)+esc(p.title)+'</h1>','<div class="projectactions">'+btn('edit','이름 수정',p.id)+(api?btn('meeting','회의 기록','','soft'):'')+btn('newNote',icon('plus')+'노트','','primary')+'</div>')}
   <div class="projectbar">${projects.map(x=>btn('project',esc(x.title),x.id,p===x?'soft':'')).join('')}${btn('newProject','＋ 프로젝트')}</div>
   <div class="book"><div class="notes">${notes.map(noteLink).join('')||blank('첫 회의록을 남겨 보세요')}</div><div class="card">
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
 const archive=()=>top('<h1>기록</h1>',areas+btn('newRecord',icon('plus')+'기록','','primary'))+'<div class="card">'+(stream()||blank('아직 기록이 없어요'))+'</div>'
 const switcher='<div class="seg journal-switch">'+btn('dayMode','하루','day',!u.archive?'selected':'')+btn('dayMode','전체 기록','archive',u.archive?'selected':'')+'</div>'
 const journal=()=>u.archive?switcher+archive():heading+switcher+'<div id="dayFeed">'+dayPanel(state.rows,u,null,native)+'</div>'
 const content=u.tab==='today'?heading+'<div class="split"><div>'+focus()+daily(areas)+(due.length?'<section class="more"><h2>마감 확인</h2>'+rows(due)+'</section>':'')+(overdue.length?'<section class="more"><h2>이전 미완료</h2>'+rows(overdue)+'</section>':'')+'</div>'+rail+'</div>':u.tab==='calendar'?calendar():u.tab==='project'?project():journal()
 return `<nav aria-label="주 메뉴"><div class="logo">정리노트</div><div class="links">${nav}</div>
 <div class="sideprojects"><div class="line"><small>프로젝트</small>${btn('newProject',icon('plus'),'','','새 프로젝트')}</div>${projects.map(p=>btn('project',dot(p)+esc(p.title),p.id,u.tab==='project'&&u.project===p.id?'active':'')).join('')}</div>
 <footer>${btn('history',icon('history')+'변경 이력')}${btn('account',icon('settings')+mode()+' · 설정')}</footer></nav>
 <main class="${u.tab}"><article>${content}</article></main>`
}

const dayTool=(id,label,active=false)=>btn('haru',label,id,active?'capturing':'')
export function shortcuts(feed){
  return '<div class="journal-quick">'+btn('showDay','시간순 보기 '+icon('next'))+
    (feed?.day?btn('mood',esc(feed.mood||'마음 남기기'))+dayTool('audio',feed.recording?'녹음 중':'녹음',feed.recording):'')+'</div>'
}

export function dayPanel(rows,u,feed,native){
  const items=dayItems(rows,u.day,feed)
  const available=native&&feed?.day===u.day
  const tools=available?'<div class="journal-tools">'+
    dayTool('audio',feed.recording?'녹음 중':'녹음',feed.recording)+
    dayTool('photos','사진')+dayTool('video',feed.video?'촬영 중':'영상',feed.video)+
    dayTool('places',feed.location?'위치 기록 중':'위치',feed.location)+'</div>':''
  const mood=available?btn('mood',esc(feed.mood||'마음 남기기'),'','mood'):''
  const actions=native&&!feed?.login?dayTool('settings',icon('settings')+' 설정'):''
  const status=feed?.login?btn('account','로그인하고 기기 기록 연결','','soft'):feed?.locked?dayTool('device','기기 기록 잠금 해제'):
    feed?.error?btn('retryFeed','기기 기록 다시 불러오기'):
    native&&!feed?'<small role="status">기기 기록 불러오는 중…</small>':''
  const tasks=available&&feed.tasks?.length?'<div class="suggestions"><strong>녹음에서 찾은 할 일</strong>'+
    feed.tasks.map((task,i)=>btn('dayTask',icon('plus')+esc(task),i)).join('')+'</div>':''
  const timeline=items.map(item=>{
    const label=(item.local?'기기 · ':'')+item.kind+(item.private?' · 비공개':'')
    const time=(item.nextDay?'익일 ':'')+(item.time||'—')
    return btn(item.action,'<time>'+esc(time)+'</time><span><small>'+esc(label)+'</small><strong>'+
      esc(item.title)+'</strong>'+(item.memo?'<small class="day-detail">'+esc(item.memo)+'</small>':'')+'</span>'+icon('next'),item.id,'day-event')
  }).join('')
  const bottom=native&&!feed?.login?'<div class="journal-more">'+dayTool('timeline','장면 · AI 정리')+
    dayTool('reviews','돌아보기')+dayTool('history','지난 장면')+dayTool('search','기기 검색')+'</div>':''
  const share=available&&(feed.events.length||feed.mood)?btn('publishDay','기기 기록 검토 후 저장','','primary'):''
  const capture=feed?.capture
  const controls=[]
  if(capture){
    if(capture.active){
      controls.push('<small>'+(capture.paused?'자동 기록 일시정지 중':'자동 기록 중')+'</small>')
      controls.push(btn(capture.paused?'log-resume':'log-pause',capture.paused?'자동 기록 계속':'일시정지','','soft'))
      controls.push(btn('log-stop','기록 종료','','danger'))
    }else if(available&&u.day===today()){
      controls.push(btn('log-settings','자동 기록 시작','','primary'))
    }
    if(capture.pending)controls.push(btn('log-cancel','집계 공유 취소'))
    if(available&&capture.items.length){
      controls.push(btn('log-digest','건수 요약'))
      if(!capture.active)controls.push(btn('log-clear','자동 기록 삭제','','danger'))
    }
  }
  const compose=native?'<section class="card day-compose"><div class="line"><h2>하루 기록</h2>'+mood+actions+'</div>'+
    tools+status+tasks+(controls.length?'<div class="capture-actions">'+controls.join('')+'</div>':'')+'</section>':''
  return compose+'<section class="card day-list"><div class="line"><h2>시간순</h2>'+
    btn('newRecord',icon('plus')+'기록','','soft')+'</div>'+
    (timeline||'<div class="blank">이날의 첫 기록을 남겨 보세요.</div>')+share+'</section>'+bottom
}
