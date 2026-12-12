import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import { WebMatch, WebHistory } from '@engine'
import { announcer, voiceFolder, type Seg } from './audio'
import { Listener, speechSupported } from './listen'
import { store } from './store'
import * as google from './google'

type Screen = 'home' | 'setup' | 'score' | 'history' | 'report' | 'settings' | 'help'
type Theme = 'midnight' | 'sunlight' | 'clash' | 'arcade'
type View = Record<string, any>
type S = Record<string, any>

const history = WebHistory.getInstance()
const listener = new Listener()

// ---------- Small helpers ----------

function useNow(ms: number) {
  const [, set] = useState(0)
  useEffect(() => { const t = setInterval(() => set(x => x + 1), ms); return () => clearInterval(t) }, [ms])
}

const tr = (s: S, en: string, es: string) => (s.language === 'ES' ? es : en)
const voiceLang = (s: S): 'EN' | 'ES' => s.voiceLanguage ?? s.language ?? 'EN'
const listenLang = (s: S): 'EN' | 'ES' => s.listenLanguage ?? s.language ?? 'EN'

function themeOf(): Theme { return (localStorage.getItem('pp.theme') as Theme) || 'midnight' }

// ---------- The app ----------

export function App(props: { onUpdate: { ready: boolean; apply: () => void } }) {
  const match = useMemo(() => new WebMatch(store.active(), store.settings(), Date.now()), [])
  const [settings, setSettings] = useState<S>(() => JSON.parse(match.settingsJson()))
  const [view, setView] = useState<View>(() => JSON.parse(match.view()))
  const [screen, setScreen] = useState<Screen>(() => (store.active() && JSON.parse(match.view()).rallies > 0 ? 'home' : 'home'))
  const [reportId, setReportId] = useState<string | null>(null)
  const [mic, setMic] = useState<'off' | 'listening' | 'paused' | 'error'>('off')
  const [micNote, setMicNote] = useState('')
  const [theme, setThemeState] = useState<Theme>(themeOf)
  const [toast, setToast] = useState('')
  const sRef = useRef(settings); sRef.current = settings

  const setTheme = (t: Theme) => { localStorage.setItem('pp.theme', t); setThemeState(t) }

  /** Runs whatever the engine asked for: speak, save, archive, settings. */
  function flush() {
    const fx = JSON.parse(match.takeEffects())
    if (fx.settings) { store.saveSettings(JSON.stringify(fx.settings)); setSettings(fx.settings) }
    const s = fx.settings ?? sRef.current
    if (fx.active) store.saveActive(JSON.stringify(fx.active))
    if (fx.archive?.length) {
      store.archive(fx.archive)
      if (fx.archive.some((r: any) => r.quit || r.endedAt)) void google.autoBackup()
    }
    if (fx.volume) announcer.loudness = Math.min(400, Math.max(25, announcer.loudness + fx.volume * 25))
    if (fx.stopListening) listener.stop()
    if (s.voice !== 'off') for (const segs of fx.speak as Seg[][]) void announcer.say(segs, s.voice, voiceLang(s))
    setView(JSON.parse(match.view()))
  }

  const now = () => Date.now()
  const act = {
    tap: (team: 'US' | 'THEM') => { announcer.unlock(); match.tap(team, now()); flush(); navigator.vibrate?.(30) },
    undo: () => { announcer.unlock(); match.undo(now()); flush() },
    read: () => { announcer.unlock(); match.readScore(now()); flush() },
    newMatch: () => { announcer.unlock(); match.newMatch(now()); flush() },
    quit: () => { match.quitMatch(now()); flush() },
    server: (t: 'US' | 'THEM') => { match.setServer(t, now()); flush() },
    oneMoreSet: () => { match.oneMoreSet(now()); flush() },
    settings: (patch: S) => {
      const n = { ...sRef.current, ...patch }
      store.saveSettings(JSON.stringify(n))
      match.applySettings(JSON.stringify(n), now())
      setSettings(JSON.parse(match.settingsJson()))
      flush()
    },
  }

  // Voice commands.
  useEffect(() => {
    listener.onResult = (alts, id) => {
      // Never score from our own announcements: the mic is paused while the umpire speaks, and anything that still
      // arrives while speaking is dropped.
      if (announcer.speaking) return
      match.onSpeech(alts, id, Date.now())
      flush()
    }
    listener.onState = (st, detail) => {
      setMic(st)
      setMicNote(detail === 'blocked' ? 'Microphone blocked. Allow it in the browser settings.' : detail === 'unsupported' ? 'This browser has no speech recognition. Try Chrome or Safari.' : '')
    }
    announcer.onSpeaking = on => listener.pause(on)
  }, [])
  useEffect(() => { listener.setLang(listenLang(settings) === 'ES' ? 'es-ES' : 'en-GB') }, [settings.language, settings.listenLanguage])
  useEffect(() => { announcer.loudness = settings.umpireLoudness ?? 150 }, [settings.umpireLoudness])

  // Keep the screen awake while scoring.
  useEffect(() => {
    let lock: any
    const want = screen === 'score'
    const get = () => { if (want && document.visibilityState === 'visible') (navigator as any).wakeLock?.request('screen').then((l: any) => (lock = l)).catch(() => {}) }
    get()
    document.addEventListener('visibilitychange', get)
    return () => { document.removeEventListener('visibilitychange', get); lock?.release?.() }
  }, [screen])

  // Back button / swipe: go to the previous screen instead of leaving the app.
  useEffect(() => {
    history_push(screen)
    const onPop = () => setScreen(s => (s === 'report' ? 'history' : s === 'home' ? 'home' : 'home'))
    window.addEventListener('popstate', onPop)
    return () => window.removeEventListener('popstate', onPop)
  }, [screen])

  const say = (m: string) => { setToast(m); setTimeout(() => setToast(''), 3500) }
  const live = view.rallies > 0 && !view.winner
  const toggleMic = () => {
    announcer.unlock()
    if (listener.on) { listener.stop(); act.settings({ voiceEnabled: false }) } else { listener.start(); act.settings({ voiceEnabled: true }) }
  }

  const go = (s: Screen) => setScreen(s)

  return (
    <div class={`app theme-${theme}`}>
      {screen === 'home' && <Home s={settings} live={live} view={view} go={go} newMatch={() => go('setup')} update={props.onUpdate} />}
      {screen === 'setup' && <Setup s={settings} act={act} back={() => go('home')} start={() => { act.newMatch(); go('score') }} />}
      {screen === 'score' && (
        <Score s={settings} v={view} act={act} theme={theme} mic={mic} micNote={micNote} toggleMic={toggleMic}
          setTheme={setTheme} menu={go} />
      )}
      {screen === 'history' && <History s={settings} open={id => { setReportId(id); go('report') }} back={() => go('home')} />}
      {screen === 'report' && reportId && <Report s={settings} id={reportId} back={() => go('history')} />}
      {screen === 'settings' && <Settings s={settings} act={act} theme={theme} setTheme={setTheme} back={() => go(live ? 'score' : 'home')} say={say} />}
      {screen === 'help' && <Help s={settings} back={() => go('home')} />}
      {toast && <div class="toast">{toast}</div>}
    </div>
  )
}

function history_push(screen: string) {
  if (screen !== 'home' && window.history.state?.screen !== screen) window.history.pushState({ screen }, '')
}

// ---------- Home ----------

function Home(p: { s: S; live: boolean; view: View; go: (s: Screen) => void; newMatch: () => void; update: { ready: boolean; apply: () => void } }) {
  const { s, live, view, go } = p
  const [installEvt, setInstallEvt] = useState<any>((window as any).__installPrompt ?? null)
  useEffect(() => {
    const h = (e: any) => { e.preventDefault(); setInstallEvt(e) }
    window.addEventListener('beforeinstallprompt', h)
    return () => window.removeEventListener('beforeinstallprompt', h)
  }, [])
  const standalone = matchMedia('(display-mode: standalone)').matches || (navigator as any).standalone
  const ios = /iphone|ipad|ipod/i.test(navigator.userAgent)
  return (
    <div class="page home">
      <img class="wordmark" src={`${import.meta.env.BASE_URL}icons/wordmark.png`} alt="PadelPop" />
      {p.update.ready && <button class="banner" onClick={p.update.apply}>{tr(s, 'A new version is ready. Tap to update.', 'Hay una versión nueva. Toca para actualizar.')}</button>}
      {live && (
        <button class="big volt" onClick={() => go('score')}>
          <span>{tr(s, 'RESUME MATCH', 'SEGUIR PARTIDO')}</span>
          <small>{view.nameUs} · {view.nameThem} · {view.compact}</small>
        </button>
      )}
      <button class={`big ${live ? '' : 'volt'}`} onClick={p.newMatch}>
        <span>{tr(s, 'NEW MATCH', 'PARTIDO NUEVO')}</span>
        <small>{tr(s, 'Names, rules, who serves', 'Nombres, reglas, quién saca')}</small>
      </button>
      <div class="grid">
        <button class="tile" onClick={() => go('history')}>{tr(s, 'YOUR MATCHES', 'TUS PARTIDOS')}</button>
        <button class="tile" onClick={() => go('settings')}>{tr(s, 'SETTINGS', 'AJUSTES')}</button>
        <button class="tile" onClick={() => go('help')}>{tr(s, 'VOICE COMMANDS', 'COMANDOS DE VOZ')}</button>
      </div>
      {!standalone && (installEvt ? (
        <button class="install" onClick={async () => { installEvt.prompt(); await installEvt.userChoice; setInstallEvt(null) }}>
          {tr(s, 'Install PadelPop on this phone', 'Instalar PadelPop en este móvil')}
        </button>
      ) : ios ? (
        <p class="hint">{tr(s, 'To install: tap Share, then "Add to Home Screen".', 'Para instalar: toca Compartir y luego "Añadir a pantalla de inicio".')}</p>
      ) : null)}
    </div>
  )
}

// ---------- Setup ----------

function Setup(p: { s: S; act: any; back: () => void; start: () => void }) {
  const { s, act } = p
  const [us, setUs] = useState(s.usName === 'Team A' ? '' : s.usName)
  const [them, setThem] = useState(s.themName === 'Team B' ? '' : s.themName)
  const L = s.lineup ?? {}
  const [lineup, setLineup] = useState({ usLeft: L.usLeft ?? '', usRight: L.usRight ?? '', themLeft: L.themLeft ?? '', themRight: L.themRight ?? '' })
  const field = (k: keyof typeof lineup, ph: string) => (
    <input value={lineup[k]} placeholder={ph} maxLength={16} onInput={e => setLineup({ ...lineup, [k]: (e.target as HTMLInputElement).value })} />
  )
  return (
    <div class="page">
      <Header title={tr(s, 'NEW MATCH', 'PARTIDO NUEVO')} back={p.back} />
      <div class="card blue">
        <label>{tr(s, 'BLUE TEAM', 'EQUIPO AZUL')}</label>
        <input value={us} placeholder="Team A" maxLength={20} onInput={e => setUs((e.target as HTMLInputElement).value)} />
        <div class="pair">{field('usLeft', tr(s, 'Left player', 'Jugador izquierda'))}{field('usRight', tr(s, 'Right player', 'Jugador derecha'))}</div>
      </div>
      <div class="card red">
        <label>{tr(s, 'RED TEAM', 'EQUIPO ROJO')}</label>
        <input value={them} placeholder="Team B" maxLength={20} onInput={e => setThem((e.target as HTMLInputElement).value)} />
        <div class="pair">{field('themLeft', tr(s, 'Left player', 'Jugador izquierda'))}{field('themRight', tr(s, 'Right player', 'Jugador derecha'))}</div>
      </div>
      <div class="card">
        <label>{tr(s, 'FORMAT', 'FORMATO')}</label>
        <Chips value={s.setsToWin} set={v => act.settings({ setsToWin: v })}
          options={[[1, tr(s, 'One set', 'Un set')], [2, tr(s, 'Best of 3', 'Al mejor de 3')], [3, tr(s, 'Best of 5', 'Al mejor de 5')]]} />
        <Chips value={s.deuceRule} set={v => act.settings({ deuceRule: v })}
          options={[['ADVANTAGE', tr(s, 'Advantage', 'Ventaja')], ['GOLDEN_POINT', tr(s, 'Golden point', 'Punto de oro')]]} />
        <Toggle on={s.finalSetMatchTiebreak} label={tr(s, 'Super tiebreak instead of a final set', 'Súper tie-break en vez del último set')}
          set={v => act.settings({ finalSetMatchTiebreak: v })} />
        <label>{tr(s, 'SERVES FIRST', 'SACA PRIMERO')}</label>
        <Chips value={s.firstServer} set={v => act.settings({ firstServer: v })}
          options={[['US', tr(s, 'Blue', 'Azul')], ['THEM', tr(s, 'Red', 'Rojo')]]} />
      </div>
      <button class="big volt" onClick={() => {
        act.settings({ usName: us.trim() || 'Team A', themName: them.trim() || 'Team B', lineup })
        p.start()
      }}><span>{tr(s, 'START', 'EMPEZAR')}</span></button>
    </div>
  )
}

// ---------- Scoreboard (the readable layout, four themes) ----------

function Score(p: { s: S; v: View; act: any; theme: Theme; mic: string; micNote: string; toggleMic: () => void; setTheme: (t: Theme) => void; menu: (s: Screen) => void }) {
  const { s, v, act } = p
  const [panel, setPanel] = useState(false)
  const [askQuit, setAskQuit] = useState(false)
  const lastTap = useRef<{ team: string; at: number }>({ team: '', at: 0 })
  const pending = useRef(0)
  const portrait = useOrientation()
  useNow(30_000)

  const team = (t: 'US' | 'THEM') => {
    const name = t === 'US' ? v.nameUs : v.nameThem
    return v.defaultNames ? (t === 'US' ? tr(s, 'BLUE', 'AZULES') : tr(s, 'RED', 'ROJOS')) : String(name).toUpperCase()
  }
  const lineupName = (t: 'US' | 'THEM') => {
    const L = s.lineup ?? {}
    const a = t === 'US' ? [L.usLeft, L.usRight] : [L.themLeft, L.themRight]
    return a.filter(Boolean).length ? a.filter(Boolean).join(' · ').toUpperCase() : team(t)
  }
  const box: 'RIGHT' | 'LEFT' | null = v.box ?? null
  const badge = v.winner ? tr(s, 'MATCH OVER', 'FIN DEL PARTIDO')
    : v.inMatchTiebreak ? tr(s, 'SUPER TIEBREAK', 'SÚPER TIE-BREAK')
    : v.inTiebreak ? 'TIEBREAK'
    : v.isGoldenPoint ? tr(s, 'GOLDEN POINT', 'PUNTO DE ORO')
    : v.isDeuce ? tr(s, 'DEUCE', 'IGUALES')
    : v.advantage ? 'AD ' + team(v.advantage)
    : v.breakPoint ? tr(s, 'BREAK POINT', 'BOLA DE BREAK') : ''

  // Tap a half to score. Like the Android app's default, a tap waits 0.3 s: a second tap in that time means
  // "undo the last point" instead of scoring.
  const onTap = (t: 'US' | 'THEM') => {
    announcer.unlock()
    const n = Date.now()
    if (pending.current && n - lastTap.current.at < 300) {
      clearTimeout(pending.current); pending.current = 0
      lastTap.current = { team: '', at: 0 }
      act.undo()
      return
    }
    lastTap.current = { team: t, at: n }
    pending.current = window.setTimeout(() => { pending.current = 0; act.tap(t) }, 300)
  }

  const half = (t: 'US' | 'THEM') => {
    const serving = !v.winner && v.server === t
    const pts = t === 'US' ? v.pointsUs : v.pointsThem
    return (
      <button class={`half ${t === 'US' ? 'a' : 'b'} ${serving ? 'serving' : ''}`} aria-label={`${lineupName(t)}, ${pts}${serving ? ', serving' : ''}. Tap to score.`} onClick={() => onTap(t)}>
        <i class="stripe" />
        <span class="name">{lineupName(t)}</span>
        <span class="pts">{pts}</span>
        <span class="foot">
          {serving && <span class="pill"><Ball />{(v.serverName ? String(v.serverName).toUpperCase().slice(0, 8) : team(t))} {tr(s, 'SERVES', 'SACA')}</span>}
          {serving && box && <span class="from"><small>{tr(s, 'FROM', 'DESDE')}</small><b>{box === 'RIGHT' ? tr(s, 'RIGHT', 'DERECHA') : tr(s, 'LEFT', 'IZQUIERDA')}</b><Court side={box} /></span>}
        </span>
      </button>
    )
  }

  return (
    <div class={`board ${portrait ? 'tall' : 'wide'}`}>
      {half('US')}
      <div class="strip">
        <span class="set">{tr(s, 'SET', 'SET')} {v.setNumber}</span>
        <span class="label">{tr(s, 'GAMES', 'JUEGOS')}</span>
        <span class="games"><b class="ua">{v.gamesUs}</b><b class="ub">{v.gamesThem}</b></span>
        <span class="label">SETS</span>
        <span class="sets"><b>{v.setsUs}</b><b>{v.setsThem}</b></span>
        {badge && <span class="badge">{badge}</span>}
        <span class="tools">
          <button class={`chip mic ${p.mic}`} onClick={p.toggleMic} aria-label="Microphone">● MIC</button>
          <button class="chip" onClick={() => setPanel(true)} aria-label="Menu">☰</button>
        </span>
      </div>
      {half('THEM')}
      {(v.lastHeard || p.micNote) && <div class={`heard ${v.lastHeardWasCommand ? 'cmd' : ''}`}>{p.micNote || `“${v.lastHeard}”`}</div>}

      {panel && (
        <div class="sheet" onClick={e => e.target === e.currentTarget && setPanel(false)}>
          <div class="sheet-body">
            <div class="row">
              <button class="tile" onClick={() => { act.undo(); setPanel(false) }}>{tr(s, 'UNDO', 'DESHACER')}</button>
              <button class="tile" onClick={() => { act.read(); setPanel(false) }}>{tr(s, 'READ SCORE', 'LEER MARCADOR')}</button>
              <button class="tile" onClick={() => { act.server(v.server === 'US' ? 'THEM' : 'US'); setPanel(false) }}>{tr(s, 'SWITCH SERVER', 'CAMBIAR SAQUE')}</button>
            </div>
            <label>{tr(s, 'SCOREBOARD THEME', 'TEMA DEL MARCADOR')}</label>
            <div class="themes">
              {(['midnight', 'sunlight', 'clash', 'arcade'] as Theme[]).map(t => (
                <button class={`th th-${t} ${p.theme === t ? 'on' : ''}`} onClick={() => p.setTheme(t)}><i /><i /><span>{t.toUpperCase()}</span></button>
              ))}
            </div>
            <div class="row">
              {v.winner && <button class="tile" onClick={() => { act.oneMoreSet(); setPanel(false) }}>{tr(s, 'ONE MORE SET', 'UN SET MÁS')}</button>}
              <button class="tile" onClick={() => p.menu('settings')}>{tr(s, 'SETTINGS', 'AJUSTES')}</button>
              <button class="tile" onClick={() => p.menu('home')}>{tr(s, 'HOME', 'INICIO')}</button>
              <button class="tile red" onClick={() => setAskQuit(true)}>{tr(s, 'QUIT GAME', 'ABANDONAR')}</button>
            </div>
          </div>
        </div>
      )}
      {askQuit && (
        <div class="sheet center">
          <div class="dialog">
            <h2>{tr(s, 'QUIT GAME?', '¿ABANDONAR?')}</h2>
            <p>{tr(s, `Are you sure? The match stops at ${v.compact} and is saved to Your matches as unfinished.`, `¿Seguro? El partido se queda en ${v.compact} y se guarda en Tus partidos como sin terminar.`)}</p>
            <div class="row">
              <button class="tile volt" onClick={() => setAskQuit(false)}>{tr(s, 'KEEP PLAYING', 'SEGUIR JUGANDO')}</button>
              <button class="tile red" onClick={() => { act.quit(); setAskQuit(false); setPanel(false); p.menu('home') }}>{tr(s, 'YES, QUIT', 'SÍ, ABANDONAR')}</button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

function useOrientation() {
  const q = () => window.innerHeight > window.innerWidth
  const [p, set] = useState(q)
  useEffect(() => { const h = () => set(q()); window.addEventListener('resize', h); return () => window.removeEventListener('resize', h) }, [])
  return p
}

const Ball = () => (
  <svg class="ball" viewBox="0 0 28 28" aria-hidden="true"><circle cx="14" cy="14" r="12" /><path d="M6 6c5 4 5 12 0 16M22 6c-5 4-5 12 0 16" /></svg>
)
const Court = (p: { side: 'RIGHT' | 'LEFT' }) => (
  <span class="court" aria-hidden="true"><i class={p.side === 'LEFT' ? 'on' : ''} /><i class={p.side === 'RIGHT' ? 'on' : ''} /></span>
)

// ---------- History & report ----------

function History(p: { s: S; open: (id: string) => void; back: () => void }) {
  const { s } = p
  const [rev, setRev] = useState(0)
  const items = useMemo(() => Object.values(store.history())
    .map((r: any) => { try { return JSON.parse(history.summary(JSON.stringify(r), s.language === 'ES' ? 'es' : 'en')) } catch { return null } })
    .filter(Boolean).sort((a: any, b: any) => b.startedAt - a.startedAt), [rev])
  return (
    <div class="page">
      <Header title={tr(s, 'YOUR MATCHES', 'TUS PARTIDOS')} back={p.back} />
      {!items.length && <p class="hint">{tr(s, 'Finished and quit matches show up here.', 'Aquí aparecen los partidos terminados o abandonados.')}</p>}
      {items.map((m: any) => (
        <div class="card match" key={m.id}>
          <button class="plain" onClick={() => p.open(m.id)}>
            <b>{m.nameUs} · {m.nameThem}</b>
            <span>{new Date(m.startedAt).toLocaleString()} · {m.sets || m.compact}{m.quit ? ' · ' + tr(s, 'unfinished', 'sin terminar') : ''}</span>
          </button>
          <button class="x" aria-label="Delete" onClick={() => { if (confirm(tr(s, 'Delete this match?', '¿Borrar este partido?'))) { store.remove(m.id); setRev(rev + 1) } }}>✕</button>
        </div>
      ))}
    </div>
  )
}

function Report(p: { s: S; id: string; back: () => void }) {
  const r = store.history()[p.id]
  const text = r ? history.report(JSON.stringify(r), p.s.language === 'ES' ? 'es' : 'en') : ''
  return (
    <div class="page">
      <Header title={tr(p.s, 'MATCH REPORT', 'INFORME')} back={p.back} />
      <pre class="report">{text}</pre>
      {'share' in navigator && <button class="tile" onClick={() => navigator.share({ title: 'PadelPop match', text })}>{tr(p.s, 'SHARE', 'COMPARTIR')}</button>}
    </div>
  )
}

// ---------- Settings ----------

function Settings(p: { s: S; act: any; theme: Theme; setTheme: (t: Theme) => void; back: () => void; say: (m: string) => void }) {
  const { s, act } = p
  const [meta, setMeta] = useState(store.meta())
  const [busy, setBusy] = useState('')
  const [offline, setOffline] = useState<number | null>(null)
  const refresh = () => setMeta(store.meta())
  const run = async (label: string, f: () => Promise<any>, ok: (r: any) => string) => {
    setBusy(label)
    try { p.say(ok(await f())) } catch (e: any) { p.say(e.message ?? String(e)) } finally { setBusy(''); refresh() }
  }
  const sample = () => {
    announcer.unlock()
    void announcer.say(JSON.parse(history.sample(JSON.stringify(s))), s.voice, voiceLang(s))
  }
  const folder = voiceFolder(s.voice, voiceLang(s))
  return (
    <div class="page">
      <Header title={tr(s, 'SETTINGS', 'AJUSTES')} back={p.back} />
      <div class="card">
        <label>{tr(s, 'LANGUAGE', 'IDIOMA')}</label>
        <Chips value={s.language} set={v => act.settings({ language: v, voiceLanguage: null, listenLanguage: null })} options={[['EN', 'English'], ['ES', 'Español']]} />
      </div>
      <div class="card">
        <label>{tr(s, 'UMPIRE VOICE', 'VOZ DEL ÁRBITRO')}</label>
        <Chips value={s.voice} set={v => act.settings({ voice: v })}
          options={[['george', voiceLang(s) === 'ES' ? 'Álex' : 'George'], ['emma', voiceLang(s) === 'ES' ? 'Dora' : 'Emma'], ['arena', 'Arena'], ['system', tr(s, 'Phone voice', 'Voz del móvil')], ['off', tr(s, 'Silent', 'Silencio')]]} />
        <label>{tr(s, 'LOUDNESS', 'VOLUMEN')} {s.umpireLoudness}%</label>
        <input type="range" min={50} max={300} step={10} value={s.umpireLoudness} onChange={e => act.settings({ umpireLoudness: Number((e.target as HTMLInputElement).value) })} />
        <div class="row">
          <button class="tile" onClick={sample}>{tr(s, 'PLAY A SAMPLE', 'ESCUCHAR')}</button>
          {folder && (
            <button class="tile" disabled={offline != null && offline < 1} onClick={() => announcer.saveOffline(folder, setOffline).then(n => p.say(tr(s, `Saved ${n} clips for offline use.`, `${n} clips guardados sin conexión.`)))}>
              {offline == null ? tr(s, 'SAVE FOR OFFLINE', 'GUARDAR SIN CONEXIÓN') : offline < 1 ? `${Math.round(offline * 100)}%` : tr(s, 'SAVED OFFLINE', 'GUARDADO')}
            </button>
          )}
        </div>
        <Toggle on={s.announceEveryPoint} label={tr(s, 'Call every point (off: games only)', 'Cantar cada punto (si no, solo juegos)')} set={v => act.settings({ announceEveryPoint: v })} />
        <Toggle on={s.shortCalls} label={tr(s, 'Short calls', 'Frases cortas')} set={v => act.settings({ shortCalls: v })} />
      </div>
      <div class="card">
        <label>{tr(s, 'VOICE COMMANDS', 'COMANDOS DE VOZ')}</label>
        {!speechSupported() && <p class="hint">{tr(s, 'This browser cannot listen. Chrome on Android or Safari on iPhone can.', 'Este navegador no puede escuchar. Chrome en Android o Safari en iPhone sí.')}</p>}
        <Toggle on={s.needWakeWord} label={tr(s, 'Only after "umpire" (fewer mistakes in a noisy club)', 'Solo tras "árbitro" (menos errores con ruido)')} set={v => act.settings({ needWakeWord: v })} />
      </div>
      <div class="card">
        <label>{tr(s, 'SCOREBOARD THEME', 'TEMA DEL MARCADOR')}</label>
        <div class="themes">
          {(['midnight', 'sunlight', 'clash', 'arcade'] as Theme[]).map(t => (
            <button class={`th th-${t} ${p.theme === t ? 'on' : ''}`} onClick={() => p.setTheme(t)}><i /><i /><span>{t.toUpperCase()}</span></button>
          ))}
        </div>
      </div>
      <div class="card">
        <label>{tr(s, 'GOOGLE DRIVE BACKUP', 'COPIA EN GOOGLE DRIVE')}</label>
        <p class="hint">{tr(s,
          'Optional. Saves your matches and settings to a hidden PadelPop folder in your own Google Drive, so a new phone or browser gets them back. Nothing goes anywhere else.',
          'Opcional. Guarda tus partidos y ajustes en una carpeta oculta de PadelPop en tu propio Google Drive, para recuperarlos en otro móvil. No se envía a ningún otro sitio.')}</p>
        {meta.googleEmail ? (
          <>
            <p class="who">{meta.googleName ?? ''} {meta.googleEmail}</p>
            <p class="hint">{meta.lastBackupAt ? tr(s, 'Last backup: ', 'Última copia: ') + new Date(meta.lastBackupAt).toLocaleString() : tr(s, 'No backup yet.', 'Aún no hay copia.')}</p>
            <div class="row">
              <button class="tile volt" disabled={!!busy} onClick={() => run('b', () => google.backup(true), () => tr(s, 'Backed up to Drive.', 'Copia guardada en Drive.'))}>{busy === 'b' ? '…' : tr(s, 'BACK UP NOW', 'GUARDAR AHORA')}</button>
              <button class="tile" disabled={!!busy} onClick={() => run('r', () => google.restore(true), n => tr(s, `Restored. ${n} new matches.`, `Restaurado. ${n} partidos nuevos.`))}>{busy === 'r' ? '…' : tr(s, 'RESTORE', 'RESTAURAR')}</button>
            </div>
            <Toggle on={meta.autoBackup !== false} label={tr(s, 'Back up after every match', 'Copia tras cada partido')} set={v => { store.saveMeta({ ...store.meta(), autoBackup: v }); refresh() }} />
            <button class="tile" onClick={() => { google.signOut(); refresh() }}>{tr(s, 'SIGN OUT', 'CERRAR SESIÓN')}</button>
          </>
        ) : (
          <button class="google" disabled={!!busy || !google.clientId()} onClick={() => run('in', google.signIn, me => tr(s, `Signed in as ${me.email}.`, `Sesión iniciada: ${me.email}.`))}>
            <GoogleG /> {tr(s, 'Sign in with Google', 'Iniciar sesión con Google')}
          </button>
        )}
        {!google.clientId() && (
          <details>
            <summary>{tr(s, 'Set up Google sign-in', 'Configurar Google')}</summary>
            <p class="hint">{tr(s, 'Paste an OAuth web client ID (from Google Cloud, free) whose authorised origin is this site.', 'Pega un ID de cliente OAuth web (Google Cloud, gratis) con este sitio como origen autorizado.')}</p>
            <input placeholder="1234-abc.apps.googleusercontent.com" onChange={e => { store.saveMeta({ ...store.meta(), googleClientId: (e.target as HTMLInputElement).value.trim() }); refresh() }} />
          </details>
        )}
      </div>
      <p class="hint center">PadelPop web · {tr(s, 'updates itself when online', 'se actualiza solo con conexión')}</p>
    </div>
  )
}

const GoogleG = () => (
  <svg viewBox="0 0 48 48" width="20" height="20" aria-hidden="true">
    <path fill="#FFC107" d="M43.6 20.5H42V20H24v8h11.3C33.7 32.7 29.2 36 24 36c-6.6 0-12-5.4-12-12s5.4-12 12-12c3.1 0 5.8 1.2 7.9 3.1l5.7-5.7C34 6.1 29.3 4 24 4 12.9 4 4 12.9 4 24s8.9 20 20 20 20-8.9 20-20c0-1.3-.1-2.4-.4-3.5z" />
    <path fill="#FF3D00" d="M6.3 14.7l6.6 4.8C14.7 15.1 19 12 24 12c3.1 0 5.8 1.2 7.9 3.1l5.7-5.7C34 6.1 29.3 4 24 4 16.3 4 9.7 8.3 6.3 14.7z" />
    <path fill="#4CAF50" d="M24 44c5.2 0 9.9-2 13.4-5.2l-6.2-5.2C29.2 35.1 26.7 36 24 36c-5.2 0-9.6-3.3-11.3-7.9l-6.5 5C9.5 39.6 16.2 44 24 44z" />
    <path fill="#1976D2" d="M43.6 20.5H42V20H24v8h11.3c-.8 2.2-2.2 4.2-4.1 5.6l6.2 5.2C37 39.2 44 34 44 24c0-1.3-.1-2.4-.4-3.5z" />
  </svg>
)

// ---------- Help ----------

function Help(p: { s: S; back: () => void }) {
  const guide: [string, string[]][] = JSON.parse(history.commandGuide(p.s.language === 'ES' ? 'es' : 'en'))
  return (
    <div class="page">
      <Header title={tr(p.s, 'VOICE COMMANDS', 'COMANDOS DE VOZ')} back={p.back} />
      {guide.map(([h, lines]) => (
        <div class="card"><label>{h}</label>{lines.map(l => <p class="line">{l}</p>)}</div>
      ))}
    </div>
  )
}

// ---------- Kit ----------

function Header(p: { title: string; back: () => void }) {
  return (
    <div class="header">
      <button class="back" onClick={p.back} aria-label="Back">‹</button>
      <h1>{p.title}</h1>
    </div>
  )
}

function Chips<T>(p: { value: T; set: (v: T) => void; options: [T, string][] }) {
  return (
    <div class="chips">
      {p.options.map(([v, l]) => <button class={`chip ${p.value === v ? 'on' : ''}`} aria-pressed={p.value === v} onClick={() => p.set(v)}>{l}</button>)}
    </div>
  )
}

function Toggle(p: { on: boolean; label: string; set: (v: boolean) => void }) {
  return (
    <label class="toggle">
      <input type="checkbox" checked={p.on} onChange={e => p.set((e.target as HTMLInputElement).checked)} />
      <i /> <span>{p.label}</span>
    </label>
  )
}
