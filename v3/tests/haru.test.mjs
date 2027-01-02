import {todayStream} from '../vault.mjs'
import {captureSheet} from '../day.mjs'
import test from 'node:test'
import assert from 'node:assert/strict'
import {dayPanel,view} from '../views.mjs'
import {dayItems,dayText,scheduleRows,haruDraft} from '../haru.mjs'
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

test('기록 탭에서 일정, 휴대폰 기록, 노트를 시간순으로 함께 표시한다',()=>{
  const day='2027-01-01'
  const rows=[
    {type:'task',id:'task',area:'work',title:'제안서'},
    {type:'slot',id:'slot',date:day,time:'10:00',task:'task'},
    {type:'note',id:'note',date:day,title:'검토 회의',created:'2027-01-01T02:00:00Z'},
    {type:'record',date:'2026-12-31',body:'어제 메모'}
  ]
  const feed={day,events:[{time:'10:30',kind:'녹음',title:'회의 녹음',at:Date.parse('2027-01-01T01:30:00Z')}]}
  assert.deepEqual(dayItems(rows,day,feed).map(item=>item.id),['slot','recordings','note'])
  const u={day,area:'all',tab:'timeline'}
  const html=dayPanel(rows,u,feed,true)
  assert.match(todayStream(rows,u,feed),/회의 녹음/)
  assert.doesNotMatch(todayStream(rows,u,{...feed,locked:true}),/회의 녹음/)
  assert.doesNotMatch(html,/회의 녹음/)
  assert.doesNotMatch(html,/data-id="video"/)
  assert.match(dayPanel(rows,u,{...feed,video:true},true),/data-id="video"[^>]*>촬영 중/)
  assert.doesNotMatch(dayPanel(rows,u,{locked:true},true),/data-id="video"/)
  assert.doesNotMatch(html,/어제 메모/)
  assert.doesNotMatch(dayText(rows,day,feed),/검토 회의/)
  assert.doesNotMatch(dayPanel(rows,u,{locked:true},true),/회의 녹음|publishDay/)
  assert.doesNotMatch(dayPanel(rows,{...u,day:'2027-01-02'},feed,true),/회의 녹음/)
  assert.match(view(empty(),u),/data-a="newRecord"/)
  assert.doesNotMatch(view(empty(),u),/id="dayFeed"/)
  assert.match(view(empty(),{...u,tab:'today',archive:true}),/아직 기록이 없어요/)
})

test('기록 시작에서 영상 포함 네 종류를 따로 조절하고 예약한다',()=>{
 const sheet=captureSheet({modes:'voice video ',scheduled:'photo ',from:'23:00',to:'07:00'},{video:true})
 assert.equal(sheet.match(/id="take-/g).length,4)
 assert.match(sheet,/id="take-video" checked/)
 assert.match(sheet,/data-a="log-remove" data-id="video"/)
 assert.match(sheet,/data-a="log-one" data-id="place"/)
 assert.match(sheet,/23:00 ~ 07:00/)
 assert.match(sheet,/선택한 항목 함께 시작/)
})
