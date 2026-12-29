// Live score sharing over the internet. The scoring phone sends its score to the relay (web/api/live.ts) and gets a
// short code, a link and a QR code. Anyone with the link sees the score live, can tap to score when the scoring phone
// allows it (the scoring phone applies those taps, so its umpire still calls every point), and can turn on push alerts,
// which an iPhone also shows on its paired Apple Watch. No accounts: the code expires a few hours after the last point.

import { haptics } from './haptics'
import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import qrcode from 'qrcode-generator'
import { T, type Lg } from './i18n'
import { inApp } from './native'
import { Bg, C, Chip, Header, Switch, VoltButton } from './kit'

type S = Record<string, any>
export type Snap = Record<string, any>
const tr = (l: Lg, en: string, es: string) => T(l, en, es)

/** The live site. Inside the Android app the page itself comes from the app, so the relay is reached here. */
const SITE = 'https://gopadelpop.vercel.app'
const API = (inApp || !/^https?:$/.test(location.protocol) ? SITE : '') + '/api/live'
export const liveLink = (code: string) => `${inApp ? SITE : location.origin}/live/${code}`
/** A match code typed or opened from a link: five letters and digits. */
export const CODE_RE = /^[A-HJKMNP-Z2-9]{5}$/
export const codeFromPath = (path = location.pathname): string | null => {
  const m = path.match(/\/live\/([A-Za-z0-9]{5})\/?$/)
  const c = m?.[1].toUpperCase()
  return c && CODE_RE.test(c) ? c : null
}

class RelayError extends Error { constructor(public status: number, public kind: string) { super(kind) } }
async function call(body?: object): Promise<any> {
  const r = await fetch(body ? API : API + '?op=key', body ? { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) } : undefined)
  const j = await r.json().catch(() => ({}))
  if (!r.ok) throw new RelayError(r.status, j.error ?? 'relay')
  return j
}

// ---------- The scoring phone ----------

export type Share = { code: string; hostKey: string; ctl: boolean }
const KEY = 'pp.live'
export const shareStore = {
  get(): Share | null { try { return JSON.parse(localStorage.getItem(KEY) ?? 'null') } catch { return null } },
  set(s: Share | null) { if (s) localStorage.setItem(KEY, JSON.stringify(s)); else localStorage.removeItem(KEY) },
}

export async function startShare(): Promise<Share> {
  const r = await call({ op: 'open' })
  const s: Share = { code: r.code, hostKey: r.hostKey, ctl: true }
  shareStore.set(s)
  return s
}
export async function stopShare(s: Share) {
  shareStore.set(null)
  await call({ op: 'close', code: s.code, hostKey: s.hostKey }).catch(() => {})
}

/**
 * While sharing: sends the score whenever it changes, and asks for taps from other phones every 2 seconds while
 * they may score (every 30 seconds otherwise, which keeps the code alive). Each tap carries the rally count its phone
 * saw, so two phones tapping the same point score it once.
 */
export function useHostRelay(share: Share | null, snap: Snap, onCmd: (cmd: string) => void, onGone: () => void): number {
  const [watchers, setWatchers] = useState(0)
  const snapRef = useRef(snap); snapRef.current = snap
  const cmdRef = useRef(onCmd); cmdRef.current = onCmd
  const goneRef = useRef(onGone); goneRef.current = onGone
  const sent = useRef('')
  const busy = useRef(false)
  const again = useRef(false)
  const tick = useRef<() => void>(() => {})
  tick.current = async () => {
    if (!share) return
    if (busy.current) { again.current = true; return }
    busy.current = true
    const json = JSON.stringify(snapRef.current)
    const fresh = json !== sent.current
    try {
      const r = await call({ op: 'host', code: share.code, hostKey: share.hostKey, ctl: share.ctl, s: fresh ? snapRef.current : null })
      if (fresh) sent.current = json
      setWatchers(r.watchers ?? 0)
      for (const c of r.cmds ?? []) cmdRef.current(String(c))
    } catch (e) {
      if (e instanceof RelayError && e.status === 410) { goneRef.current(); return }
      // Offline for a moment: the next round tries again.
    } finally {
      busy.current = false
    }
    if (again.current) { again.current = false; void tick.current() }
  }
  const json = JSON.stringify(snap)
  useEffect(() => { sent.current = '' }, [share?.code])
  useEffect(() => { if (share && json !== sent.current) void tick.current() }, [json, share?.code, share?.ctl])
  useEffect(() => {
    if (!share) return
    const t = setInterval(() => void tick.current(), share.ctl ? 2000 : 30000)
    const vis = () => { if (document.visibilityState === 'visible') void tick.current() }
    document.addEventListener('visibilitychange', vis)
    return () => { clearInterval(t); document.removeEventListener('visibilitychange', vis) }
  }, [share?.code, share?.ctl])
  return share ? watchers : 0
}

/** The QR code of a link, as an SVG drawn from the code's own squares. */
function Qr(p: { text: string; size: number }) {
  const path = useMemo(() => {
    const q = qrcode(0, 'M'); q.addData(p.text); q.make()
    const n = q.getModuleCount()
    let d = ''
    for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) if (q.isDark(y, x)) d += `M${x + 2} ${y + 2}h1v1h-1z`
    return { d, n: n + 4 }
  }, [p.text])
  return (
    <svg class="live-qr" width={p.size} height={p.size} viewBox={`0 0 ${path.n} ${path.n}`} role="img" aria-label="QR code" shape-rendering="crispEdges">
      <rect width={path.n} height={path.n} fill="#fff" /><path d={path.d} fill="#0B0A16" />
    </svg>
  )
}

/** Settings → Live score: start or stop sharing, the code, QR and link, and whether others may score. */
export function ShareScreen(p: { s: S; share: Share | null; setShare: (s: Share | null) => void; watchers: number; back: () => void; say: (m: string) => void }) {
  const l: Lg = p.s.language ?? 'EN'
  const [busy, setBusy] = useState(false)
  const sh = p.share
  const start = async () => {
    setBusy(true)
    try { p.setShare(await startShare()) } catch (e) {
      p.say(e instanceof RelayError && e.kind === 'setup' ? tr(l, 'Live sharing is not switched on for this site yet.', 'Compartir en directo aún no está activado en este sitio.')
        : tr(l, 'No connection to the live score service. Check the internet and try again.', 'Sin conexión con el servicio de marcador en directo. Revisa internet y vuelve a probar.'))
    } finally { setBusy(false) }
  }
  const link = sh ? liveLink(sh.code) : ''
  const send = async () => {
    const text = tr(l, `Follow our padel match live: ${link}`, `Sigue nuestro partido de pádel en directo: ${link}`)
    try {
      if (navigator.share) { await navigator.share({ title: 'PadelPop', text, url: link }); return }
      await navigator.clipboard.writeText(link)
      p.say(tr(l, 'Link copied.', 'Enlace copiado.'))
    } catch { /* closed the share sheet */ }
  }
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <div class="cards">
          <Header title={tr(l, 'LIVE SCORE', 'MARCADOR EN DIRECTO')} back={p.back} />
          {!sh ? (
            <div class="pcard">
              <p>{tr(l, 'Friends follow this match on their phones from a link or QR code, tap to score, and get alerts on an iPhone and Apple Watch. It uses the internet while it is on. No accounts, and the link stops working a few hours after the last point.',
                'Tus amigos siguen este partido en su móvil con un enlace o un código QR, pueden apuntar puntos y recibir avisos en el iPhone y el Apple Watch. Usa internet mientras está activo. Sin cuentas, y el enlace deja de funcionar unas horas después del último punto.')}</p>
              <VoltButton title={busy ? '…' : tr(l, 'START SHARING', 'EMPEZAR A COMPARTIR')} height={62} onClick={() => { if (!busy) void start() }} />
            </div>
          ) : (
            <>
              <div class="pcard live-share">
                <Qr text={link} size={200} />
                <div class="live-code it" aria-label={tr(l, 'Match code', 'Código del partido')}>{sh.code}</div>
                <p class="live-link">{link.replace(/^https:\/\//, '')}</p>
                <div class="chips center">
                  <Chip label={tr(l, 'SEND LINK', 'ENVIAR ENLACE')} on onClick={() => void send()} />
                </div>
                <p>{tr(l, 'Open the camera on the other phone and point it at the code, or type the code under Follow a match in PadelPop.',
                  'Abre la cámara del otro móvil y apunta al código, o escribe el código en Seguir un partido de PadelPop.')}</p>
              </div>
              <div class="pcard">
                <div class="row"><p style={{ flex: 1 }}><b>{tr(l, 'Others can score', 'Otros pueden apuntar')}</b><br />{tr(l, 'Their taps score here, and the umpire calls them.', 'Sus toques apuntan aquí y el árbitro los canta.')}</p>
                  <Switch on={sh.ctl} label={tr(l, 'Others can score', 'Otros pueden apuntar')} set={x => p.setShare({ ...sh, ctl: x })} /></div>
                <p>{p.watchers === 1 ? tr(l, '1 phone gets alerts.', '1 móvil recibe avisos.') : tr(l, `${p.watchers} phones get alerts.`, `${p.watchers} móviles reciben avisos.`)}</p>
                <p>{tr(l, 'Keep PadelPop open on this phone: other phones only see the score while it is on screen.', 'Deja PadelPop abierto en este móvil: los demás solo ven el marcador mientras está en pantalla.')}</p>
              </div>
              <button class="slant quit it" onClick={() => { const old = sh; p.setShare(null); void stopShare(old) }}>
                <span>{tr(l, 'STOP SHARING', 'DEJAR DE COMPARTIR')}</span><small>{tr(l, 'THE LINK STOPS WORKING', 'EL ENLACE DEJA DE FUNCIONAR')}</small>
              </button>
            </>
          )}
        </div>
      </div>
    </div>
  )
}

/** Home → Follow a match: type the code from the scoring phone. */
export function FollowButton(p: { s: S; open: (code: string) => void }) {
  const l: Lg = p.s.language ?? 'EN'
  const [show, setShow] = useState(false)
  const [code, setCode] = useState('')
  const ok = CODE_RE.test(code)
  const icon = <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" aria-hidden="true"><circle cx="12" cy="12" r="2.5" fill="currentColor" /><path d="M7.8 7.8a6 6 0 0 0 0 8.4M16.2 7.8a6 6 0 0 1 0 8.4M4.9 4.9a10 10 0 0 0 0 14.2M19.1 4.9a10 10 0 0 1 0 14.2" /></svg>
  return (
    <>
      <button class="install-btn it" onClick={() => setShow(true)}>{icon}{tr(l, 'FOLLOW A MATCH', 'SEGUIR UN PARTIDO')}</button>
      {show && (
        <div class="dim" onClick={e => e.target === e.currentTarget && setShow(false)}>
          <div class="dlg ok" role="dialog" aria-modal="true">
            <h2 class="it">{tr(l, 'FOLLOW A MATCH', 'SEGUIR UN PARTIDO')}</h2>
            <p>{tr(l, 'Type the code shown on the scoring phone under Settings, Live score.', 'Escribe el código que sale en el móvil que apunta, en Ajustes, Marcador en directo.')}</p>
            <input class="name-in it live-in" value={code} maxLength={5} autocomplete="off" autocapitalize="characters" spellcheck={false} placeholder="ABC23"
              aria-label={tr(l, 'Match code', 'Código del partido')}
              onInput={e => setCode((e.currentTarget as HTMLInputElement).value.toUpperCase().replace(/[^A-Z0-9]/g, ''))}
              onKeyDown={e => { if (e.key === 'Enter' && ok) { setShow(false); p.open(code) } }} />
            <div class="btns">
              <button class="later it" onClick={() => setShow(false)}>{tr(l, 'NOT NOW', 'AHORA NO')}</button>
              <button class="keep it" disabled={!ok} style={{ opacity: ok ? 1 : 0.5 }} onClick={() => { setShow(false); p.open(code) }}>{tr(l, 'FOLLOW', 'SEGUIR')}</button>
            </div>
          </div>
        </div>
      )}
    </>
  )
}

// ---------- Other phones ----------

type Level = 'sets' | 'games' | 'points'
const ua = navigator.userAgent
const apple = /iphone|ipad|ipod/i.test(ua) || (/macintosh/i.test(ua) && navigator.maxTouchPoints > 1)
const standalone = () => matchMedia('(display-mode: standalone)').matches || (navigator as any).standalone === true
const pushReady = () => 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window && !inApp

function keyBytes(b64: string) {
  const s = atob(b64.replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - b64.length % 4) % 4))
  return Uint8Array.from(s, c => c.charCodeAt(0))
}

/** Alerts for one match on this phone: off, or on at a level. */
function useAlerts(code: string, lang: Lg) {
  const k = 'pp.alerts.' + code
  const [level, setLevel] = useState<Level | null>(() => (localStorage.getItem(k) as Level) || null)
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState('')
  const on = async (lv: Level) => {
    setBusy(true); setErr('')
    try {
      if (await Notification.requestPermission() !== 'granted') { setErr('denied'); return }
      const reg = await navigator.serviceWorker.ready
      let sub = await reg.pushManager.getSubscription()
      if (!sub) {
        const { key } = await call()
        sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: keyBytes(key) })
      }
      await call({ op: 'sub', code, sub: sub.toJSON(), lang: lang.toLowerCase(), level: lv })
      localStorage.setItem(k, lv); setLevel(lv)
    } catch (e) {
      setErr(e instanceof RelayError && e.status === 404 ? 'gone' : 'fail')
    } finally { setBusy(false) }
  }
  const off = async () => {
    setBusy(true)
    try {
      const sub = await (await navigator.serviceWorker.ready).pushManager.getSubscription()
      if (sub) await call({ op: 'unsub', code, endpoint: sub.endpoint })
    } catch { /* gone already */ }
    localStorage.removeItem(k); setLevel(null); setBusy(false)
  }
  return { level, busy, err, on, off }
}

/** The viewer's language: their PadelPop setting if they have used the app here, else the phone's language. */
export function viewerLang(s: S): Lg {
  if (localStorage.getItem('pp.settings')) return s.language ?? 'EN'
  const n = (navigator.language || 'en').slice(0, 2).toLowerCase()
  return n === 'es' ? 'ES' : n === 'ca' ? 'CA' : 'EN'
}

/** The live score of someone else's match, from a link, a QR code or a typed code. */
export function LiveView(p: { s: S; code: string; back: () => void }) {
  const l = viewerLang(p.s)
  const [data, setData] = useState<{ s: Snap | null; ctl: boolean } | null>(null)
  const [gone, setGone] = useState(false)
  const [offline, setOffline] = useState(false)
  const [sent, setSent] = useState<number | null>(null)
  /** What became of the last tap: on its way, slow, counted, or never answered. */
  const [sync, setSync] = useState<'' | 'sending' | 'late' | 'ok' | 'lost'>('')
  const alerts = useAlerts(p.code, l)
  useEffect(() => {
    let live = true, t = 0
    const load = async () => {
      if (document.visibilityState !== 'visible') { t = window.setTimeout(load, 1500); return }
      try {
        const r = await fetch(`${API}?code=${p.code}`)
        if (r.status === 404) { if (live) setGone(true); return }
        const j = await r.json()
        if (live && r.ok) { setData({ s: j.s, ctl: !!j.ctl }); setGone(false); setOffline(false) }
      } catch { if (live) setOffline(true) }
      if (live) t = window.setTimeout(load, 1500)
    }
    void load()
    return () => { live = false; clearTimeout(t) }
  }, [p.code])
  const v = data?.s
  // A tap waits for the scoring phone to take it (the rally count moves on), or gives up after a few seconds.
  useEffect(() => { if (sent != null && v && v.rallies !== sent) { setSent(null); setSync('ok'); haptics.point() } }, [v?.rallies])
  useEffect(() => { 
    if (sent == null) return
    const slow = setTimeout(() => setSync('late'), 5000)
    const t = setTimeout(() => { setSent(null); setSync('lost'); haptics.failed() }, 10000)
    return () => { clearTimeout(slow); clearTimeout(t) }
  }, [sent])
  useEffect(() => { if (sync !== 'ok') return; const t = setTimeout(() => setSync(''), 3000); return () => clearTimeout(t) }, [sync])
  const tap = (cmd: 'point:us' | 'point:them' | 'undo') => {
    if (!v || sent != null) return
    setSent(v.rallies); setSync('sending')
    haptics.sent()
    void call({ op: 'tap', code: p.code, cmd: `${cmd}:${v.rallies}` }).catch(() => { setSent(null); setSync('lost'); haptics.failed() })
  }
  const canScore = !!data?.ctl && !!v && !v.winner && !v.askServe

  const row = (t: 'A' | 'B') => {
    const name = t === 'A' ? v!.nameA : v!.nameB
    const serving = v!.server === (t === 'A' ? 'us' : 'them')
    return (
      <div class={`live-row ${t === 'A' ? 'blue' : 'red'} ${v!.winner === (t === 'A' ? 'us' : 'them') ? 'won' : ''}`}>
        <span class="live-name it">{serving && <i class="live-ball" aria-label={tr(l, 'Serving', 'Saca')} />}{name}</span>
        <span class="live-n it" aria-label={tr(l, 'Sets', 'Sets')}>{t === 'A' ? v!.setsA : v!.setsB}</span>
        <span class="live-n it" aria-label={tr(l, 'Games', 'Juegos')}>{t === 'A' ? v!.gamesA : v!.gamesB}</span>
        <span class="live-p it" aria-label={tr(l, 'Points', 'Puntos')}>{v!.winner ? '' : t === 'A' ? v!.pointsA : v!.pointsB}</span>
      </div>
    )
  }

  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <div class="cards">
          <Header title={tr(l, 'LIVE SCORE', 'MARCADOR EN DIRECTO')} back={p.back}><span class="ptag it">{p.code}</span></Header>
          {gone ? (
            <div class="pcard"><p>{tr(l, 'This match is not being shared any more. Ask for a new code.', 'Este partido ya no se comparte. Pide un código nuevo.')}</p></div>
          ) : !data ? (
            <div class="pcard"><p>{offline ? tr(l, 'No connection. Trying again…', 'Sin conexión. Reintentando…') : tr(l, 'Loading the score…', 'Cargando el marcador…')}</p></div>
          ) : !v ? (
            <div class="pcard"><p>{tr(l, 'The match has not started yet. The score shows here at the first point.', 'El partido aún no ha empezado. El marcador sale aquí con el primer punto.')}</p></div>
          ) : (
            <>
              <div class="pcard live-board" aria-live="polite">
                <div class="live-head it"><span>{v.winner ? tr(l, 'MATCH OVER', 'FIN DEL PARTIDO') : tr(l, `SET ${v.setNumber}`, `SET ${v.setNumber}`)}</span>{v.badge && <b>{v.badge}</b>}</div>
                {row('A')}{row('B')}
                {v.sets && <p class="live-sets">{tr(l, 'Sets: ', 'Sets: ')}{v.sets}</p>}
                {v.askServe && !v.winner && <p>{tr(l, 'Waiting for the first serve.', 'Esperando el primer saque.')}</p>}
                {offline && <p>{tr(l, 'No connection. Trying again…', 'Sin conexión. Reintentando…')}</p>}
              </div>
              {canScore && (
                <div class="pcard">
                  <div class="live-taps">
                    <button class="live-tap blue it" disabled={sent != null} onClick={() => tap('point:us')}><small>{tr(l, 'POINT', 'PUNTO')}</small>{v.nameA}</button>
                    <button class="live-tap red it" disabled={sent != null} onClick={() => tap('point:them')}><small>{tr(l, 'POINT', 'PUNTO')}</small>{v.nameB}</button>
                  </div>
                  <div class="chips center"><Chip label={tr(l, 'UNDO', 'DESHACER')} on={false} onClick={() => tap('undo')} /></div>
                  <p class={`live-sync ${sync}`} role="status" data-test="liveSync">{sync === 'sending' ? tr(l, 'Sent. Waiting for the scoring phone…', 'Enviado. Esperando al móvil que apunta…')
                    : sync === 'late' ? tr(l, 'Delayed. Still waiting for the scoring phone…', 'Con retraso. Seguimos esperando al móvil que apunta…')
                    : sync === 'ok' ? tr(l, '✓ Synced: the scoring phone has it.', '✓ Sincronizado: el móvil que apunta ya lo tiene.')
                    : sync === 'lost' ? tr(l, 'Not synced: the scoring phone has not answered. Check the score before you tap again.', 'Sin sincronizar: el móvil que apunta no ha respondido. Comprueba el marcador antes de volver a tocar.') : ''}</p>
                </div>
              )}
            </>
          )}
          {!gone && <AlertsCard l={l} code={p.code} alerts={alerts} />}
        </div>
      </div>
    </div>
  )
}

function AlertsCard(p: { l: Lg; code: string; alerts: ReturnType<typeof useAlerts> }) {
  const { l, alerts: a } = p
  const levels: [Level, string][] = [['sets', tr(l, 'SETS', 'SETS')], ['games', tr(l, 'GAMES', 'JUEGOS')], ['points', tr(l, 'EVERY POINT', 'CADA PUNTO')]]
  let body
  if (apple && !standalone()) {
    body = <p>{tr(l, `To get alerts on this iPhone and its Apple Watch: tap Share, then “Add to Home Screen”. Open PadelPop from the home screen, tap Follow a match and type ${p.code}.`,
      `Para recibir avisos en este iPhone y su Apple Watch: toca Compartir y luego “Añadir a pantalla de inicio”. Abre PadelPop desde la pantalla de inicio, toca Seguir un partido y escribe ${p.code}.`)}</p>
  } else if (!pushReady()) {
    body = <p>{tr(l, 'This browser cannot show alerts. The score above still updates by itself.', 'Este navegador no puede mostrar avisos. El marcador de arriba se actualiza solo.')}</p>
  } else {
    body = (
      <>
        <p>{tr(l, 'A notification for each set, game or point. On an iPhone they show on the paired Apple Watch too.', 'Un aviso por cada set, juego o punto. En un iPhone también salen en el Apple Watch emparejado.')}</p>
        <div class="chips">
          {levels.map(([lv, label]) => <Chip label={a.busy ? '…' : label} on={a.level === lv} onClick={() => { if (!a.busy) void (a.level === lv ? a.off() : a.on(lv)) }} />)}
        </div>
        {a.level && <p>{tr(l, 'Tap the lit button again to turn alerts off.', 'Toca otra vez el botón encendido para quitar los avisos.')}</p>}
        {a.err === 'denied' && <p style={{ color: C.red }}>{tr(l, 'Notifications are blocked. Allow them for PadelPop in Settings, Notifications.', 'Las notificaciones están bloqueadas. Actívalas para PadelPop en Ajustes, Notificaciones.')}</p>}
        {a.err === 'fail' && <p style={{ color: C.red }}>{tr(l, 'Alerts could not be turned on. Try again.', 'No se pudieron activar los avisos. Vuelve a probar.')}</p>}
        {a.err === 'gone' && <p style={{ color: C.red }}>{tr(l, 'This match is not being shared any more. Ask for a new code.', 'Este partido ya no se comparte. Pide un código nuevo.')}</p>}
      </>
    )
  }
  return (
    <div class="pcard">
      <div class="row"><h2 class="it" style={{ fontSize: 18 }}>{tr(l, 'ALERTS · APPLE WATCH', 'AVISOS · APPLE WATCH')}</h2></div>
      {body}
    </div>
  )
}
