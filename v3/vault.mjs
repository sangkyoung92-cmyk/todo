import {btn,esc,icon,short} from './views.mjs'
import {scope} from './data.mjs'
import {dayItems} from './haru.mjs'
import {frame} from './forms.mjs'
import {route} from './route.mjs'

const tabs={summary:'요약',route:'동선',voice:'녹음',gallery:'사진·영상',settings:'설정'}
const call=(method,data)=>window.Capacitor.nativePromise('RecordVault',method,{uid:scope(),...data})
const $=id=>document.getElementById(id)
export const vaultInfo=(day,details)=>call('info',{day,details})
export const leaveVault=()=>scope()!=='practice'&&globalThis.Capacitor?.isPluginAvailable?.('RecordVault')?call('leave',{}):Promise.resolve()
const empty=text=>'<div class="empty">'+text+'</div>'
const summary=text=>'<div class="recap"><b>AI 요약</b>'+text.split(/\n+/).filter(Boolean).map(line=>'<p>'+esc(line.replace(/^[#* ]+/,'').replaceAll('**',''))+'</p>').join('')+'</div>'
const voiceList=media=>media.filter(x=>x.type==='voice')
export function todayStream(rows,u,feed){
 const items=dayItems(rows,u.day,feed?.locked?null:feed,u.area).filter(x=>x.kind!=='일정'||x.title.includes(' · 완료 · '))
 const list=items.map(x=>{
   const local=x.local
   const title=local?x.kind==='위치'?'위치 기록':x.title:x.title.slice(0,160)+(x.title.length>160?'…':'')
   return btn(local?'vault-jump':x.action,'<time>'+esc(x.time||'—')+'</time><span><small>'+esc(x.kind)+(x.private?' · 비공개':'')+'</small><strong>'+esc(title)+'</strong></span>'+icon('next'),local?({영상:'gallery',사진:'gallery',녹음:'voice',위치:'route'}[x.kind]||'summary'):x.id,'day-event')
 }).join('')
 return (feed?.vault?.summary?summary(feed.vault.summary):'')+
   (feed?.locked?btn('vault-jump','잠긴 원본 보기','summary','soft'):'')+
   (feed?.day&&!feed.locked?btn('mood',esc(feed.mood||'기분 남기기'),'','mood'):'')+
   (list||empty('완료한 일과 남긴 메모가 시간순으로 모여요.'))+
   (globalThis.Capacitor?.isNativePlatform?.()?'<div class="line">'+btn('vault-jump',feed?.vault?.summary?'요약 다시 보기':'기록 요약하기','summary','soft')+btn('dayMode','전체 기록','archive')+'</div>':'')
}
export function vaultBody(u,feed){
 const section=u.section||'summary',v=feed.vault||{},media=(v.media||[]).slice().sort((a,b)=>a.time.localeCompare(b.time))
 const c=feed.capture||{},items=c.items||[],voices=voiceList(media)
 const nav='<div class="vaultNav">'+Object.entries(tabs).map(([k,name])=>btn('vault-section',name,k,k===section?'chosen':'')).join('')+'</div>'
 const menu='<div class="vaultContent">'
 let body=''
 if(section==='summary'){
   body='<div class="totals">'+[['녹음',voices.length,'voice'],['사진·영상',media.length-voices.length,'gallery'],['위치',items.filter(i=>i.type==='place').length,'route']].map(([name,n,k])=>btn('vault-section','<small>'+name+'</small><strong>'+n+'</strong>',k)).join('')+'</div>'+
     (v.summary?summary(v.summary):'<h2>'+short(u.day)+'의 하루</h2><p>일정과 메모, 녹음 요약을 모아 하루를 정리하세요. 보낼 글은 직접 확인할 수 있어요.</p>')+
     btn('vault-review',v.summary?'내용 검토하고 다시 요약':'요약할 글 확인','','primary wide')+
     '<small>원본은 휴대폰에 남고 하루 요약은 오늘에도 표시돼요.</small>'+
     (v.summary?btn('vault-copy','요약만 업무노트에 저장','','soft wide'):'')+
     (feed.tasks?.length?'<h3>녹음에서 찾은 할 일</h3>'+feed.tasks.map((t,i)=>btn('dayTask','＋ '+esc(t),i,'record')).join(''):'')
 }else if(section==='route')body=route(items,u.tiles)
 else if(section==='gallery'){
   const photos=media.filter(x=>x.type==='photo'||x.type==='video')
   body='<div class="line"><h2>사진과 영상</h2><small>'+photos.length+'개</small></div>'+
    (photos.length?'<div class="gallery">'+photos.map(x=>'<div class="tile">'+btn('vault-open','<img alt="'+(x.type==='video'?'영상':'사진')+'" loading="lazy"><span>'+(x.type==='video'?'▶ ':'')+esc(x.time)+'</span>',x.key,'preview')+btn('vault-delete',icon('trash'),x.key,'remove','원본 삭제')+'</div>').join('')+'</div>':empty('이날 자동 촬영한 사진과 영상이 없어요.'))+
    btn('haru','기존 사진 보기','photos','soft')
 }else if(section==='voice'){
   body='<div class="line"><h2>녹음 파일</h2><small>'+voices.length+'개</small></div>'+
    (voices.map(x=>'<section class="clip"><div class="line">'+btn('vault-open','▶ '+esc(x.time),x.key,'primary')+'<small>'+esc(x.label.replace('녹음 · ',''))+'</small>'+btn('vault-delete',icon('trash'),x.key,'','녹음 삭제')+'</div>'+
     (x.summary?summary(x.summary):'')+btn('vault-transcript',x.text?'글 확인 · 다시 요약':'받아쓰기 · 메모 · 요약',x.key,'soft wide')+'</section>').join('')||empty('이날 자동 저장한 녹음이 없어요.'))+
    btn('haru','기존 녹음 목록','recordings','soft')
 }else{
   body='<h2>자동 기록</h2>'+btn('log-timer','기록 항목 · 요일 · 시간'+icon('next'),'','wide setting')+
    '<h3>개인정보 보호</h3>'+btn('vault-lock','기록 탭 잠금 <b>'+(v.protectedTab?'켜짐':'꺼짐')+'</b>','','wide setting')+
    '<small>지문 또는 휴대폰 화면 잠금으로 인증해요. 오늘과 달력에는 요약만 남아요.</small>'+
    '<h3>PC · 연결된 AI</h3>'+btn('importJournal','오롯이 글 동기화','','soft wide')+
    '<small>글은 계정에 복사돼요. 잠금은 기기 원본에 적용돼요.</small>'+
    '<h3>요약 AI · Gemini</h3><label>API 키<input type="password" id="vaultKey" autocomplete="off" placeholder="'+(v.hasKey?'저장됨 · 변경할 때만 입력':'개인 API 키')+'"></label>'+
    '<label>모델<input id="vaultModel" value="'+esc(v.model)+'"></label><label>요약 지시문<textarea id="vaultPrompt" maxlength="3000">'+esc(v.prompt)+'</textarea></label>'+
    '<div class="line">'+(v.hasKey?btn('vault-erase','키 삭제','','danger'):'')+btn('vault-save','AI 설정 저장','','primary')+'</div>'+
    '<small>요약 요청 때 검토한 글만 전송하며 API 사용료가 발생할 수 있어요.</small>'+
    '<details><summary>기존 기록 도구</summary>'+btn('haru','이전 기록 설정','settings')+btn('haru','장면','timeline')+btn('haru','돌아보기','reviews')+btn('haru','지난 장면','history')+btn('haru','기기 검색','search')+'</details>'
 }
 return nav+menu+body+'</div>'
}
let observer
export function previews(day){
 observer?.disconnect()
 observer=new IntersectionObserver(list=>list.forEach(async entry=>{
   if(!entry.isIntersecting)return
   const b=entry.target
   observer.unobserve(b)
   try{
     const result=await call('media',{day,key:b.dataset.id,action:'thumb'})
     if(!b.isConnected)return
     b.querySelector('img').src='data:image/jpeg;base64,'+result.image
     if(result.seconds!=null)b.querySelector('span').textContent+=' · '+Math.floor(result.seconds/60)+':'+String(result.seconds%60).padStart(2,'0')
   }catch{b.querySelector('img').alt='눌러서 열기'}
 }))
 document.querySelectorAll('.tile .preview').forEach(b=>observer.observe(b))
}
export async function vaultAction(a,id,{u,rows,feed,show,close,draw,refresh,say,paint,edit}){
 const day=u.day,v=feed?.vault||{}
 if(a==='copy')return edit('record','',{date:day,area:'life',body:'하루 요약 · '+day+'\n'+v.summary,private:true})
 if(a==='jump'){u.tab='timeline';u.archive=false;u.section=id;draw();window.scrollTo(0,0);return}
 if(a==='section'){u.section=id;paint();return}
 if(a==='unlock'||a==='lock'){
   await call('unlock',{enabled:a==='unlock'||!v.protectedTab})
   return refresh()
 }
 if(a==='map'){
   if(confirm('OpenStreetMap에서 이 지역의 지도 조각을 불러올까요? 지도 서버에 조회 지역과 IP 주소가 전달됩니다.')){u.tiles=true;paint()}
   return
 }
 if(a==='point'){
   document.querySelectorAll('.route circle').forEach(el=>el.classList.toggle('spot',el.id==='point'+id))
   $('point'+id).closest('svg').scrollIntoView({block:'center'})
   return
 }
 if(a==='save'||a==='erase'){
   if(a==='erase'&&!confirm('이 기기에 저장한 요약 API 키를 삭제할까요?'))return
   await call('configure',{key:a==='erase'?'':$('vaultKey').value,erase:a==='erase',model:$('vaultModel').value,prompt:$('vaultPrompt').value})
   say('설정을 저장했어요')
   return refresh()
 }
 const media=(action,extra={})=>call('media',{day,action,key:id,...extra})
 if(a==='open')return media('open')
 if(a==='delete'){
   if(!confirm('이 원본과 연결된 메모를 기기에서 삭제할까요? 되돌릴 수 없어요.'))return
   await media('delete')
   return refresh()
 }
 const review=(text,audio)=>show(frame(audio?'녹음 메모':'하루 요약 준비',
    (audio?btn('vault-speech','기기에서 받아쓰기',id,'soft'):'')+
    '<label>요약할 글<textarea id="reviewText" maxlength="60000" placeholder="직접 메모를 입력해도 돼요">'+esc(text)+'</textarea></label>'+
    '<small>요약을 누르면 이 글과 지시문이 Gemini로 전송돼요. 사진·영상·음성 파일은 보내지 않아요.</small><div class="line">'+
    (audio?btn('vault-note','메모 저장',id,'soft'):'')+btn('vault-send','이 글로 요약',id,'primary')+'</div>'))
 if(a==='transcript')return review(v.media.find(x=>x.key===id).text,true)
 if(a==='review'){
   const lines=dayItems(rows,day,null).filter(x=>!x.private).map(x=>(x.time||'')+' '+x.title)
   for(const clip of voiceList(v.media||[]))if(clip.summary)lines.push(clip.time+' '+clip.summary)
   const counts={}
   for(const x of v.media||[])counts[x.type]=(counts[x.type]||0)+1
   if(v.media?.length)lines.push('녹음 '+(counts.voice||0)+'건, 사진 '+(counts.photo||0)+'장, 영상 '+(counts.video||0)+'건')
   return review(lines.join('\n'),false)
 }
 const box=$('reviewText')
 if(!box||box.disabled)return
 if(a==='speech'&&box.value&&!confirm('기존 글을 받아쓰기 결과로 바꿀까요?'))return
 box.disabled=true
 try{
   if(a==='speech'){
     say('기기에서 음성을 글로 바꾸고 있어요')
     const result=await media('transcribe')
     if(box.isConnected)box.value=result.text
     return
   }
   if(id)await media('note',{text:box.value})
   if(a==='send'){
     if(!v.hasKey)throw Error('기록 → 설정에서 요약 API 키를 먼저 저장해 주세요')
     say('요약을 만들고 있어요')
     await call('summarize',{day,text:box.value,audio:id})
   }
   if(box.isConnected){close();await refresh()}
 }finally{box.disabled=false}
}