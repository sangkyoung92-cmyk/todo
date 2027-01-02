import test from 'node:test'
import assert from 'node:assert/strict'
import {splitJournal,syncText} from '../sync-text.mjs'
import {apply,empty,visible} from '../backend/model.mjs'

test('긴 받아쓰기의 글자 경계와 순서 보존',()=>{
 const text='가'.repeat(43999)+'📷'+'나'.repeat(50000)
 const chunks=splitJournal('2026-12-31',text)
 assert.equal(chunks.length,3)
 for(const x of chunks)assert.ok(x.length<60000&&x.isWellFormed())
 assert.equal(chunks.map(x=>x.slice(x.indexOf('\n')+1)).join(''),text)
 assert.deepEqual(splitJournal('2026-12-31','   '),[])
})
test('PC와 AI의 날짜별 조회 및 재전송 중복 검사',async()=>{
 const day='2026-12-31'
 let state=empty()
 globalThis.window={Capacitor:{nativePromise:async(p,a,d)=>d.date?{text:'텍스트',count:3}:{days:[day]}}}
 globalThis.document={getElementById:()=>({isConnected:true})}
 globalThis.confirm=()=>true
 const input={uid:'test',scope:()=>'test',dialog:{open:true},show:()=>{},frame:()=>'',read:async()=>state,save:async c=>state=apply(state,c)}
 await syncText(input)
 await syncText(input)
 assert.equal(state.rows.length,1)
 for(const actor of ['웹','GPT','Claude']){
   const row=visible(state,actor).rows[0]
   assert.equal(row.date,day)
   assert.match(row.body,/텍스트/)
 }
})
