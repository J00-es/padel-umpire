// Browser-only PadelPop world experience. The native and installed PWA shells keep their existing screens.
import { useEffect } from 'preact/hooks'
import { Bg, img, type Look } from './kit'
import { WorldAvatar, prewarmRig } from './world-rig'
export { WorldAvatar } from './world-rig'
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


// Use the atmospheric illustration from the approved design, with a slow orbital
// drift rather than sacrificing its artwork to a flat map texture.
export function WorldGlobe(){
  return <div class="world-globe" aria-hidden="true"><img src={img('planet-earth.webp')} alt="" draggable={false}/></div>
}
export function WorldCourt(){
  useEffect(()=>{void prewarmRig().catch(()=>{})},[])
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
