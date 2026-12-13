import { render } from 'preact'
import { useEffect, useState } from 'preact/hooks'
import { registerSW } from 'virtual:pwa-register'
import { App } from './app'
import { inApp, installNative } from './native'
import './styles.css'
import './pop.css'

// Auto-update: a new version downloads in the background. It switches over at once on the home screen, and waits
// (with a banner) while the intro or a match is on screen so the scoreboard never reloads mid-rally.
// Inside the Android app the files ship with the app, so there is no service worker and nothing to update.
installNative()
let applyUpdate: () => void = () => {}
let notify: (ready: boolean) => void = () => {}
const update = inApp ? async () => {} : registerSW({
  onNeedRefresh() {
    // The reload that switches versions skips the intro, so it never plays twice.
    applyUpdate = () => { sessionStorage.setItem('pp.skipIntro', '1'); void update(true) }
    // Never reload during the intro or a match: show the banner on the home screen instead.
    if (!document.querySelector('.board, .intro, .press-start')) applyUpdate()
    else notify(true)
  },
  onRegisteredSW(_url, reg) {
    // Check for a new version every 30 minutes and whenever the app comes back to the front.
    if (!reg) return
    setInterval(() => void reg.update(), 30 * 60_000)
    document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible') void reg.update() })
  },
})

function Root() {
  const [ready, setReady] = useState(false)
  useEffect(() => { notify = setReady }, [])
  return <App onUpdate={{ ready, apply: () => applyUpdate() }} />
}

render(<Root />, document.getElementById('app')!)
