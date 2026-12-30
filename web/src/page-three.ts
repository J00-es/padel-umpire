import type {RigAppearance} from './world-rig'

// The same source used by the PadelPop39 artwork. Coordinates are local to the player.
const outline='M151 176C108 121 3 154 4 222Q5 255 25 280L80 332L81 342Q66 346 75 361Q68 374 78 381Q72 391 85 398Q84 409 94 414L111 414L120 405Q181 442 203 433L194 456L170 499L177 498Q158 524 146 590Q125 616 111 662L87 731Q72 737 63 759L38 784Q5 793 5 823Q6 846 154 827Q170 819 148 779L143 749L178 684Q202 645 207 612L258 539L275 526L283 539L306 614Q303 650 313 682L332 761Q298 819 320 827Q356 841 438 835Q455 808 399 770L383 729L383 681Q381 631 366 599L372 524L382 518L363 458C385 462 453 394 454 379Q452 351 415 325Q411 311 373 294Q354 286 322 291L320 274L282 273L281 297Q241 301 228 312L198 362L203 365L193 389L137 373Q130 333 112 339L112 331L167 254Z M351 356L375 371L377 365L399 380L364 422L335 415L328 398Z'
const head='M155 188Q132 146 190 109Q203 74 235 73Q241 48 261 36Q282 7 326 22Q387 5 405 69Q439 125 392 153L393 175Q411 190 400 220L389 230Q380 242 366 240Q350 268 320 275Q266 294 233 274Q216 279 205 268L200 253Q191 246 193 233L179 224Q180 248 194 263Q165 270 150 245Q136 219 155 188Z'
const left='M200 243Q204 258 190 276Q174 299 197 313Q213 319 200 332Q223 321 200 307Q192 296 205 273L213 257Z'
const right='M387 221C398 245 371 253 377 274Q380 286 401 286C373 278 414 258 400 216Z'
const loop='M94 412C92 427 58 476 94 478Q117 479 109 414L102 414C103 484 71 482 101 413Z'
const path=(s:string)=>new Path2D(s)
const basic={skin:'#F6C39D',hair:'#5A3A2A',kit:'#2F8BFF'}
export function studio(canvas:HTMLCanvasElement,img:HTMLImageElement,v:RigAppearance,scene:boolean,portrait=false,action=false){
 const art=document.createElement('canvas')
 art.width=720;art.height=850
 const src=art.getContext('2d',{willReadFrequently:true})!
 src.drawImage(img,750,0,720,850,0,0,720,850)
 // Retain original shading. Only recolour surfaces when a swatch is changed.
 function tint(key:keyof typeof basic,region:string,filter:(r:number,g:number,b:number)=>boolean){
  if(v[key].toUpperCase()===basic[key])return
  const p=path(region),pixels=src.getImageData(70,0,460,840),d=pixels.data
  const rgb=(hex:string)=>[1,3,5].map(i=>parseInt(hex.slice(i,i+2),16))
  const to=rgb(v[key]),from=rgb(basic[key])
  for(let i=0;i<d.length;i+=4){
   const x=(i/4)%460,y=Math.floor(i/1840)
   if(!filter(d[i],d[i+1],d[i+2])||!src.isPointInPath(p,x,y))continue
   const l=(d[i]*.3+d[i+1]*.55+d[i+2]*.15)/(from[0]*.3+from[1]*.55+from[2]*.15)
   for(let c=0;c<3;c++)d[i+c]=to[c]*l+Math.max(0,l-1)*32
  }
  src.putImageData(pixels,70,0)
 }
 tint('kit','M198 362L223 314L289 289L366 289L416 324L375 369L351 354L325 398L343 455L193 457L229 380Z M112 671L175 692L163 723L99 698Z M316 690L382 682L384 717L321 726Z',(r,g,b)=>b>r*1.35&&b>g*1.15)
 tint('skin',head+' M282 273H320L326 296L268 307Z M200 363L229 380L204 433L120 404L79 399L69 344L129 338L137 373L192 388Z M375 365L411 325L455 373L374 459L312 461L308 408L366 423L400 379Z M177 495L261 537L176 684L110 662Z M281 537L370 514L383 675L313 682Z',(r,g,b)=>r>b*1.12&&r>g&&r>112&&g>46)
 tint('hair',head+left+right,(r,g,b)=>r<150&&r>g*1.13&&r>b*.89&&g<96)
 const ctx=canvas.getContext('2d')!
 const [x,y,w,h]=scene?[-70,0,720,850]:portrait?[122,0,330,330]:action?[-10,-10,495,530]:[-53,-7,568,854]
 canvas.width=w;canvas.height=h
 const face=path(head),strap=path(loop),curl=path(left),lock=path(right),body=path(outline)
 function layer(shape:Path2D){ctx.save();ctx.clip(shape,'evenodd');ctx.drawImage(art,-70,0);ctx.restore()}
 function pivot(a:number,b:number,r:number){ctx.translate(a,b);ctx.rotate(r);ctx.translate(-a,-b)}
 function closeEye(cx:number,cy:number,first:boolean){
  if(first){
   const shade=ctx.createLinearGradient(206,201,246,193)
   for(const [a,px,py] of [[0,209,196],[.29,218,189],[.65,241,185],[1,253,198]]){
    const sample=src.getImageData(px+70,py,1,1).data
    shade.addColorStop(a,'rgb('+sample[0]+','+sample[1]+','+sample[2]+')')
   }
   ctx.fillStyle=shade;ctx.fill(path('M207 194Q215 182 242 185L249 200L214 209Z'))
  }
  ctx.save();ctx.translate(cx,cy);ctx.rotate(-.33)
  const wash=ctx.createRadialGradient(0,0,17,0,0,29)
  const sample=src.getImageData(cx+70+12,cy-7,1,1).data
  const tone=sample[0]+','+sample[1]+','+sample[2]
  wash.addColorStop(0,'rgba('+tone+',1)');wash.addColorStop(1,'rgba('+tone+',0)')
  ctx.fillStyle=wash;ctx.fillRect(-30,-18,60,46)
  ctx.strokeStyle='#251221';ctx.lineWidth=4;ctx.lineCap='round'
  ctx.stroke(path(first?'M-18 2Q-4 -9 12 1M-17 1l-5 -3':'M-12 1Q0 -9 13 1'))
  ctx.restore()
 }
 return (t:number,age:number,still=false)=>{
  const beat=age>=0&&age<1?Math.sin(Math.PI*age)**2:0
  ctx.setTransform(1,0,0,1,-x,-y);ctx.clearRect(x,y,w,h)
  if(scene){
   ctx.drawImage(art,-70,0)
   if(still)return
   // Cover only the moving strands and tether beneath their independent pivots.
   for(const [p,col] of [[strap,'#531f8c'],[curl,'#361268'],[lock,'#351568']] as const){
    ctx.save();ctx.beginPath();ctx.rect(-50,p===strap?415:p===curl?268:241,710,240);ctx.clip();ctx.fillStyle=ctx.strokeStyle=col;ctx.lineWidth=5;ctx.fill(p);ctx.stroke(p);ctx.restore()
   }
  }else {layer(body);layer(strap);layer(curl);layer(lock);layer(face);return}
  if(scene){
   ctx.save();ctx.globalCompositeOperation='screen'
   for(let i=0;i<3;i++){
    const glow=ctx.createRadialGradient(0,0,0,0,0,1)
    glow.addColorStop(0,'rgba(200,143,255,'+(.085+.045*Math.sin(t*2+i))+')');glow.addColorStop(1,'rgba(155,99,255,0)')
    ctx.save();ctx.translate(38+i*265,558);ctx.rotate((i-1)*.52+.08*Math.sin(t+i));ctx.scale(48,218);ctx.fillStyle=glow;ctx.fillRect(-1,-1,2,2);ctx.restore()
   }
   ctx.restore()
  }
  ctx.save();ctx.beginPath();ctx.rect(30,412,120,87);ctx.clip();pivot(101,410,still?0:.066*Math.sin(t*2.7)+beat*.26);layer(strap);ctx.restore()
  ctx.save();ctx.beginPath();ctx.rect(160,263,60,76);ctx.clip();pivot(200,265,still?0:.074*Math.sin(t*2.1)+beat*.13);layer(curl);ctx.restore()
  ctx.save();ctx.beginPath();ctx.rect(350,237,85,72);ctx.clip();pivot(396,240,still?0:-.095*Math.sin(t*2.1+.65)-beat*.19);layer(lock);ctx.restore()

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
