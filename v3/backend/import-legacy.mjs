// Run in a trusted environment with application default credentials.
// Backups stay locally outside the repository. No raw HTML enters the agent API.
import {mkdir,writeFile,readFile} from 'node:fs/promises'
import {resolve,join,isAbsolute} from 'node:path'
import {isDeepStrictEqual} from 'node:util'
import {initializeApp} from 'firebase-admin/app'
import {getFirestore} from 'firebase-admin/firestore'
import {mapLegacy} from './legacy-map.mjs'
import {checkLegacy,countLegacy} from './legacy-check.mjs'
const {OWNER_UID:uid,ARCHIVE_DIR:dir}=process.env
if(!uid||uid.includes('/')||!dir||!isAbsolute(dir)||resolve(dir).startsWith(process.cwd()))throw Error('Set OWNER_UID and a private ARCHIVE_DIR outside this checkout')
initializeApp({projectId:'todo-b13b9'})
const db=getFirestore()
const user=db.collection('users').doc(uid)
const root=db.collection('journalsV3').doc(uid)
const items=root.collection('items')
const dump=async(tx)=>{
  const source=await tx.get(user.collection('data').doc('state'))
  if(!source.exists)throw Error('기존 계정 없음')
  const notes=(await tx.get(user.collection('notes'))).docs.map(d=>({...d.data(),id:d.id}))
  return {state:source.data(),notes,stamp:source.createTime.toDate().toISOString()}
}
const legacy=await db.runTransaction(dump,{readOnly:true})
const existing=await items.get()
const byId=new Map(existing.docs.map(d=>[d.id,d.data()]))
// 변환 가능 여부와 관계없이 원본 백업부터 남긴다.
const run=join(dir,'journal-'+Date.now())
await mkdir(run,{recursive:true,mode:0o700})
const store=async(name,data)=>{
  const file=join(run,name)
  const raw=JSON.stringify(data)
  await writeFile(file,raw,{mode:0o600,flag:'wx'})
  if((await readFile(file,'utf8'))!==raw)throw Error('백업 검증 실패')
}
await store('backup.json',{uid,legacy,existing:[...byId.values()]})
console.log('백업 완료',run)
const issues=checkLegacy(legacy)
await store('issues.json',issues)
console.log({원본:countLegacy(legacy),확인필요:Object.fromEntries(Object.entries(issues).map(([k,v])=>[k,v.length]))})
const plan=mapLegacy(legacy,legacy.stamp)
await store('proposed.json',plan.rows)
if(process.env.ALLOW_SHARED_IMPORT!=='yes'&&process.argv.includes('--apply'))throw Error('공유 범위를 확인한 후 ALLOW_SHARED_IMPORT를 설정하세요')
const pending=plan.rows.filter(r=>!byId.has(r.id))
const changed=plan.rows.filter(r=>byId.has(r.id)&&!isDeepStrictEqual(r,byId.get(r.id)))
console.log({counts:plan.counts,warnings:plan.warnings.length,archivedTrash:plan.trash,pending:pending.length,conflicts:changed.length})
// 검토한 건수와 정확히 같을 때만 통과한다. 새 문제가 생기면 다시 멈춘다.
const accepted=Number(process.env.ACCEPT_WARNINGS||0)
if(changed.length||plan.warnings.length!==accepted)throw Error('기존 변경 또는 누락된 연결 확인 필요. 쓰기 중단')
if(!process.argv.includes('--apply')||!pending.length)console.log('쓰기 없음')
else{
  const size=plan.rows.reduce((n,r)=>n+Buffer.byteLength(JSON.stringify(r)),0)
  if(size>6_000_000)throw Error('웹 전체 조회 크기 검토 필요')
  if(!isDeepStrictEqual(legacy,await db.runTransaction(dump,{readOnly:true})))throw Error('원본 변경 감지')
  for(let i=0;i<pending.length;i+=180){
    const part=pending.slice(i,i+180)
    await db.runTransaction(async tx=>{
      const v=((await tx.get(root)).data()?.version||0)+1
      for(const row of part)tx.create(items.doc(row.id),row)
      tx.set(root,{version:v},{merge:true})
      tx.create(root.collection('changes').doc(String(v)),{version:v,actor:'이관',label:'기존 항목 '+part.length+'건 복사',now:new Date().toISOString()})
    })
  }
  const after=new Map((await items.get()).docs.map(d=>[d.id,d.data()]))
  if(!plan.rows.every(r=>isDeepStrictEqual(r,after.get(r.id))))throw Error('복사본 불일치. 백업과 대조 필요')
  if(!isDeepStrictEqual(legacy,await db.runTransaction(dump,{readOnly:true})))throw Error('복사 중 원본 변경. 추가 대조 필요')
  console.log('복사 및 대조 완료',pending.length)
}
