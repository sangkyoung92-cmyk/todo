import test from 'node:test'
import assert from 'node:assert/strict'
import {mapLegacy} from '../backend/legacy-map.mjs'
import {localDraft} from '../meetings.mjs'
import {view} from '../views.mjs'
import {visible} from '../backend/model.mjs'

const stamp='2026-12-31T15:00:00Z'
const old={
 state:{
 tabs:[{id:'1',name:'업무'}],
 pageSections:[{tabId:'1',id:'a',name:'공정'}],
 todos:[{id:'t',text:'진행 확인',sourceNoteId:'n',deadline:'2027-01-11'}],
 scheduleEntries:[{id:'s',todoId:'t',date:'2027-01-01',done:true,completedAt:stamp},{id:'r',todoId:'t',date:'2027-01-08',done:false}],
 dateNotes:{'life-2027-01-01':{text:'일상',private:true}},deletedNotes:[{id:'deleted'}]},
 notes:[{id:'n',pageSectionId:'a',title:'회의',content:'<div>진행 확인</div><img src="data:private"><script>bad()</script>',createdAt:stamp}]}
test('일정과 원문 연결을 유지하고 재실행해도 같은 ID와 건수',()=>{
 const original=structuredClone(old)
 const result=mapLegacy(old,stamp)
 assert.deepEqual(old,original)
 assert.deepEqual(result,mapLegacy(old,stamp))
 assert.equal(result.trash,1)
 assert.deepEqual(result.counts,{project:1,note:1,task:1,slot:2,record:1})
 const [n,t,s]=['note','task','slot'].map(k=>result.rows.find(r=>r.type===k))
 assert.equal(n.id,t.note)
 assert.equal(s.task,t.id)
 assert.equal(t.quote,'진행 확인')
 assert.equal(Date.parse(s.completedAt),Date.parse(stamp))
 assert.equal(n.date,'2027-01-01')
 assert.doesNotMatch(JSON.stringify(visible(result,'GPT')),/data:private|bad\(\)|일상/)
})
test('알 수 없는 실행일 참조 및 중복은 쓰기 전에 차단',()=>{
 const input=structuredClone(old)
 input.state.scheduleEntries[1].date='2027-01-01'
 assert.throws(()=>mapLegacy(input,stamp),/중복/)
 input.state.scheduleEntries[1].todoId='missing'
 assert.throws(()=>mapLegacy(input,stamp),/연결/)
})
test('완료 시간 누락된 이력도 원래 수행일 기준으로 열림',()=>{
 const input=structuredClone(old)
 delete input.state.scheduleEntries[0].completedAt
 const html=view(mapLegacy(input,stamp),{tab:'today',archive:true,day:'2027-01-01',area:'all'})
 assert.match(html,/진행 확인/)
})
test('대량 변환 5000개 및 비공개 원문',()=>{
 const notes=Array.from({length:5000},(_,i)=>({id:'n'+i,private:true,title:'비공개',content:'미공개'}))
 const result=mapLegacy({state:{},notes},stamp)
 assert.equal(result.counts.note,5000)
 assert.equal(visible(result,'GPT').rows.length,1)
})
test('메모만으로 결정과 후속 조치 추출',()=>{
 assert.match(localDraft('분기 일정 확정\n견적 요청'),/결정 후보\n• 분기 일정 확정\n\n후속 조치 후보\n• 견적 요청/)
 assert.throws(()=>localDraft(''))
})
