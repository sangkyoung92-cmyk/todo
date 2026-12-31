import {createServer} from 'node:http'
import {initializeApp} from 'firebase-admin/app'
import {getAuth} from 'firebase-admin/auth'
import {getFirestore} from 'firebase-admin/firestore'
import {createHash,timingSafeEqual} from 'node:crypto'
import {transact} from './service.mjs'

const {OWNER_UID,WEB_ORIGIN,MCP_SECRET,SUMMARY_SECRET,PORT=8080}=process.env
if(!OWNER_UID||!WEB_ORIGIN||new URL(WEB_ORIGIN).origin!==WEB_ORIGIN) throw Error('Set OWNER_UID and WEB_ORIGIN')
if(MCP_SECRET && MCP_SECRET===SUMMARY_SECRET) throw Error('Use distinct credentials')
initializeApp()
const db=getFirestore()
const digest=s=>createHash('sha256').update(s).digest()
async function identify(token) {
  if(!token) return
  for(const [secret,actor] of [[MCP_SECRET,'GPT'],[SUMMARY_SECRET,'자동 기록']]){
    if(secret?.length>=32&&timingSafeEqual(digest(token),digest(secret))) return actor
  }
  const user=await getAuth().verifyIdToken(token,true).catch(()=>null)
  if(user?.uid===OWNER_UID) return '웹'
}
createServer(async(req,res)=>{
  function reply(status,data){
    res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store'})
    res.end(JSON.stringify(data))
  }
  if(req.url!=='/v3') return reply(404,{})
  if(req.headers.origin===WEB_ORIGIN){
    res.setHeader('Access-Control-Allow-Origin',WEB_ORIGIN)
    res.setHeader('Access-Control-Allow-Headers','Authorization, Content-Type')
    res.setHeader('Access-Control-Allow-Methods','POST, OPTIONS')
  }
  if(req.method==='OPTIONS') return reply(204,{})
  if(req.method!=='POST') return reply(405,{})
  try{
    const actor=await identify(req.headers.authorization?.match(/^Bearer (\S+)$/)?.[1])
    if(!actor) return reply(403,{error:'인증을 확인해 주세요'})
    let raw=''
    req.setEncoding('utf8')
    for await(const part of req){
      raw+=part
      if(raw.length>260000) return reply(413,{error:'요청 크기 초과'})
    }
    const c=JSON.parse(raw)
    if(actor==='자동 기록'&&Object.keys(c).some(k=>!['action','type','data'].includes(k)))return reply(400,{error:'요약 형식 오류'})
    return reply(200,await transact(db,OWNER_UID,actor,c))
  }catch(e){
    const message=e.message||''
    return reply(message.startsWith('변경된')?409:400,{error:/^[가-힣]/.test(message)?message:'저장소 또는 요청 형식을 확인해 주세요'})
  }
}).listen(PORT)
