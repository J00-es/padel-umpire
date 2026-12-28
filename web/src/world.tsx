// Browser-only PadelPop world experience. The native and installed PWA shells keep their existing screens.
import { useEffect } from 'preact/hooks'
import { img } from './kit'
import { prewarmRig } from './world-rig'
export { WorldAvatar } from './world-rig'
export { WorldVersus } from './world-cinematic'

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


// A steady raised-terrain illustration leaves the moving stars and avatar as the focus.
export function WorldGlobe(){
  return <div class="world-globe" aria-hidden="true"><img src={img('planet-earth.webp')} alt="" draggable={false}/></div>
}
export function WorldCourt(){
  useEffect(()=>{void prewarmRig().catch(()=>{})},[])
  return <img class="world-court-art" src={img('arena-art.webp')} alt="" draggable={false} aria-hidden="true"/>
}
