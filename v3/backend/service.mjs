import {apply,visible,empty,assistant} from './model.mjs'

// Reuse only committed snapshots. The transaction validates the version on every request.
const snapshots=new WeakMap()

// A cold, narrowly scoped lookup can skip unrelated documents.
async function lookupRows(tx,items,cmd){
  let rows
  if(cmd.id){
    if(!/^[a-f0-9-]{36}$/.test(cmd.id))return []
    const doc=await tx.get(items.doc(cmd.id))
    rows=doc.exists?[doc.data()]:[]
  }else{
    let query=items
    if(cmd.completedFrom||cmd.completedTo){
      if(cmd.completedFrom)query=query.where('completedAt','>=',new Date(cmd.completedFrom+'T00:00:00+09:00').toISOString())
      if(cmd.completedTo)query=query.where('completedAt','<=',new Date(cmd.completedTo+'T23:59:59.999+09:00').toISOString())
    }else if(cmd.type&&(cmd.from||cmd.to)){
      const date=cmd.type==='task'?'due':'date'
      if(cmd.from)query=query.where(date,'>=',cmd.from)
      if(cmd.to)query=query.where(date,'<=',cmd.to)
    }else if(cmd.type)query=query.where('type','==',cmd.type)
    else if(cmd.project)query=query.where('project','==',cmd.project)
    else return null
    rows=(await tx.get(query)).docs.map(d=>d.data())
    if(cmd.project&&!cmd.type){
      const tasks=rows.filter(r=>r.type==='task').map(r=>r.id)
      for(let i=0;i<tasks.length;i+=30){
        const slots=await tx.get(items.where('task','in',tasks.slice(i,i+30)))
        rows.push(...slots.docs.map(d=>d.data()))
      }
    }
  }
  const have=new Set(rows.map(r=>r.id))
  const parents=[...new Set(rows.filter(r=>r.task&&!have.has(r.task)).map(r=>r.task))]
  for(let i=0;i<parents.length;i+=100){
    const docs=await tx.getAll(...parents.slice(i,i+100).map(id=>items.doc(id)))
    rows.push(...docs.filter(d=>d.exists).map(d=>d.data()))
  }
  return rows
}

// One private Firestore namespace per owner. Never access v2 users/{uid}.
export async function transact(db, uid, actor, cmd) {
  const root=db.collection('journalsV3').doc(uid)
  const items=root.collection('items')
  const logs=root.collection('changes')
  let committed
  const result=await db.runTransaction(async tx=>{
    committed=null
    const version=(await tx.get(root)).data()?.version||0
    if(cmd.action==='version' && actor==='웹') return {version}
    if(actor==='자동 기록'&&cmd.action!=='create') throw Error('요약 추가 전용')
    const cached=snapshots.get(db)
    const reuse=cached?.uid===uid && cached.state.version===version
    if(!reuse&&assistant(actor)&&cmd.action==='list'){
      const rows=await lookupRows(tx,items,cmd)
      if(rows)return search(visible({version,rows},actor),cmd)
    }
    const state=reuse?{...cached.state}:{...empty(),version,rows:(await tx.get(items)).docs.map(d=>d.data())}
    let hasHistory=reuse && cached.hasHistory
    if(actor==='웹'&&!hasHistory){
      hasHistory=true
      const history=await tx.get(logs.orderBy('version','desc').limit(100))
      state.history=history.docs.map((d,i)=>{
        const {undo,...entry}=d.data()
        if(i===0&&undo) entry.before=JSON.parse(undo)
        return entry
      })
    }
    committed={uid,state,hasHistory}
    if(cmd.action==='list'){
      const allowed=visible(state,actor)
      if(actor==='웹') return allowed
      return search(allowed,cmd)
    }
    if(actor==='자동 기록') cmd={...cmd,version}
    const next=apply(state,cmd,actor)
    if(next===state) return {duplicate:true}
    const [{before,...entry}]=next.history
    const changed=new Set(before.map(([id])=>id))
    for(const row of next.rows) if(changed.delete(row.id)) tx.set(items.doc(row.id),row)
    for(const id of changed) tx.delete(items.doc(id))
    tx.set(root,{version:next.version})
    tx.set(logs.doc(String(next.version)),{...entry,undo:JSON.stringify(before)})
    committed={uid,state:next,hasHistory}
    if(actor==='웹') return next
    if(actor==='자동 기록') return {accepted:true}
    return {version:next.version,id:entry.target,action:cmd.action}
  })
  if(committed) snapshots.set(db,committed)
  return result
}

export function search({version,rows},cmd){
  const {type,project,from,to,query='',id,offset=0,done,area,completedFrom,completedTo}=cmd
  const byId=new Map(rows.map(r=>[r.id,r]))
  const found=rows.filter(r=>{
    const parent=r.task?byId.get(r.task):r
    const date=r.date||r.due||''
    const completed=r.completedAt?new Date(Date.parse(r.completedAt)+32400000).toISOString().slice(0,10):''
    return (done===undefined||(r.type==='slot'?r.done===done:r.type==='task'&&(r.status==='done')===done))
      &&(!area||parent?.area===area)
      &&(!completedFrom||completed>=completedFrom)&&(!completedTo||completed&&completed<=completedTo)
      &&(!id||r.id===id)&&(!type||r.type===type)&&(!project||parent?.project===project)
      &&(!from||date>=from)&&(!to||date&&date<=to)
      &&[parent?.title,r.body,r.quote,r.owner].join(' ').toLowerCase().includes(query.toLowerCase())
  }).sort((a,b)=>a.id.localeCompare(b.id))
  const page=found.slice(offset,offset+20).map(r=>r.task?{...r,title:byId.get(r.task)?.title}:r)
  return {version,total:found.length,items:page,next:offset+20<found.length?offset+20:null}
}
