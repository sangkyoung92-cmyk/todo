// The browser sandbox and the authenticated API share these invariants.
export const today = (time = Date.now()) => new Date(time + 32400000).toISOString().slice(0,10)
export function shift(day, n) {
  const d = new Date(day+'T00:00:00Z')
  d.setUTCDate(d.getUTCDate()+n)
  return d.toISOString().slice(0,10)
}
export const types = ['project','note','task','slot','record']
export const empty = () => ({version:0, rows:[], history:[]})
const fields = {
  project:['title','area'],
  note:['title','area','body','project','date','private'],
  task:['title','area','project','note','quote','due','owner','status','reason'],
  slot:['task','date','time','done','completedAt'],
  record:['date','area','body','private','source']
}
function check(ok, msg='입력을 확인해 주세요') {
  if(!ok) throw Error(msg)
}
const validDate = d => typeof d==='string' && /^\d{4}-\d\d-\d\d$/.test(d) && shift(d,0)===d
// 대화형 AI는 비공개 항목을 볼 수 없고 하루 기록은 읽기만 한다.
export const assistant = actor => actor==='GPT'||actor==='Claude'
export function visible(state, actor) {
  if(actor==='웹') return state
  check(assistant(actor))
  return {version:state.version,rows:state.rows.filter(x=>!x.private)}
}
export function apply(state, c, actor='웹', now=new Date().toISOString()) {
  check(c.version===state.version,'변경된 데이터가 있어요. 새로 조회하고 다시 시도해 주세요.')
  check(['웹','GPT','Claude','자동 기록'].includes(actor))
  const rows = new Map(state.rows.map(x=>[x.id,x]))
  const get = (id,type) => {
    const r=rows.get(id)
    check(r && (!type || r.type===type) && (actor==='웹'||!r.private),'연결할 항목을 찾지 못했어요')
    return r
  }
  const before=new Map()
  function put(id,row) {
    if(!before.has(id)) before.set(id,rows.get(id)||null)
    if(row) rows.set(id,{...row,updated:now})
    else rows.delete(id)
  }
  const create=(type,data)=> {
    const id=crypto.randomUUID()
    put(id,{id,type,...data,created:now})
    return id
  }
  let label, target
  if(actor==='자동 기록'){
    check(Object.keys(c.data||{}).every(k=>['area','body','date','source'].includes(k)))
    check(c.action==='create' && c.type==='record' && typeof c.data.source==='string' && /^[a-zA-Z0-9_-]{1,90}$/.test(c.data.source))
    if(state.rows.some(r=>r.type==='record' && r.source===c.data.source)) return state
  }
  if(c.action==='undo'){
    const last=state.history[0]
    check(actor==='웹' && last && last.before && last.version===state.version)
    for(const [id,r] of last.before) put(id,r)
    label='되돌리기 · '+last.label
  } else {
    const old=c.action==='create'?null:get(c.id)
    const type=old?.type||c.type
    check(types.includes(type))
    check(!assistant(actor)||type!=='record','하루 기록은 조회만 가능해요')
    if(c.action==='delete'){
      check(actor!=='Claude','삭제는 정리노트에서 직접 해 주세요')
      // 프로젝트는 웹에서만, 안에 든 항목을 어떻게 할지 고른 뒤 함께 정리한다.
      if(type==='project'&&(c.moveTo||c.cascade)){
        check(actor==='웹'&&!(c.moveTo&&c.cascade))
        const inside=[...rows.values()].filter(r=>r.project===old.id)
        const ids=new Set(inside.map(r=>r.id))
        const slots=c.cascade?[...rows.values()].filter(r=>r.type==='slot'&&ids.has(r.task)):[]
        check(inside.length+slots.length<=400,'항목이 400개를 넘어요. 일부를 먼저 정리해 주세요')
        if(c.moveTo){
          const to=get(c.moveTo,'project')
          check(to.id!==old.id&&to.area===old.area,'같은 분류의 다른 프로젝트를 골라 주세요')
          for(const r of inside)put(r.id,{...r,project:to.id})
        }else for(const r of [...slots,...inside])put(r.id,null)
      }
      check(!['project','note','task'].includes(type)||![...rows.values()].some(r=>r[type]===old.id),'연결된 항목을 먼저 정리해 주세요')
      put(old.id,null)
      if(type==='slot'&&!old.done){
        const remaining=[...rows.values()].filter(x=>x.task===old.task)
        const parent=get(old.task,'task')
        if(remaining.length&&remaining.every(x=>x.done)) put(parent.id,{...parent,status:'done',reason:parent.status,completedAt:now})
      }
      label='삭제'
    } else {
      check(['create','update'].includes(c.action))
      const data=c.data||{}
      for(const [k,v] of Object.entries(data)){
        check(fields[type].includes(k) && !['completedAt','reason'].includes(k))
        check(['done','private'].includes(k)?typeof v==='boolean':typeof v==='string'&&v.length<=(k==='body'?60000:300))
        if(k==='private') check(actor==='웹')
        if(k==='source') check(actor==='자동 기록')
      }
      const r={...old,...data}
      if(type==='slot') r.time ||= ''
      if(type!=='slot'){
        if(r.project) r.area=get(r.project,'project').area
        check(['work','life'].includes(r.area))
        if(type!=='record') check(r.title?.trim(),'제목을 입력해 주세요')
      }
      if(type==='note'||type==='record'||type==='slot') check(validDate(r.date))
      if(type==='project'&&old) check(r.area===old.area)
      if(type==='record') check(r.body?.trim())
      if(type==='note'){
        check(r.project && typeof r.body==='string')
        if(old) check(old.project===r.project)
        if(r.private) check(!state.rows.some(x=>x.note===old?.id && x.type==='task' && x.note),'연결된 업무를 먼저 분리해 주세요')
      }
      if(type==='task'){
        if(r.note){
          const n=get(r.note,'note')
          check(!n.private && n.project===r.project)
          if(!old||r.note!==old.note||r.quote!==old.quote) check(r.quote?.trim()&&n.body.includes(r.quote),'원문을 다시 선택해 주세요')
        } else check(!r.quote)
        if(r.due) check(validDate(r.due))
        r.status ||= 'todo'
        check(['todo','doing','waiting','paused','done'].includes(r.status))
        r.completedAt=r.status==='done'?(old?.completedAt||now):null
        if(old?.status!=='done'&&r.status==='done'&&state.rows.some(x=>x.task===old?.id&&x.type==='slot'&&!x.done)) throw Error('남은 실행 일정을 먼저 체크해 주세요')
        if(old?.status==='done'&&r.status!=='done'){
          check(!state.rows.some(x=>x.task===old.id)||c.dates?.length,'실행 일정에서 완료를 취소하거나 날짜를 추가해 주세요')
          r.reason=''
        }
      }
      if(type==='slot'){
        const task=get(r.task,'task')
        check(!old||old.task===r.task)
        check(!r.time||/^([01]\d|2[0-3]):[0-5]\d$/.test(r.time))
        r.done ??= false
        r.completedAt=r.done?(old?.completedAt||now):null
        if(!r.done&&task.status==='done') put(task.id,{...task,status:task.reason||'todo',reason:'',completedAt:null})
      }
      if(old){target=old.id;put(old.id,r)}
      else target=create(type,r)
      label=old?'수정':'추가'
      if(type==='slot'&&old&&old.done!==r.done) label=r.done?'완료':'완료 취소'
      if(type==='slot'&&old&&old.date!==r.date) label=old.date+' → '+r.date
      if(type==='task'&&c.dates?.length){
        check(Array.isArray(c.dates)&&c.dates.length<=100&&r.status!=='done')
        check(!c.time||typeof c.time==='string'&&/^([01]\d|2[0-3]):[0-5]\d$/.test(c.time))
        for(const date of c.dates){
          check(validDate(date))
          create('slot',{task:target,date,time:c.time||'',done:false,completedAt:null})
        }
      }
      if(type==='slot'&&r.done){
        const task=get(r.task,'task')
        if(task.status!=='done'&&![...rows.values()].some(x=>x.task===task.id&&!x.done))
          put(task.id,{...task,status:'done',reason:task.status,completedAt:now})
      }
    }
    const item=old||get(target)
    label=(item.type==='slot'?get(item.task).title:item.type==='record'?'하루 기록':item.title)+' · '+label
  }
  const keys=new Set()
  for(const r of rows.values()) if(r.type==='slot'){
    const key=r.task+'/'+r.date+'/'+r.time
    check(!keys.has(key),'이미 같은 시간에 등록된 업무예요')
    keys.add(key)
  }
  const version=state.version+1
  const event={version,actor,label,now,before:[...before],target:target||null}
  return {version,rows:[...rows.values()],history:[event,...state.history.slice(0,99).map(({before,...log})=>log)]}
}
