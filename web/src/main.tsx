import { render } from 'preact'
import { useEffect, useState } from 'preact/hooks'
import { registerSW } from 'virtual:pwa-register'
import { App } from './app'
import './styles.css'
import './pop.css'

// Auto-update: a new version downloads in the background. It switches over at once on the home screen, and waits
// (with a banner) while a match is on screen so the scoreboard never reloads mid-rally.
let applyUpdate: () => void = () => {}
let notify: (ready: boolean) => void = () => {}
const update = registerSW({
  onNeedRefresh() {
    applyUpdate = () => void update(true)
    if (!document.querySelector('.board')) applyUpdate()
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
