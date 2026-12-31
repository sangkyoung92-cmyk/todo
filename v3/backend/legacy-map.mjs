import {createHash} from 'node:crypto'
import {today,shift} from './model.mjs'

export function legacyId(kind,key){
  const h=createHash('sha256').update(JSON.stringify(['journal-v2',kind,key])).digest('hex')
  return [h.slice(0,8),h.slice(8,12),h.slice(12,16),h.slice(16,20),h.slice(20,32)].join('-')
}
function iso(x,defaultValue){
  const ts=x?.toDate?.()||x
  return ts&&Number.isFinite(Date.parse(ts))?new Date(ts).toISOString():defaultValue
}
export const validDate=d=>typeof d==='string'&&/^\d{4}-\d\d-\d\d$/.test(d)&&Number.isFinite(Date.parse(d))&&shift(d,0)===d
const date=validDate
function plain(html){
  const entities={nbsp:' ',amp:'&',lt:'<',gt:'>',quot:'"',apos:"'"}
  return String(html??'').replace(/<(script|style)\b[^>]*>[\s\S]*?<\/\1>/gi,'')
    .replace(/<br\b[^>]*>|<\/(?:div|p|li|tr|h\d)>/gi,'\n')
    .replace(/<img\b[^>]*>/gi,'[이미지 · 기존 노트 참조]')
    .replace(/<[^>]*>/g,'').replace(/&(nbsp|amp|gt|lt|quot|apos);/g,(_,name)=>entities[name])
    .replace(/&#(\d+);/g,(m,n)=>Number(n)<=1114111?String.fromCodePoint(+n):m).trim()
}
export function mapLegacy({state,notes},fallback){
  if(!state||!Array.isArray(notes))throw Error('기존 계정 데이터를 확인하세요')
  const rows=new Map(),warnings=[],tabs=new Map(),sections=new Map(),known=new Map(),keys=new Set()
  function add(type,key,data,src={}){
    const id=legacyId(type,key)
    if(!key||rows.has(id))throw Error('기존 ID 누락 또는 중복 · '+type)
    const created=iso(src.createdAt,iso(src.updatedAt,fallback))
    if((data.title||'').length>300||(data.body||'').length>60000)throw Error('별도 분할 필요 · '+id)
    const item={id,type,created,updated:iso(src.updatedAt,created),...data}
    rows.set(id,item)
    return item
  }
  const area=r=>r.area==='life'?'life':'work'
  function project(key,title,group,src){
    const existing=rows.get(legacyId('project',key))
    if(existing)return existing
    return add('project',key,{title:title.trim()||'분류 없음',area:group},src)
  }
  for(const t of state.tabs||[]){
    tabs.set(t.id,t)
    if(!(state.pageSections||[]).some(s=>s.tabId===t.id))
      project(['tab',t.id],t.name||'기존 노트',area(t),t)
  }
  for(const s of state.pageSections||[]){
    const t=tabs.get(s.tabId)
    sections.set(s.id,project(['section',s.id],[t?.name,s.name].filter(Boolean).join(' / '),area(s.area?s:t||s),s))
  }
  for(const n of notes){
    const t=tabs.get(n.tabId)
    const p=sections.get(n.pageSectionId)||project(['tab',n.tabId||'unknown'],t?.name||'기존 노트',area(t||n),t)
    const created=iso(n.createdAt,iso(n.updatedAt,fallback))
    const body=plain(n.content)
    const item=add('note',n.id,{title:n.title?.trim()||'제목 없음',body,date:today(Date.parse(created)),area:p.area,project:p.id,private:!!n.private},n)
    known.set(n.id,item)
  }
  for(const t of state.todos||[]){
    const note=known.get(t.sourceNoteId)
    const group=area(t)
    const title=t.text?.trim()||'기존 할 일'
    const data={title,area:group,status:t.done?'done':'todo',completedAt:t.done?iso(t.completedAt,null):null,due:date(t.deadline)?t.deadline:''}
    if(t.deadline&&!data.due)warnings.push('due')
    if(note&&!note.private&&note.area===group){
      data.project=note.project
      data.note=note.id
      data.quote=note.body.includes(title)?title:''
    }else{
      if(t.sourceNoteId)warnings.push('note')
      if(t.projectName?.trim())data.project=project(['name',group,t.projectName],t.projectName,group,t).id
    }
    add('task',t.id,data,t)
  }
  for(const s of state.scheduleEntries||[]){
    const task=legacyId('task',s.todoId)
    if(!date(s.date)||!rows.has(task))throw Error('날짜 오류 또는 연결되지 않은 실행 일정 · 원본 확인 필요')
    const key=[task,s.date,s.time||''].join('/')
    if(keys.has(key))throw Error('중복 실행 일정 · 원본 확인 필요')
    keys.add(key)
    add('slot',s.id,{task,date:s.date,time:s.time||'',done:!!s.done,completedAt:s.done?iso(s.completedAt,null):null},s)
  }
  for(const [key,v] of Object.entries(state.dateNotes||{})){
    const day=key.replace(/^life-/,'')
    if(!date(day))throw Error('날짜 메모 형식 오류')
    const body=typeof v==='string'?v:v.text
    if(body?.trim())add('record',key,{body,area:key.startsWith('life-')?'life':'work',date:day,private:!!v.private},v)
  }
  const counts=Object.fromEntries(['project','note','task','slot','record'].map(k=>[k,[...rows.values()].filter(r=>r.type===k).length]))
  return {rows:[...rows.values()],counts,warnings,trash:state.deletedNotes?.length||0}
}
