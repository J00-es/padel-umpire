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
 
 const hairline:Record<string,string>={
  Bob:'M89 118L92 28L117 4H210L234 110L167 119L167 109L192 88L189 69L173 51L149 40L129 48L119 69L109 86L128 109L145 110L147 119L97 133Z',
  Long:'M82 187L90 106L85 30L148 0L216 20L244 117L236 184L189 189L158 119L163 106L182 86L174 53L149 35L114 48L104 64L114 92L137 108L137 120L111 156Z',
  Ponytail:'M81 107L92 53L105 22L113 2H220L232 110L184 120L170 100L186 88L179 67L165 48L144 40L116 57L109 80L116 96L111 127L99 122L101 107Z',
  Curly:'M88 34L116 1H202L207 66L190 69L179 73L170 49L132 60L113 59L118 84L105 79L90 67Z',
  Short:'M89 4H206L204 68L187 72L175 42L164 35L135 53L119 52L125 80L110 70Z',
  'Buzz cut':'M99 2H207L196 67L183 68L174 38L162 34L118 44L119 77L104 70Z',
 }
 const hairMask=new Path2D(hairline[v.hairstyle]||'')
 const dark=v.hairstyle==='Buzz cut'||v.hairstyle==='Cap'||v.hairstyle==='Curly'
 for(let k=0;k<d.length;k+=4){
  const x=k/4%558/2,y=Math.floor(k/2232)/2
  if(d[k+3]<35||y>(top?363:355)||x<6){d[k+3]=0;continue}
  const r=d[k],g=d[k+1],b=d[k+2]
  const jerseyTop=cy-top-19
  const shirt=b>r*1.25&&b>g*1.18&&b>80&&((y>jerseyTop&&y<jerseyTop+78&&x>103&&x<227&&b-g>43&&g>34&&(y<jerseyTop+59||b>127))||(y>268&&y<319)||(v.hairstyle==='Cap'&&y<68&&x>87))
  const face=y<118&&x>96
  const locks=y<195&&c.isPointInPath(hairMask,x,y)&&!(r>152&&g>80&&r>b*1.25&&y>21)&&!(y>135&&r>111&&r>b*1.22)
  const body=r>g*1.04&&r>b*1.04&&g>28&&r>82&&y<295&&(y>108||face||x<98&&y>95)
  if(locks&&v.hair.toUpperCase()==='#5A3A2A')continue
  if(shirt&&v.kit.toUpperCase()!=='#2F8BFF'){
   const l=(b*.72+g*.28)/171
   for(let j=0;j<3;j++)d[k+j]=kit[j]*l+Math.max(0,l-1)*95
  }else if(locks&&v.hair.toUpperCase()!=='#5A3A2A'){
   const l=(r+g+b)/(dark?202:224)
   for(let j=0;j<3;j++)d[k+j]=hair[j]*Math.min(1,l)+Math.max(l-1,0)*75
  }else if(body&&v.skin.toUpperCase()!=='#F6C39D'){
   const l=(r*.4+g*.45+b*.15)/195
   for(let j=0;j<3;j++)d[k+j]=skin[j]*Math.min(1,l)+Math.max(0,l-1)*142+(d[k+j]-[240,165,128][j]*l)*.34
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
