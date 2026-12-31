import test from 'node:test'
import assert from 'node:assert/strict'
import {empty,apply} from '../backend/model.mjs'
import {projectRemoval} from '../forms.mjs'

function setup(){
  let s=empty()
  const run=(c,actor)=>{s=apply(s,{version:s.version,...c},actor);return s.history[0].target}
  const add=(type,data,extra)=>run({action:'create',type,data,...extra})
  const a=add('project',{title:'A',area:'work'}),b=add('project',{title:'B',area:'work'}),life=add('project',{title:'L',area:'life'})
  const note=add('note',{title:'N',project:a,body:'전화하기',date:'2027-01-01',private:false})
  const task=add('task',{title:'전화하기',project:a,note,quote:'전화하기'},{dates:['2027-01-02','2027-01-03']})
  return {run,a,b,life,note,task,get:id=>s.rows.find(r=>r.id===id),state:()=>s}
}
test('다른 프로젝트로 옮기고 삭제, 되돌리기',()=>{
  const {run,a,b,life,note,task,get,state}=setup()
  const before=structuredClone(state().rows.map(({updated,...r})=>r)).sort((x,y)=>x.id.localeCompare(y.id))
  assert.throws(()=>run({action:'delete',id:a}),/연결된/)
  assert.throws(()=>run({action:'delete',id:a,moveTo:a}),/다른/)
  assert.throws(()=>run({action:'delete',id:a,moveTo:life}),/같은 분류/)
  run({action:'delete',id:a,moveTo:b})
  assert.equal(get(a),undefined)
  assert.equal(get(note).project,b)
  assert.equal(get(task).project,b)
  assert.equal(get(task).note,note)
  run({action:'undo'})
  assert.deepEqual(state().rows.map(({updated,...r})=>r).sort((x,y)=>x.id.localeCompare(y.id)),before)
})
test('함께 삭제는 다른 프로젝트를 건드리지 않고 웹에서만 된다',()=>{
  const {run,a,b,life,state}=setup()
  for(const actor of ['GPT','Claude'])for(const how of [{cascade:true},{moveTo:b}])assert.throws(()=>run({action:'delete',id:a,...how},actor))
  run({action:'delete',id:a,cascade:true})
  assert.deepEqual(state().rows.map(r=>r.id).sort(),[b,life].sort())
  run({action:'undo'})
  assert.equal(state().rows.length,7)
})
test('삭제 화면은 같은 분류만 보여준다',()=>{
  const {a,life,state}=setup()
  const html=projectRemoval(state(),a)
  assert.match(html,/노트 1개와 할 일 1개/)
  assert.match(html,/>B</)
  assert.doesNotMatch(html,/>L</)
  assert.match(projectRemoval(state(),life),/비어 있는/)
})
