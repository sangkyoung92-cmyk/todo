import test from 'node:test'
import assert from 'node:assert/strict'
import {digest,entries} from '../day-model.mjs'
import {examples} from '../data.mjs'
import {apply,today} from '../backend/model.mjs'
test('only requested day disappears and undo restores recurrence',()=>{
 const s=examples()
 const task=s.rows.find(x=>x.title==='저녁 복싱')
 const slot=s.rows.find(x=>x.task===task.id)
 const removed=apply(s,{action:'delete',id:slot.id,version:s.version})
 assert.equal(removed.rows.filter(x=>x.task===task.id).length,1)
 assert.ok(removed.rows.some(x=>x.id===task.id))
 assert.equal(apply(removed,{action:'undo',version:removed.version}).rows.filter(x=>x.task===task.id).length,2)
})
test('summary excludes raw media references, coordinates, private text and titles',()=>{
 const feed=entries([{type:'record',date:today(),body:'secret note',private:true}],today(),
 ['music','voice','photo','place'].map(type=>({type,time:'09:00',key:'secret file',label:'hidden '+type})))
 assert.doesNotMatch(digest(feed),/secret|hidden/)
 assert.match(digest(feed,true),/hidden music/)
 assert.doesNotMatch(digest(feed,true),/secret|hidden (voice|photo|place)/)
})
