// Browser-only PadelPop world experience. The native and installed PWA shells keep their existing screens.
import { useEffect, useRef } from 'preact/hooks'
import { Avatar, Bg, img, type Look } from './kit'
import type { Duo } from './vs'

export const worldEnabled = () => !((window as any).PadelNative)
  && !(window as any).Capacitor?.isNativePlatform?.()
  && !/PadelPopApp/i.test(navigator.userAgent)
  && !matchMedia('(display-mode: standalone)').matches
  && !(navigator as any).standalone

// Keep the original PadelPop wordmark, with a tighter web-only P racket mark.
export function WorldLogo() {
  return <div class="world-logo">
    <svg viewBox="0 0 120 120" aria-hidden="true">
      <rect x="1" y="1" width="118" height="118" rx="26" fill="#4538f2"/>
      <path d="M37 15H74Q101 15 96 40Q92 65 66 66H56L46 104Q45 109 40 109H20Q14 109 15 104L28 25Q30 15 37 15Z" fill="#fff" stroke="#13112c" stroke-width="5.5" stroke-linejoin="round"/>
      {[0,1,2].map(r => [0,1,2].map(c => <circle cx={43+c*11-r*2} cy={33+r*11} r="3" fill="#13112c"/>))}
      <circle cx="92" cy="27" r="17" fill="#E6FF1A" stroke="#13112c" stroke-width="4"/>
      <path d="M80 39Q84 22 104 15" fill="none" stroke="#13112c" stroke-width="3"/>
    </svg>
    <img src={img('padelpop-wordmark.png')} alt="PadelPop"/>
  </div>
}


// Original PadelPop concept art, drawn as independent full-body sprites.
// Team colors are mapped only on bright blue fabric and racket pixels, leaving
// the face, hair, navy shorts and shading intact. The same art is reused between scenes.
type Pose = 'idle' | 'ready' | 'emote'
const spriteCache = new Map<string, HTMLImageElement>()
function sheet(path:string):Promise<HTMLImageElement>{
  const found=spriteCache.get(path)
  if(found?.complete && found.naturalWidth)return Promise.resolve(found)
  return new Promise((resolve,reject)=>{
    const image=new Image()
    image.onload=()=>{spriteCache.set(path,image);resolve(image)}
    image.onerror=reject;image.src=img(path)
  })
}
function hsv(r:number,g:number,b:number){
  const max=Math.max(r,g,b),min=Math.min(r,g,b),d=max-min
  const h=d===0?0:max===r?((g-b)/d+6)%6:max===g?(b-r)/d+2:(r-g)/d+4
  return [h*60,max?d/max:0,max/255]
}
function rgb(h:number,s:number,v:number){
  const k=(n:number)=>(n+h/60)%6
  const f=(n:number)=>Math.round(255*(v-v*s*Math.max(0,Math.min(k(n),4-k(n),1))))
  return [f(5),f(3),f(1)]
}
function color(hex:string){const n=parseInt(hex.replace('#','').slice(0,6),16);return [(n>>16)&255,(n>>8)&255,n&255]}
function spriteFor(look:Look,pose:Pose){
  const [r,,b]=color(look.hair)
  const [sr,sg,sb]=color(look.skin)
  const light=sr+sg+sb>500
  const warm=r>b*1.35 && r>120
  let i=0, extra=false
  if(look.style==='cap'){i=light?2:1}
  else if(look.style==='bun'){extra=true;i=0}
  else if(look.style==='curly'){extra=true;i=1}
  else if(look.style==='short'){extra=true;i=light?2:3}
  else{i=warm?0:3}
  // Matching challenge poses keep each hairstyle recognizable during the close-up.
  if(pose==='emote')return {file:extra?'athletes-extra-emote.webp':'athletes-emote.webp',col:i,row:0,rows:1}
  return {file:extra?'athletes-extra.webp':'athletes.webp',col:i,row:pose==='idle'?0:1,rows:2}
}
export function WorldAvatar(p:{look:Look;size:number;pose:Pose;label?:string;portrait?:boolean}){
  const ref=useRef<HTMLCanvasElement>(null)
  const s=spriteFor(p.look,p.pose)
  useEffect(()=>{
    const cv=ref.current
    if(!cv||p.look.photo)return
    let cancelled=false
    sheet(s.file).then(image=>{
      if(cancelled)return
      const ctx=cv.getContext('2d',{willReadFrequently:true})
      if(!ctx)return
      const sw=image.naturalWidth/4,sh=image.naturalHeight/s.rows
      const w=Math.round(sw),h=Math.round(sh)
      cv.width=w;cv.height=h
      ctx.clearRect(0,0,w,h)
      ctx.drawImage(image,sw*s.col,sh*s.row,sw,sh,0,0,w,h)
      const target=color(p.look.shirt),[hue,sat]=hsv(target[0],target[1],target[2])
      if(!(hue>=190&&hue<=235)){
        const frame=ctx.getImageData(0,0,w,h),d=frame.data
        for(let i=0;i<d.length;i+=4){
          if(d[i+3]<8)continue
          const [h0,s0,v0]=hsv(d[i],d[i+1],d[i+2])
          if(h0>190 && h0<238 && s0>.20 && v0>.44){
            const blend=Math.min(1,(s0-.20)*8)
            const c=rgb((hue+(h0-215)*.23+360)%360,Math.min(.97,s0*.76+sat*.24),Math.min(1,v0*1.05))
            d[i]=d[i]*(1-blend)+c[0]*blend;d[i+1]=d[i+1]*(1-blend)+c[1]*blend;d[i+2]=d[i+2]*(1-blend)+c[2]*blend
          }
        }
        ctx.putImageData(frame,0,0)
      }
    }).catch(()=>{})
    return()=>{cancelled=true}
  },[s.file,s.col,s.row,s.rows,p.look.shirt,p.look.photo])
  if(p.look.photo)return <Avatar look={p.look} size={p.size} label={p.label} bg="#191440"/>
  return <div role="img" aria-label={p.label||'Player'} class={'world-athlete'+(p.portrait?' portrait':'')+(s.rows===1?' emote':'')} style={{width:p.size, '--team':p.look.shirt} as any}>
    <canvas ref={ref} aria-hidden="true"/>
  </div>
}
// Use the atmospheric illustration from the approved design, with a slow orbital
// drift rather than sacrificing its artwork to a flat map texture.
export function WorldGlobe(){
  return <div class="world-globe" aria-hidden="true"><img src={img('planet-earth.webp')} alt="" draggable={false}/></div>
}
export function WorldCourt(){
  useEffect(()=>{void sheet("athletes-emote.webp").catch(()=>{});void sheet("athletes-extra-emote.webp").catch(()=>{})},[])
  return <img class="world-court-art" src={img('arena-art.webp')} alt="" draggable={false} aria-hidden="true"/>
}
export function WorldVersus(p:{blue:Duo;red:Duo;nameL:string;nameR:string;format:string;rule:string;serves:string;friendly:string;formatWord:string;tapLabel:string;play:()=>void}){
  const fighter=(look:Look,name:string,i:number)=><div class={'world-vs-combatant f'+i} key={i}>
    <div class="world-vs-gesture"><WorldAvatar look={look} size={480} pose="emote" label={name||'Player'}/></div>
  </div>
  return <div class="pop world-versus">
    <Bg/>
    <div class="world-faceoff">
      <div class="world-vs-wash" aria-hidden="true"/>
      <div class="world-vs-flash" aria-hidden="true"/>
      <div class="world-vs-title it">{p.friendly}</div>
      <div class="world-vs-camera">
        <div class="world-vs-side blue">
          {fighter(p.blue.partnerLook,p.blue.partner,1)}
          {fighter(p.blue.leadLook,p.blue.lead,0)}
        </div>
        <div class="world-vs-side red">
          {fighter(p.red.partnerLook,p.red.partner,2)}
          {fighter(p.red.leadLook,p.red.lead,3)}
        </div>
      </div>
      <div class="world-vs-impact it" aria-hidden="true">VS</div>
      <div class="world-vs-teamnames it"><span>{p.nameL}</span><span>{p.nameR}</span></div>
      <div class="world-vs-reveal">
        <div class="world-vs-format"><small class="it">{p.formatWord}</small><strong class="it">{p.format}</strong><span class="it">{p.rule}</span></div>
        <button class="world-play world-action it" onClick={p.play}>{p.tapLabel} <span aria-hidden="true">▶</span></button>
      </div>
    </div>
  </div>
}
