import {today,shift,empty,apply} from './backend/model.mjs'
export const api='https://asia-northeast3-todo-b13b9.cloudfunctions.net/journalV3/v3'
const key='journal.v3.practice.1'
let user,memory
function cached(){
  try{return localStorage.getItem(key)}
  catch{memory ||= {value:null};return memory.value}
}
function persistPractice(state){
  const raw=JSON.stringify(state)
  if(memory){memory.value=raw;return}
  localStorage.setItem(key,raw)
}
export const mode=()=>user?'개인 계정':memory?'임시 · 저장 안 됨':'연습 공간'
export const scope=()=>user?.uid||'practice'
export async function connect(email,password,useExisting=false){
  if(!api.startsWith('https://')) throw Error('서버 연결 주소가 아직 설정되지 않았어요')
  const {login}=await import('./account.mjs')
  user=await login(email,password,useExisting)
  try{
    const state=await read()
    localStorage.setItem('journal.v3.connected','1')
    return state
  }catch(e){user=null;throw e}
}
export async function resume(){
  if(!api||!localStorage.getItem('journal.v3.connected'))return read()
  const {auth}=await import('./account.mjs')
  await auth.authStateReady()
  user=auth.currentUser
  return read()
}
export async function leave(){
  if(user)await (await import('./account.mjs')).auth.signOut()
  localStorage.removeItem('journal.v3.connected')
  user=null
  return read()
}
async function remote(c){
  if(window.Capacitor?.isNativePlatform?.()){
    const headers={Authorization:'Bearer '+await user.getIdToken(),'Content-Type':'application/json'}
    const r=await window.Capacitor.nativePromise('CapacitorHttp','request',{url:api,method:'POST',headers,data:c,disableRedirects:true,responseType:'json'})
    if(r.status!==200)throw Error(r.data?.error||'계정 연결 실패')
    return r.data
  }
  const r=await fetch(api,{method:'POST',headers:{Authorization:'Bearer '+await user.getIdToken(),'Content-Type':'application/json'},body:JSON.stringify(c),redirect:'error'})
  const data=await r.json()
  if(!r.ok)throw Error(data.error)
  return data
}
export async function read(){
  if(user)return remote({action:'list'})
  const raw=cached()
  if(raw)return JSON.parse(raw)
  const s=examples()
  persistPractice(s)
  return s
}
export async function newer(version){
  return user&&(await remote({action:'version'})).version!==version
}
export async function save(c){
  if(user)return remote(c)
  const mutate=async()=>{
    const next=apply(await read(),c)
    persistPractice(next)
    return next
  }
  return navigator.locks?navigator.locks.request(key,mutate):mutate()
}
export function examples(){
  const day=today()
  let state=empty()
  function add(type,data,dates=[],time=''){
    state=apply(state,{action:'create',version:state.version,type,data,dates,time})
    return state.history[0].target
  }
  const project=add('project',{title:'시스템 개편',area:'work'})
  const p=add('project',{title:'교육 준비',area:'work'})
  const l=add('project',{title:'운동과 휴식',area:'life'})
  const quote='테스트 계정 요청하기'
  const note=add('note',{title:'주간 개발 회의',date:day,project,body:'이번 주에는 새 달력을 먼저 확인한다.\n\n'+quote+'\n금요일까지 모바일 화면 피드백 전달\n다음 회의에서 일괄 등록 방식 검토'})
  add('task',{title:quote,project,note,quote,owner:'개발팀',status:'waiting',due:shift(day,2)},[day],'10:30')
  add('task',{title:'교육 실습 자료 검토',project:p,due:day},[day],'14:00')
  add('task',{title:'저녁 복싱',project:l},[day,shift(day,2)],'19:30')
  add('task',{title:'모바일 화면 피드백 전달',project},[shift(day,1)])
  add('task',{title:'다음 회의 안건 정리',project})
  add('record',{date:day,area:'life',body:'점심 산책. 가볍게 걷고 나니 오후에 집중이 잘됐다.'})
  const slot=state.rows.find(r=>r.type==='slot')
  state=apply(state,{version:state.version,action:'update',id:slot.id,data:{done:true}})
  state.history=[]
  return state
}
