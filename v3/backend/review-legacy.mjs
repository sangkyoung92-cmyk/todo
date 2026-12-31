// 가장 최근 로컬 백업만 읽어 확인할 항목을 보여준다. 서버에 접속하지 않는다.
import {readFile,readdir} from 'node:fs/promises'
import {join} from 'node:path'
const dir=process.env.ARCHIVE_DIR
if(!dir)throw Error('ARCHIVE_DIR을 설정하세요')
const last=(await readdir(dir)).filter(n=>/^journal-\d+$/.test(n)).sort().at(-1)
if(!last)throw Error('백업이 없어요')
const load=async name=>JSON.parse(await readFile(join(dir,last,name),'utf8'))
const {legacy}=await load('backup.json')
const issues=await load('issues.json')
const rows=await load('proposed.json')
const todos=new Map((legacy.state.todos||[]).map(t=>[t.id,t]))
console.log('백업',last)
for(const [kind,ids] of Object.entries(issues))for(const id of ids){
  const t=todos.get(id)
  console.log('- '+kind+(t?' | '+(t.text||'').slice(0,60)+' | '+(t.done?'완료':'미완료')+' | 마감 '+(t.deadline||'없음'):' | '+id))
}
const open=type=>rows.filter(r=>r.type===type&&!r.private).length
console.log('용량(MB)',(rows.reduce((n,r)=>n+Buffer.byteLength(JSON.stringify(r)),0)/1e6).toFixed(2),'/ 한도 6')
console.log('비공개 아님: 노트',open('note'),'· 날짜 메모',open('record'))
