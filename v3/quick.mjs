// 한 줄 입력에서 시간만 읽는다. 날짜 낱말은 제목의 일부일 수 있어 그대로 둔다.
const spoken=/(?:^|\s)(?:(오전|오후|새벽|아침|저녁|밤)\s*)?(\d{1,2})시(?:\s*(반)|\s*(\d{1,2})분)?에?(?=\s|$)/
const clock=/(?:^|\s)([01]?\d|2[0-3]):([0-5]\d)(?=\s|$)/
const pad=n=>String(n).padStart(2,'0')
function hour(word,n){
 if(!word)return n>=1&&n<8?n+12:n
 if(n<1||n>12)return n
 if(word==='오후')return n%12+12
 if(word==='저녁'||word==='밤')return n===12?-1:n<5?n:n+12
 return n%12
}
export function parseQuick(input){
 const text=input.trim()
 const plain={title:text,time:''}
 let found=text.match(clock),h,m
 if(found){h=+found[1];m=+found[2]}
 else{
   found=text.match(spoken)
   if(!found)return plain
   h=hour(found[1],+found[2])
   m=found[3]?30:+(found[4]||0)
 }
 if(h<0||h>23||m>59)return plain
 const title=text.replace(found[0],' ').replace(/\s+/g,' ').trim()
 return title?{title,time:pad(h)+':'+pad(m)}:plain
}
