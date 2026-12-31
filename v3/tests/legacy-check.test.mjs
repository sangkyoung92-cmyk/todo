import test from 'node:test'
import assert from 'node:assert/strict'
import {checkLegacy,countLegacy} from '../backend/legacy-check.mjs'
import {mapLegacy} from '../backend/legacy-map.mjs'

const legacy=()=>({state:{
  tabs:[{id:'1',name:'업무'}],pageSections:[{id:'a',tabId:'1',name:'공정'}],
  todos:[{id:'t',text:'확인',sourceNoteId:'n'}],
  scheduleEntries:[{id:'s',todoId:'t',date:'2027-01-01'}],dateNotes:{'life-2027-01-01':{text:'일상'}}
},notes:[{id:'n',pageSectionId:'a',content:'확인'}]})

test('정상 자료는 확인 항목이 없고 원본 건수를 센다',()=>{
  assert.deepEqual(checkLegacy(legacy()),{})
  assert.deepEqual(countLegacy(legacy()),{탭:1,페이지묶음:1,노트:1,할일:1,일정:1,날짜메모:1,휴지통:0})
})
test('여러 문제를 한 번에 모으고 내용은 담지 않는다',()=>{
  const x=legacy()
  x.state.todos.push({id:'u',text:'비밀 제목',sourceNoteId:'gone',deadline:'내일'},{id:'l',text:'일상',area:'life',sourceNoteId:'n'})
  x.state.scheduleEntries.push({id:'s2',todoId:'t',date:'2027-01-01'},{id:'s3',todoId:'gone',date:'x'})
  assert.throws(()=>mapLegacy(x,'2027-01-01T00:00:00Z'))
  const found=checkLegacy(x)
  assert.deepEqual(found,{'할 일 마감일 형식':['u'],'할 일의 원본 노트 없음':['u'],'할 일과 노트의 업무·일상 구분 다름':['l'],'같은 시간 중복 일정':['s2'],'일정 날짜 형식':['s3'],'할 일이 없는 일정':['s3']})
  assert.doesNotMatch(JSON.stringify(found),/비밀/)
})
