import { useEffect, useRef, useState } from 'preact/hooks'
import { Avatar, img, type Look } from './kit'

export const HAIRSTYLES = ['Short', 'Bob', 'Bun', 'Curly', 'Long', 'Ponytail', 'Buzz cut', 'Bald'] as const
export const HEADWEAR = ['None', 'Cap', 'Visor', 'Headband'] as const
export const RACKETS = ['Round', 'Teardrop', 'Diamond'] as const
export const SKIN_COLORS = ['#FCE2CF','#F6C39D','#DA9A73','#B77750','#8E5737','#633B2B']
export const HAIR_COLORS = ['#2F2445','#2B2525','#5A3A2A','#A96538','#E78F36','#F1CC66','#A9A7B3']
export const KIT_COLORS = ['#2F8BFF','#FF3550','#9B5CFF','#7BE33D','#F8B82D','#F5F5FF']
export const EMOTES = ['Challenge', 'Wave', 'Fist pump', 'Racket swing', 'Victory jump', 'Peace sign'] as const
export type Emote = typeof EMOTES[number]
export type RigAppearance = { hairstyle: typeof HAIRSTYLES[number]; headwear: typeof HEADWEAR[number]; racket: typeof RACKETS[number]; skin: string; hair: string; kit: string; emote: Emote }
export type RigPose = 'idle' | 'ready' | 'emote' | Emote
const STORAGE = 'pp.worldRigAppearance.v1'
export function avatarKey(name?: string) {
  try { const me = JSON.parse(localStorage.getItem('pp.profile') || '{}').name; if (me && name && me.toUpperCase() === name.toUpperCase()) return 'profile' } catch {}
  return 'player:'+(name||'Player').trim().toUpperCase()
}
export function defaultAppearance(look: Look): RigAppearance {
  const style = look.style === 'cap' ? 'Short' : look.style === 'bun' ? 'Bun' : look.style === 'curly' ? 'Curly' : look.style === 'long' ? (['#D98545','#F2CF6A'].includes(look.hair) ? 'Bob' : 'Long') : 'Short'
  return { hairstyle:style, headwear:look.style==='cap'?'Cap':'None', racket:'Round', skin:look.skin||SKIN_COLORS[1], hair:look.hair||HAIR_COLORS[2], kit:look.shirt||KIT_COLORS[0], emote:'Challenge' }
}
function allLooks(): Record<string,RigAppearance> { try {return JSON.parse(localStorage.getItem(STORAGE)||'{}')||{}} catch{return {}} }
export function readAppearance(key:string, look:Look): RigAppearance {
  const base=defaultAppearance(look),saved=allLooks()[key]
  if(!saved){const presets:Record<string,Emote>={'player:KIM':'Fist pump','player:LILY':'Racket swing','player:PERE':'Challenge','player:IRINA':'Victory jump','player:PAULA':'Wave','player:VICENTE':'Peace sign'};return {...base,emote:presets[key]||'Challenge'}}
  return {...base,...saved,hairstyle:HAIRSTYLES.includes(saved.hairstyle)?saved.hairstyle:base.hairstyle,headwear:HEADWEAR.includes(saved.headwear)?saved.headwear:base.headwear,racket:RACKETS.includes(saved.racket)?saved.racket:base.racket,emote:EMOTES.includes(saved.emote)?saved.emote:base.emote}
}
export function saveAppearance(key:string,appearance:RigAppearance){const all=allLooks();all[key]=appearance;localStorage.setItem(STORAGE,JSON.stringify(all))}

// One shared asset cache and animation clock for every character on a screen.
const atlasNames=['rig-head.webp','rig-body.webp','rig-gear.webp','rig-hands.webp','athletes.webp','athletes-extra.webp','athletes-emote.webp','athletes-extra-emote.webp','athletes-gestures.webp','athletes-gestures-bob-long.webp','athletes-gestures-short-curly.webp','athletes-gestures-cap.webp','athletes-extended.webp'] as const
let atlasPromise:Promise<HTMLImageElement[]>|undefined
export function prewarmRig(){
  if(!atlasPromise) atlasPromise=Promise.all(atlasNames.map(file=>new Promise<HTMLImageElement>((resolve,reject)=>{const image=new Image();image.onload=()=>resolve(image);image.onerror=reject;image.src=img(file)}))).catch(e=>{atlasPromise=undefined;throw e})
  return atlasPromise
}
const active = new Set<(t:number)=>void>()
let raf=0,last=0
function tick(t:number){
  if(t-last>32){last=t;for(const f of active)f(t)}
  raf=active.size?requestAnimationFrame(tick):0
}
function animate(f:(t:number)=>void){active.add(f);if(!raf)raf=requestAnimationFrame(tick);return()=>{active.delete(f);if(!active.size&&raf){cancelAnimationFrame(raf);raf=0;last=0}}}

type Rect=[number,number,number,number]
const BODY:Rect[]=[[30,77,386,316],[475,110,380,243],[1016,67,180,324],[1474,62,141,331],[87,553,252,249],[549,475,227,379],[1019,472,175,389],[1368,551,370,244]]
const GEAR:Rect[]=[[55,125,427,233],[571,167,407,170],[1070,170,411,171],[115,550,281,442],[631,539,269,453],[1119,539,314,453]]
// Atlas coordinates for the chin and the independently animated facial features, in each head tile.
const FACE=[
  [248,391,203,264,324,261,265,333], [256,392,211,265,327,263,272,334],
  [245,393,209,267,337,263,275,334], [249,393,210,267,337,266,274,333],
  [266,394,214,267,330,264,272,335], [287,391,238,266,363,262,303,333],
  [245,393,206,266,331,264,269,333], [252,393,208,267,335,264,274,332],
]
const rgb=(s:string)=>{const n=parseInt(String(s).replace('#','').slice(0,6),16);return Number.isFinite(n)?[(n>>16)&255,(n>>8)&255,n&255]:[244,170,113]}
function hsv(r:number,g:number,b:number){const max=Math.max(r,g,b),min=Math.min(r,g,b),d=max-min;return [d===0?0:(max===r?((g-b)/d+6)%6:max===g?(b-r)/d+2:(r-g)/d+4)*60,max?d/max:0,max/255]}
function h2rgb(h:number,s:number,v:number){const k=(n:number)=>(n+h/60)%6;const f=(n:number)=>Math.round(255*(v-v*s*Math.max(0,Math.min(k(n),4-k(n),1))));return [f(5),f(3),f(1)]}
const mix=(a:number,b:number,t:number)=>a+(b-a)*t
const clamp=(v:number,a:number,b:number)=>Math.max(a,Math.min(b,v))
const textures=new Map<string,HTMLCanvasElement>()
type Tint = 'head'|'skin'|'kit'|'mixed'|'neutral'
function cut(image:HTMLImageElement, rect:Rect, key:string, kind:Tint, app:RigAppearance, team:string){
  const cacheKey=[key,kind,kind==='head'?app.skin+app.hair:kind==='skin'?app.skin:kind==='mixed'?app.skin+team:kind==='kit'?team:''].join('|')
  const cached=textures.get(cacheKey);if(cached)return cached
  const canvas=document.createElement('canvas'),[x,y,w,h]=rect
  canvas.width=Math.round(w);canvas.height=Math.round(h);const g=canvas.getContext('2d',{willReadFrequently:true})!
  g.drawImage(image,x,y,w,h,0,0,canvas.width,canvas.height)
  const pixels=g.getImageData(0,0,canvas.width,canvas.height),d=pixels.data
  const targetSkin=rgb(app.skin),targetHair=rgb(app.hair),targetKit=rgb(team),[kh,ks,kv]=hsv(targetKit[0],targetKit[1],targetKit[2])
  for(let i=0;i<d.length;i+=4){
    const a=d[i+3];if(a<77){d[i+3]=0;continue}d[i+3]=Math.min(255,(a-76)*255/179)
    const r=d[i],gr=d[i+1],b=d[i+2],[h,s,v]=hsv(r,gr,b)
    // Color the separately authored skin, hair and matching outfit material, not the whole sprite.
    const warm=h<55&&h>=0&&r>gr*1.04&&r>b*1.08
    if((kind==='head'||kind==='skin'||kind==='mixed')&&warm){
      const base=[247,179,128];const blend=.90
      const out=targetSkin.map((c,j)=>clamp(c*([r,gr,b][j]/base[j]),0,255))
      for(let j=0;j<3;j++)d[i+j]=mix(d[i+j],out[j],blend)
    }else if(kind==='head'&&(h>205&&h<340)&&s>.09&&v>.06){
      const source=Math.max(r,gr,b)/255,base=.40
      const out=targetHair.map(c=>source<base?c*source/base:c+(255-c)*Math.min(.58,(source-base)/(1-base)*.63))
      for(let j=0;j<3;j++)d[i+j]=out[j]
    }else if((kind==='kit'||kind==='mixed')&&h>185&&h<242&&s>.20&&v>.34){
      const blend=Math.min(1,(s-.20)*7),out=h2rgb((kh+(h-215)*.20+360)%360,Math.min(.96,ks<.12?.04:s*.70+ks*.30),clamp(v*(.83+.24*kv),.08,1))
      for(let j=0;j<3;j++)d[i+j]=mix(d[i+j],out[j],blend)
    }
  }
  g.putImageData(pixels,0,0);if(textures.size>170)textures.clear();textures.set(cacheKey,canvas);return canvas
}

type Art={head:HTMLCanvasElement;face:number[];torso:HTMLCanvasElement;shorts:HTMLCanvasElement;upper:HTMLCanvasElement;lower:HTMLCanvasElement;fist:HTMLCanvasElement;thigh:HTMLCanvasElement;calf:HTMLCanvasElement;shoe:HTMLCanvasElement;hat?:HTMLCanvasElement;racket:HTMLCanvasElement;hands:HTMLCanvasElement[]}
function buildArt(images:HTMLImageElement[],app:RigAppearance,team:string):Art{
  const [heads,body,gear,hands]=images,ix=Math.max(0,HAIRSTYLES.indexOf(app.hairstyle)),sw=heads.naturalWidth/4,sh=heads.naturalHeight/2
  const hr:Rect=[Math.floor(ix%4*sw)+8,Math.floor(Math.floor(ix/4)*sh)+8,Math.floor(sw)-16,Math.floor(sh)-16]
  const B=(i:number,kind:Tint)=>cut(body,BODY[i],'body'+i,kind,app,team)
  const G=(i:number)=>cut(gear,GEAR[i],'gear'+i,'kit',app,team)
  const handRects:Rect[]=[[68,40,487,510],[707,106,400,445],[129,656,357,557],[709,656,355,556]]
  const hs=handRects.map((rect,i)=>cut(hands,rect,'hand'+i,'skin',app,team))
  return {head:cut(heads,hr,'head'+ix,'head',app,team),face:FACE[ix].map(n=>n-8),torso:B(0,'kit'),shorts:B(1,'neutral'),upper:B(2,'skin'),lower:B(3,'skin'),fist:B(4,'skin'),thigh:B(5,'skin'),calf:B(6,'mixed'),shoe:B(7,'kit'),hat:app.headwear==='None'?undefined:G(HEADWEAR.indexOf(app.headwear)-1),racket:G(3+RACKETS.indexOf(app.racket)),hands:hs}
}

// Each pose is a single, complete painted character. A connected deformable
// mesh animates the artwork in place. No separate elbow/knee cutouts are used.
type V={x:number;y:number}
type Joint={p:V;dx:number;dy:number;r:number}
type Sprite={canvas:HTMLCanvasElement;w:number;h:number;kind:'idle'|'ready'|'emote';pointing:boolean;raised:boolean;neck:V;head:V;hip:V;el:V;wl:V;er:V;wr:V;rk:V;k1:V;k2:V;f1:V;f2:V;mesh:Mesh;eye:V[];texture?:WebGLTexture}
type Mesh={uv:Float32Array;xy:Float32Array;indices:Uint16Array;weights:Float32Array;count:number}
const v=(x:number,y:number):V=>({x,y})
const spriteCache=new Map<string,Sprite>()
const sourceDefs:Record<string,{sheet:number;col:number;skin:string;hair:string}>={
  'Bob':{sheet:4,col:0,skin:'#F4C7A5',hair:'#D98545'},'Long':{sheet:4,col:3,skin:'#8E5E40',hair:'#2F2445'},
  'Bun':{sheet:5,col:0,skin:'#F4C7A5',hair:'#5A3A2A'},'Curly':{sheet:5,col:1,skin:'#8E5E40',hair:'#5A3A2A'},
  'Short':{sheet:5,col:2,skin:'#F4C7A5',hair:'#5A3A2A'},'Ponytail':{sheet:5,col:0,skin:'#F4C7A5',hair:'#5A3A2A'},
  'Buzz cut':{sheet:5,col:3,skin:'#CF9670',hair:'#2F2445'},'Bald':{sheet:5,col:2,skin:'#F4C7A5',hair:'#5A3A2A'},
}
type SpriteDef={sheet:number;col:number;row:number;skin:string;hair:string;nativeCap:boolean;gesture:number}
function spriteDef(app:RigAppearance,kind:'idle'|'ready'|'emote',gesture=-1):SpriteDef{
  let d=sourceDefs[app.hairstyle]||sourceDefs.Short
  // Caps use the original fully illustrated capped character, not a pasted hat.
  const cap=app.headwear==='Cap',dark=rgb(app.skin).reduce((a,b)=>a+b,0)<510
  if(cap)d=dark?{sheet:4,col:1,skin:'#8E5E40',hair:'#5A3A2A'}:{sheet:4,col:2,skin:'#F4C7A5',hair:'#5A3A2A'}
  if(kind==='emote'&&gesture>=0){
    if(cap)return {...d,sheet:11,col:gesture,row:dark?0:1,nativeCap:true,gesture}
    const lookup:Record<string,[number,number]>={Bun:[8,0],Bob:[9,0],Long:[9,1],Short:[10,0],Curly:[10,1]}
    const match=lookup[app.hairstyle]
    if(match)return {...d,sheet:match[0],col:gesture,row:match[1],nativeCap:false,gesture}
  }
  const extended=['Ponytail','Buzz cut','Bald'].indexOf(app.hairstyle)
  if(extended>=0&&!cap)return {sheet:12,col:extended,row:kind==='idle'?0:kind==='ready'?1:2,skin:extended===1?'#CF9670':'#F4C7A5',hair:extended===1?'#2F2445':'#5A3A2A',nativeCap:false,gesture:-1}
  return {...d,sheet:kind==='emote'?d.sheet+2:d.sheet,row:kind==='ready'?1:0,nativeCap:cap,gesture:-1}
}
// Landmarks are measured against the original concept artwork rather than
// approximating its anatomy with a generic stick figure.
function landmarks(kind:Sprite['kind'],col:number,extra:boolean){
  if(kind==='idle')return {pointing:false,raised:false,neck:v(199,195),head:v(197,99),hip:v(199,294),el:v(119,240),wl:v(155,284),er:v(265,250),wr:v(300,245),rk:v(325,142),k1:v(167,329),k2:v(238,329),f1:v(148,373),f2:v(263,373),eye:[v(188,124),v(240,120)]}
  if(kind==='ready')return {pointing:false,raised:false,neck:v(204,205),head:v(207,106),hip:v(165,285),el:v(151,258),wl:v(241,278),er:v(229,260),wr:v(255,280),rk:v(325,184),k1:v(119,331),k2:v(253,329),f1:v(80,373),f2:v(266,374),eye:[v(212,124),v(263,122)]}
  const pointing=col===2,raised=col===1||col===3
  return {pointing,raised,neck:v(194,230),head:v(196,133),hip:v(173,323),el:pointing?v(104,302):raised?v(70,253):v(104,278),wl:pointing?v(86,304):raised?v(100,204):v(157,274),er:pointing?v(265,236):v(240,273),wr:pointing?v(329,217):v(287,261),rk:pointing?v(54,218):v(321,164),k1:v(114,380),k2:v(250,374),f1:v(70,442),f2:v(271,444),eye:[v(200,165),v(253,160)]}
}
const ease=(a:number,b:number,x:number)=>{const t=clamp((x-a)/(b-a),0,1);return t*t*(3-2*t)}
function skinTone(d:Uint8ClampedArray,i:number,src:number[],to:number[],strength:number){for(let j=0;j<3;j++){const out=d[i+j]*to[j]/Math.max(1,src[j]);d[i+j]=mix(d[i+j],clamp(out,0,255),strength)}}
// Use only the principal connected character and its antialiased boundary,
// removing transparent stray pixels in the generated image's matte.
function cleanMatte(canvas:HTMLCanvasElement){
 const g=canvas.getContext('2d',{willReadFrequently:true})!,w=canvas.width,h=canvas.height,frame=g.getImageData(0,0,w,h),d=frame.data
 const mask=new Uint8Array(w*h),stack=new Int32Array(w*h);let best:number[]=[]
 for(let i=0;i<mask.length;i++)mask[i]=d[i*4+3]>95?1:0
 for(let i=0;i<mask.length;i++)if(mask[i]===1){let n=1,at=0;stack[0]=i;mask[i]=2;while(at<n){const u=stack[at++],x=u%w,y=Math.floor(u/w);for(const q of [x>0?u-1:-1,x<w-1?u+1:-1,y>0?u-w:-1,y<h-1?u+w:-1])if(q>=0&&mask[q]===1){mask[q]=2;stack[n++]=q}}if(n>best.length)best=Array.from(stack.subarray(0,n))}
 const keep=new Uint8Array(w*h);let minX=w,minY=h,maxX=0,maxY=0
 for(const i of best){keep[i]=1;const x=i%w,y=Math.floor(i/w);minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y)}
 for(let j=0;j<mask.length;j++){let i=j*4;if(d[i+3]<25){d[i+3]=0;continue}if(!keep[j]){const x=j%w,y=Math.floor(j/w);let near=false;for(let a=-2;a<=2&&!near;a++)for(let b=-2;b<=2;b++){const xx=x+a,yy=y+b;if(xx>=0&&xx<w&&yy>=0&&yy<h&&keep[yy*w+xx]){near=true;break}}if(!near)d[i+3]=0}}
 g.putImageData(frame,0,0)
 return {x:Math.max(0,minX-3),y:Math.max(0,minY-3),w:Math.min(w,maxX+4)-Math.max(0,minX-3),h:Math.min(h,maxY+4)-Math.max(0,minY-3)}
}
function cleanAndTint(canvas:HTMLCanvasElement,def:SpriteDef,app:RigAppearance,team:string,l:ReturnType<typeof landmarks>){
  const g=canvas.getContext('2d',{willReadFrequently:true})!,w=canvas.width,h=canvas.height,frame=g.getImageData(0,0,w,h),d=frame.data
  const srcSkin=rgb(def.skin),srcHair=rgb(def.hair),skin=rgb(app.skin),hair=rgb(app.hair),kit=rgb(team),[kh,ks,kv]=hsv(kit[0],kit[1],kit[2])
  const maxSkin=Math.max(...srcSkin),maxHair=Math.max(...srcHair),blueTeam=kh>190&&kh<230
  for(let i=0;i<d.length;i+=4){
    if(d[i+3]===0)continue
    const j=i/4,x=j%w,y=Math.floor(j/w),r=d[i],gg=d[i+1],b=d[i+2],[hh,s,vl]=hsv(r,gg,b)
    // Only the saturated blue painted fabric and racket face are recolored.
    // The dark navy frame, eyebrows, eyes, outlines and shorts stay intact.
    const blues=ease(178,195,hh)*(1-ease(231,248,hh))*ease(.19,.42,s)*ease(.40,.64,vl)
    if(blues>.005&&!blueTeam){const out=h2rgb((kh+(hh-215)*.23+360)%360,Math.min(.97,ks<.12?.04:s*.8+ks*.2),clamp(vl*(.91+.14*kv),.08,1));for(let k=0;k<3;k++)d[i+k]=mix(d[i+k],out[k],blues);continue}
    const warm=(1-ease(47,62,hh))*ease(1.015,1.08,r/Math.max(1,gg))*ease(1.02,1.15,r/Math.max(1,b))
    const faceD=Math.hypot((x-(l.head.x+12))/67,(y-(l.head.y+28))/63)
    const headArea=(1-ease(l.neck.y-30,l.neck.y+8,y))*(1-ease(108,150,Math.abs(x-l.head.x)))
    const awayRacket=ease(57,95,Math.hypot(x-l.rk.x,y-l.rk.y))
    const darkHair=(maxHair<maxSkin*.88?1-ease(maxSkin*.62,maxSkin*.85,Math.max(r,gg,b)):ease(.50,.75,s))*warm
    const purpleHair=ease(245,266,hh)*(1-ease(317,344,hh))*ease(.11,.26,s)*(1-ease(.52,.72,vl))
    // Smooth confidence blend avoids hard color islands at the hairline.
    const hairMask=def.nativeCap||app.hairstyle==='Bald'?0:headArea*ease(.62,1.12,faceD)*awayRacket*ease(.10,.24,vl)*Math.max(darkHair,purpleHair)
    if(hairMask>.006&&app.hair.toUpperCase()!==def.hair.toUpperCase()){
      const level=Math.max(r,gg,b)/Math.max(1,maxHair),out=hair.map(k=>level>1?k+(255-k)*Math.min(.60,(level-1)*.49):k*level)
      for(let k=0;k<3;k++)d[i+k]=mix(d[i+k],out[k],hairMask*.80)
    }
    const skinMask=warm*(1-hairMask)*ease(.25,.39,vl)
    if(skinMask>.006&&app.skin.toUpperCase()!==def.skin.toUpperCase())skinTone(d,i,srcSkin,skin,skinMask*.65)
  }
  g.putImageData(frame,0,0)
}
function compositeHead(canvas:HTMLCanvasElement,images:HTMLImageElement[],app:RigAppearance,team:string,l:ReturnType<typeof landmarks>,def:SpriteDef){
  // Visor and headband sit on top of the existing continuous painted head.
  // Never erase or replace a hairstyle or face to attach another part.
  if(app.headwear!=='Visor'&&app.headwear!=='Headband')return
  const g=canvas.getContext('2d')!,headW=canvas.height===500?182:168,visor=app.headwear==='Visor'
  const i=HEADWEAR.indexOf(app.headwear)-1,gear=cut(images[2],GEAR[i],'gear'+i,'kit',app,team)
  const ww=visor?headW*1.04:headW*.88,hh=gear.height/gear.width*ww,x=l.head.x-ww*.51+4,y=l.head.y-(visor?53:58)
  g.drawImage(gear,x,y,ww,hh)
}
function createMesh(w:number,h:number,l:ReturnType<typeof landmarks>,canvas:HTMLCanvasElement):Mesh{
  const cols=20,rows=22,uv=new Float32Array((cols+1)*(rows+1)*2),xy=new Float32Array(uv.length),inds:number[]=[],weights=new Float32Array((cols+1)*(rows+1)*12)
  const centers=[l.head,l.neck,l.hip,l.el,l.wl,l.er,l.wr,l.rk,l.k1,l.k2,l.f1,l.f2],radii=[90,70,65,41,43,41,43,63,46,46,50,50]
  for(let j=0;j<=rows;j++)for(let i=0;i<=cols;i++){
    const k=j*(cols+1)+i,x=w*i/cols,y=h*j/rows;uv[k*2]=i/cols;uv[k*2+1]=j/rows;xy[k*2]=x;xy[k*2+1]=y
    let total=0;for(let b=0;b<centers.length;b++){const q=centers[b],dist=Math.hypot(x-q.x,y-q.y)/radii[b];let a=Math.exp(-dist*dist*3.5)
      // Shoes are fixed to the floor, racket and skull are treated like rigid surfaces.
      if(y>h*.87&&(b===10||b===11))a*=5
      if(y<l.neck.y-42&&b===0&&Math.abs(x-l.head.x)<90)a*=3.4
      if(b===7&&Math.hypot(x-l.rk.x,y-l.rk.y)<56)a*=4
      weights[k*12+b]=a;total+=a}
    for(let b=0;b<centers.length;b++)weights[k*12+b]/=Math.max(total,.09)
    if(i<cols&&j<rows){const a=k,b=k+1,c=k+cols+1,d=c+1;inds.push(a,c,b,b,c,d)}
  }return {uv,xy,indices:new Uint16Array(inds),weights,count:xy.length/2}
}
function gestureLandmarks(col:number){
  const l=landmarks('emote',0,true)
  if(col===0||col===1)return {...l,raised:true,head:v(190,145),neck:v(197,235),hip:v(184,325),el:v(105,245),wl:v(77,199),er:v(254,279),wr:v(285,280),rk:v(314,192),k1:v(117,381),k2:v(250,385),f1:v(72,443),f2:v(267,447)}
  if(col===2)return {...l,raised:true,head:v(163,116),neck:v(171,201),hip:v(169,280),el:v(98,185),wl:v(68,139),er:v(244,215),wr:v(270,186),rk:v(300,106),k1:v(143,340),k2:v(229,335),f1:v(104,380),f2:v(182,414)}
  return {...l,raised:true,head:v(172,155),neck:v(181,240),hip:v(160,326),el:v(61,234),wl:v(47,223),er:v(226,267),wr:v(268,291),rk:v(337,282),k1:v(108,383),k2:v(237,381),f1:v(63,448),f2:v(254,450)}
}
function spriteArt(images:HTMLImageElement[],app:RigAppearance,team:string,kind:Sprite['kind'],choice:RigPose=kind==='emote'?'emote':kind){
  const name=choice==='emote'?app.emote:choice,gesture=kind==='emote'?['Wave','Peace sign','Victory jump','Racket swing'].indexOf(name):-1
  const key=JSON.stringify([app.hairstyle,app.headwear,app.skin,app.hair,app.racket,team,kind,gesture])
  const cached=spriteCache.get(key);if(cached)return cached
  const def=spriteDef(app,kind,gesture),image=images[def.sheet],cols=def.sheet===12?3:4,rows=def.sheet===12?3:def.sheet>=9?2:kind==='emote'?1:2,sw=image.naturalWidth/cols,sh=image.naturalHeight/rows,w=400,h=kind==='emote'?500:400
  const canvas=document.createElement('canvas');canvas.width=w;canvas.height=h
  const g=canvas.getContext('2d')!
  if(def.sheet>=9){
    // Fit each authored drawing proportionally; never stretch a character
    // to the aspect ratio of an atlas cell. Align the feet to the same floor.
    const raw=document.createElement('canvas');raw.width=Math.floor(sw);raw.height=Math.floor(sh)
    raw.getContext('2d')!.drawImage(image,sw*def.col,sh*def.row,sw,sh,0,0,raw.width,raw.height)
    const box=cleanMatte(raw),maxH=h===500?(def.gesture===2?421:455):380,scale=Math.min(382/Math.max(1,box.w),maxH/Math.max(1,box.h))
    const dw=box.w*scale,dh=box.h*scale,base=h-(def.gesture===2?54:h===500?21:8)
    if(box.w>0&&box.h>0)g.drawImage(raw,box.x,box.y,box.w,box.h,(w-dw)/2,base-dh,dw,dh)
  }else{g.drawImage(image,sw*def.col,sh*def.row,sw,sh,0,0,w,h);cleanMatte(canvas)}
  const l=def.gesture>=0?gestureLandmarks(def.gesture):landmarks(kind,def.sheet===12?0:def.col,def.sheet===5||def.sheet===7)
  cleanAndTint(canvas,def,app,team,l)
  compositeHead(canvas,images,app,team,l,def)
  const sprite:Sprite={canvas,w,h,kind,...l,mesh:createMesh(w,h,l,canvas)}
  if(spriteCache.size>100){for(const x of spriteCache.values())if(x.texture&&gpu)gpu.gl.deleteTexture(x.texture);spriteCache.clear()}
  spriteCache.set(key,sprite);return sprite
}
// A single shared WebGL surface batches each complete character in one draw.
// Local weighted mesh deformation retains original continuous anatomy, cloth shading and painted silhouettes.
let gpu:{canvas:HTMLCanvasElement;gl:WebGLRenderingContext;program:WebGLProgram;pos:WebGLBuffer;tex:WebGLBuffer;idx:WebGLBuffer;ap:number;au:number}|null|undefined
function getGPU(){
  if(gpu!==undefined)return gpu
  try{
    const c=document.createElement('canvas');c.width=680;c.height=850
    const gl=c.getContext('webgl',{alpha:true,premultipliedAlpha:true,preserveDrawingBuffer:true,antialias:true});if(!gl)return gpu=null
    const compile=(type:number,source:string)=>{const s=gl.createShader(type)!;gl.shaderSource(s,source);gl.compileShader(s);if(!gl.getShaderParameter(s,gl.COMPILE_STATUS))throw Error(gl.getShaderInfoLog(s)||'shader');return s}
    const pr=gl.createProgram()!;gl.attachShader(pr,compile(gl.VERTEX_SHADER,'attribute vec2 aPos;attribute vec2 aUV;varying vec2 uv;void main(){uv=aUV;gl_Position=vec4(aPos,0.,1.);}'));gl.attachShader(pr,compile(gl.FRAGMENT_SHADER,'precision mediump float;varying vec2 uv;uniform sampler2D image;void main(){gl_FragColor=texture2D(image,uv);}'));gl.linkProgram(pr);if(!gl.getProgramParameter(pr,gl.LINK_STATUS))return gpu=null
    gpu={canvas:c,gl,program:pr,pos:gl.createBuffer()!,tex:gl.createBuffer()!,idx:gl.createBuffer()!,ap:gl.getAttribLocation(pr,'aPos'),au:gl.getAttribLocation(pr,'aUV')};return gpu
  }catch{return gpu=null}
}
function meshPose(sprite:Sprite,t:number,choice:RigPose,app:RigAppearance,portrait:boolean){
  const {w,h,mesh}=sprite,kind=sprite.kind,phase=t*2.7
  const live=choice==='idle'||choice==='ready',cycle=t%4.2
  // Smooth in/out envelope with a neutral rest between performances.
  const attack=Math.min(1,cycle/.42),release=clamp((3.0-cycle)/.52,0,1),a=live?0:(attack*attack*(3-2*attack))*(release*release*(3-2*release))
  const sway=Math.sin(phase)*2.1,breath=Math.sin(phase*.72)*1.8,bend=kind==='ready'?Math.sin(phase)*2.2:0
  const dx=[sway,sway*.7,sway*.4,-1.7,-2.4,1.3,1.8,1.8,-1.2,1.3,0,0],dy=[breath-.7,breath,breath*.55+bend,breath*.7,breath*.7,breath*.7,breath*.7,breath*.7,bend*.5,-bend*.4,0,0]
  let headAngle=Math.sin(phase*.6)*.024,racketAngle=Math.sin(phase*.8)*.04,jump=0
  const name=choice==='emote'?app.emote:choice
  if(!live){
    const pulse=Math.sin(cycle*6),smooth=Math.sin(cycle*3.1)
    if(name==='Wave'||name==='Peace sign'){const hand=sprite.pointing?6:4,el=sprite.pointing?5:3;const pivot=sprite.pointing?sprite.er:sprite.el,tip=sprite.pointing?sprite.wr:sprite.wl,theta=a*(.07+.10*pulse),xx=tip.x-pivot.x,yy=tip.y-pivot.y;dx[el]+=a*2;dy[el]-=a*2;dx[hand]+=dx[el]+Math.cos(theta)*xx-Math.sin(theta)*yy-xx;dy[hand]+=dy[el]+Math.sin(theta)*xx+Math.cos(theta)*yy-yy;headAngle+=a*.025}
    else if(name==='Fist pump'||name==='Challenge'){const hand=sprite.pointing?6:4,el=sprite.pointing?5:3;const pivot=sprite.pointing?sprite.er:sprite.el,tip=sprite.pointing?sprite.wr:sprite.wl,theta=-a*(.07+.10*pulse),xx=tip.x-pivot.x,yy=tip.y-pivot.y;dy[el]-=a*3;dx[hand]+=Math.cos(theta)*xx-Math.sin(theta)*yy-xx;dy[hand]+=dy[el]+Math.sin(theta)*xx+Math.cos(theta)*yy-yy;dy[0]-=a*2;headAngle+=a*.025}
    else if(name==='Racket swing'){const hand=sprite.pointing?4:6,el=sprite.pointing?3:5;dx[hand]+=a*13*smooth;dy[hand]+=a*9*pulse;dx[el]+=a*4*smooth;dx[7]+=a*13*smooth;dy[7]+=a*9*pulse;racketAngle+=a*.23*smooth;dx[1]+=a*5*smooth;headAngle+=a*.04*smooth}
    else if(name==='Victory jump'){jump=-a*(8+Math.max(0,Math.sin(cycle*3.0))*15);dy[4]-=a*(7+5*pulse);dy[6]-=a*6;dy[7]-=a*6;dy[8]+=a*4;dy[9]+=a*4;dy[2]+=a*2}
  }
  const pivots=[sprite.head,sprite.neck,sprite.hip,sprite.el,sprite.wl,sprite.er,sprite.wr,sprite.rk,sprite.k1,sprite.k2,sprite.f1,sprite.f2]
  const pos=new Float32Array(mesh.xy.length)
  for(let i=0;i<mesh.count;i++){
    const x=mesh.xy[i*2],y=mesh.xy[i*2+1];let mx=0,my=jump
    for(let k=0;k<12;k++){const ww=mesh.weights[i*12+k];let u=dx[k],vv=dy[k],a0=k===0?headAngle:k===7?racketAngle:0
      if(a0){const pivot=k===0?sprite.neck:(sprite.pointing?sprite.wl:sprite.wr),xx=x-pivot.x,yy=y-pivot.y;u+=Math.cos(a0)*xx-Math.sin(a0)*yy-xx;vv+=Math.sin(a0)*xx+Math.cos(a0)*yy-yy}
      if(k===7&&app.racket!=='Round'){const q=(y-sprite.rk.y)/55,width=app.racket==='Diamond'?1+.11*clamp(-q,-1,1)-.13*Math.max(0,Math.abs(q)-.42):1+.07*clamp(-q,-1,1);u+=(x-sprite.rk.x)*(width-1)}
      mx+=ww*u;my+=ww*vv
    }
    let X=x+mx,Y=y+my
    if(portrait){X=(X-w*.48)*1.7+w*.5;Y=(Y-h*.31)*1.7+h*.49}
    pos[i*2]=X/w*2-1;pos[i*2+1]=1-Y/h*2
  }
  return pos
}
function drawSprite(ctx:CanvasRenderingContext2D,s:Sprite,t:number,choice:RigPose,app:RigAppearance,portrait:boolean){
  const g=getGPU(),{w,h,mesh}=s;ctx.clearRect(0,0,w,h)
  if(!g){ctx.save();if(portrait){ctx.translate(w*.5,h*.49);ctx.scale(1.7,1.7);ctx.translate(-w*.48,-h*.31)}ctx.drawImage(s.canvas,0,0,w,h);ctx.restore();return}
  const {gl,canvas,program}=g
  if(!s.texture){s.texture=gl.createTexture()!;gl.bindTexture(gl.TEXTURE_2D,s.texture);gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL,true);gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA,gl.RGBA,gl.UNSIGNED_BYTE,s.canvas);gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_MIN_FILTER,gl.LINEAR);gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_MAG_FILTER,gl.LINEAR);gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_WRAP_S,gl.CLAMP_TO_EDGE);gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_WRAP_T,gl.CLAMP_TO_EDGE)}
  gl.viewport(0,0,canvas.width,canvas.height);gl.clearColor(0,0,0,0);gl.clear(gl.COLOR_BUFFER_BIT);gl.useProgram(program);gl.activeTexture(gl.TEXTURE0);gl.bindTexture(gl.TEXTURE_2D,s.texture)
  gl.bindBuffer(gl.ARRAY_BUFFER,g.pos);gl.bufferData(gl.ARRAY_BUFFER,meshPose(s,t,choice,app,portrait),gl.DYNAMIC_DRAW);gl.enableVertexAttribArray(g.ap);gl.vertexAttribPointer(g.ap,2,gl.FLOAT,false,0,0)
  gl.bindBuffer(gl.ARRAY_BUFFER,g.tex);gl.bufferData(gl.ARRAY_BUFFER,mesh.uv,gl.STATIC_DRAW);gl.enableVertexAttribArray(g.au);gl.vertexAttribPointer(g.au,2,gl.FLOAT,false,0,0)
  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER,g.idx);gl.bufferData(gl.ELEMENT_ARRAY_BUFFER,mesh.indices,gl.STATIC_DRAW);gl.drawElements(gl.TRIANGLES,mesh.indices.length,gl.UNSIGNED_SHORT,0)
  ctx.drawImage(canvas,0,0,w,h)
}
export function WorldAvatar(props:{look:Look;size:number;pose:RigPose;label?:string;portrait?:boolean;appearance?:RigAppearance;avatarKey?:string;personalKit?:boolean;replay?:number}){
  const cv=useRef<HTMLCanvasElement>(null),[failed,setFailed]=useState(false)
  const app=props.appearance??readAppearance(props.avatarKey??avatarKey(props.label),props.look),team=props.personalKit?app.kit:props.look.shirt
  const emote=props.pose==='emote'||EMOTES.includes(props.pose as Emote),kind=emote?'emote':props.pose==='ready'?'ready':'idle',key=JSON.stringify(app)
  useEffect(()=>{
    const canvas=cv.current;if(!canvas||props.look.photo)return
    let stopped=false,stop=()=>{}
    prewarmRig().then(images=>{
      if(stopped)return
      const art=spriteArt(images,app,team,kind,props.pose),g=canvas.getContext('2d');if(!g)return
      const scale=props.portrait?1:1.6;canvas.width=Math.round(art.w*scale);canvas.height=Math.round(art.h*scale);g.setTransform(scale,0,0,scale,0,0)
      const reduced=matchMedia('(prefers-reduced-motion: reduce)').matches,t0=performance.now(),offset=(props.label||'').split('').reduce((n,c)=>n+c.charCodeAt(0),0)%13*.037
      let prev=-100
      const draw=(now:number)=>{if(stopped||document.hidden)return;if(props.portrait&&now-prev<150)return;prev=now;drawSprite(g,art,reduced?0:(now-t0)/1000+offset,props.pose,app,!!props.portrait)}
      draw(t0);if(!reduced)stop=animate(draw)
    }).catch(()=>{if(!stopped)setFailed(true)})
    return()=>{stopped=true;stop()}
  },[key,team,props.pose,props.portrait,props.look.photo,props.replay,props.label,kind])
  if(props.look.photo||failed)return <Avatar look={props.look} size={props.size} label={props.label} bg="#191440"/>
  return <div role="img" aria-label={props.label||'Player'} class={'world-athlete rig-athlete'+(props.portrait?' portrait':'')+(emote?' emote':'')} style={{width:props.size,'--team':team} as any}><canvas ref={cv} aria-hidden="true"/></div>
}
const ESP:Record<string,string>={'Short':'Corto','Bob':'Melena corta','Bun':'Moño','Curly':'Rizado','Long':'Largo','Ponytail':'Coleta','Buzz cut':'Rapado','Bald':'Calvo','None':'Sin gorra','Cap':'Gorra','Visor':'Visera','Headband':'Cinta','Round':'Redonda','Teardrop':'Lágrima','Diamond':'Diamante','Challenge':'Desafío','Wave':'Saludo','Fist pump':'Puño','Racket swing':'Golpe de pala','Victory jump':'Salto de victoria','Peace sign':'Paz'}
export function AvatarControls(p:{value:RigAppearance;change:(v:RigAppearance,preview:RigPose)=>void;es?:boolean;compact?:boolean}){
  const v=p.value,tx=(s:string)=>p.es?ESP[s]||s:s
  const group=<K extends 'hairstyle'|'headwear'|'racket'|'emote'>(name:string,k:K,options:readonly RigAppearance[K][],anim:RigPose)=><section class="rig-option"><h3 class="it">{name}</h3><div class="rig-choice-row">{options.map(o=><button type="button" class={'rig-choice'+(v[k]===o?' selected':'')} aria-pressed={v[k]===o} onClick={()=>p.change({...v,[k]:o},k==='emote'?o as Emote:anim)}>{tx(o)}</button>)}</div></section>
  const colors=(name:string,k:'skin'|'hair'|'kit',options:string[],anim:RigPose)=><section class="rig-option"><h3 class="it">{name}</h3><div class="rig-color-row">{options.map((color,i)=><button type="button" class={'rig-swatch'+(v[k]===color?' selected':'')} aria-label={name+' '+(i+1)} aria-pressed={v[k]===color} title={name+' '+(i+1)} style={{background:color}} onClick={()=>p.change({...v,[k]:color},anim)}/>)}</div></section>
  return <div class={'rig-options'+(p.compact?' compact':'')}>
    {group(p.es?'FORMA DE PALA':'RACKET SHAPE','racket',RACKETS,'Racket swing')}
    {group(p.es?'ACCESORIO':'HEADWEAR','headwear',HEADWEAR,'Wave')}
    {group(p.es?'PEINADO':'HAIRSTYLE','hairstyle',HAIRSTYLES,'Wave')}
    {colors(p.es?'COLOR DE PELO':'HAIR COLOR','hair',HAIR_COLORS,'Wave')}
    {colors(p.es?'COLOR DE PIEL':'SKIN TONE','skin',SKIN_COLORS,'Wave')}
    {colors(p.es?'EQUIPACIÓN':'KIT COLOR','kit',KIT_COLORS,'Victory jump')}
    {group(p.es?'GESTO FAVORITO':'SIGNATURE EMOTE','emote',EMOTES,'Challenge')}
  </div>
}
export function EmoteControls(p:{pose:RigPose;onPlay:(pose:RigPose)=>void;es?:boolean}){
  const labels:RigPose[]=['idle','ready',...EMOTES]
  return <div class="rig-emotes" role="group" aria-label="Animation preview">{labels.map(o=><button type="button" aria-pressed={p.pose===o} class={'rig-emote'+(p.pose===o?' selected':'')} onClick={()=>p.onPlay(o)}>{o==='idle'?(p.es?'Reposo':'Idle'):o==='ready'?(p.es?'Listo':'Ready'):p.es?ESP[o]||o:o}</button>)}</div>
}

