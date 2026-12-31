import {badge,fit} from './jersey'
import type {RigAppearance} from './world-rig'
import {studio} from './page-three'
// Atlas boundaries, eye anchors and chest positions in half-size illustration space.
const sheets={
 Bob:[0,0,130,80,164,68,151,135],Long:[0,1,387,77,420,63,410,135],
 Ponytail:[0,2,129,438,161,426,149,492],Curly:[0,3,393,432,426,422,411,489],
 Short:[1,0,137,75,170,63,160,135],'Buzz cut':[1,1,395,74,427,63,419,135],
 Bald:[1,2,136,431,169,419,160,493],Cap:[1,3,394,432,426,421,419,493]
}
const images=new Map<string,Promise<HTMLImageElement>>()
export function source(v:RigAppearance){
 const url='/beta/'+(v.hairstyle==='Bun'?'home':'players-'+(sheets[v.hairstyle][0]?'b':'a'))+'.webp'
 if(!images.has(url)){
  const img=new Image();img.src=url
  images.set(url,img.decode().then(()=>img).catch(e=>{images.delete(url);throw e}))
 }
 return images.get(url)!
}
const rgb=(s:string)=>[1,3,5].map(i=>parseInt(s.slice(i,i+2),16))
const cache=new Map<string,HTMLCanvasElement>()
function paint(img:HTMLImageElement,v:RigAppearance,mirror:boolean){
 const key=[v.body,v.hairstyle,v.kit,v.skin,v.hair,mirror].join(':')
 if(cache.has(key))return cache.get(key)!
 if(v.hairstyle==='Bun')throw Error('Use original')
 const [,i,,,,,cx,cy]=sheets[v.hairstyle],left=i%2?264:0,top=i>1?356:0
 const art=document.createElement('canvas');art.width=558;art.height=730
 const c=art.getContext('2d',{willReadFrequently:true})!
 const sw=left?558:528
 c.drawImage(img,left*2,top*2,sw,730,0,0,sw,730)
 const data=c.getImageData(0,0,558,730),d=data.data
 const hair=rgb(v.hair),kit=rgb(v.kit),skin=rgb(v.skin)
 
 // Coordinates in the original half-resolution atlas. A single immutable
 // material map per style keeps accessories out of all three palettes.
 const fringe:Record<string,string>={
 Bob:'M115 76 Q121 67 125 48 Q140 38 151 40 Q164 36 178 63 L189 70 Q196 96 177 102 L164 111 L164 123 H146 L147 111 Q119 112 115 76',
 Long:'M367 70 Q365 45 383 43 Q407 27 418 40 L437 62 L449 67 L438 99 L424 106 L423 121 H406 L407 109 Q378 109 367 70',
 Ponytail:'M114 437 Q120 430 121 411 Q130 400 142 402 Q153 394 166 410 L181 424 Q201 421 189 445 L180 448 L177 451 L163 463 L163 476 H144 L146 468 Q117 470 114 437',
 Curly:'M370 435 L377 437 L377 418 Q380 407 390 407 Q397 410 399 397 Q425 390 433 406 L444 433 L449 423 L473 423 V480 H370Z',
 Short:'M115 84 L119 82 L119 54 Q136 55 145 41 Q169 24 179 49 L190 77 L193 62 H213 V120 H115Z',
 'Buzz cut':'M370 85 L376 81 L376 51 Q378 41 423 35 Q437 32 441 49 L448 74 L453 61 H470 V119 H370Z',
 Bald:'M110 371 H216 V477 H110Z',
 Cap:'M371 442 L377 439 Q368 404 407 394 L435 405 L447 436 L451 419 H471 V478 H371Z'
 }
 const faceMask=new Path2D(fringe[v.hairstyle])
 const ax=left?1:0,ay=top?1:0
 const edge=[[91,345,89,351],[113,374,112,374]][sheets[v.hairstyle][0]][i]
 const neck=[[155,416,154,419],[164,424,164,424]][sheets[v.hairstyle][0]][i]-left
 const ankle=[[274,274,279,283],[278,278,278,278]][sheets[v.hairstyle][0]][i]
 const long=v.hairstyle==='Long',cap=v.hairstyle==='Cap'
 const hairBottom=long?190:v.hairstyle==='Ponytail'?146:v.hairstyle==='Bob'?131:99
 const headTop=top?357:0
 for(let k=0;k<d.length;k+=4){
  const x=k/4%558/2,y=Math.floor(k/2232)/2,X=x+left,Y=y+top
  if(d[k+3]<8||y>(ay?363:355)||x<6||Y<headTop||(!ax&&x>258)){d[k+3]=0;continue}
  const r=d[k],g=d[k+1],b=d[k+2]
  const head=X>=edge&&!(Math.hypot(x-(sheets[v.hairstyle][0]?79:59),y-90)<(sheets[v.hairstyle][0]?40:35)&&b>r*1.14)&&y<hairBottom
  const face=X>=edge&&y<125&&c.isPointInPath(faceMask,X,Y)
  const warm=r>b*1.04&&r>g*1.06
  const uniform=(x>neck-52&&x<neck+56&&y>108&&y<(sheets[v.hairstyle][0]?196:188)&&b>r*1.19&&b>g*1.23&&g>24&&(y<178||b>118&&x>neck-40&&x<neck+36))||
    (y>ankle&&y<ankle+28&&b>r*1.32&&b>g*1.13)||
    (cap&&y<65&&x>85&&b>r*1.45&&b>g*1.3)
  const limb=(y>=126&&y<193&&x>40&&x<240&&(x<neck-23||x>neck+4))||
    (y>196&&y<ankle+11&&x>68&&x<222)
  const ear=v.hairstyle==="Ponytail"&&X>178&&X<195&&Y>424&&Y<445&&r>145&&r>b*1.3
  const throat=x>neck-15&&x<neck+15&&y>93&&y<125
  const isSkin=warm&&((face&&r>81)||ear||(throat&&r>92)||(limb&&r>104&&g>44&&r>1.17*b))
  const locks=head&&!face&&!isSkin&&!uniform&&v.hairstyle!=='Bald'&&
   (y<109||x<neck-19||x>neck+20)&&!(y>120&&x>neck-41&&x<neck+39&&!long)
  if(uniform&&v.kit!=='#2F8BFF'){
   const l=(b*.72+g*.28)/171
   for(let j=0;j<3;j++)d[k+j]=kit[j]*l+Math.max(0,l-1)*95
  }else if(locks&&v.hair!=='#5A3A2A'){
   const l=(r*.49+g*.31+b*.20)/87
   const mix=Math.max(0,Math.min(1,(r-25)/35,(r-b*.49+12)/25))
   for(let j=0;j<3;j++)d[k+j]+=mix*(hair[j]*Math.min(1,l)+Math.max(l-1,0)*90-d[k+j])
  }else if(isSkin&&v.skin!=='#F6C39D'){
   const l=(r*.4+g*.45+b*.15)/195
   const mix=Math.max(0,Math.min(1,(r-72)/43,(r-b-6)/28))
   for(let j=0;j<3;j++)d[k+j]+=mix*(skin[j]*Math.min(1,l)+Math.max(0,l-1)*142+(d[k+j]-[240,165,128][j]*l)*.34-d[k+j])
  }
 }
 c.putImageData(data,0,0)
 badge(c,(cx-left)*2,(cy-top)*2,35,mirror)
 fit(c,v.body,(cx-left-14)*2,558)
 if(cache.size>=12)cache.delete(cache.keys().next().value!)
 cache.set(key,art)
 return art
}
export function illustration(el:HTMLCanvasElement,img:HTMLImageElement,v:RigAppearance,live:boolean,portrait=false,action=false){
 const mirror=!!el.closest('.cinematic-side.red,.cs-f.l,.pp-court>div:first-child')
 if(v.hairstyle==='Bun')return studio(el,img,v,live,portrait,action,mirror)
 const [,i,ax,ay,bx,by]=sheets[v.hairstyle],left=i%2?264:0,top=i>1?356:0
 const art=paint(img,v,mirror),ctx=el.getContext('2d')!
 const [x,y,w,h]=portrait?[133,0,306,306]:action?[17,0,495,530]:[0,0,558,730]
 el.width=w;el.height=h
 const skin=rgb(v.skin)
 function wink(px:number,py:number){
  ctx.save();ctx.translate((px-left)*2,(py-top)*2);ctx.rotate(-.34)
  const soft=ctx.createRadialGradient(0,0,14,0,0,24)
  const tone=skin.map((s,j)=>Math.round(s*[1,.88,.84][j])).join(',')
  soft.addColorStop(0,'rgba('+tone+',1)');soft.addColorStop(1,'rgba('+tone+',0)')
  ctx.fillStyle=soft;ctx.fillRect(-24,-17,48,38)
  ctx.strokeStyle='#271631';ctx.lineCap='round';ctx.lineWidth=3.6
  ctx.beginPath();ctx.moveTo(-10,1);ctx.quadraticCurveTo(0,-8,10,1);ctx.stroke();ctx.restore()
 }
 return (t:number,age:number,still=false)=>{
  ctx.setTransform(1,0,0,1,-x,-y);ctx.clearRect(x,y,w,h);ctx.drawImage(art,0,0)
  if(still||!live)return
  const blink=(t+1.9)%4.8<.125
  if(blink||age>.17&&age<.67)wink(ax,ay)
  if(blink)wink(bx,by)
  for(const [u,z,d] of [[85,156,0],[442,82,.15],[460,363,.28]]){
   const r=2+2*Math.sin(t*2.7+d*14)+Math.sin(Math.PI*Math.min(1,Math.max(0,(age-d)*1.8)))*17
   ctx.save();ctx.translate(u,z);ctx.scale(r,r);ctx.fillStyle='#fffee6';ctx.fill(new Path2D('M0 -1Q.08 -.08 .8 0Q.08 .08 0 1Q-.08 .08 -.8 0Q-.08 -.08 0 -1'));ctx.restore()
  }
 }
}
