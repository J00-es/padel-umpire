// Browser-only PadelPop world experience. The native and installed PWA shells keep their existing screens.
import { useEffect } from 'preact/hooks'
import { img } from './kit'
import { prewarmRig } from './world-rig'
export { WorldAvatar } from './world-rig'
export { WorldVersus } from './world-cinematic'

export const webPresentationAvailable = () => !((window as any).PadelNative)
  && !(window as any).Capacitor?.isNativePlatform?.()
  && !/PadelPopApp/i.test(navigator.userAgent)
  && !matchMedia('(display-mode: standalone)').matches
  && !(navigator as any).standalone

// A persisted visual preference only. Match state, controls and saved scores are untouched.
export type PresentationMode = 'classic' | 'arcade' | 'beta'
const MODE_KEY = 'pp.presentationMode'
let sessionMode: PresentationMode | undefined
export function presentationMode(): PresentationMode {
  if (!webPresentationAvailable()) return 'classic'
  if (sessionMode) return sessionMode
  try {
    const saved = localStorage.getItem(MODE_KEY)
    return saved === 'classic' || saved === 'beta' ? saved : 'arcade'
  } catch { return 'arcade' }
}
export function storePresentationMode(mode: PresentationMode) {
  try { localStorage.setItem(MODE_KEY, mode); sessionMode = undefined }
  catch { sessionMode = mode }
}
export const worldEnabled = () => presentationMode() !== 'classic'

// Keep the original PadelPop wordmark, with a tighter web-only P racket mark.
export function WorldLogo() {
  return <div class="world-logo">
    <img class="world-logo-mark" src={import.meta.env.BASE_URL + 'icons/brand-a.png'} alt="" />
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

