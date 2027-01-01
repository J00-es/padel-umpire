import './native-ios'
import { storePresentationMode, webPresentationAvailable } from './world'
import { render } from 'preact'
import { useEffect, useState } from 'preact/hooks'
import { registerSW } from 'virtual:pwa-register'
import { App, SharedReport } from './app'
import { readLink } from './insights/share'
import type { Lg } from './i18n'
import { inApp, installNative } from './native'
import './styles.css'
import './pop.css'

// Auto-update: a new version downloads in the background. It switches over at once on the home screen, and waits
// (with a banner) while the intro or a match is on screen so the scoreboard never reloads mid-rally.
// Inside the Android app the files ship with the app, so there is no service worker and nothing to update.
installNative()
if (['#arcade','#beta'].includes(location.hash) && webPresentationAvailable()) {
  storePresentationMode('arcade')
  history.replaceState(null, '', location.pathname + location.search)
}
let applyUpdate: () => void = () => {}
let notify: (ready: boolean) => void = () => {}
const update = inApp ? async () => {} : registerSW({
  onNeedRefresh() {
    // The reload that switches versions skips the intro, so it never plays twice.
    applyUpdate = () => { sessionStorage.setItem('pp.skipIntro', '1'); void update(true) }
    // Never reload during the intro, a match, while filming or making a short: show the banner on the home screen instead.
    if (!document.querySelector('.board, .intro, .press-start, .shorts, .sh-pill')) applyUpdate()
    else notify(true)
  },
  onRegisteredSW(_url, reg) {
    // Check for a new version every 30 minutes and whenever the app comes back to the front.
    if (!reg) return
    setInterval(() => void reg.update(), 30 * 60_000)
    document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible') void reg.update() })
  },
})

/** The viewer's language for a shared report: their own PadelPop setting if they have one, else the browser's. */
function viewerLang(): Lg {
  try { const l = JSON.parse(localStorage.getItem('pp.settings') ?? 'null')?.language; if (l) return l } catch {}
  const n = (navigator.language || 'en').slice(0, 2).toLowerCase()
  return n === 'es' ? 'ES' : n === 'ca' ? 'CA' : 'EN'
}

function Root() {
  const [ready, setReady] = useState(false)
  const [shared, setShared] = useState<any>(location.hash.startsWith('#r=') ? 'loading' : null)
  useEffect(() => { notify = setReady }, [])
  useEffect(() => {
    if (!shared) return
    readLink(location.hash).then(d => setShared(d ?? null)).catch(() => setShared('bad'))
  }, [])
  if (shared === 'loading') return null
  if (shared) return <SharedReport lg={viewerLang()} data={shared} close={() => { history.replaceState(null, '', location.pathname); setShared(null) }} />
  return <App onUpdate={{ ready, apply: () => applyUpdate() }} />
}

render(<Root />, document.getElementById('app')!)
