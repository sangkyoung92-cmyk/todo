import {esc,btn,icon,statuses} from './views.mjs'
import {shift} from './backend/model.mjs'
export const frame=(title,body)=>'<div class="line"><h2>'+esc(title)+'</h2>'+btn('close',icon('close'),'','','닫기')+'</div>'+body
const option=(value,title,selected)=>`<option value="${esc(value)}" ${value===selected?'selected':''}>${esc(title)}</option>`
const input=(label,k,v='',type='text',extra='')=>`<label>${label}<input name="${k}" type="${type}" value="${esc(v)}" maxlength="300" ${extra}></label>`
const select=(label,k,options)=>'<label>'+label+'<select name="'+k+'">'+options+'</select></label>'
export function editor(state,u,type,id,seed={}){
 const find=k=>state.rows.find(r=>r.id===k)
 const old=find(id), r=old&&type==='record'?{...old,...seed}:old||seed, isSlot=type==='slot'
 const names={project:'프로젝트',task:'할 일',note:'노트',slot:'실행 일정',record:'하루 기록'}
 const parent=isSlot?find(r.task):null
 const p=id?(r.project||''):(u.tab==='project'&&u.project)||''
 const projects=state.rows.filter(x=>x.type==='project')
 const area=select('분류','area',option('work','업무')+option('life','일상',(r.area||u.area)))
 let body=['project','note','task'].includes(type)?input('제목','title',r.title,'text','required autofocus'):''
 if(type==='task'&&!id)body+=input('수행일','start',u.day,'date')+'<details><summary>상세 설정</summary>'
 if(type==='record'||type==='task'||type==='project'&&!id)body+=area
 if(type==='task'&&!r.note)body+=select('소속 프로젝트 · 선택 시 프로젝트 분류 적용','project',option('','없음')+projects.map(x=>option(x.id,x.title,p)).join(''))
 if(type==='note'||type==='record'){
   body+=input('기록일','date',r.date||u.day,'date','required')
   if(type==='record')body+='<small>비공개를 끄면 연결된 AI가 아래 글을 읽을 수 있어요.</small><label>내용<textarea name="body" required maxlength="60000">'+esc(r.body)+'</textarea></label>'
   body+='<label class="inline"><input type="checkbox" name="private" '+(r.private?'checked':'')+'> 비공개 · ChatGPT와 Claude 조회 제외</label>'
 }
 if(type==='task'){
   if(r.note)body+=btn('openNote','↗ '+esc(find(r.note).title)+' · '+esc(r.quote),r.note,'soft')
   body+='<div class="pair">'+input('담당 / 회신처','owner',r.owner)+select('상태','status',Object.entries(statuses).map(([k,v])=>option(k,v,r.status)).join(''))+'</div>'+input('최종 마감일','due',r.due,'date')
   if(id)body+='<h3>연결된 실행 일정</h3>'+state.rows.filter(s=>s.task===id).map(s=>btn('edit',(s.done?'✓ ':'')+s.date+' '+s.time,s.id,'soft')).join(' ')
   body+='<div class="pair">'+(id?input('실행일 추가','start','','date'):'')+input('시간','time','','time')+'</div>'
   body+=select('반복 추가','repeat',option('','한 번')+option('1','매일')+option('7','매주 같은 요일'))+input('반복 종료일','until','','date')
 }
 if(type==='task'&&!id)body+='</details>'
 if(isSlot)body+=(r.done?btn('slotMemo','완료 메모 추가',id,'soft'):'')+btn('edit','↗ '+esc(parent.title)+' · 업무 상세',parent.id,'soft')+(parent.note?btn('openNote','↗ 회의록',parent.note,'soft'):'')+'<div class="pair">'+input('수행일','date',r.date,'date','required')+input('시간','time',r.time,'time')+'</div><label class="inline"><input name="done" type="checkbox" '+(r.done?'checked':'')+'> 이날 완료</label>'
 return frame(names[type]+(id?' 수정':' 추가'),`<form id="editor">${body}<div class="line">${id?btn('delete',isSlot?'이 일정만 삭제':'삭제',id,'danger'):''}<button class="primary">저장</button></div></form>`)
}
export function command(form,type,id,seed,u){
 const data=Object.fromEntries(new FormData(form))
 const c={action:id?'update':'create',type,id,data}
 if(type==='note'||type==='record')data.private=!!data.private
 if(type==='note'&&!id)Object.assign(data,{project:u.project,body:''})
 if(type==='slot'){
   data.done=!!data.done
   if(!id)data.task=seed.task
 }
 if(type==='task'){
   if(seed.note)Object.assign(data,{note:seed.note,quote:seed.quote,project:seed.project})
   const {start,time,repeat,until}=data
   for(const k of ['start','time','repeat','until'])delete data[k]
   if(!start&&(time||repeat||until))throw Error('실행일을 입력해 주세요')
   if(repeat&&(!until||until<start))throw Error('반복 종료일을 확인해 주세요')
   if(start){
     c.dates=[start]
     c.time=time
     if(repeat)for(let d=shift(start,+repeat);d<=until;d=shift(d,+repeat)){
       if(c.dates.length===100)throw Error('한 번에 최대 100회까지 등록할 수 있어요')
       c.dates.push(d)
     }
   }
 }
 return c
}
