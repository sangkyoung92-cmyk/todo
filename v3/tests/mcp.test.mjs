import test from 'node:test'
import assert from 'node:assert/strict'
import {handle,tools} from '../backend/mcp.mjs'
import {empty,apply,visible} from '../backend/model.mjs'
import {search} from '../backend/service.mjs'

function client(){
  let s=empty()
  const seed=(type,data)=>{s=apply(s,{action:'create',version:s.version,type,data});return s.history[0].target}
  const run=async c=>{
    if(c.action==='list')return search(visible(s,'Claude'),c)
    s=apply(s,c,'Claude')
    return {version:s.version,id:s.history[0].target}
  }
  const send=(method,params,id=1)=>handle({jsonrpc:'2.0',id,method,params},run)
  const call=async(name,args)=>{
    const {body}=await send('tools/call',{name:'journal_'+name,arguments:args})
    if(body.error)throw Error(body.error.message)
    if(body.result.isError)throw Error(body.result.content[0].text)
    return JSON.parse(body.result.content[0].text)
  }
  return {seed,send,call,state:()=>s}
}
test('초기 연결과 알림, 모르는 요청',async()=>{
  const {send}=client()
  const init=(await send('initialize',{protocolVersion:'2025-06-18'})).body.result
  assert.equal(init.protocolVersion,'2025-06-18')
  assert.equal((await send('initialize',{protocolVersion:'1999-01-01'})).body.result.protocolVersion,'2025-11-25')
  assert.deepEqual(await handle({jsonrpc:'2.0',method:'notifications/initialized'}),{status:202})
  assert.equal((await send('nope')).body.error.code,-32601)
  assert.equal((await handle([])).status,400)
  assert.deepEqual(tools.map(t=>t.name),['journal_list','journal_create','journal_update'])
})
test('등록, 수정, 이력 주체',async()=>{
  const {call,state}=client()
  const {version}=await call('list',{})
  await call('create',{version,type:'task',data:{title:'회의',area:'work'},dates:['2027-01-08'],time:'15:00'})
  const found=await call('list',{type:'slot',from:'2027-01-08',to:'2027-01-08'})
  assert.equal(found.items[0].title,'회의')
  await call('update',{version:found.version,id:found.items[0].id,data:{done:true}})
  assert.equal(state().rows.find(r=>r.type==='task').status,'done')
  assert.equal(state().history[0].actor,'Claude')
  await assert.rejects(call('update',{version:0,id:found.items[0].id,data:{done:false}}),/변경된/)
})
test('삭제, 비공개, 하루 기록 쓰기 차단',async()=>{
  const {seed,call,state}=client()
  const project=seed('project',{title:'P',area:'work'})
  const note=seed('note',{title:'비밀',project,body:'x',date:'2027-01-01',private:true})
  const record=seed('record',{area:'life',body:'기록',date:'2027-01-01'})
  const version=state().version
  await assert.rejects(call('delete',{version,id:project}),/Unknown tool/)
  await assert.rejects(call('update',{version,id:project,data:{},action:'delete'}),/Unknown argument/)
  assert.throws(()=>apply(state(),{action:'delete',version,id:project},'Claude'),/직접/)
  await assert.rejects(call('update',{version,id:note,data:{title:'y'}}))
  await assert.rejects(call('update',{version,id:project,data:{private:true}}))
  await assert.rejects(call('update',{version,id:record,data:{body:'y'}}),/조회만/)
  assert.equal((await call('list',{type:'note'})).total,0)
  assert.equal((await call('list',{type:'record'})).total,1)
})
