import test from 'node:test'
import assert from 'node:assert/strict'
import {scheduleRows,haruDraft} from '../haru.mjs'
import {apply,empty,visible} from '../backend/model.mjs'

test('완료 시각은 한국 날짜로 정렬하고 일정에 원문과 파일을 넣지 않는다',()=>{
  const rows=[
    {type:'task',id:'t',area:'work',title:'검토',quote:'원문'},
    {type:'slot',id:'s',task:'t',date:'2026-12-31',done:true,completedAt:'2026-12-31T15:15:00Z'},
    {type:'record',body:'다른 기록',private:true},
    {type:'slot',task:'missing'}
  ]
  assert.deepEqual(scheduleRows(rows),[{id:'s',date:'2027-01-01',time:'00:15',label:'업무 · 완료 · 검토 (2026-12-31 예정)'}])
})

test('시간순 기록 재저장 시 날짜 메모 보존, 두 AI의 비공개 제외',()=>{
  const day='2027-01-01'
  let state=apply(empty(),{action:'create',type:'record',version:0,data:{date:day,body:'수기 메모',area:'work'}})
  function publish(text,hidden){
    const {type,id,seed}=haruDraft(state.rows,{type:'record',day,text,photo:'original.jpg'})
    if(hidden!==undefined)seed.private=hidden
    state=apply(state,{type,id,action:id?'update':'create',version:state.version,data:seed})
  }
  publish('이미 공유한 글',false)
  for(const actor of ['GPT','Claude'])assert.equal(visible(state,actor).rows.length,2)
  publish('숨긴 글',true)
  publish('다시 편집')
  assert.equal(state.rows.length,2)
  assert.ok(!JSON.stringify(state.rows).includes('original.jpg'))
  for(const actor of ['GPT','Claude'])assert.deepEqual(visible(state,actor).rows.map(r=>r.body),['수기 메모'])
  assert.equal(haruDraft(state.rows,{}),undefined)
})
