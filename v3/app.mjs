import {vaultInfo,leaveVault,todayStream,vaultAction,previews} from './vault.mjs'
import {rememberChecks,captureAction,captureStatus,stopDay,checkMic,uploadPending} from './day.mjs'
import {today,shift} from './backend/model.mjs'
import {resume,read,save,api,scope,connect,leave,newer} from './data.mjs'
import {haruDraft,scheduleRows} from './haru.mjs'
import {esc,btn,icon,view,dayPanel} from './views.mjs'
import {frame,editor,command} from './forms.mjs'
import {parseQuick} from './quick.mjs'
const $=id=>document.getElementById(id)
const u={area:'all',tab:'today',day:today(),month:false}
let state,editing,dirty=false,timer,saving=false,notice,selected=''
const dialog=$('modal')
dialog.addEventListener('cancel',()=>{document.body.append($('toast'));editing=null})
const find=id=>state.rows.find(r=>r.id===id)
const field=()=>$('body')
function say(msg,undo){
 clearTimeout(notice)
 const el=$('toast')
 ;(dialog.open?dialog:document.body).append(el)
 el.textContent=msg
 if(undo)el.insertAdjacentHTML('beforeend',btn('undo','되돌리기',undo))
 notice=setTimeout(()=>el.textContent='',undo?6500:3900)
}
let feed,feedRequest=0,scheduled
const hasHaru=()=>globalThis.Capacitor?.isPluginAvailable?.('Haru')
const haruCall=(method,fields={})=>window.Capacitor.nativePromise('Haru',method,{uid:scope(),day:u.day,...fields})
function paintFeed(){
 if($('dayShortcuts'))$('dayShortcuts').innerHTML=todayStream(state.rows,u,feed)
 const dates=new Set(feed?.vault?.days||[])
 document.querySelectorAll('.strip [data-a=day],.month [data-weekday]').forEach(b=>{
   b.classList.toggle('local-day',dates.has(b.dataset.id))
 })
 if($('dayFeed')){ $('dayFeed').innerHTML=dayPanel(state.rows,u,feed,hasHaru()); previews(u.day) }
}
async function loadFeed(mood){
 const request=++feedRequest,uid=scope(),day=u.day
 if(!hasHaru()||!($('dayFeed')||$('dayShortcuts')))return
 if(uid==='practice'){feed={login:true};paintFeed();return}
 try{
   const latest=await haruCall('feed',mood?{mood}:{})
   latest.vault=await vaultInfo(day,u.tab==='timeline')
   latest.capture=await captureStatus(day)
   if(request!==feedRequest||uid!==scope()||day!==u.day||document.hidden)return
   feed=latest
 }catch(e){
   if(request!==feedRequest)return
   feed={error:true}
   if(mood)say(e.message)
 }
 paintFeed()
}
function draw(){
 if(scope()!=='practice'&&hasHaru()&&scheduled!==state){
   scheduled=state
   haruCall('schedule',{rows:scheduleRows(state.rows)}).catch(()=>{
     scheduled=null
     say('하루 일정을 갱신하지 못했어요')
   })
 }
 feed=null
 $('root').innerHTML=view(state,u)
 paintFeed()
 loadFeed()
 selected=''
 const box=field()
 if(box){
   box.maxLength=60000
   if(box.id==='body')box.onselect=()=>{
     selected=box.value.substring(box.selectionStart,box.selectionEnd).trim()
     box.parentElement.classList.toggle('selecting',!!selected)
   }
   box.oninput=()=>{
     dirty=true
     $('saved').textContent='저장 중…'
     clearTimeout(timer)
     timer=setTimeout(()=>safely(flush),850)
   }
 }
}
function show(html){
 document.body.append($('toast'))
 $('toast').textContent=''
 dialog.innerHTML=html
 if(!dialog.open)dialog.showModal()
}
function close(){
 document.body.append($('toast'))
 dialog.close()
 editing=null
}
async function safely(fn){
 try{await fn()}catch(e){say(e.message)}
}
async function write(c){
 if(saving)throw Error('저장 중이에요. 잠시 후 다시 시도해 주세요')
 saving=true
 try{state=await save({...c,version:state.version})}
 catch(e){
   if(e.message.startsWith('변경된')){
     const next=await read()
     const local=find(c.id), latest=next.rows.find(r=>r.id===c.id)
     if(local&&latest&&JSON.stringify(local)===JSON.stringify(latest)){
       state=await save({...c,version:next.version})
       return
     }
     if(dirty&&field()){
       show(frame('내용이 다른 곳에서 변경됐어요','<p>덮어쓰지 않았어요. 작성 중인 글을 복사한 후 최신 내용을 열어 주세요.</p><textarea readonly>'+esc(field().value)+'</textarea>'+btn('discard','최신 내용 열기','','soft')))
     }
   }
   throw e
 }finally{saving=false}
}
async function flush(){
 clearTimeout(timer)
 if(!dirty)return
 const box=field(),body=box.value
 if(box.id==='body'){
   try{await write({action:'update',id:u.note,data:{body}})}
   catch(e){$('saved').textContent='저장 실패';$('saved').parentElement.classList.add('failed');throw e}
   $('saved').parentElement.classList.remove('failed')
 }
 if(body!==box.value)return flush()
 dirty=false
 $('saved').textContent=body.trim()||box.id==='body'?'저장됨':''
}
async function commit(c){
 const removing=c.action==='delete'&&find(c.id)?.type==='slot'?find(c.id):null
 await write(c)
 if(c.action==='create'){
   const id=state.history[0].target
   if(c.type==='project'){u.tab='project';u.project=id;u.note=null}
   if(c.type==='note')Object.assign(u,{note:id,projectMode:'notes',editNote:true})
   const r=find(id)
   if(u.area!=='all'&&r?.area)u.area=r.area
 }
 close()
 draw()
 say(removing?removing.date.slice(5).replace('-','/')+' 일정만 삭제했어요':state.history[0].label,c.action!=='undo'&&state.history[0].before?state.version:'')
}
function edit(type,id='',seed={}){
 editing={type,id,seed}
 show(editor(state,u,type,id,seed))
}
function history(){
 show(frame('변경 이력',(state.history[0]?.before?btn('undo','최근 변경 되돌리기','','soft'):'')+state.history.map(h=>'<p><small>'+esc(h.actor)+' · '+new Date(h.now).toLocaleString('ko-KR',{timeZone:'Asia/Seoul'})+'</small><br>'+esc(h.label)+'</p>').join('')||'변경 이력이 없어요'))
}
function search(){
 show(frame('전체 검색','<input id="q" autofocus placeholder="프로젝트, 할 일, 노트, 기록"><div id="hits"></div>'))
 const filter=()=>{
   const term=$('q').value.trim().toLowerCase()
   $('hits').innerHTML=state.rows.filter(r=>r.type!=='slot'&&[r.title,r.body,r.owner,r.quote].join(' ').toLowerCase().includes(term)).slice(0,60).map(r=>btn(r.type==='note'?'openNote':r.type==='project'?'project':'edit',esc(r.title||r.body.slice(0,60)),r.id,'record')).join('')||'결과가 없어요'
 }
 $('q').oninput=filter
 $('q').focus()
 filter()
}
async function act(a,id){
 if(a==='close')return close()
 if(a==='importJournal'){
   if(scope()==='practice')return act('account')
   await flush()
   const uid=scope()
   const {syncText}=await import('./sync-text.mjs')
   const result=await syncText({uid,read,save,scope,show,frame,dialog})
   if(uid===scope()&&result&&dialog.querySelector('#syncProgress')){state=result.state;close();draw();say(result.message)}
   return
 }
 if(a==='discard'){
   const next=await read()
   dirty=false
   state=next
   close()
   return draw()
 }
 await flush()
 const r=find(id)
 if(a.startsWith('vault-'))return vaultAction(a.slice(6),id,{u,rows:state.rows,feed,show,close,draw,refresh:loadFeed,say,paint:paintFeed,edit})
 if(a==='projectMode'){u.projectMode=id;u.editNote=false;draw();window.scrollTo(0,0);return}
 if(a.startsWith('log-')){
   await captureAction(a.slice(4),id,{day:u.day,rows:state.rows,status:feed?.capture,show,close,edit,refresh:loadFeed})
   if(a==='log-stop')await shareDay()
   return
 }
 if(a==='goVault'){close();return act('vault-jump','summary')}
 if(a==='projectMenu')return show(frame('프로젝트 관리',btn('edit','이름 수정',id,'soft')+btn('newProject','새 프로젝트','','primary')))
 if(a==='slotMemo'){
   const task=find(r.task)
   return edit('record','',{date:r.completedAt?today(Date.parse(r.completedAt)):r.date,area:task.area,body:'['+task.title+']\n'})
 }
 if(a==='attach'){
   const media=hasHaru()?btn('goVault','기록 보관함','','soft'):''
   return show(frame('추가하기',btn('detail','할 일 상세','task','soft')+btn('detail','메모 · 비공개 설정','record','soft')+media))
 }
 if(a==='edit')return edit(r.type,id,r)
 if(a==='dayMode'||a==='showDay'){
   u.archive=id==='archive'
   draw()
   window.scrollTo(0,0)
   return
 }
 if(a==='retryFeed')return loadFeed()
 if(a==='mood'){
   return show(frame('오늘의 마음','<div class="moods">'+feed.moods.map(m=>btn('pickMood',esc(m),m,m===feed.mood?'primary':'soft')).join('')+'</div>'))
 }
 if(a==='pickMood'){close();return loadFeed(id)}
 if(a==='dayTask')return edit('task','',{title:feed.tasks[id],area:'life'})
 if(a==='haru'){
   const uid=scope()
   if(uid==='practice')return act('account')
   if(dialog.open)close()
   const result=await haruCall('open',{section:id,rows:scheduleRows(state.rows)})
   if(uid!==scope())return
   if(a==='haru')await loadFeed()
   if(!result.type)return
   const draft=haruDraft(state.rows,result)
   if(!draft)return
   if(draft.seed.body?.length>60000)throw Error('기록이 너무 길어요. 장면을 정리한 뒤 다시 시도해 주세요.')
   if(draft.id&&!confirm('이 날짜에 저장한 시간순 기록이 있어요. 새 내용으로 검토할까요? 저장하면 기존 내용을 교체해요.'))return
   return edit(draft.type,draft.id,draft.seed)
 }
 if(a==='meeting'){
   const {openMeeting}=await import('./meetings.mjs')
   const uid=scope()
   const pauseDay=async active=>{
     if(uid==='practice'||!hasHaru())return
     if(active)await checkMic()
     await window.Capacitor.nativePromise('Haru','meeting',{uid,active})
   }
   return openMeeting({pauseDay,project:find(u.project),dialog,show,close,saveNote:async data=>{
     await write({action:'create',type:'note',data})
     Object.assign(u,{note:state.history[0].target,projectMode:'notes',editNote:true})
     draw()
   }})
 }
 if(a==='goJournal'){document.querySelector('.dayRail')?.scrollIntoView({block:'start'});return}
 if(a==='newProject')return edit('project')
 if(a==='newNote')return edit('note')
 if(a==='newRecord')return edit('record')
 if(a==='addOn')u.day=id
 if(['newTask','addOn'].includes(a))return edit('task')
 if(a==='detail'){
   const form=$('quick').elements
   const text=form.title.value.trim()
   const area=u.area==='all'?(id==='record'?'life':'work'):u.area
   return id==='record'?edit('record','',{body:text,area,private:form.kind.value==='private'}):edit('task','',{title:text,area})
 }
 if(a==='doToday')return commit({action:'update',id,data:{},dates:[today()]})
 if(a==='move'){
   const [slot,date]=id.split('|')
   return commit({action:'update',id:slot,data:{date}})
 }
 if(a==='plan')return edit('slot','',{task:id})
 if(a==='saveNote')return say('저장됨')
 if(a==='extract'||a==='suggest'){
   if(a==='suggest')selected=id
   const n=find(u.note)
   if(!selected||!n.body.includes(selected))throw Error('노트에서 할 일로 만들 문장을 먼저 선택해 주세요')
   if(selected.length>300)throw Error('300자 이내로 선택해 주세요')
   const existing=state.rows.find(x=>x.note===n.id&&x.quote===selected)
   if(existing)return edit('task',existing.id,existing)
   return edit('task','',{title:selected,quote:selected,project:n.project,note:n.id,area:n.area})
 }
 if(a==='tick'&&r.type==='task'){
   const instances=state.rows.filter(x=>x.task===id)
   if(instances.length===1)return commit({action:'update',id:instances[0].id,data:{done:!instances[0].done}})
   if(instances.length>1)return edit('task',id,r)
 }
 if(a==='tick')return commit({action:'update',id,data:r.type==='slot'?{done:!r.done}:{status:r.status==='done'?'todo':'done'}})
 if(a==='delete')return confirm('이 항목을 삭제할까요?')&&commit({action:'delete',id})
 if(a==='undo'&&id&&Number(id)!==state.version)throw Error('그사이 내용이 바뀌었어요. 변경 이력에서 확인해 주세요')
 if(a==='undo')return commit({action:'undo'})
 if(a==='history')return history()
 if(a==='search')return search()
 if(a==='account')return show(frame('저장 공간',(window.Capacitor?.isNativePlatform?.()?'<small>정리노트 3.2.1</small><a href="../index.html?legacy=1">이전 앱 열기</a>':'<a href="../index.html?legacy=1">이전 화면 열기</a>')+'<p>'+(scope()==='practice'?'이 브라우저에만 저장되는 예시 공간입니다. 실제 계정과 분리되어 있어요.':'Firebase 계정에 연결되어 있어요.')+'</p>'+(scope()!=='practice'?btn('logout','로그아웃'):api?(window.Capacitor?.isNativePlatform?.()?'':btn('existing','기존 정리노트 계정으로 계속'))+btn('login','Google 계정 연결','','primary')+'<form id="emailLogin"><label>이메일<input type="email" name="email" autocomplete="username" required></label><label>비밀번호<input type="password" name="password" autocomplete="current-password" required></label><button>이메일 로그인</button></form>':'<small>서버 연결 전 · 실제 계정 사용 안 함</small>')+btn('history',icon('history')+'변경 이력')+btn('refresh','새로고침')))
 if(a==='login'||a==='existing'||a==='logout'){
   await leaveVault()
   await stopDay()
   state=await (a==='logout'?leave():connect(undefined,undefined,a==='existing'))
   Object.assign(u,{tab:'today',area:'all',project:null,note:null})
 }
 if(a==='refresh')state=await read()
 if(a==='nav'){
   if(id==='today')u.day=today()
   if(u.tab==='timeline'&&id!=='timeline'){feedRequest++;feed=null;paintFeed();await leaveVault();u.section='summary';u.tiles=false}
   u.tab=id
   u.archive=false
   window.scrollTo(0,0)
 }
 if(a==='area')u.area=id
 if(a==='datePicker'){
   show(frame('날짜로 이동','<form id="jump"><input type="date" required name="day" value="'+u.day+'"><button class="primary">이동</button></form>'))
   return
 }
 if(a==='project'||a==='openNote'){
   if(u.tab==='timeline')await leaveVault()
   Object.assign(u,{tab:'project',area:'all',archive:false,project:r.project||id,note:a==='openNote'?id:null,editNote:a==='openNote',projectMode:a==='openNote'?'notes':'tasks'})
   window.scrollTo(0,0)
 }
 if(['day','now','prev','next','datePicker'].includes(a))u.tiles=false
 if(a==='day'||a==='pickLogs')u.day=id
 if(a==='now')u.day=today()
 if(a==='week'||a==='month')u.month=a==='month'
 if(a==='prev'||a==='next'){
   const n=a==='prev'?-1:1
   if(u.tab==='calendar'&&u.month){
     const d=new Date(u.day.slice(0,8)+'01T00:00Z')
     d.setUTCMonth(d.getUTCMonth()+n)
     u.day=d.toISOString().slice(0,10)
   }else u.day=shift(u.day,7*n)
 }
 close()
 draw()
 if(u.tab==='calendar'&&(a==='pickLogs'||a==='day'&&(u.month||matchMedia('(max-width:960px)').matches))){
   document.querySelector('.pickedLine')?.scrollIntoView({block:'start'})
 }
 if(u.tab==='calendar'&&['nav','week','month','prev','next','now'].includes(a))window.scrollTo(0,0)
}
document.onpointerdown=e=>{
 if(e.target.closest('[data-a="extract"]')&&$('body')){
   const box=$('body')
   const part=box.value.slice(box.selectionStart,box.selectionEnd).trim()
   if(part)selected=part
 }
}
document.onclick=e=>{
 const b=e.target.closest('[data-a]')
 if(b)safely(()=>act(b.dataset.a,b.dataset.id))
}
document.addEventListener('change',e=>{
 if(e.target.id?.startsWith('take-'))rememberChecks()
 if(e.target.id==='projects')safely(()=>act('project',e.target.value))
 if(e.target.name==='kind'){
   const input=$('quick').elements.title,memo=e.target.value!=='task'
   input.placeholder=memo?(e.target.value==='private'?'AI 조회 제외':'AI 조회 가능 메모'):'3시 자료 전달'
   input.maxLength=memo?60000:300
   input.focus()
 }
})
document.onsubmit=e=>{
 e.preventDefault()
 const f=e.target
 safely(async()=>{
   await flush()
   if(f.id==='jump'){u.day=f.elements.day.value;close();draw();return}
   if(f.id==='emailLogin'){
     await leaveVault()
   await stopDay()
     state=await connect(f.elements.email.value,f.elements.password.value)
     Object.assign(u,{tab:'today',area:'all',project:null,note:null})
     close()
     draw()
     return
   }
   if(f.id==='quick'){
     if(f.elements.kind.value!=='task'){
       const body=f.elements.title.value.trim()
       if(!body)throw Error('메모를 입력해 주세요')
       return commit({action:'create',type:'record',data:{body,private:f.elements.kind.value==='private',date:u.day,area:u.area==='all'?'life':u.area}})
     }
     const {title,time}=parseQuick(f.elements.title.value)
     return commit({action:'create',type:'task',data:{title,area:u.area==='all'?'work':u.area},dates:[u.day],time})
   }
   const {type,id,seed}=editing
   await commit(command(f,type,id,seed,u))
 })
}
document.onkeydown=e=>{
 if((e.ctrlKey||e.metaKey)&&e.key.toLowerCase()==='k'&&!dialog.open){e.preventDefault();safely(()=>act('search'))}
}
document.ondragstart=e=>{
 const id=e.target.closest('[data-drag]')?.dataset.drag
 if(id)e.dataTransfer.setData('application/x-journal',id)
}
document.ondragover=e=>{if(e.target.closest('[data-drop]'))e.preventDefault()}
document.ondrop=e=>{
 const date=e.target.closest('[data-drop]')?.dataset.drop
 const id=e.dataTransfer.getData('application/x-journal')
 if(date&&find(id)?.type==='slot'){
   e.preventDefault()
   safely(()=>commit({action:'update',id,data:{date}}))
 }
}
let sharing=false
async function shareDay(){
 if(!state||sharing||dirty||saving||dialog.open||document.hidden||document.activeElement?.matches('input,textarea'))return
 sharing=true
 const before=state
 try{
   await uploadPending(before.rows,async command=>{
     if(before!==state||dirty||saving||dialog.open||document.activeElement?.matches('input,textarea'))throw Error('집계 공유 대기 중')
     await commit(command)
     say('하루 집계를 공유했어요')
   })
 }finally{sharing=false}
}
document.addEventListener('visibilitychange',()=>safely(shareDay))
setInterval(()=>safely(shareDay),20000)
setInterval(async()=>{
 if(!feed?.capture?.active||document.hidden||dialog.open||u.tab==='timeline'&&u.section==='settings')return
 const status=await captureStatus(u.day).catch(()=>null)
 if(status&&!status.active){await loadFeed();safely(shareDay)}
 else if(status&&feed?.capture&&(status.modes!==feed.capture.modes||status.paused!==feed.capture.paused||status.items.length!==feed.capture.items.length))loadFeed()
},5000)
async function sync(){
 if(!state||document.hidden||saving||dirty||dialog.open||document.activeElement?.matches('input,textarea'))return
 const old=state
 if(scope()==='practice'||await newer(old.version)){
   const next=await read()
   if(old===state&&!saving&&!dirty&&!dialog.open&&!document.activeElement?.matches('input,textarea')&&next.version!==old.version){state=next;draw()}
 }
}
window.onbeforeunload=e=>{if(dirty||saving||dialog.querySelector('#mic')){e.preventDefault();e.returnValue=true}}
window.onstorage=()=>safely(sync)
window.onfocus=()=>safely(sync)
document.addEventListener('visibilitychange',()=>{
 if(!hasHaru()||!state)return
 if(document.hidden){
   feedRequest++
   if(u.tab==='timeline'){
     if(dialog.open&&dialog.querySelector('#reviewText,#captureSheet'))close()
     u.tiles=false
     leaveVault().catch(()=>{})
   }
   feed=null
   paintFeed()
 }else loadFeed()
})
setInterval(()=>{if(!document.hidden&&!dialog.open&&$('dayFeed')&&u.section!=='settings')loadFeed()},60000)
setInterval(()=>safely(sync),30000)
safely(async()=>{
 try{state=api?await resume():await read();draw();safely(shareDay)}
 catch(e){
   $('root').textContent='계정 연결에 실패했습니다. '
   const retry=document.createElement('button')
   retry.textContent='다시 로그인'
   retry.onclick=()=>safely(async()=>{state=await leave();draw();await act('account')})
   $('root').append(retry)
   throw e
 }
})
