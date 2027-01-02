import test from 'node:test'
import assert from 'node:assert/strict'
import {empty,apply,visible,shift,today} from '../backend/model.mjs'
import {transact,search} from '../backend/service.mjs'
import worker from '../site/worker.mjs'
import {examples} from '../data.mjs'
import {view} from '../views.mjs'
import {parseQuick} from '../quick.mjs'

function fixture(){
 let s=empty()
 const run=(c,actor)=>{s=apply(s,{version:s.version,...c},actor);return s.history[0].target}
 const add=(type,data)=>run({action:'create',type,data})
 const get=id=>s.rows.find(r=>r.id===id)
 return {run,add,get,state:()=>s}
}
test('회의록 → 두 실행일 → 회신 대기 복원, 마감일 및 원문 보존',()=>{
 const {add,run,get,state}=fixture()
 const project=add('project',{title:'P',area:'work'})
 const note=add('note',{title:'N',project,date:'2026-12-31',body:'A\n전화'})
 const id=run({action:'create',type:'task',data:{title:'전화',due:'2027-01-12',status:'waiting',project,note,quote:'전화'},dates:['2027-01-01','2027-01-08']})
 const [a,b]=state().rows.filter(r=>r.task===id)
 run({action:'update',id:a.id,data:{done:true}},'GPT')
 assert.equal(get(id).status,'waiting')
 run({action:'update',id:b.id,data:{date:'2027-01-10',done:true}})
 assert.equal(get(id).status,'done')
 assert.equal(get(id).due,'2027-01-12')
 assert.equal(get(note).body,'A\n전화')
 run({action:'undo'})
 assert.equal(get(id).status,'waiting')
 assert.equal(get(b.id).date,'2027-01-08')
 assert.throws(()=>run({action:'delete',id:note}))
 assert.throws(()=>run({action:'update',id:note,data:{private:true}}))
 assert.throws(()=>run({action:'update',id:b.id,data:{date:a.date}}))
})
test('날짜 없는 업무, 중복 실행일, 충돌, 잘못된 날짜',()=>{
 const {run,add,state}=fixture()
 const id=add('task',{title:'later',area:'life'})
 assert.equal(state().rows.length,1)
 assert.throws(()=>run({action:'update',id,data:{due:'2027-02-29'}}))
 assert.throws(()=>run({action:'update',id,version:0,data:{status:'done'}}))
 assert.throws(()=>run({action:'update',id,dates:['2027-01-01','2027-01-01']}))
 assert.equal(state().rows.length,1)
 assert.equal(shift('2026-12-31',1),'2027-01-01')
})
test('비공개 조회·수정·삭제 제한, 자동 기록 멱등성',()=>{
 const {run,add,state}=fixture()
 const id=add('record',{area:'life',body:'hidden',private:true,date:today()})
 const project=add('project',{area:'life',title:'p'})
 const note=add('note',{project,title:'secret',body:'private',private:true,date:today()})
 assert.throws(()=>run({action:'update',id:note,data:{title:'new'}},'GPT'))
 assert.throws(()=>run({action:'delete',id},'GPT'))
 assert.throws(()=>run({action:'undo'},'GPT'))
 const data={area:'work',date:today(),body:'summary',source:'phone-1'}
 const c={action:'create',type:'record',data}
 run(c,'자동 기록')
 run(c,'자동 기록')
 assert.throws(()=>run({...c,data:{...data,audio:'ref'}},'자동 기록'))
 assert.throws(()=>run({action:'delete',id},'자동 기록'))
 const safe=visible(state(),'GPT')
 assert.equal(search(safe,{type:'record'}).total,1)
 assert.equal(JSON.stringify(safe).includes('secret'),false)
 assert.equal(safe.history,undefined)
})
test('화면 4종, 입력값 HTML 차단',()=>{
 const s=examples()
 s.rows.find(r=>r.type==='task').title='<script>alert(1)</script>'
 for(const tab of ['calendar','today','project','timeline']){
   const html=view(s,{tab,day:today(),area:'all',month:true})
   assert.ok(!html.includes('<script>'))
   assert.ok(html.includes('업무노트'))
 }
})
// Firestore transaction boundary double. No live credentials.
function fakeStore(){
 const data=new Map()
 function ref(path){
   return {path,doc:k=>ref(path+'/'+k),collection:k=>ref(path+'/'+k),orderBy:()=>({limit:()=>ref(path)})}
 }
 return {collection:ref,runTransaction:fn=>fn({
   get:async r=>({data:()=>data.get(r.path),docs:[...data].filter(([k])=>k.startsWith(r.path+'/')).reverse().map(([,v])=>({data:()=>v}))}),
   set:(r,v)=>data.set(r.path,structuredClone(v)),delete:r=>data.delete(r.path)
 })}
}
test('Sites → API → 웹 → GPT, 다른 계정 분리 및 원격 복구',async t=>{
 const db=fakeStore()
 const web=c=>transact(db,'u','웹',c)
 const env={JOURNAL_API:'https://example.invalid/v3',JOURNAL_SECRET:'test',SITE_OWNER:'user'}
 t.mock.method(globalThis,'fetch',async(url,req)=>{
   assert.equal(req.headers.Authorization,'Bearer test')
   return Response.json(await transact(db,'u','GPT',JSON.parse(req.body)))
 })
 const invoke=async(name,args,who='user')=>{
   const r=await worker.fetch(new Request('https://example.invalid/mcp',{method:'POST',headers:{'oai-authenticated-user-id':who},body:JSON.stringify({id:1,method:'tools/call',params:{name:'journal_'+name,arguments:args}})}),env)
   const {result}=await r.json()
   if(result.isError)throw Error(result.content[0].text)
   return JSON.parse(result.content[0].text)
 }
 await assert.rejects(invoke('list',{},'other'))
 await invoke('create',{version:0,type:'task',data:{area:'work',title:'전화'},time:'15:00',dates:['2027-01-01']})
 const s=await web({action:'list'})
 assert.equal(s.history[0].actor,'GPT')
 const slot=s.rows.find(r=>r.type==='slot')
 await web({action:'update',version:1,id:slot.id,data:{time:'16:00'}})
 const list=await invoke('list',{type:'slot',query:'전화'})
 assert.equal(list.items[0].time,'16:00')
 await invoke('update',{id:slot.id,version:2,data:{done:true}})
 await invoke('delete',{id:slot.id,version:3})
 assert.equal((await invoke('list',{type:'slot'})).total,0)
 const restored=await web({action:'undo',version:4})
 assert.equal(restored.rows.find(r=>r.id===slot.id).done,true)
 assert.equal((await transact(db,'other','웹',{action:'list'})).rows.length,0)
})

test('요약 발송 시 자동 수집한 원본 파일과 전사문 제외',async t=>{
 const {uploadSummary}=await import('../backend/summary.mjs')
 t.mock.method(globalThis,'fetch',async(url,req)=>{
   const msg=JSON.parse(req.body)
   assert.deepEqual(msg.data,{date:'2027-01-02',area:'life',body:'산책',source:'event-1'})
   return Response.json({accepted:true})
 })
 await uploadSummary({day:'2027-01-02',area:'life',summary:'산책',eventId:'event-1',audio:'file',transcript:'private',photo:'raw'},{endpoint:'https://example.invalid/v3',secret:'test'})
})
test('한 줄 입력 시간 읽기',()=>{
 for(const [text,title,time] of [
   ['3시 자료 전달','자료 전달','15:00'],['오전 9시 30분에 회의','회의','09:30'],['저녁 7시 복싱','복싱','19:00'],['오후 12시 점심','점심','12:00'],
   ['회의 18:05','회의','18:05'],['10시 반 전화','전화','10:30'],['밤 11시 정리','정리','23:00'],
   ['3시간 운동','3시간 운동',''],['3시까지 제출','3시까지 제출',''],['25시 편의점','25시 편의점',''],['3시','3시',''],['내일 회의 준비','내일 회의 준비','']
 ])assert.deepEqual(parseQuick(text),{title,time},text)
})
test('오늘 화면은 다음 할 일을 목록 안에서 한 번만 강조한다',()=>{
 const html=view(examples(),{tab:'today',day:today(),area:'all'})
 assert.equal(html.split('교육 실습 자료 검토</strong>').length,3)
 assert.match(html,/next"[^>]*>[\s\S]*?교육 실습 자료 검토/)
 assert.match(html,/내일로/)
 assert.doesNotMatch(html,/data-a="trash"/)
})

test('주간 달력의 한 줄 날짜와 공통 입력창',()=>{
 const state=examples()
 for(const tab of ['today','calendar','timeline']){
   const html=view(state,{tab,day:'2026-12-31',area:'all'})
   if(tab==='calendar'){
     assert.equal(html.match(/class="weekColumn /g).length,7)
     assert.match(html,/data-drop="2027-01-01"/)
     assert.match(html,/기록과 노트/)
     assert.doesNotMatch(html,/오늘 일정|id="quick"/)
     continue
   }
   assert.match(html,/<b>31<\/b>/)
   assert.match(html,/data-drop="2027-01-01"/)
   if(tab==='timeline'){assert.doesNotMatch(html,/id="quick"/);continue}
   assert.equal(html.match(/id="quick"/g).length,1)
   assert.match(html,/비공개 메모/)
 }
})

test('주간과 월간은 선택한 주의 일정과 기록을 날짜별로 한 번씩 표시한다',()=>{
 const state=examples()
 const ui={tab:'calendar',day:today(),area:'all'}
 const week=view(state,ui)
 assert.match(week,/weekEvent/)
 assert.match(week,/weekText/)
 assert.match(week,/data-a="addOn"/)
 const month=view(state,{...ui,month:true})
 assert.match(month,/monthTotal/)
 assert.doesNotMatch(month,/weekBoard|오늘 일정/)
})
