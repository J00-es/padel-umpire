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
const atlasNames=['rig-head.webp','rig-body.webp','rig-gear.webp','rig-hands.webp'] as const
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

type P={x:number;y:number}
const p=(x:number,y:number):P=>({x,y})
function rotate(v:P,a:number):P{return {x:v.x*Math.cos(a)-v.y*Math.sin(a),y:v.x*Math.sin(a)+v.y*Math.cos(a)}}
function add(a:P,b:P):P{return p(a.x+b.x,a.y+b.y)}
// Two-bone inverse kinematics: hips/shoulders are attached to the torso, feet/hands retain their independent targets.
function ik(start:P,target:P,a:number,b:number,side:number):[P,P]{
  const dx=target.x-start.x,dy=target.y-start.y,d0=Math.hypot(dx,dy)||.01,d=clamp(d0,Math.abs(a-b)+.2,a+b-.2),angle=Math.atan2(dy,dx)
  const theta=angle+side*Math.acos(clamp((a*a+d*d-b*b)/(2*a*d),-1,1))
  return [add(start,p(Math.cos(theta)*a,Math.sin(theta)*a)),add(start,p(Math.cos(angle)*d,Math.sin(angle)*d))]
}
function bone(ctx:CanvasRenderingContext2D,image:HTMLCanvasElement,a:P,b:P,width:number,over:number){
  const dx=b.x-a.x,dy=b.y-a.y,len=Math.hypot(dx,dy)
  ctx.save();ctx.translate(a.x,a.y);ctx.rotate(Math.atan2(dy,dx)-Math.PI/2);ctx.drawImage(image,-width/2,-over,width,len+2*over);ctx.restore()
}
function place(ctx:CanvasRenderingContext2D,image:HTMLCanvasElement,pos:P,w:number,h:number,angle=0,ox=.5,oy=.5,mirror=false){ctx.save();ctx.translate(pos.x,pos.y);ctx.rotate(angle);if(mirror)ctx.scale(-1,1);ctx.drawImage(image,-w*ox,-h*oy,w,h);ctx.restore()}

type Frame={x:number;y:number;lean:number;head:number;lx:number;ly:number;rx:number;ry:number;lfx:number;lfy:number;rfx:number;rfy:number;ra:number;mood:number;hand:number}
const base:Frame={x:200,y:287,lean:0,head:0,lx:141,ly:284,rx:266,ry:268,lfx:158,lfy:369,rfx:244,rfy:369,ra:.14,mood:0,hand:-1}
const F=(patch:Partial<Frame>):Frame=>({...base,...patch})
type Key=[number,Frame]
const idle:Key[]=[[0,F({})],[.65,F({y:285,head:-.035,rx:267,ry:265,ra:.18})],[1.3,F({y:287,head:.025,lx:143,ly:282,ra:.10})],[2,F({})]]
const ready:Key[]=[[0,F({y:301,lean:.10,head:-.04,lfx:142,rfx:259,lx:211,ly:270,rx:241,ry:263,ra:.36,mood:.4})],[.45,F({x:195,y:305,lean:.07,head:.06,lfx:138,rfx:254,lx:207,ly:275,rx:238,ry:268,ra:.43,mood:.4})],[.9,F({x:205,y:299,lean:.12,head:-.06,lfx:147,rfx:264,lx:218,ly:267,rx:247,ry:259,ra:.27,mood:.4})],[1.4,F({y:301,lean:.10,head:-.04,lfx:142,rfx:259,lx:211,ly:270,rx:241,ry:263,ra:.36,mood:.4})]]
const MOVES:Record<Emote,Key[]>={
 'Challenge':[[0,F({})],[.32,F({y:303,lean:.08,head:.06,lx:122,ly:235,rx:274,ry:254,lfx:143,rfx:260,ra:.35,mood:1,hand:1})],[.8,F({x:207,y:291,lean:-.06,head:-.10,lx:128,ly:211,rx:276,ry:243,lfx:145,rfx:260,ra:-.15,mood:1,hand:1})],[1.25,F({y:295,lean:.05,head:.02,lx:130,ly:233,rx:272,ry:251,lfx:145,rfx:260,ra:.18,mood:1,hand:1})],[2.5,F({y:294,lean:.02,head:-.02,lx:130,ly:235,rx:270,ry:251,lfx:145,rfx:260,ra:.15,mood:1,hand:1})]],
 'Wave':[[0,F({})],[.35,F({lx:79,ly:206,head:-.08,hand:0})],[.65,F({lx:92,ly:182,head:.04,hand:0})],[.9,F({lx:76,ly:201,head:-.05,hand:0})],[1.15,F({lx:92,ly:182,head:.04,hand:0})],[1.45,F({lx:78,ly:202,head:-.05,hand:0})],[1.9,F({})],[2.5,F({})]],
 'Fist pump':[[0,F({})],[.28,F({y:301,lx:131,ly:267,lean:.08,hand:1})],[.56,F({y:277,lx:91,ly:182,lean:-.10,head:-.08,hand:1,lfy:354,rfy:354,mood:.6})],[.9,F({y:296,lx:134,ly:229,hand:1,mood:.6})],[1.25,F({y:283,lx:91,ly:195,hand:1,mood:.6})],[1.75,F({})],[2.5,F({})]],
 'Racket swing':[[0,F({y:302,lean:.08,lfx:140,rfx:262,rx:253,ry:255,lx:214,ly:270,ra:.45,mood:.4})],[.35,F({x:191,y:295,lean:-.13,head:-.12,rx:286,ry:221,ra:1.55,lx:144,ly:247,lfx:139,rfx:261,mood:1})],[.67,F({x:209,y:288,lean:.17,head:.10,rx:225,ry:230,ra:-1.17,lx:150,ly:263,lfx:145,rfx:268,mood:1})],[1.05,F({x:208,y:297,lean:.13,rx:203,ry:228,ra:-1.65,lx:145,ly:269,lfx:145,rfx:263,mood:.4})],[1.55,F({})],[2.5,F({})]],
 'Victory jump':[[0,F({})],[.28,F({y:315,lean:.08,lfx:144,rfx:259,rx:254,ry:261,lx:143,ly:284})],[.63,F({y:264,lfx:162,lfy:320,rfx:246,rfy:322,lx:83,ly:173,rx:278,ry:191,ra:.44,head:-.06,mood:.7,hand:1})],[.95,F({y:303,lfx:142,rfx:261,lx:124,ly:224,rx:277,ry:239,ra:.21,mood:.7,hand:1})],[1.35,F({y:285,lx:119,ly:203,rx:276,ry:231,hand:1,mood:.7})],[1.8,F({})],[2.5,F({})]],
 'Peace sign':[[0,F({})],[.35,F({lx:88,ly:210,head:-.09,lean:.04,hand:3})],[.7,F({lx:93,ly:186,head:.07,lean:-.04,hand:3})],[1.25,F({lx:89,ly:189,head:-.06,hand:3})],[1.8,F({lx:92,ly:215,head:0,hand:3})],[2.5,F({})]]
}
function sample(keys:Key[],time:number,loop:boolean){const end=keys[keys.length-1][0],t=loop?time%end:Math.min(time,end);let i=1;while(i<keys.length-1&&t>keys[i][0])i++;const [a,f]=keys[i-1],[b,g]=keys[i];let z=clamp((t-a)/(b-a),0,1);z=z*z*(3-2*z);const out={...f};for(const k of Object.keys(f) as (keyof Frame)[])out[k]=k==='hand'?(z>.18?g[k]:f[k]):mix(f[k],g[k],z);return out}
function skinFill(ctx:CanvasRenderingContext2D,x:number,y:number,rx:number,ry:number,skin:string){const c=rgb(skin),g=ctx.createRadialGradient(x-rx*.35,y-ry*.35,rx*.08,x,y,rx*1.35);g.addColorStop(0,`rgb(${c.map(v=>Math.round(mix(v,255,.16))).join(',')})`);g.addColorStop(1,`rgb(${c.map(v=>Math.round(v*.78)).join(',')})`);ctx.fillStyle=g;ctx.beginPath();ctx.ellipse(x,y,rx,ry,0,0,Math.PI*2);ctx.fill()}
function render(ctx:CanvasRenderingContext2D,art:Art,app:RigAppearance,f:Frame,t:number,emote:boolean,portrait:boolean){
  const W=400,H=emote?500:400;ctx.clearRect(0,0,W,H);ctx.save()
  if(emote){ctx.translate(-20,25);ctx.scale(1.1,1.1)}
  if(portrait){ctx.translate(-118,-32);ctx.scale(1.47,1.47)}
  const root=p(f.x,f.y),joint=(x:number,y:number)=>add(root,rotate(p(x,y),f.lean))
  if(!portrait){ctx.fillStyle='rgba(12,7,30,.19)';ctx.beginPath();ctx.ellipse(f.x,380,69,7,0,0,Math.PI*2);ctx.fill()}
  // Feet have their own targets and joint chains. Their soles don't slide during a planted pose.
  const leg=(side:number,foot:P)=>{const start=joint(side*25,11),[knee,ankle]=ik(start,foot,41,38,-side);bone(ctx,art.thigh,start,knee,35,7);bone(ctx,art.calf,knee,ankle,27,6);place(ctx,art.shoe,add(ankle,p(side*5,1)),55,30,side*.025,.45,.37,side<0)}
  leg(-1,p(f.lfx,f.lfy));leg(1,p(f.rfx,f.rfy))
  place(ctx,art.shorts,joint(0,12),95,55,f.lean)
  const lstart=joint(-45,-65),rstart=joint(45,-65),[le,lw]=ik(lstart,p(f.lx,f.ly),39,40,1),[re,rw]=ik(rstart,p(f.rx,f.ry),39,40,-1)
  bone(ctx,art.upper,lstart,le,31,7);bone(ctx,art.upper,rstart,re,31,7)
  const neck=joint(0,-90);skinFill(ctx,neck.x,neck.y,14,18,app.skin)
  place(ctx,art.torso,joint(0,-43),124,94,f.lean)
  // Forearms and hands animate independently on top of the shirt.
  bone(ctx,art.lower,le,lw,26,6);bone(ctx,art.lower,re,rw,26,6)
  const leftAngle=Math.atan2(lw.y-le.y,lw.x-le.x)-Math.PI/2
  const rightAngle=Math.atan2(rw.y-re.y,rw.x-re.x)-Math.PI/2
  // Racket grip is parented to the right wrist, including during the swing.
  place(ctx,art.racket,rw,app.racket==='Diamond'?81:74,121,f.ra,.5,.88)
  place(ctx,art.fist,rw,32,31,rightAngle,.5,.5)
  if(f.hand<0)place(ctx,art.fist,lw,32,31,leftAngle,.5,.5,true)
  // Neck and head are separate joints. The face is drawn live: blink, glance, smile and challenge eyebrows.
  ctx.save();ctx.translate(neck.x,neck.y-2);ctx.rotate(f.lean*.32+f.head);const sc=.53;ctx.scale(sc,sc)
  const [cx,cy,e1x,e1y,e2x,e2y,mx,my]=art.face;ctx.drawImage(art.head,-cx,-cy)
  if(art.hat){const cap=app.headwear==='Cap',visor=app.headwear==='Visor';const hw=cap?342:visor?322:273,hh=cap?178:visor?106:73;ctx.drawImage(art.hat,-171,cap?-339:visor?-223:-189,hw,hh)}
  const blinkPhase=t%4.1,blink=blinkPhase>3.78&&blinkPhase<4.02?Math.max(.09,Math.abs(blinkPhase-3.90)/.12):1
  const glance=Math.sin(t*.8)*3.2,ink='#15101d'
  ctx.fillStyle=ink
  for(const [ex,ey] of [[e1x,e1y],[e2x,e2y]]){ctx.beginPath();ctx.ellipse(ex-cx+glance,ey-cy,12,17*blink,0,0,Math.PI*2);ctx.fill()}
  if(f.mood>.35){ctx.strokeStyle=ink;ctx.lineWidth=7;ctx.lineCap='round';ctx.beginPath();ctx.moveTo(e1x-cx-15,e1y-cy-28);ctx.lineTo(e1x-cx+10,e1y-cy-18);ctx.moveTo(e2x-cx-10,e2y-cy-18);ctx.lineTo(e2x-cx+15,e2y-cy-29);ctx.stroke()}
  ctx.strokeStyle=ink;ctx.lineWidth=8;ctx.lineCap='round';ctx.beginPath();ctx.moveTo(mx-cx-20,my-cy-6);ctx.quadraticCurveTo(mx-cx,my-cy+14+f.mood*4,mx-cx+23,my-cy-8);ctx.stroke();ctx.restore();
  if(f.hand>=0){const palm=art.hands[Math.round(f.hand)]||art.fist;const ph=f.hand===1?42:52;place(ctx,palm,lw,ph*palm.width/palm.height,ph,-.1+Math.sin(t*7)*.22,.5,.87,true)}
  ctx.restore()
}

export function WorldAvatar(props:{look:Look;size:number;pose:RigPose;label?:string;portrait?:boolean;appearance?:RigAppearance;avatarKey?:string;personalKit?:boolean;replay?:number}){
  const cv=useRef<HTMLCanvasElement>(null),[failed,setFailed]=useState(false)
  const app=props.appearance??readAppearance(props.avatarKey??avatarKey(props.label),props.look)
  const team=props.personalKit?app.kit:props.look.shirt,emote=props.pose==='emote'||EMOTES.includes(props.pose as Emote)
  const key=JSON.stringify(app)
  useEffect(()=>{
    const canvas=cv.current;if(!canvas||props.look.photo)return
    let stopped=false,stop=()=>{}
    prewarmRig().then(images=>{
      if(stopped)return
      const art=buildArt(images,app,team),g=canvas.getContext('2d');if(!g)return
      const H=emote?500:400,scale=props.portrait?1:1.7;canvas.width=Math.round(400*scale);canvas.height=Math.round(H*scale);g.setTransform(scale,0,0,scale,0,0)
      const choice=props.pose==='emote'?app.emote:props.pose
      const keys=choice==='idle'?idle:choice==='ready'?ready:MOVES[choice as Emote]||MOVES.Challenge
      const reduced=matchMedia('(prefers-reduced-motion: reduce)').matches,t0=performance.now(),offset=(props.label||'').split('').reduce((n,c)=>n+c.charCodeAt(0),0)%13*.037
      let prev=-100
      const draw=(now:number)=>{if(stopped||document.hidden)return;if(props.portrait&&now-prev<120)return;prev=now;let time=(now-t0)/1000+offset
        if(reduced)time=choice==='idle'||choice==='ready'?0:.75
        const loop=choice==='idle'||choice==='ready',cycle=time%4.2,pose=sample(keys,loop?time:cycle,loop)
        render(g,art,app,pose,time,emote,!!props.portrait)
      }
      draw(t0);if(!reduced)stop=animate(draw)
    }).catch(()=>{if(!stopped)setFailed(true)})
    return()=>{stopped=true;stop()}
  },[key,team,props.pose,props.portrait,props.look.photo,props.replay,props.label,emote])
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
