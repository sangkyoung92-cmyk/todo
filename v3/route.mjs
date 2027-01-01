import {btn,esc} from './views.mjs'

export function route(items,tiles){
 const points=items.filter(p=>p.type==='place').map(p=>{
   const [lat,lng]=(p.coords||p.label).split(',').map(Number)
   return {...p,lat,lng}
 }).filter(p=>Math.abs(p.lat)<85&&Math.abs(p.lng)<=180)
 if(!points.length)return '<div class="empty">이날 저장한 위치가 없어요. 위치 기록을 시작하면 이동 순서가 표시돼요.</div>'
 const xy=points.map(p=>[(p.lng+180)/360,(1-Math.asinh(Math.tan(p.lat*Math.PI/180))/Math.PI)/2])
 const range=i=>{const values=xy.map(p=>p[i]);return [Math.min(...values),Math.max(...values)]}
 const [l,r]=range(0),[t,b]=range(1)
 const z=Math.max(0,Math.min(16,Math.floor(Math.log2(1/Math.max(r-l,b-t,0.000001)))))
 const size=256*2**z,left=(l+r)*size/2-160,top=(t+b)*size/2-160
 const path=xy.map(([x,y])=>[Math.round(x*size-left),Math.round(y*size-top)])
 let base=''
 if(tiles)for(let x=Math.floor(left/256);x*256<left+320;x++)
   for(let y=Math.floor(top/256);y*256<top+320;y++)
     base+='<image href="https://tile.openstreetmap.org/'+z+'/'+x+'/'+y+'.png" x="'+(x*256-left)+'" y="'+(y*256-top)+'" width="256" height="256"/>'
 const marks=path.map(([x,y],i)=>'<circle id="point'+i+'" cx="'+x+'" cy="'+y+'" r="5" fill="'+(i===0?'#08725f':i===path.length-1?'#ab3934':'#3153a0')+'" stroke="white" stroke-width="2"/>').join('')
 return '<div class="line"><h2>이동 경로</h2><small>'+points.length+'곳 · '+esc(points[0].time)+' – '+esc(points.at(-1).time)+'</small></div>'+
   '<svg class="route" viewBox="0 0 320 320" role="img" aria-label="저장 위치를 잇는 경로">'+base+'<polyline points="'+path.join(' ')+'" fill="none" stroke="#375fb0" stroke-width="3"/>'+marks+'</svg>'+
   (tiles?'<a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">© OpenStreetMap contributors</a>':btn('vault-map','지도 배경 불러오기','','soft'))+
   '<small>기록 지점을 직선으로 연결했어요. 시간을 누르면 지도에 표시돼요.</small>'+
   points.map((p,i)=>'<div class="placeRow">'+btn('vault-point',esc(p.time),i,'soft')+btn('log-name',esc(p.label),p.coords||p.label,'grow')+'</div>').join('')
}