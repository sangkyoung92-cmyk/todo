// 변환기가 첫 오류에서 멈추기 전에 확인할 항목을 한 번에 모은다. 제목과 본문은 출력하지 않는다.
import {validDate} from './legacy-map.mjs'

export function checkLegacy({state,notes}){
  const found={}
  const report=(kind,id)=>(found[kind] ||= []).push(String(id))
  const duplicates=(kind,list)=>{
    const seen=new Set()
    for(const {id} of list||[]){
      if(!id||seen.has(id))report(kind+' ID 누락·중복',id||'없음')
      seen.add(id)
    }
    return seen
  }
  const tabs=new Map((state.tabs||[]).map(t=>[t.id,t]))
  const sections=new Map((state.pageSections||[]).map(s=>[s.id,s]))
  const noteArea=n=>{
    const s=sections.get(n.pageSectionId)
    const t=tabs.get(s?s.tabId:n.tabId)
    return (s?.area||t?.area||(s||n).area)==='life'?'life':'work'
  }
  duplicates('프로젝트',state.pageSections)
  duplicates('노트',notes)
  const todos=duplicates('할 일',state.todos)
  duplicates('일정',state.scheduleEntries)
  const noteById=new Map(notes.map(n=>[n.id,n]))
  for(const t of state.todos||[]){
    if(t.deadline&&!validDate(t.deadline))report('할 일 마감일 형식',t.id)
    if((t.text?.trim()||'').length>300)report('할 일 제목 300자 초과',t.id)
    if(!t.sourceNoteId)continue
    const n=noteById.get(t.sourceNoteId)
    if(!n)report('할 일의 원본 노트 없음',t.id)
    else if(n.private)report('할 일의 원본 노트 비공개',t.id)
    else if(noteArea(n)!==(t.area==='life'?'life':'work'))report('할 일과 노트의 업무·일상 구분 다름',t.id)
  }
  const slots=new Set()
  for(const s of state.scheduleEntries||[]){
    if(!validDate(s.date))report('일정 날짜 형식',s.id)
    if(!todos.has(s.todoId))report('할 일이 없는 일정',s.id)
    const key=[s.todoId,s.date,s.time||''].join('/')
    if(slots.has(key))report('같은 시간 중복 일정',s.id)
    slots.add(key)
  }
  for(const key of Object.keys(state.dateNotes||{}))if(!validDate(key.replace(/^life-/,'')))report('날짜 메모 형식',key)
  return found
}
export function countLegacy({state,notes}){
  const size=k=>state[k]?.length||0
  return {탭:size('tabs'),페이지묶음:size('pageSections'),노트:notes.length,할일:size('todos'),일정:size('scheduleEntries'),날짜메모:Object.keys(state.dateNotes||{}).length,휴지통:size('deletedNotes')}
}
