import {http} from '@google-cloud/functions-framework'
import {initializeApp} from 'firebase-admin/app'
import {getAuth} from 'firebase-admin/auth'
import {getFirestore} from 'firebase-admin/firestore'
import {createHash,timingSafeEqual} from 'node:crypto'
import {transact} from './service.mjs'
import {handle} from './mcp.mjs'

const {OWNER_UID,WEB_ORIGIN,MCP_SECRET,SUMMARY_SECRET,CLAUDE_SECRET}=process.env
if(!OWNER_UID||!WEB_ORIGIN||new URL(WEB_ORIGIN).origin!==WEB_ORIGIN) throw Error('Set OWNER_UID and WEB_ORIGIN')
const secrets=[MCP_SECRET,SUMMARY_SECRET,CLAUDE_SECRET].filter(Boolean)
if(new Set(secrets).size!==secrets.length) throw Error('Use distinct credentials')
initializeApp()
const db=getFirestore()
const digest=s=>createHash('sha256').update(s).digest()
const matches=(token,secret)=>secret?.length>=32&&timingSafeEqual(digest(token),digest(secret))
async function identify(token) {
  if(!token) return
  for(const [secret,actor] of [[MCP_SECRET,'GPT'],[SUMMARY_SECRET,'자동 기록']]){
    if(matches(token,secret)) return actor
  }
  const user=await getAuth().verifyIdToken(token,true).catch(()=>null)
  if(user?.uid===OWNER_UID) return '웹'
}
http('journalV3',async(req,res)=>{
  function reply(status,data){
    res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store'})
    res.end(JSON.stringify(data))
  }
  // Claude 열쇠는 이 경로에서만 통한다. 다른 열쇠나 웹 로그인은 받지 않는다.
  if(req.path==='/mcp'){
    const token=req.headers.authorization?.match(/^Bearer (\S+)$/i)?.[1]
    if(!token||!matches(token,CLAUDE_SECRET))return reply(401,{error:'인증을 확인해 주세요'})
    if(req.method!=='POST')return reply(405,{})
    if(req.rawBody?.length>260000)return reply(413,{error:'요청 크기 초과'})
    const {status,body}=await handle(req.body,c=>transact(db,OWNER_UID,'Claude',c))
    if(body)return reply(status,body)
    res.writeHead(status)
    return res.end()
  }
  if(req.path!=='/v3') return reply(404,{})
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
    if(req.rawBody.length>260000) return reply(413,{error:'요청 크기 초과'})
    const c=req.body
    if(actor==='자동 기록'&&Object.keys(c).some(k=>!['action','type','data'].includes(k)))return reply(400,{error:'요약 형식 오류'})
    return reply(200,await transact(db,OWNER_UID,actor,c))
  }catch(e){
    const message=e.message||''
    return reply(message.startsWith('변경된')?409:400,{error:/^[가-힣]/.test(message)?message:'저장소 또는 요청 형식을 확인해 주세요'})
  }
})
