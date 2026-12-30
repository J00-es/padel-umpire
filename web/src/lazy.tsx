// Screens that most visits never open (training, shorts, the match report, the feed) load as separate files,
// so the scoreboard starts faster. They are fetched in the background soon after start (see preloadAll), so
// opening one later feels the same as before, also offline: the service worker keeps every file.
import { h, type FunctionComponent } from 'preact'
import { useEffect, useState } from 'preact/hooks'

type Lazy<P> = FunctionComponent<P> & { preload: () => Promise<unknown> }
const all: Lazy<any>[] = []

export function lazy<P>(load: () => Promise<FunctionComponent<P>>): Lazy<P> {
  let C: FunctionComponent<P> | null = null
  let p: Promise<unknown> | null = null
  // A failed fetch (offline before the files were cached) is tried again next time.
  const get = () => (p ??= load().then(c => { C = c }, e => { p = null; throw e }))
  const L = ((props: P) => {
    const [, loaded] = useState(0)
    useEffect(() => { if (!C) get().then(() => loaded(1), () => {}) }, [])
    return C ? h(C as any, props as any) : null
  }) as Lazy<P>
  L.preload = get
  all.push(L)
  return L
}

/** Fetch every lazy screen once the app is idle. */
export function preloadAll() {
  const go = () => all.forEach(l => l.preload().catch(() => {}))
  const idle = (window as any).requestIdleCallback as undefined | ((f: () => void, o?: object) => void)
  if (idle) idle(go, { timeout: 4000 }); else setTimeout(go, 1500)
}
