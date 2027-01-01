import {badge,fit} from './jersey'
import type {RigAppearance} from './world-rig'

// The same source used by the PadelPop39 artwork. Coordinates are local to the player.
const outline='M151 176C108 121 3 154 4 222Q5 255 25 280L80 332L81 342Q66 346 75 361Q68 374 78 381Q72 391 85 398Q84 409 94 414L111 414L120 405Q181 442 203 433L194 456L170 499L177 498Q158 524 146 590Q125 616 111 662L87 731Q72 737 63 759L38 784Q5 793 5 823Q6 846 154 827Q170 819 148 779L143 749L178 684Q202 645 207 612L258 539L275 526L283 539L306 614Q303 650 313 682L332 761Q298 819 320 827Q356 841 438 835Q455 808 399 770L383 729L383 681Q381 631 366 599L372 524L382 518L363 458C385 462 453 394 454 379Q452 351 415 325Q411 311 373 294Q354 286 322 291L320 274L282 273L281 297Q241 301 228 312L198 362L203 365L193 389L137 373Q130 333 112 339L112 331L167 254Z M351 356L375 371L377 365L399 380L364 422L335 415L328 398Z'
const head='M155 188Q132 146 190 109Q203 74 235 73Q241 48 261 36Q282 7 326 22Q387 5 405 69Q439 125 392 153L393 175Q411 190 400 220L389 230Q380 242 366 240Q350 268 320 275Q266 294 233 274Q216 279 205 268L200 253Q191 246 193 233L179 224Q180 248 194 263Q165 270 150 245Q136 219 155 188Z'
const left='M200 243Q204 258 190 276Q174 299 197 313Q213 319 200 332Q223 321 200 307Q192 296 205 273L213 257Z'
const right='M387 221C398 245 371 253 377 274Q380 286 401 286C373 278 414 258 400 216Z'
const loop='M94 412C92 427 58 476 94 478Q117 479 109 414L102 414C103 484 71 482 101 413Z'
const path=(s:string)=>new Path2D(s)
const basic={skin:'#F6C39D',hair:'#5A3A2A',kit:'#2F8BFF'}
export function studio(canvas:HTMLCanvasElement,img:HTMLImageElement,v:RigAppearance,scene:boolean,portrait=false,action=false,mirror=false){
 const art=document.createElement('canvas')
 art.width=720;art.height=850
 const src=art.getContext('2d',{willReadFrequently:true})!
 src.drawImage(img,750,0,720,850,0,0,720,850)
 // Classify untouched source pixels once. The skin and hair passes never read
 // each other's output, including at the shadow under the chin.
 const faceArea=path('M201 194Q215 174 224 139Q230 126 268 113Q315 105 352 160L369 190L383 210L389 234L367 240Q350 268 318 278Q249 299 203 259Z M374 174Q410 173 401 220Z')
 const shirtArea=path('M197 362L220 324Q227 304 273 300L323 292Q354 285 368 294L416 325L375 369L351 354L325 398L343 455Q271 475 193 455L229 380Z M112 664L175 688L162 724L98 696Z M313 685L383 678L383 716L321 726Z')
 const hairArea=path(head+left+right)
 const colors=(hex:string)=>[1,3,5].map(i=>parseInt(hex.slice(i,i+2),16))
 const targets={skin:colors(v.skin),hair:colors(v.hair),kit:colors(v.kit)}
 if(v.skin!==basic.skin||v.hair!==basic.hair||v.kit!==basic.kit){
  const pixels=src.getImageData(70,0,460,840),d=pixels.data
  for(let i=0;i<d.length;i+=4){
   const x=(i/4)%460,y=Math.floor(i/1840),r=d[i],g=d[i+1],b=d[i+2]
   const inFace=y<288&&x>=195&&x<405&&src.isPointInPath(faceArea,x,y)
   const warm=r>b*1.03&&r>g&&r>72
   const skin=warm&&((inFace&&r>87)||(y>=268&&y<308&&x>275&&x<326)||(y>324&&y<465&&(x<231||x>311))||(y>487&&y<690&&x>=105&&x<=389))
   const hair=!inFace&&y<332&&x>140&&x<421&&b<r*1.85&&r>g*.96&&src.isPointInPath(hairArea,x,y)&&(!skin||y<255)
   const kit=b>r*1.24&&b>g*1.12&&y>287&&src.isPointInPath(shirtArea,x,y)
   const part=hair?'hair':skin?'skin':kit?'kit':null
   if(!part||v[part]===basic[part])continue
   const l=hair?(r*.52+g*.32+b*.16)/89:skin?(r*.4+g*.45+b*.15)/195:(b*.72+g*.28)/171
   for(let c=0;c<3;c++)d[i+c]=targets[part][c]*Math.min(1,l)+Math.max(l-1,0)*(hair?96:140)+(skin&&!hair?(d[i+c]-[240,165,128][c]*l)*.35:0)
  }
  src.putImageData(pixels,70,0)
 }
 // Cover the printed letter with adjacent fabric before applying the crest.
 src.save();src.translate(70,0);src.clip(path('M286 342L300 317L315 317Q327 319 319 333L305 336L302 342Z'));src.drawImage(art,328,317,31,26,286,317,36,26);src.restore()
 badge(src,375,330,38,mirror)
 const home=scene&&!!canvas.closest('.beta-stage')
 if(scene&&!home)fit(src,v.body,337,595)
 const ctx=canvas.getContext('2d')!
 const [x,y,w,h]=scene?[-70,0,720,850]:portrait?[122,0,330,330]:action?[-10,-10,495,530]:[-53,-7,568,854]
 canvas.width=w;canvas.height=h
 const face=path(head),strap=path(loop),curl=path(left),lock=path(right),body=path(outline)
 function layer(shape:Path2D){ctx.save();ctx.clip(shape,'evenodd');ctx.drawImage(art,-70,0);ctx.restore()}
 function pivot(a:number,b:number,r:number){ctx.translate(a,b);ctx.rotate(r);ctx.translate(-a,-b)}
 const samples=new Map<number,string>()
 function sampleAt(x:number,y:number){
  const key=y*720+x
  if(!samples.has(key)){
   const rgba=src.getImageData(x+70,y,1,1).data
   samples.set(key,rgba[0]+','+rgba[1]+','+rgba[2])
  }
  return samples.get(key)!
 }
 function closeEye(cx:number,cy:number,first:boolean){
  if(first){
   const shade=ctx.createLinearGradient(206,201,246,193)
   for(const [a,px,py] of [[0,209,196],[.29,218,189],[.65,241,185],[1,253,198]]){
    shade.addColorStop(a,'rgb('+sampleAt(px,py)+')')
   }
   ctx.fillStyle=shade;ctx.fill(path('M207 194Q215 182 242 185L249 200L214 209Z'))
  }
  ctx.save();ctx.translate(cx,cy);ctx.rotate(-.33)
  const wash=ctx.createRadialGradient(0,0,17,0,0,29)
  const tone=sampleAt(cx+12,cy-7)
  wash.addColorStop(0,'rgba('+tone+',1)');wash.addColorStop(1,'rgba('+tone+',0)')
  ctx.fillStyle=wash;ctx.fillRect(-30,-18,60,46)
  ctx.strokeStyle='#251221';ctx.lineWidth=4;ctx.lineCap='round'
  ctx.stroke(path(first?'M-18 2Q-4 -9 12 1M-17 1l-5 -3':'M-12 1Q0 -9 13 1'))
  ctx.restore()
 }
 // Keep the home sky transparent. Bake the stationary silhouette once,
 // leaving the loose curls and wrist strap free to move over the starfield.
 const cutout=home?document.createElement('canvas'):null
 if(cutout){
  cutout.width=w;cutout.height=h
  const base=cutout.getContext('2d')!
  base.translate(-x,-y)
  for(const shape of [body,face]){
   base.save();base.clip(shape,'evenodd');base.drawImage(art,-70,0);base.restore()
  }
  fit(base,v.body,337,595)
 }
 return (t:number,age:number,still=false)=>{
  const beat=age>=0&&age<1?Math.sin(Math.PI*age)**2:0
  ctx.setTransform(1,0,0,1,-x,-y);ctx.clearRect(x,y,w,h)
  if(cutout){
   ctx.drawImage(cutout,x,y)
   for(const [shape,px,py,a] of [[strap,101,410,.066*Math.sin(t*2.7)+beat*.26],[curl,200,265,.074*Math.sin(t*2.1)+beat*.13],[lock,396,240,-.095*Math.sin(t*2.1+.65)-beat*.19]] as const){
    ctx.save();pivot(px,py,still?0:a);layer(shape);ctx.restore()
   }
  }else if(scene){
   ctx.drawImage(art,-70,0)
   if(still)return
   // Cover only the moving strands and tether beneath their independent pivots.
   for(const [p,col] of [[strap,'#531f8c'],[curl,'#361268'],[lock,'#351568']] as const){
    ctx.save();ctx.beginPath();ctx.rect(-50,p===strap?415:p===curl?268:241,710,240);ctx.clip();ctx.fillStyle=ctx.strokeStyle=col;ctx.lineWidth=5;ctx.fill(p);ctx.stroke(p);ctx.restore()
   }
  }else {layer(body);layer(strap);layer(curl);layer(lock);layer(face);if(!portrait)fit(ctx,v.body,320,595);return}
  if(scene&&!home){
   ctx.save();ctx.globalCompositeOperation='screen'
   for(let i=0;i<3;i++){
    const glow=ctx.createRadialGradient(0,0,0,0,0,1)
    glow.addColorStop(0,'rgba(200,143,255,'+(.085+.045*Math.sin(t*2+i))+')');glow.addColorStop(1,'rgba(155,99,255,0)')
    ctx.save();ctx.translate(38+i*265,558);ctx.rotate((i-1)*.52+.08*Math.sin(t+i));ctx.scale(48,218);ctx.fillStyle=glow;ctx.fillRect(-1,-1,2,2);ctx.restore()
   }
   ctx.restore()
  }
  if(!home){
  ctx.save();ctx.beginPath();ctx.rect(30,412,120,87);ctx.clip();pivot(101,410,still?0:.066*Math.sin(t*2.7)+beat*.26);layer(strap);ctx.restore()
  ctx.save();ctx.beginPath();ctx.rect(160,263,60,76);ctx.clip();pivot(200,265,still?0:.074*Math.sin(t*2.1)+beat*.13);layer(curl);ctx.restore()
  ctx.save();ctx.beginPath();ctx.rect(350,237,85,72);ctx.clip();pivot(396,240,still?0:-.095*Math.sin(t*2.1+.65)-beat*.19);layer(lock);ctx.restore()
  }

  if(still)return
  const blink=(t+1.9)%4.8<.125
  if(blink||(age>.17&&age<.67))closeEye(238,205,true)
  if(blink)closeEye(322,176,false)
  for(const [px,py,delay] of [[30,179,.1],[370,39,.32],[433,266,.4],[102,321,.2]]){
   const a=Math.max(0,Math.sin(Math.PI*Math.min(1,Math.max(0,(age-delay)*1.8))))
   const r=1.6+1.6*Math.sin(t*2.5+delay*11)+a*17
   ctx.save();ctx.translate(px,py);ctx.scale(r,r);ctx.globalAlpha=Math.min(1,r/5);ctx.fillStyle='#fffee6'
   ctx.fill(path('M0 -1Q.08 -.08 .8 0Q.08 .08 0 1Q-.08 .08 -.8 0Q-.08 -.08 0 -1'));ctx.restore()
  }
 }
}
