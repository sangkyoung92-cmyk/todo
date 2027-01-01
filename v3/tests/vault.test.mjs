import test from 'node:test'
import assert from 'node:assert/strict'
import {todayStream,vaultBody} from '../vault.mjs'
import {view,dayPanel} from '../views.mjs'
import {route} from '../route.mjs'
import {examples} from '../data.mjs'
import {today} from '../backend/model.mjs'

const day=today(),u={day,tab:'timeline',area:'all'}
const items=[{time:'09:00',type:'place',label:'37.34, 126.22'},{time:'10:00',type:'place',label:'37.22, 126.30'}]
const media=[{type:'video',time:'09:00',key:'private.mp4'},{type:'voice',key:'voice.m4a',time:'11:30',label:'녹음',text:'숨긴 원문',summary:'개별 요약'}]
const feed={day,capture:{items},events:[],vault:{media,summary:'하루 요약'}}
test('잠금 상태에서는 오늘에 요약만 보이고 원본 목록이 가려진다',()=>{
 const locked={...feed,locked:true}
 const html=todayStream([],u,locked)
 assert.match(html,/하루 요약/)
 assert.doesNotMatch(html,/37.34|개별 요약|private.mp4|숨긴 원문/)
 for(const section of ['gallery','voice','route','settings','summary']){
   const panel=dayPanel([],{...u,section},locked,true)
   assert.match(panel,/잠금 해제/)
   assert.doesNotMatch(panel,/private.mp4|개별 요약|37.34|숨긴 원문|vaultKey/)
 }
})
test('원본별 분리와 지도 배경 동의',()=>{
 const gallery=vaultBody({...u,section:'gallery'},feed)
 assert.match(gallery,/private.mp4/)
 assert.doesNotMatch(gallery,/voice.m4a|숨긴 원문/)
 assert.match(vaultBody({...u,section:'voice'},feed),/개별 요약/)
 assert.doesNotMatch(route(items,false),/https:/)
 assert.match(route(items,true),/tile.openstreetmap.org/)
 assert.doesNotMatch(route([{type:'place',label:'<img>'}],true),/<img>/)
})
test('프로젝트는 선택한 노트만 편집하고 업무와 목록을 분리한다',()=>{
 const state=examples(),p={...u,tab:'project'}
 assert.match(view(state,p),/진행할 업무/)
 assert.doesNotMatch(view(state,p),/id="body"/)
 p.projectMode='notes'
 assert.match(view(state,p),/새 노트/)
 assert.doesNotMatch(view(state,p),/id="body"/)
 assert.match(view(state,{...p,editNote:true}),/id="body"/)
})