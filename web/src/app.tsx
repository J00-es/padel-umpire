import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { ComponentChildren } from 'preact'
import { WebMatch, WebHistory } from '@engine'
import { announcer, myClipKey, voiceFolder, type Seg } from './audio'
import { files } from './idb'
import { music, SECTIONS, type Cue, type MusicTheme, type Section } from './music'
import { Listener, speechSupported } from './listen'
import { store } from './store'
import * as google from './google'
import { Avatar, Bg, C, Chip, Header, KITS, Logo, type Look, Play, STYLES, SKINS, HAIRS, Switch, Tile, VoltButton, lookForName, useViewport } from './kit'
import { Intro } from './intro'
import { Versus, type Duo } from './vs'
import { EditScore, ServeFirst, type Start } from './edit'

type Screen = 'intro' | 'home' | 'add' | 'vs' | 'score' | 'paused' | 'announcer' | 'controls' | 'theme' | 'rules' | 'history' | 'report' | 'help' | 'card' | 'backup' | 'myvoice'
type Theme = 'midnight' | 'sunlight' | 'clash' | 'arcade' | 'court'
type UndoMode = 'double' | 'long' | 'two'
type View = Record<string, any>
type S = Record<string, any>
type Team = 'US' | 'THEM'

const history = WebHistory.getInstance()
const listener = new Listener()
const THEMES: Theme[] = ['midnight', 'sunlight', 'clash', 'arcade', 'court']

// ---------- Small helpers ----------

function useNow(ms: number) {
  const [, set] = useState(0)
  useEffect(() => { const t = setInterval(() => set(x => x + 1), ms); return () => clearInterval(t) }, [ms])
}

const tr = (s: S, en: string, es: string) => (s.language === 'ES' ? es : en)
const voiceLang = (s: S): 'EN' | 'ES' => s.voiceLanguage ?? s.language ?? 'EN'
const listenLang = (s: S): 'EN' | 'ES' => s.listenLanguage ?? s.language ?? 'EN'

/** Small things the web app keeps for itself (not part of the shared match settings). */
const local = {
  get<T>(k: string, d: T): T { try { const v = localStorage.getItem('pp.' + k); return v == null ? d : JSON.parse(v) } catch { return d } },
  set(k: string, v: unknown) { localStorage.setItem('pp.' + k, JSON.stringify(v)) },
}
function useLocal<T>(k: string, d: T): [T, (v: T) => void] {
  const [v, setV] = useState<T>(() => local.get(k, d))
  return [v, (n: T) => { local.set(k, n); setV(n) }]
}
const themeOf = (): Theme => (localStorage.getItem('pp.theme') as Theme) || 'midnight'

type Profile = { name: string; skin: number; hair: number; kit: number; style: number; level: string }
const profileOf = (): Profile => local.get('profile', { name: '', skin: 1, hair: 1, kit: 0, style: 1, level: '' })
const profileLook = (p: Profile, shirt?: string): Look => ({ skin: SKINS[p.skin], hair: HAIRS[p.hair], shirt: shirt ?? KITS[p.kit], style: STYLES[p.style] })

const setsLabel = (s: S, n: number) => n === 1 ? tr(s, '1 SET', '1 SET') : tr(s, `BEST OF ${n * 2 - 1}`, `AL MEJOR DE ${n * 2 - 1}`)
const ruleLabel = (s: S, r: string) => r === 'GOLDEN_POINT' ? tr(s, 'GOLDEN POINT', 'PUNTO DE ORO') : tr(s, 'ADVANTAGE', 'VENTAJA')
function announcerName(s: S) {
  const es = voiceLang(s) === 'ES'
  switch (s.voice) {
    case 'arena': return 'ARENA'
    case 'george': return es ? 'ÁLEX' : 'GEORGE'
    case 'emma': return es ? 'DORA' : 'EMMA'
    case 'mine': return tr(s, 'MY VOICE', 'MI VOZ')
    case 'system': return tr(s, 'PHONE VOICE', 'VOZ DEL MÓVIL')
    default: return tr(s, 'SILENT', 'SILENCIO')
  }
}
const backIcon = <svg aria-hidden="true" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="m15 18-6-6 6-6" /></svg>

// ---------- The app ----------

export function App(props: { onUpdate: { ready: boolean; apply: () => void } }) {
  const match = useMemo(() => new WebMatch(store.active(), store.settings(), Date.now()), [])
  const [settings, setSettings] = useState<S>(() => JSON.parse(match.settingsJson()))
  const [view, setView] = useState<View>(() => JSON.parse(match.view()))
  const [screen, setScreen] = useState<Screen>(() => {
    // Straight back to the home screen after the app reloads to update itself.
    if (sessionStorage.getItem('pp.skipIntro')) { sessionStorage.removeItem('pp.skipIntro'); return 'home' }
    return 'intro'
  })
  const [reportId, setReportId] = useState<string | null>(null)
  const [mic, setMic] = useState<'off' | 'listening' | 'paused' | 'error'>('off')
  const [micNote, setMicNote] = useState('')
  const [theme, setThemeState] = useState<Theme>(themeOf)
  const [toast, setToast] = useState('')
  const [pausedFrom, setPausedFrom] = useState<Screen>('home')
  const [themeFrom, setThemeFrom] = useState<Screen>('paused')
  const [hub, setHub] = useState<Screen>('home')
  const [pausedAt, setPausedAt] = useState(Date.now())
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
    tap: (team: Team) => { announcer.unlock(); match.tap(team, now()); flush(); navigator.vibrate?.(30) },
    undo: () => { announcer.unlock(); match.undo(now()); flush(); navigator.vibrate?.([20, 40, 20]) },
    /** A clicker press that joined the pattern before it: take that point back without a word. */
    undoQuiet: () => { announcer.stop(); match.undoQuiet(now()); flush() },
    firstServer: (t: Team) => { announcer.unlock(); match.chooseFirstServer(t, now()); flush() },
    skipServe: () => { match.dismissServe(); setView(JSON.parse(match.view())) },
    editStart: (): Start => JSON.parse(match.editStart()),
    editEngine: match,
    setScore: (targetJson: string) => { announcer.unlock(); const ok = match.setScore(targetJson, now()); flush(); return ok },
    read: () => { announcer.unlock(); match.readScore(now()); flush() },
    newMatch: () => { announcer.unlock(); match.newMatch(now()); flush() },
    quit: () => { match.quitMatch(now()); flush() },
    server: (t: Team) => { match.setServer(t, now()); flush() },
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
    announcer.onSpeaking = on => { listener.pause(on); music.duck(on) }
    // Music may only start after a tap: any tap on the page unlocks it.
    const tapAny = () => music.unlock()
    document.addEventListener('pointerdown', tapAny)
    return () => document.removeEventListener('pointerdown', tapAny)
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

  // Menu music by screen. Never on the scoreboard, and never while the microphone listens.
  useEffect(() => {
    if (screen === 'intro') return
    const cue: Cue = mic !== 'off' || screen === 'score' || screen === 'myvoice' ? null
      : screen === 'vs' ? 'vs' : screen === 'add' || screen === 'rules' ? 'select' : 'title'
    music.cue(cue)
  }, [screen, mic])

  const live = view.rallies > 0 && !view.winner
  const say = (m: string) => { setToast(m); setTimeout(() => setToast(''), 3500) }

  const go = (to: Screen, from: Screen = screen) => {
    if (to === 'paused' && (from === 'score' || from === 'home')) { setPausedFrom(from); if (from === 'score') setPausedAt(Date.now()) }
    if (to === 'theme' && from !== 'theme') setThemeFrom(from)
    if (to === 'home' || to === 'paused') setHub(to)
    setScreen(to)
  }
  const back = (): Screen | null => {
    switch (screen) {
      case 'intro': case 'home': return null
      case 'add': return 'home'
      case 'vs': return 'add'
      case 'score': return 'paused'
      case 'paused': return pausedFrom === 'score' ? 'score' : 'home'
      case 'theme': return themeFrom
      case 'report': return 'history'
      case 'myvoice': return 'announcer'
      default: return hub
    }
  }
  const goBack = () => { const b = back(); if (b) go(b) }

  // The phone's back button / swipe goes to the previous PadelPop screen instead of leaving the app.
  useEffect(() => {
    if (screen !== 'home' && screen !== 'intro' && window.history.state?.screen !== screen) window.history.pushState({ screen }, '')
  }, [screen])
  const backRef = useRef(goBack); backRef.current = goBack
  useEffect(() => {
    const onPop = () => backRef.current()
    window.addEventListener('popstate', onPop)
    return () => window.removeEventListener('popstate', onPop)
  }, [])

  const toggleMic = () => {
    announcer.unlock()
    if (listener.on) { listener.stop(); act.settings({ voiceEnabled: false }) } else { listener.start(); act.settings({ voiceEnabled: true }) }
  }
  const startMatch = () => { act.newMatch(); go('score') }

  const common = { s: settings, go }
  let body: ComponentChildren = null
  switch (screen) {
    case 'intro': body = <Intro done={() => { announcer.unlock(); go('home') }} />; break
    case 'home': body = <Home {...common} live={live} mic={mic} update={props.onUpdate} quick={() => {
      if (live) go('score')
      else { act.settings({ usName: 'Team A', themName: 'Team B', lineup: { ...(settings.lineup ?? {}), usLeft: '', usRight: '', themLeft: '', themRight: '' } }); startMatch() }
    }} />; break
    case 'add': body = <AddPlayers {...common} act={act} back={goBack} />; break
    case 'vs': body = <Vs s={settings} play={startMatch} />; break
    case 'score': body = <Score s={settings} v={view} theme={theme} act={act} mic={mic} micNote={micNote} toggleMic={toggleMic} go={go} />; break
    case 'paused': body = <Paused {...common} v={view} live={live} act={act} theme={theme} from={pausedFrom} since={pausedAt} />; break
    case 'announcer': body = <Announcer s={settings} act={act} back={goBack} go={go} />; break
    case 'myvoice': body = <MyVoice s={settings} act={act} back={goBack} say={say} stopMic={() => { if (listener.on) { listener.stop(); say(tr(settings, 'Listening paused while you record.', 'Escucha en pausa mientras grabas.')) } }} />; break
    case 'controls': body = <Controls {...common} act={act} theme={theme} mic={mic} toggleMic={toggleMic} back={goBack} />; break
    case 'theme': body = <ThemePicker s={settings} theme={theme} setTheme={setTheme} back={goBack} />; break
    case 'rules': body = <Rules {...common} v={view} act={act} back={goBack} say={say} />; break
    case 'history': body = <History s={settings} open={id => { setReportId(id); go('report') }} back={goBack} />; break
    case 'report': body = reportId && <Report s={settings} id={reportId} back={goBack} />; break
    case 'help': body = <Help s={settings} back={goBack} />; break
    case 'card': body = <PlayerCard s={settings} back={goBack} />; break
    case 'backup': body = <Backup s={settings} back={goBack} say={say} />; break
  }
  return (
    <div class={`app theme-${theme}`}>
      {body}
      {toast && <div class="toast">{toast}</div>}
    </div>
  )
}

// ---------- Home (HomePop.dc.html) ----------

/** The card avatar shrinks on short landscape phones. */
const vp_h = (max: number) => Math.max(96, Math.min(max, Math.round(window.innerHeight * 0.36)))

function Home(p: { s: S; go: (s: Screen) => void; live: boolean; mic: string; quick: () => void; update: { ready: boolean; apply: () => void } }) {
  const { s, go } = p
  const v = useViewport()
  const profile = profileOf()
  const played = useMemo(() => Object.keys(store.history()).length, [])
  const [installEvt, setInstallEvt] = useState<any>((window as any).__installPrompt ?? null)
  useEffect(() => {
    const h = (e: any) => { e.preventDefault(); setInstallEvt(e) }
    window.addEventListener('beforeinstallprompt', h)
    return () => window.removeEventListener('beforeinstallprompt', h)
  }, [])
  const standalone = matchMedia('(display-mode: standalone)').matches || (navigator as any).standalone
  const ios = /iphone|ipad|ipod/i.test(navigator.userAgent)
  const micLine = (p.mic !== 'off' ? tr(s, 'LISTENING', 'ESCUCHANDO') : !s.voiceEnabled ? tr(s, 'VOICE OFF', 'VOZ APAGADA') : tr(s, 'MIC READY', 'MICRO LISTO'))
    + (s.needWakeWord && s.voiceEnabled ? tr(s, ' · SAY “UMPIRE”', ' · DI “ÁRBITRO”') : '')
  const clicker = local.get('clicker', false)

  const left = (
    <>
      <div class="logo-row"><Logo width={v.portrait ? Math.min(300, v.w - 150) : 300} /><span class="vtag it">WEB</span><span class="grow" /><SoundToggle s={s} /></div>
      {p.update.ready && <button class="banner-pop it" onClick={p.update.apply}>{tr(s, 'A NEW VERSION IS READY · TAP TO UPDATE', 'HAY UNA VERSIÓN NUEVA · TOCA PARA ACTUALIZAR')}</button>}
      <VoltButton title={tr(s, 'PLAY MATCH', 'JUGAR PARTIDO')} sub={tr(s, 'Add players, then go', 'Añade jugadores y a jugar')} onClick={() => go('add')} />
      <button class="slant it" onClick={p.quick}>
        <span>{p.live ? tr(s, 'RESUME MATCH', 'SEGUIR PARTIDO') : tr(s, 'QUICK MATCH', 'PARTIDO RÁPIDO')}</span>
        <small>{p.live ? tr(s, 'BACK TO THE SCOREBOARD', 'AL MARCADOR') : tr(s, 'TEAM A VS TEAM B', 'EQUIPO A VS EQUIPO B')}</small>
      </button>
      <div class="tiles3">
        <Tile title={tr(s, 'MATCHES', 'PARTIDOS')} sub={tr(s, 'HISTORY', 'HISTORIAL')} onClick={() => go('history')} />
        <Tile title={tr(s, 'PLAYER CARD', 'TU TARJETA')} sub={tr(s, 'YOUR LOOK', 'TU LOOK')} onClick={() => go('card')} />
        <Tile title={tr(s, 'SETTINGS', 'AJUSTES')} sub={tr(s, 'CONTROLS · VOICE', 'CONTROLES · VOZ')} onClick={() => go('paused')} />
      </div>
      <div class="chips">
        <button class="status it" onClick={() => go('controls')}><i class={p.mic !== 'off' ? 'ok' : ''} />{micLine}</button>
        <button class="status it" onClick={() => go('controls')}><i class={clicker ? 'ok' : ''} />{clicker ? tr(s, 'CLICKER ON', 'MANDO ACTIVO') : tr(s, 'NO CLICKER', 'SIN MANDO')}</button>
      </div>
      {!standalone && (installEvt ? (
        <button class="install it" onClick={async () => { installEvt.prompt(); await installEvt.userChoice; setInstallEvt(null) }}>
          {tr(s, '+ INSTALL PADELPOP ON THIS PHONE', '+ INSTALAR PADELPOP EN ESTE MÓVIL')}
        </button>
      ) : ios ? <span class="install it">{tr(s, 'TO INSTALL: SHARE → ADD TO HOME SCREEN', 'PARA INSTALAR: COMPARTIR → AÑADIR A INICIO')}</span> : null)}
    </>
  )
  const card = (avatar: number, style?: any) => (
    <button class="card-you it" style={style} onClick={() => go('card')}>
      <span class="top"><span>{tr(s, 'YOUR CARD', 'TU TARJETA')}</span><span>{tr(s, 'SEASON ', 'TEMPORADA ')}{new Date().getFullYear() % 100}</span></span>
      <Avatar look={profileLook(profile, C.blue)} size={avatar} bg="#1A1440" ring={C.blue} label={profile.name || 'Player'} />
      <span class="name">{(profile.name || tr(s, 'PLAYER', 'JUGADOR')).toUpperCase()}</span>
      <span style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
        {profile.level && <span class="lvl">LVL {profile.level}</span>}
        <span class="rec">{played} {tr(s, 'MATCHES', 'PARTIDOS')}</span>
      </span>
    </button>
  )
  return (
    <div class="pop">
      <Bg />
      <div class="pop-scroll" style={v.portrait ? undefined : { padding: '22px 24px 22px 28px' }}>
        {v.portrait ? (
          <div class="home-tall">{left}{card(130)}</div>
        ) : (
          <div class="home-wide">
            <div class="home-left">{left}</div>
            <span class="grow" />
            {card(vp_h(150), { width: 'min(318px, 40vw)', flex: 'none', justifyContent: 'center' })}
          </div>
        )}
      </div>
    </div>
  )
}

/** Music on or off, on the home screen and in Settings. The umpire's voice has its own setting (Announcer). */
function SoundToggle(p: { s: S }) {
  const [muted, setMuted] = useState(music.muted)
  const silent = () => music.theme === 'off' && !music.hasOwn()
  const off = muted || silent()
  const flip = () => {
    music.unlock()
    if (silent()) { music.setTheme('90s'); music.setMuted(false); setMuted(false); return }
    music.setMuted(!muted); setMuted(!muted)
  }
  return (
    <button class={`sound-btn ${off ? 'off' : ''}`} onClick={flip} aria-pressed={!off}
      aria-label={off ? tr(p.s, 'Music off. Tap to turn it on', 'Música apagada. Toca para encenderla') : tr(p.s, 'Music on. Tap to turn it off', 'Música encendida. Toca para apagarla')}>
      <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <path d="M4 9h4l5-4v14l-5-4H4z" fill="currentColor" />
        {off ? <path d="m17 9 5 6m0-6-5 6" /> : <><path d="M16.5 8.5a5 5 0 0 1 0 7" /><path d="M19.5 5.5a9 9 0 0 1 0 13" /></>}
      </svg>
    </button>
  )
}

// ---------- Add players (AddPlayers.dc.html) ----------

function AddPlayers(p: { s: S; go: (s: Screen) => void; act: any; back: () => void }) {
  const { s, act } = p
  const v = useViewport()
  const L = s.lineup ?? {}
  const [names, setNames] = useState<string[]>([L.usLeft ?? '', L.usRight ?? '', L.themLeft ?? '', L.themRight ?? ''].map(n => n.toUpperCase()))
  const me = profileOf()
  const recent = useMemo(() => {
    const seen = new Set<string>(), out: string[] = []
    if (me.name) { seen.add(me.name.toUpperCase()); out.push(me.name.toUpperCase()) }
    for (const r of Object.values<any>(store.history()).sort((a, b) => b.startedAt - a.startedAt)) {
      const l = r.lineup ?? {}
      for (const n of [l.usLeft, l.usRight, l.themLeft, l.themRight]) if (n && !seen.has(n.toUpperCase())) { seen.add(n.toUpperCase()); out.push(n.toUpperCase()) }
    }
    return out.filter(n => !names.includes(n)).slice(0, 4)
  }, [names])
  const setName = (i: number, n: string) => { const a = names.slice(); a[i] = n.toUpperCase().slice(0, 16); setNames(a) }
  const first: Team = s.firstServer ?? 'US'
  const look = (n: string, i: number, kit: string) => me.name && n === me.name.toUpperCase() ? profileLook(me, kit) : lookForName(n || (i < 2 ? `US${i + 1}` : `THEM${i - 1}`), kit)
  const team = (t: Team) => {
    const color = t === 'US' ? C.blue : C.red
    const deep = t === 'US' ? C.blueDeep : C.redDeep
    const base = t === 'US' ? 0 : 2
    return (
      <div class="team-card" style={{ '--c': color } as any}>
        <div class="hd">
          <span class="tn it">{t === 'US' ? tr(s, 'TEAM BLUE', 'EQUIPO AZUL') : tr(s, 'TEAM RED', 'EQUIPO ROJO')}</span>
          {first === t && <span class="serves-first it"><i />{tr(s, 'SERVES FIRST', 'SACA PRIMERO')}</span>}
        </div>
        {[0, 1].map(k => (
          <div class="player-row">
            <Avatar look={look(names[base + k], base + k, color)} size={64} bg={deep} label={names[base + k] || 'Player'} />
            <div class="f">
              <label class="it" for={`p${base + k}`}>{k === 0 ? tr(s, 'LEFT · REVÉS', 'IZQUIERDA · REVÉS') : tr(s, 'RIGHT · DRIVE', 'DERECHA · DRIVE')}</label>
              <input id={`p${base + k}`} class="name-in it" value={names[base + k]} placeholder={tr(s, 'NAME', 'NOMBRE')} maxLength={16} autocomplete="off"
                onInput={e => setName(base + k, (e.target as HTMLInputElement).value)} />
            </div>
          </div>
        ))}
      </div>
    )
  }
  const start = () => {
    const [usLeft, usRight, themLeft, themRight] = names.map(n => n.trim())
    const nm = (a: string, b: string, d: string) => [a, b].filter(Boolean).join(' · ') || d
    act.settings({
      usName: nm(usLeft, usRight, 'Team A'), themName: nm(themLeft, themRight, 'Team B'),
      lineup: { ...(s.lineup ?? {}), usLeft, usRight, themLeft, themRight },
    })
    p.go('vs')
  }
  const sets = s.setsToWin ?? 2
  const formats = (
    <div class="chips">
      <Chip class="slanted" label={setsLabel(s, sets)} on onClick={() => act.settings({ setsToWin: sets % 3 + 1 })} />
      <Chip class="slanted" label={ruleLabel(s, s.deuceRule)} on={s.deuceRule !== 'GOLDEN_POINT'} onClick={() => act.settings({ deuceRule: s.deuceRule === 'GOLDEN_POINT' ? 'ADVANTAGE' : 'GOLDEN_POINT' })} />
      <button class="pchip slanted it" style={{ background: first === 'US' ? C.blue : C.red }} onClick={() => act.settings({ firstServer: first === 'US' ? 'THEM' : 'US' })}>
        {first === 'US' ? tr(s, 'BLUE SERVES FIRST', 'SACAN AZULES') : tr(s, 'RED SERVES FIRST', 'SACAN ROJOS')}
      </button>
    </div>
  )
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <Header title={tr(s, 'ADD PLAYERS', 'JUGADORES')} back={p.back} glow>{!v.portrait && formats}</Header>
        {v.portrait && <div style={{ marginBottom: 12 }}>{formats}</div>}
        <div class={`teams ${v.portrait ? 'tall' : ''}`}>{team('US')}{team('THEM')}</div>
        <div class="add-foot">
          {recent.length > 0 && <span class="it" style={{ fontSize: 12, color: C.muted }}>{tr(s, 'RECENT', 'RECIENTES')}</span>}
          {recent.map(n => (
            <Chip label={`+ ${n}`} on={false} onClick={() => { const a = names.slice(); const i = a.indexOf(''); a[i < 0 ? 3 : i] = n; setNames(a) }} />
          ))}
          <button class="start-btn it" onClick={start}>{tr(s, 'START', 'EMPEZAR')} <Play size={22} /></button>
        </div>
      </div>
    </div>
  )
}

// ---------- VS ----------

function Vs(p: { s: S; play: () => void }) {
  const { s } = p
  const L = s.lineup ?? {}
  const me = profileOf()
  const duo = (t: Team): Duo => {
    const kit = t === 'US' ? C.blue : C.red
    const firstSide = (t === 'US' ? L.firstServerUs : L.firstServerThem) ?? 'RIGHT'
    const name = (side: string): string => (t === 'US' ? (side === 'LEFT' ? L.usLeft : L.usRight) : (side === 'LEFT' ? L.themLeft : L.themRight)) ?? ''
    const a = name(firstSide), b = name(firstSide === 'LEFT' ? 'RIGHT' : 'LEFT')
    const look = (n: string, fb: string) => me.name && n.toUpperCase() === me.name.toUpperCase() ? profileLook(me, kit) : lookForName(n || fb, kit)
    return { lead: a, partner: b, leadLook: look(a, `${t}1`), partnerLook: look(b, `${t}2`) }
  }
  const names = (t: Team) => {
    const a = (t === 'US' ? [L.usLeft, L.usRight] : [L.themLeft, L.themRight]).filter(Boolean)
    return a.length ? a.join(' · ').toUpperCase() : t === 'US' ? tr(s, 'TEAM BLUE', 'EQUIPO AZUL') : tr(s, 'TEAM RED', 'EQUIPO ROJO')
  }
  const blue = duo('US'), red = duo('THEM')
  const first: Team = s.firstServer ?? 'US'
  const firstName = ((first === 'US' ? blue.lead : red.lead) || (first === 'US' ? tr(s, 'BLUE', 'AZULES') : tr(s, 'RED', 'ROJOS'))).toUpperCase()
  const format = setsLabel(s, s.setsToWin ?? 2), rule = ruleLabel(s, s.deuceRule)
  return (
    <Versus blue={blue} red={red} nameL={names('US')} nameR={names('THEM')} format={format} rule={rule}
      serves={`${rule} · ${firstName} ${tr(s, 'SERVES', 'SACA')}`} friendly={tr(s, 'FRIENDLY MATCH', 'PARTIDO AMISTOSO')}
      formatWord={tr(s, 'MATCH FORMAT', 'FORMATO')} tapLabel={tr(s, 'TAP TO PLAY', 'TOCA PARA JUGAR')} play={() => { announcer.unlock(); p.play() }} />
  )
}

// ---------- Scoreboard (the readable layout, four themes) ----------

/** The scoreboard itself, also drawn small in the theme picker. */
function Board(p: {
  s: S; v: View; portrait: boolean; embed?: boolean; tools?: ComponentChildren; overlay?: ComponentChildren; actions?: ComponentChildren; court?: boolean
  onDown?: (e: PointerEvent) => void; onUp?: (e: PointerEvent) => void; onCancel?: (e: PointerEvent) => void; onKeyTap?: (t: Team) => void
}) {
  const { s, v } = p
  const team = (t: Team) => {
    const name = t === 'US' ? v.nameUs : v.nameThem
    return v.defaultNames ? defaultName(s, t, p.court) : String(name).toUpperCase()
  }
  const lineupName = (t: Team) => namesOf(s, v, t, p.court)
  const box: 'RIGHT' | 'LEFT' | null = v.box ?? null
  const badge = v.winner ? tr(s, 'MATCH OVER', 'FIN DEL PARTIDO')
    : v.inMatchTiebreak ? tr(s, 'SUPER TIEBREAK', 'SÚPER TIE-BREAK')
    : v.inTiebreak ? 'TIEBREAK'
    : v.isGoldenPoint ? tr(s, 'GOLDEN POINT', 'PUNTO DE ORO')
    : v.isDeuce ? tr(s, 'DEUCE', 'IGUALES')
    : v.advantage ? 'AD ' + (p.court ? (v.advantage === 'US' ? 'A' : 'B') : v.advantage === 'US' ? tr(s, 'BLUE', 'AZUL') : tr(s, 'RED', 'ROJO'))
    : v.breakPoint ? tr(s, 'BREAK POINT', 'BOLA DE BREAK') : ''
  const half = (t: Team) => {
    const serving = !v.winner && v.server === t
    const pts = t === 'US' ? v.pointsUs : v.pointsThem
    return (
      <button class={`half ${t === 'US' ? 'a' : 'b'} ${serving ? 'serving' : ''}`} data-team={t} tabIndex={p.embed ? -1 : 0}
        aria-label={`${lineupName(t)}, ${pts}${serving ? ', serving' : ''}. Tap to score.`}
        onClick={e => { if (e.detail === 0) p.onKeyTap?.(t) }}>
        <i class="stripe" />
        <span class="name">{serving && <i class="dot" />}{lineupName(t)}{serving && <span class="srvtag"> · {v.serverName ? `${String(v.serverName).toUpperCase().slice(0, 8)} ${tr(s, 'SERVES', 'SACA')}` : tr(s, 'SERVING', 'SACA')}</span>}</span>
        <span class="pts">{pts}</span>
        <span class="foot">
          {serving && <span class="pill"><Ball />{(v.serverName ? String(v.serverName).toUpperCase().slice(0, 8) : team(t))} {tr(s, 'SERVES', 'SACA')}</span>}
          {serving && box && <span class="from"><small>{tr(s, 'FROM', 'DESDE')}</small><b>{box === 'RIGHT' ? tr(s, 'RIGHT', 'DERECHA') : tr(s, 'LEFT', 'IZQUIERDA')}</b><Court side={box} /></span>}
        </span>
      </button>
    )
  }
  return (
    <div class={`board ${p.portrait ? 'tall' : 'wide'} ${p.embed ? 'embed' : ''} ${p.actions && p.portrait ? 'acts' : ''}`} onPointerDown={p.onDown} onPointerUp={p.onUp} onPointerCancel={p.onCancel}>
      {half('US')}
      <div class="strip">
        <span class="set">{tr(s, 'SET', 'SET')} {v.setNumber}</span>
        <span class="label">{tr(s, 'GAMES', 'JUEGOS')}</span>
        <span class="games"><b class="ua">{v.gamesUs}</b><b class="ub">{v.gamesThem}</b></span>
        <span class="label">SETS</span>
        <span class="sets"><b>{v.setsUs}</b><b>{v.setsThem}</b></span>
        {p.court && (v.completedSets?.length ?? 0) > 0 && <span class="hist">{v.completedSets.map((x: any) => x.label).join('  ')}</span>}
        {badge && <span class="badge">{badge}</span>}
        {p.tools}
        {!p.portrait && p.actions}
      </div>
      {half('THEM')}
      {p.portrait && p.actions}
      {p.overlay}
    </div>
  )
}

const CLICK_KEYS = new Set([' ', 'Enter', 'PageDown', 'PageUp', 'ArrowRight', 'ArrowLeft', 'ArrowUp', 'ArrowDown', 'MediaPlayPause', 'MediaTrackNext', 'MediaTrackPrevious', 'AudioVolumeUp', 'AudioVolumeDown'])
const stop = (e: Event) => e.stopPropagation()

function Score(p: { s: S; v: View; theme: Theme; act: any; mic: string; micNote: string; toggleMic: () => void; go: (s: Screen) => void }) {
  const { s, v, act } = p
  const vp = useViewport()
  const court = p.theme === 'court'
  const [panel, setPanel] = useState(false)
  const [askQuit, setAskQuit] = useState(false)
  const [editing, setEditing] = useState<Start | null>(null)
  const vRef = useRef(v); vRef.current = v
  const blocked = useRef(false); blocked.current = !!editing
  const undoMode = local.get<UndoMode>('undo', 'double')
  const tapOn = local.get('tap', true)
  const clickerOn = local.get('clicker', false)
  const pending = useRef(0)
  const lastTap = useRef(0)
  const touches = useRef(new Map<number, { x: number; y: number; team: Team | null; edge: boolean }>())
  const consumed = useRef(false)
  const longTimer = useRef(0)
  useNow(30_000)

  const score = (t: Team) => {
    if (undoMode !== 'double') { act.tap(t); return }
    // Double tap means undo, so a single tap waits 0.3 s for a possible second one.
    const n = Date.now()
    if (pending.current && n - lastTap.current < 300) {
      clearTimeout(pending.current); pending.current = 0; lastTap.current = 0
      act.undo(); return
    }
    lastTap.current = n
    pending.current = window.setTimeout(() => { pending.current = 0; act.tap(t) }, 300)
  }

  const onDown = (e: PointerEvent) => {
    announcer.unlock()
    const el = (e.target as HTMLElement).closest('[data-team]') as HTMLElement | null
    const edge = e.clientY > window.innerHeight - 56
    touches.current.set(e.pointerId, { x: e.clientX, y: e.clientY, team: (el?.dataset.team as Team) ?? null, edge })
    if (touches.current.size === 1) consumed.current = false
    if (touches.current.size === 2 && undoMode === 'two' && tapOn) { consumed.current = true; clearTimeout(longTimer.current); act.undo(); return }
    if (undoMode === 'long' && tapOn && el) {
      clearTimeout(longTimer.current)
      longTimer.current = window.setTimeout(() => { consumed.current = true; act.undo() }, 550)
    }
  }
  const onUp = (e: PointerEvent) => {
    clearTimeout(longTimer.current)
    const d = touches.current.get(e.pointerId)
    touches.current.delete(e.pointerId)
    if (!d) return
    const dy = e.clientY - d.y, dx = e.clientX - d.x
    // A swipe up from the bottom edge shows the panel; it never scores.
    if (dy < -30 && Math.abs(dy) > Math.abs(dx)) { if (d.edge || dy < -90) setPanel(true); return }
    if (dy > 30 && panel) { setPanel(false); return }
    if (consumed.current || touches.current.size > 0 || !tapOn || !d.team) return
    if (Math.hypot(dx, dy) > 24) return
    if (panel) { setPanel(false); return }
    score(d.team)
  }
  const onCancel = (e: PointerEvent) => { clearTimeout(longTimer.current); touches.current.delete(e.pointerId) }

  // A Bluetooth clicker or presenter remote: 1 press = Blue, 2 = Red, 3 = undo, hold = read the score.
  // Before the first point it answers "Who serves first?" instead: 1 press Blue, 2 presses Red.
  // A press that comes just after a 1- or 2-press pattern was taken (within LATE ms) joins it, so three quick
  // presses with a slower last one still count as three: the point the first two gave is taken back in silence.
  useEffect(() => {
    if (!clickerOn) return
    const GAP = 550, LATE = 450
    let count = 0, timer = 0, downAt = 0, held = false, holdTimer = 0
    let lastN = 0, lastAt = 0, lastWasServe = false, joined = 0
    const fire = () => {
      const n = count + joined
      const late = joined > 0
      count = 0; joined = 0
      if (blocked.current) { lastN = 0; return }
      // The presses before this one already did something: take it back first.
      if (late && !lastWasServe && vRef.current.rallies > 0) act.undoQuiet()
      lastN = n <= 2 ? n : 0; lastAt = Date.now()
      if (n <= 2 && (vRef.current.askServe || (late && lastWasServe))) {
        lastWasServe = true
        act.firstServer(n === 1 ? 'US' : 'THEM')
        return
      }
      lastWasServe = false
      if (n === 1) act.tap('US'); else if (n === 2) act.tap('THEM'); else act.undo()
    }
    const down = (e: KeyboardEvent) => {
      if (!CLICK_KEYS.has(e.key)) return
      e.preventDefault()
      if (e.repeat) return
      announcer.unlock()
      downAt = Date.now(); held = false
      clearTimeout(timer)
      holdTimer = window.setTimeout(() => { held = true; count = 0; joined = 0; lastN = 0; act.read() }, 800)
    }
    const up = (e: KeyboardEvent) => {
      if (!CLICK_KEYS.has(e.key)) return
      e.preventDefault()
      clearTimeout(holdTimer)
      if (held || Date.now() - downAt > 800) return
      if (count === 0 && lastN > 0 && downAt - lastAt < LATE) joined = lastN
      lastN = 0
      count++
      timer = window.setTimeout(fire, GAP)
    }
    window.addEventListener('keydown', down)
    window.addEventListener('keyup', up)
    return () => { window.removeEventListener('keydown', down); window.removeEventListener('keyup', up); clearTimeout(timer); clearTimeout(holdTimer) }
  }, [clickerOn])

  const tools = <span class="tools"><button class={`chip mic ${p.mic}`} onPointerDown={stop} onPointerUp={stop} onClick={p.toggleMic} aria-label="Microphone">● MIC</button></span>
  // Undo and Edit are always on the board: one tap fixes a wrong point, Edit sets the whole score by hand.
  const canUndo = v.rallies > 0 || v.canUndoEdit
  const openEdit = () => { setPanel(false); setEditing(act.editStart()) }
  const actions = (
    <div class={`acts-row ${vp.portrait ? 'tall' : ''}`} onPointerDown={stop} onPointerUp={stop}>
      <button class="b-undo it" data-test="undo" disabled={!canUndo} onClick={() => act.undo()} aria-label={tr(s, 'Undo', 'Deshacer')}>↶ {tr(s, 'UNDO', 'DESHACER')}</button>
      <button class="b-edit it" data-test="edit" onClick={openEdit} aria-label={tr(s, 'Edit score', 'Corregir marcador')}>✎{vp.portrait ? ' ' + tr(s, 'EDIT', 'EDITAR') : ''}</button>
    </div>
  )
  const nameA = namesOf(s, v, 'US', court), nameB = namesOf(s, v, 'THEM', court)
  const colA = court ? '#E4F44A' : C.blue, colB = court ? '#8FD8FF' : C.red
  const overlay = (
    <>
      {(v.lastHeard || p.micNote) && <div class={`heard ${v.lastHeardWasCommand ? 'cmd' : ''}`}>{p.micNote || `“${v.lastHeard}”`}</div>}
      {!panel && <button class="handle" aria-label={tr(s, 'Show the menu', 'Mostrar el menú')} onClick={() => setPanel(true)}><i /></button>}
      {panel && (
        <div class="panel" onPointerDown={stop} onPointerUp={stop}>
          <span class="grip" />
          <div class="bar">
            <button class="q it" onClick={() => setAskQuit(true)}>{tr(s, 'QUIT GAME', 'SALIR')}</button>
            <button class="st it" onClick={() => { setPanel(false); p.go('paused') }}>⚙ {tr(s, 'SETTINGS', 'AJUSTES')}</button>
            <button class="hide it" aria-label={tr(s, 'Hide', 'Ocultar')} onClick={() => setPanel(false)}>
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round"><path d="m6 9 6 6 6-6" /></svg>
            </button>
          </div>
        </div>
      )}
    </>
  )
  return (
    <>
      <Board s={s} v={v} portrait={vp.portrait} court={court} tools={tools} actions={actions} overlay={overlay} onDown={onDown} onUp={onUp} onCancel={onCancel} onKeyTap={t => act.tap(t)} />
      {v.askServe && !editing && <ServeFirst es={s.language === 'ES'} nameA={nameA} nameB={nameB} colorA={colA} colorB={colB} portrait={vp.portrait} clicker={clickerOn}
        choose={t => act.firstServer(t)} skip={() => act.skipServe()} />}
      {editing && <EditScore es={s.language === 'ES'} start={editing} engine={act.editEngine} nameA={nameA} nameB={nameB} colorA={colA} colorB={colB}
        save={json => act.setScore(json)} close={() => setEditing(null)} />}
      {askQuit && <QuitDialog s={s} v={v} keep={() => setAskQuit(false)} quit={() => { act.quit(); setAskQuit(false); setPanel(false); p.go('home') }} />}
    </>
  )
}

function QuitDialog(p: { s: S; v: View; keep: () => void; quit: () => void }) {
  const { s, v } = p
  const at = `${v.gamesUs}-${v.gamesThem}`
  return (
    <div class="dim" onClick={e => e.target === e.currentTarget && p.keep()}>
      <div class="dlg" role="dialog" aria-modal="true">
        <h2 class="it">{tr(s, 'QUIT GAME?', '¿SALIR DEL PARTIDO?')}</h2>
        <p>{tr(s, `Are you sure? The match stops at ${at} in set ${v.setNumber} and is saved to Your matches as unfinished.`,
          `¿Seguro? El partido se para en ${at} en el set ${v.setNumber} y se guarda en Tus partidos como sin terminar.`)}</p>
        <div class="btns">
          <button class="keep it" onClick={p.keep}>{tr(s, 'KEEP PLAYING', 'SEGUIR JUGANDO')}</button>
          <button class="quit it" onClick={p.quit}>{tr(s, 'YES, QUIT', 'SÍ, SALIR')}</button>
        </div>
      </div>
    </div>
  )
}

const Ball = () => (
  <svg class="ball" viewBox="0 0 28 28" aria-hidden="true"><circle cx="14" cy="14" r="12" /><path d="M6 6c5 4 5 12 0 16M22 6c-5 4-5 12 0 16" /></svg>
)
const Court = (p: { side: 'RIGHT' | 'LEFT' }) => (
  <span class="court" aria-hidden="true"><i class={p.side === 'LEFT' ? 'on' : ''} /><i class={p.side === 'RIGHT' ? 'on' : ''} /></span>
)

function namesOf(s: S, v: View, t: Team, court = false) {
  const L = s.lineup ?? {}
  const a = (t === 'US' ? [L.usLeft, L.usRight] : [L.themLeft, L.themRight]).filter(Boolean)
  if (a.length) return a.join(' · ').toUpperCase()
  return v.defaultNames ? defaultName(s, t, court) : String(t === 'US' ? v.nameUs : v.nameThem).toUpperCase()
}

/** Blue and Red, or Team A and Team B on the Court theme (the first app's names). */
const defaultName = (s: S, t: Team, court = false) =>
  court ? (t === 'US' ? tr(s, 'TEAM A', 'EQUIPO A') : tr(s, 'TEAM B', 'EQUIPO B')) : t === 'US' ? tr(s, 'BLUE', 'AZULES') : tr(s, 'RED', 'ROJOS')

// ---------- Paused settings (SettingsPop.dc.html) ----------

function Paused(p: { s: S; go: (s: Screen) => void; v: View; live: boolean; act: any; theme: Theme; from: Screen; since: number }) {
  const { s, v, go, live } = p
  const vp = useViewport()
  const [askQuit, setAskQuit] = useState(false)
  const [askNew, setAskNew] = useState(false)
  useNow(1000)
  const fromScore = p.from === 'score'
  const resume = () => go(fromScore || live ? 'score' : 'home')
  const secs = Math.max(0, Math.floor((Date.now() - p.since) / 1000))
  const clock = `${Math.floor(secs / 60)}:${String(secs % 60).padStart(2, '0')}`
  const left = (
    <>
      <div class="logo-row" style={{ gap: 12 }}><Logo width={vp.portrait ? Math.min(190, vp.w - 200) : 190} /><span class="ptag it">{tr(s, 'PAUSED', 'EN PAUSA')}</span><span class="grow" /><SoundToggle s={s} /></div>
      {live || fromScore ? (
        <>
          <VoltButton title={tr(s, 'RESUME MATCH', 'SEGUIR PARTIDO')} sub={tr(s, 'Back to the scoreboard', 'Volver al marcador')} height={70} onClick={resume} />
          {live && <button class="slant quit it" onClick={() => setAskQuit(true)}><span>{tr(s, 'QUIT GAME', 'SALIR DEL PARTIDO')}</span><small>{tr(s, 'STOPS HERE · SAVED AS UNFINISHED', 'SE PARA AQUÍ · SE GUARDA SIN TERMINAR')}</small></button>}
        </>
      ) : (
        <VoltButton title={tr(s, 'PLAY MATCH', 'JUGAR PARTIDO')} sub={tr(s, 'Add players, then go', 'Añade jugadores y a jugar')} height={70} onClick={() => go('add')} />
      )}
      <div class="tiles3">
        <Tile height={58} title={tr(s, 'CONTROLS', 'CONTROLES')} sub={tr(s, 'CLICKER · TAP · VOICE', 'MANDO · TOQUE · VOZ')} onClick={() => go('controls')} />
        <Tile height={58} title={tr(s, 'ANNOUNCER', 'LOCUTOR')} sub={announcerName(s)} subColor={C.yellow} onClick={() => go('announcer')} />
        <Tile height={58} title={tr(s, 'MATCH RULES', 'REGLAS')} sub={`${setsLabel(s, s.setsToWin)} · ${ruleLabel(s, s.deuceRule)}`} onClick={() => go('rules')} />
        <Tile height={58} title={tr(s, 'NEW MATCH', 'NUEVO PARTIDO')} sub={live ? tr(s, 'ENDS THIS ONE', 'TERMINA ESTE') : tr(s, 'ADD PLAYERS', 'AÑADE JUGADORES')} onClick={() => live ? setAskNew(true) : go('add')} />
        <Tile height={58} title={tr(s, 'YOUR MATCHES', 'TUS PARTIDOS')} sub={tr(s, 'HISTORY', 'HISTORIAL')} onClick={() => go('history')} />
        <Tile height={58} title={tr(s, 'THEME', 'TEMA')} sub={`${p.theme.toUpperCase()} · ${music.theme === 'off' ? tr(s, 'NO MUSIC', 'SIN MÚSICA') : music.theme.toUpperCase()}`} subColor={C.yellow} onClick={() => go('theme')} />
      </div>
    </>
  )
  const row = (t: Team) => (
    <div class="tm" style={{ '--c': t === 'US' ? C.blue : C.red } as any}>
      <i /><span class="n">{namesOf(s, v, t)}</span>
      <span class="g">{t === 'US' ? v.gamesUs : v.gamesThem}</span>
      <span class="p">{v.winner ? '' : t === 'US' ? v.pointsUs : v.pointsThem}</span>
    </div>
  )
  const server = v.serverName ? String(v.serverName).toUpperCase() : v.server === 'US' ? tr(s, 'BLUE', 'AZULES') : tr(s, 'RED', 'ROJOS')
  const liveCard = (style: any) => (
    <button class="live it" style={style} onClick={resume} aria-label={tr(s, 'Current match, tap to resume', 'Partido actual, toca para seguir')}>
      <span class="top"><span>{v.winner ? tr(s, 'LAST MATCH', 'ÚLTIMO PARTIDO') : tr(s, 'LIVE MATCH', 'PARTIDO EN JUEGO')}</span>{live && <b>● SET {v.setNumber}</b>}</span>
      {v.rallies === 0 && !live ? (
        <span style={{ margin: 'auto', textAlign: 'center' }}><span style={{ display: 'block', fontSize: 24 }}>{tr(s, 'NO MATCH ON', 'SIN PARTIDO')}</span>
          <span style={{ fontSize: 12, color: C.muted }}>{tr(s, 'Start one with Play match', 'Empieza con Jugar partido')}</span></span>
      ) : (
        <>
          {row('US')}{row('THEM')}
          <span class="grow" />
          {live && v.box && <span class="srv">{server}{tr(s, ' SERVES · ', ' SACA · ')}{v.box === 'RIGHT' ? tr(s, 'FROM THE RIGHT', 'DESDE LA DERECHA') : tr(s, 'FROM THE LEFT', 'DESDE LA IZQUIERDA')}</span>}
          {fromScore && <span class="foot">{tr(s, `Paused ${clock} · tap to resume`, `En pausa ${clock} · toca para seguir`)}</span>}
        </>
      )}
    </button>
  )
  return (
    <div class="pop">
      <Bg />
      <div class="pop-scroll" style={vp.portrait ? undefined : { padding: '22px 24px 22px 28px' }}>
        {vp.portrait ? (
          <div class="home-tall">
            <div style={{ display: 'flex' }}><button class="pback" onClick={resume} aria-label="Back">{backIcon}</button></div>
            {left}{liveCard({ minHeight: 230 })}
          </div>
        ) : (
          <div class="paused-wide">
            <div class="paused-left">{left}</div>
            <span class="grow" />
            {liveCard({ width: 'min(300px, 38vw)', flex: 'none' })}
          </div>
        )}
      </div>
      {askQuit && <QuitDialog s={s} v={v} keep={() => setAskQuit(false)} quit={() => { p.act.quit(); setAskQuit(false); go('home') }} />}
      {askNew && (
        <div class="dim" onClick={e => e.target === e.currentTarget && setAskNew(false)}>
          <div class="dlg" role="dialog" aria-modal="true">
            <h2 class="it">{tr(s, 'NEW MATCH?', '¿OTRO PARTIDO?')}</h2>
            <p>{tr(s, 'This match stops here and is saved to Your matches as unfinished.', 'Este partido se para aquí y se guarda en Tus partidos como sin terminar.')}</p>
            <div class="btns">
              <button class="keep it" onClick={() => setAskNew(false)}>{tr(s, 'KEEP PLAYING', 'SEGUIR JUGANDO')}</button>
              <button class="quit it" onClick={() => { p.act.quit(); setAskNew(false); go('add') }}>{tr(s, 'NEW MATCH', 'NUEVO')}</button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

// ---------- Announcer (AnnouncerPop.dc.html) ----------

type VoiceCard = { id: string; lang: 'EN' | 'ES' | null; name: string; tag: string; line: string; full: string }

function Announcer(p: { s: S; act: any; back: () => void; go: (s: Screen) => void }) {
  const { s, act } = p
  const v = useViewport()
  const voices: VoiceCard[] = [
    { id: 'arena', lang: null, name: 'ARENA', tag: tr(s, 'HYPE ANNOUNCER · EN + ES', 'LOCUTOR ÉPICO · EN + ES'), line: 'Forty, love. HAT TRICK!', full: 'Forty, love. Blue team on a hat trick!' },
    { id: 'george', lang: 'EN', name: 'GEORGE', tag: tr(s, 'CALM UMPIRE · ENGLISH', 'ÁRBITRO · INGLÉS'), line: 'Thirty, fifteen.', full: 'Thirty, fifteen. Blue serves from the left.' },
    { id: 'emma', lang: 'EN', name: 'EMMA', tag: tr(s, 'CALM UMPIRE · ENGLISH', 'ÁRBITRA · INGLÉS'), line: 'Deuce.', full: 'Deuce. Golden point coming up.' },
    { id: 'george', lang: 'ES', name: 'ÁLEX', tag: 'ÁRBITRO · ESPAÑOL', line: 'Treinta, quince.', full: 'Treinta, quince. Saca azul desde la izquierda.' },
    { id: 'emma', lang: 'ES', name: 'DORA', tag: 'ÁRBITRA · ESPAÑOL', line: 'Iguales.', full: 'Iguales. Punto de oro.' },
    { id: 'mine', lang: null, name: tr(s, 'MY VOICE', 'MI VOZ'), tag: tr(s, 'RECORD YOUR OWN CLIPS', 'GRABA TUS PROPIOS CLIPS'), line: tr(s, 'Record about 40 short calls once.', 'Graba unas 40 frases cortas una vez.'), full: tr(s, 'Record the calls once; lines you skip use George.', 'Graba las frases una vez; las que no grabes las dice Álex.') },
    { id: 'system', lang: null, name: tr(s, 'PHONE VOICE', 'VOZ DEL MÓVIL'), tag: tr(s, "YOUR PHONE'S OWN VOICE", 'LA VOZ DE TU MÓVIL'), line: tr(s, 'Any language, nothing to download.', 'Cualquier idioma, sin descargas.'), full: tr(s, 'Any language, nothing to download.', 'Cualquier idioma, sin descargas.') },
  ]
  const isOn = (x: VoiceCard) => s.voice === x.id && (x.lang == null || voiceLang(s) === x.lang)
  const pick = (x: VoiceCard) => act.settings(x.lang ? { voice: x.id, voiceLanguage: x.lang } : { voice: x.id })
  const sample = (x: VoiceCard) => {
    announcer.unlock()
    const ss = { ...s, voice: x.id, ...(x.lang ? { voiceLanguage: x.lang } : {}) }
    void announcer.say(JSON.parse(history.sample(JSON.stringify(ss))), x.id, voiceLang(ss))
  }
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <Header title={tr(s, 'ANNOUNCER', 'LOCUTOR')} back={p.back}>
          <span class="it" style={{ fontSize: 12, color: C.muted }}>{tr(s, 'CALLS', 'FRASES')}</span>
          <div class="seg">
            <button class={`it ${s.shortCalls ? 'on' : ''}`} onClick={() => act.settings({ shortCalls: true })}>{tr(s, 'SHORT', 'CORTAS')}</button>
            <button class={`it ${!s.shortCalls ? 'on' : ''}`} onClick={() => act.settings({ shortCalls: false })}>{tr(s, 'FULL', 'LARGAS')}</button>
          </div>
        </Header>
        <div class={`voices ${v.portrait ? 'tall' : ''}`}>
          {voices.map(x => (
            <div class={`voice ${isOn(x) ? 'on' : ''}`}>
              <button class="pick" aria-label={`Use ${x.name}`} onClick={() => pick(x)} />
              <div class="hd"><span class="nm it">{x.name}</span><span class="sel it">{isOn(x) ? tr(s, 'SELECTED', 'ELEGIDO') : ''}</span></div>
              <span class="tag it">{x.tag}</span>
              <span class="line">“{s.shortCalls ? x.line : x.full}”</span>
              {x.id === 'mine'
                ? <button class="sample it rec" onClick={() => p.go('myvoice')} aria-label={tr(s, 'Record my voice', 'Grabar mi voz')}><i class="dot" />{tr(s, 'RECORD', 'GRABAR')}</button>
                : <button class="sample it" onClick={() => sample(x)} aria-label={`Play ${x.name} sample`}><Play size={12} color="#fff" />{tr(s, 'SAMPLE', 'ESCUCHAR')}</button>}
            </div>
          ))}
        </div>
        <p class="it" style={{ fontSize: 12, color: '#E9E3FF', margin: '10px 0 0' }}>
          {s.shortCalls ? tr(s, 'Short calls: just the score, plus one hype line on big moments with Arena.', 'Frases cortas: solo el marcador y una frase épica en los grandes momentos con Arena.')
            : tr(s, 'Full calls: score plus who serves and from which side.', 'Frases largas: marcador, quién saca y desde qué lado.')}
        </p>
        <div class="chips" style={{ marginTop: 12 }}>
          <Chip label={tr(s, 'SILENT UMPIRE', 'ÁRBITRO EN SILENCIO')} on={s.voice === 'off'} onClick={() => act.settings({ voice: s.voice === 'off' ? 'george' : 'off' })} />
        </div>
      </div>
    </div>
  )
}

// ---------- Controls (Controls.dc.html) ----------

function Controls(p: { s: S; go: (s: Screen) => void; act: any; theme: Theme; mic: string; toggleMic: () => void; back: () => void }) {
  const { s, act } = p
  const [clicker, setClicker] = useLocal('clicker', false)
  const [tap, setTap] = useLocal('tap', true)
  const [undo, setUndo] = useLocal<UndoMode>('undo', 'double')
  const voiceOk = speechSupported()
  return (
    <div class="pop">
      <div class="ctl-dark" />
      <div class="pop-scroll">
        <div class="cards">
          <Header title={tr(s, 'CONTROLS', 'CONTROLES')} back={p.back} />
          <p class="hint">{tr(s, 'Turn on any mix. They all work at the same time.', 'Activa los que quieras. Funcionan a la vez.')}</p>
          <button class="slant it" style={{ background: '#17142A' }} onClick={() => p.go('theme')}>
            <span>{tr(s, 'SCOREBOARD THEME', 'TEMA DEL MARCADOR')}</span><small style={{ color: C.yellow }}>{p.theme.toUpperCase()} ›</small>
          </button>
          <div class="pcard">
            <div class="row"><h2 class="it">{tr(s, 'CLICKER', 'MANDO')}</h2><Switch on={clicker} label="Clicker" set={setClicker} /></div>
            <p><span class="key it">1×</span>{tr(s, 'Blue point', 'Punto azul')} <span class="key it">2×</span>{tr(s, 'Red point', 'Punto rojo')} <span class="key it">3×</span>{tr(s, 'Undo', 'Deshacer')} <span class="key it">{tr(s, 'Hold', 'Mantener')}</span>{tr(s, 'Read score', 'Leer marcador')}</p>
            <p>{tr(s, 'A Bluetooth presenter remote or keyboard, while the scoreboard is open. Presses within 0.55 s count as one group.', 'Un mando de presentaciones Bluetooth o un teclado, con el marcador abierto. Las pulsaciones en 0,55 s cuentan juntas.')}</p>
          </div>
          <div class="pcard">
            <div class="row"><h2 class="it">{tr(s, 'TAP SCREEN', 'TOCAR PANTALLA')}</h2><Switch on={tap} label="Tap" set={setTap} /></div>
            <div class="taps"><span class="b it">{tr(s, 'TAP · BLUE', 'TOCA · AZUL')}</span><span class="r it">{tr(s, 'TAP · RED', 'TOCA · ROJO')}</span></div>
            <div class="chips">
              <span class="it" style={{ fontSize: 12, color: C.muted }}>{tr(s, 'Undo with', 'Deshacer con')}</span>
              <Chip label={tr(s, 'Double tap', 'Doble toque')} on={undo === 'double'} onClick={() => setUndo('double')} />
              <Chip label={tr(s, 'Long press', 'Mantener')} on={undo === 'long'} onClick={() => setUndo('long')} />
              <Chip label={tr(s, 'Two fingers', 'Dos dedos')} on={undo === 'two'} onClick={() => setUndo('two')} />
            </div>
            <p>{undo === 'double' ? tr(s, 'Taps wait 0.3 s to check for a second tap, so points land a beat later.', 'Cada toque espera 0,3 s por si hay un segundo, así que el punto entra un poco después.')
              : tr(s, 'Points land straight away.', 'Los puntos entran al momento.')}</p>
          </div>
          <div class="pcard">
            <div class="row"><h2 class="it">{tr(s, 'VOICE', 'VOZ')}</h2><Switch on={p.mic !== 'off'} label="Voice" set={() => p.toggleMic()} /></div>
            {!voiceOk && <p>{tr(s, 'This browser cannot listen. Chrome on Android or Safari on iPhone can.', 'Este navegador no puede escuchar. Chrome en Android o Safari en iPhone sí.')}</p>}
            <p><b>{tr(s, 'Give a point:', 'Dar un punto:')}</b> {tr(s, '“Point blue”, “Point red”', '“Punto azul”, “Punto rojo”')}</p>
            <p><b>{tr(s, 'Or say the score:', 'O di el marcador:')}</b> {tr(s, '“Fifteen love”, “Deuce”, “Advantage blue”', '“Quince cero”, “Iguales”, “Ventaja azul”')}</p>
            <p><b>{tr(s, 'Fix it:', 'Corregir:')}</b> {tr(s, '“Undo”, “What’s the score?”', '“Deshacer”, “¿Cómo vamos?”')}</p>
            <div class="row"><p style={{ flex: 1 }}>{tr(s, 'Only after “umpire” (fewer mistakes in a noisy club)', 'Solo tras “árbitro” (menos errores con ruido)')}</p>
              <Switch on={!!s.needWakeWord} label="Wake word" set={x => act.settings({ needWakeWord: x })} /></div>
            <div class="chips">
              <Chip label="English" on={listenLang(s) === 'EN'} onClick={() => act.settings({ listenLanguage: 'EN' })} />
              <Chip label="Español" on={listenLang(s) === 'ES'} onClick={() => act.settings({ listenLanguage: 'ES' })} />
              <Chip label={tr(s, 'All commands ›', 'Todos los comandos ›')} on={false} onClick={() => p.go('help')} />
            </div>
          </div>
          <div class="pcard">
            <div class="row"><h2 class="it">{tr(s, 'ANNOUNCER', 'LOCUTOR')}</h2><span class="it" style={{ color: C.yellow, fontSize: 13 }}>{announcerName(s)}</span></div>
            <div class="chips"><Chip label={tr(s, 'Choose a voice ›', 'Elegir voz ›')} on={false} onClick={() => p.go('announcer')} /></div>
          </div>
        </div>
      </div>
    </div>
  )
}

// ---------- Theme picker (ThemePicker.dc.html) ----------

const SAMPLE_VIEW: View = {
  pointsUs: '30', pointsThem: '15', gamesUs: 4, gamesThem: 3, setsUs: 1, setsThem: 0, setNumber: 2, server: 'US', box: 'RIGHT', serverName: 'KIM', winner: null, nameUs: 'LILY · KIM', nameThem: 'DANI · ANA',
  completedSets: [{ us: 6, them: 3, label: '6–3' }],
}
const SAMPLE_LINEUP = { usLeft: 'Lily', usRight: 'Kim', themLeft: 'Dani', themRight: 'Ana' }

function Mini(p: { s: S; theme: Theme; v: View }) {
  const ref = useRef<HTMLDivElement>(null)
  const [k, setK] = useState(0.2)
  useEffect(() => {
    const el = ref.current!
    const ro = new ResizeObserver(() => setK(el.clientWidth / 844))
    ro.observe(el)
    return () => ro.disconnect()
  }, [])
  return (
    <div ref={ref} class={`mini theme-${p.theme}`}>
      <div style={{ transform: `scale(${k})` }}><Board s={{ ...p.s, lineup: SAMPLE_LINEUP }} v={p.v} portrait={false} embed court={p.theme === 'court'} /></div>
    </div>
  )
}

function ThemePicker(p: { s: S; theme: Theme; setTheme: (t: Theme) => void; back: () => void }) {
  const { s } = p
  const vp = useViewport()
  const [tryV, setTryV] = useState<View>(SAMPLE_VIEW)
  const about: Record<Theme, string> = {
    midnight: tr(s, 'White on black, the serving team boxed in volt yellow. The most readable from far away, indoors or under lights. Recommended default.', 'Blanco sobre negro, el equipo que saca enmarcado en amarillo. El más legible de lejos, en interior o con focos. Recomendado.'),
    sunlight: tr(s, 'Black on white. Dark screens wash out in direct sun, so this is the one for outdoor courts at midday.', 'Negro sobre blanco. Las pantallas oscuras no se ven al sol, así que este es para pistas exteriores a mediodía.'),
    clash: tr(s, 'Solid blue and orange halves, so you know whose side is whose at a glance.', 'Mitades azul y naranja sólidas, para saber de un vistazo de quién es cada lado.'),
    arcade: tr(s, 'Neon digits on black: cyan for Blue, amber for Red. For fun nights.', 'Cifras neón sobre negro: cian para azules, ámbar para rojos. Para noches divertidas.'),
    court: tr(s, 'The first app’s scoreboard: court green, Team A in ball yellow, Team B in sky blue, and the finished sets in the middle.', 'El marcador de la primera app: verde pista, Equipo A en amarillo pelota, Equipo B en azul cielo y los sets terminados en el centro.'),
  }
  const t = p.theme
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <Header title={tr(s, 'SCOREBOARD THEME', 'TEMA DEL MARCADOR')} back={p.back}>
          {!vp.portrait && <span class="it" style={{ fontSize: 13, color: '#E9E3FF' }}>{tr(s, 'You can also switch mid-match from Settings', 'También puedes cambiarlo a mitad de partido')}</span>}
        </Header>
        <div class={`themes-row ${vp.portrait ? 'tall' : ''}`}>
          {THEMES.map(x => (
            <button class={`th-card ${t === x ? 'on' : ''}`} onClick={() => p.setTheme(x)} aria-pressed={t === x}>
              <Mini s={s} theme={x} v={SAMPLE_VIEW} />
              <span class="lab it"><span>{x.toUpperCase()}</span>{t === x && <b>{tr(s, 'ON', 'ACTIVO')}</b>}</span>
            </button>
          ))}
        </div>
        <div class={`theme-detail ${vp.portrait ? 'tall' : ''}`}>
          <div class="big-preview"><Mini s={s} theme={t} v={tryV} /></div>
          <div>
            <h2 class="it">{t.toUpperCase()}</h2>
            <p>{about[t]}</p>
            <div class="chips">
              <Chip label={tryV.server === 'US' ? tr(s, 'TRY: RED SERVES', 'PRUEBA: SACAN ROJOS') : tr(s, 'TRY: BLUE SERVES', 'PRUEBA: SACAN AZULES')} on={false}
                onClick={() => setTryV({ ...tryV, server: tryV.server === 'US' ? 'THEM' : 'US', serverName: tryV.server === 'US' ? 'ANA' : 'KIM' })} />
              <Chip label={tryV.box === 'RIGHT' ? tr(s, 'TRY: FROM LEFT', 'PRUEBA: IZQUIERDA') : tr(s, 'TRY: FROM RIGHT', 'PRUEBA: DERECHA')} on={false}
                onClick={() => setTryV({ ...tryV, box: tryV.box === 'RIGHT' ? 'LEFT' : 'RIGHT' })} />
            </div>
          </div>
        </div>
        <MusicSettings s={s} />
      </div>
    </div>
  )
}

// ---------- Music ----------

function MusicSettings(p: { s: S }) {
  const { s } = p
  const [theme, setTheme] = useState<MusicTheme>(music.theme)
  const [vol, setVol] = useState(music.volume)
  const [, bump] = useState(0)
  useEffect(() => { music.onChange = () => bump(n => n + 1); return () => { music.onChange = () => {} } }, [])
  const pick = (t: MusicTheme) => { music.unlock(); music.setTheme(t); setTheme(t) }
  const label = (sec: Section) => ({
    intro: tr(s, 'INTRO SONG (PADELPOP LOGO)', 'CANCIÓN DE INTRO (LOGO PADELPOP)'),
    title: tr(s, 'HOME & MENUS', 'INICIO Y MENÚS'),
    select: tr(s, 'PLAYERS & RULES', 'JUGADORES Y REGLAS'),
    vs: tr(s, 'VS INTRO', 'INTRO VS'),
  })[sec]
  const choose = (sec: Section) => {
    const inp = document.createElement('input')
    inp.type = 'file'; inp.accept = 'audio/*'
    inp.onchange = async () => {
      const f = inp.files?.[0]
      if (!f) return
      await music.setOwn(sec, f)
      music.preview(sec)
    }
    inp.click()
  }
  const builtInName = theme === 'off' ? tr(s, 'SILENT', 'SILENCIO') : tr(s, `BUILT-IN ${theme.toUpperCase()}`, `INCLUIDA ${theme.toUpperCase()}`)
  return (
    <div class="music-set">
      <div class="section it">{tr(s, 'MUSIC', 'MÚSICA')}</div>
      <div class="chips">
        <Chip class="slanted" label={tr(s, "90s ARCADE", 'ARCADE 90s')} on={theme === '90s'} onClick={() => pick('90s')} />
        <Chip class="slanted" label="2010s" on={theme === '2010s'} onClick={() => pick('2010s')} />
        <Chip class="slanted" label={tr(s, 'NO BUILT-IN MUSIC', 'SIN MÚSICA INCLUIDA')} on={theme === 'off'} onClick={() => pick('off')} />
      </div>
      <p class="hint">{theme === '90s' ? tr(s, 'Arcade fighter: a heroic title theme, a bouncy player select and a versus fanfare.', 'Arcade de lucha: tema de portada épico, selección de jugadores animada y fanfarria del VS.')
        : theme === '2010s' ? tr(s, 'Dark and heavy: one loop from home until the teams are set, then a versus drop.', 'Oscuro y potente: un bucle desde el inicio hasta elegir equipos y un drop en el VS.')
        : tr(s, 'Only the songs you pick below play.', 'Solo suenan las canciones que elijas abajo.')} {tr(s, 'Music never plays on the scoreboard or while the mic listens.', 'La música nunca suena en el marcador ni mientras escucha el micro.')}</p>
      <div class="pcard" style={{ maxWidth: 620 }}>
        <div class="row"><h2 class="it" style={{ fontSize: 16 }}>{tr(s, 'MUSIC VOLUME', 'VOLUMEN')}</h2><span class="it">{Math.round(vol * 100)}%</span></div>
        <input type="range" min={0} max={1} step={0.05} value={vol} aria-label={tr(s, 'Music volume', 'Volumen de la música')}
          onInput={e => { const v = Number((e.target as HTMLInputElement).value); setVol(v); music.setVolume(v) }} />
        <h2 class="it" style={{ fontSize: 16, marginTop: 8 }}>{tr(s, 'SONG FOR EACH PART', 'CANCIÓN PARA CADA PARTE')}</h2>
        <p>{tr(s, 'Pick any audio file on this phone for any part. It stays on this phone only and plays whatever music style is chosen above.', 'Elige cualquier archivo de audio de este móvil para cada parte. Se queda solo en este móvil y suena con cualquier estilo elegido arriba.')}</p>
        {SECTIONS.map(sec => {
          const name = music.ownName(sec)
          return (
            <div class="row own-row" data-sec={sec}>
              <span class="it" style={{ flex: '1 1 200px', minWidth: 0, fontSize: 13 }}>{label(sec)}
                <small style={{ display: 'block', color: name ? C.volt : C.dim, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{name ?? builtInName}</small></span>
              <Chip label={tr(s, 'PLAY', 'OÍR')} on={false} onClick={() => music.preview(sec)} />
              <Chip label={name ? tr(s, 'CHANGE', 'CAMBIAR') : tr(s, 'CHOOSE FILE', 'ELEGIR')} on={false} onClick={() => choose(sec)} />
              {name && <Chip label={tr(s, 'USE BUILT-IN', 'USAR INCLUIDA')} on={false} onClick={() => void music.clearOwn(sec)} />}
            </div>
          )
        })}
      </div>
    </div>
  )
}

// ---------- Match rules ----------

function Rules(p: { s: S; go: (s: Screen) => void; v: View; act: any; back: () => void; say: (m: string) => void }) {
  const { s, v, act, go } = p
  const vp = useViewport()
  const live = v.rallies > 0 && !v.winner
  const share = () => {
    const text = `PadelPop · ${namesOf(s, v, 'US')} vs ${namesOf(s, v, 'THEM')} · ${v.compact}`
    if ('share' in navigator) void navigator.share({ title: 'PadelPop', text }).catch(() => {})
    else void (navigator as Navigator).clipboard?.writeText(text).then(() => p.say(tr(s, 'Score copied.', 'Marcador copiado.')))
  }
  const grid = (items: [string, string, () => void][]) => (
    <div class={`rule-grid ${vp.portrait ? 'tall' : ''}`}>{items.map(([a, b, f]) => <Tile height={58} title={a} sub={b} onClick={f} />)}</div>
  )
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <Header title={tr(s, 'MATCH RULES', 'REGLAS')} back={p.back}>
          <span class="it" style={{ fontSize: 13, color: C.muted }}>{setsLabel(s, s.setsToWin)} · {ruleLabel(s, s.deuceRule)}</span>
        </Header>
        {(live || v.winner) && <div class="section it">{tr(s, 'THIS MATCH', 'ESTE PARTIDO')}</div>}
        {live && grid([
          [tr(s, 'SWITCH SERVER', 'CAMBIAR SAQUE'), tr(s, 'WHO SERVES NOW', 'QUIÉN SACA AHORA'), () => { act.server(v.server === 'US' ? 'THEM' : 'US'); p.say(tr(s, 'Server switched.', 'Saque cambiado.')) }],
          [tr(s, 'READ THE SCORE', 'LEER MARCADOR'), tr(s, 'SAY IT OUT LOUD', 'EN VOZ ALTA'), () => act.read()],
          [tr(s, 'UNDO LAST POINT', 'DESHACER PUNTO'), tr(s, 'TAKE IT BACK', 'QUITAR EL ÚLTIMO'), () => { act.undo(); p.say(tr(s, 'Last point undone.', 'Último punto deshecho.')) }],
          [tr(s, 'SHARE SCORE', 'COMPARTIR'), tr(s, 'SEND THE RESULT', 'ENVIAR RESULTADO'), share],
        ])}
        {v.winner && grid([
          [tr(s, 'ONE MORE SET', 'UN SET MÁS'), tr(s, 'KEEP PLAYING', 'SEGUIR JUGANDO'), () => { act.oneMoreSet(); go('score') }],
          [tr(s, 'SHARE SCORE', 'COMPARTIR'), tr(s, 'SEND THE RESULT', 'ENVIAR RESULTADO'), share],
        ])}
        <div class="section it">{tr(s, 'NEXT MATCH', 'PRÓXIMO PARTIDO')}</div>
        {grid([
          [tr(s, 'NUMBER OF SETS', 'NÚMERO DE SETS'), setsLabel(s, s.setsToWin), () => act.settings({ setsToWin: (s.setsToWin ?? 2) % 3 + 1 })],
          [tr(s, 'SCORING', 'PUNTUACIÓN'), ruleLabel(s, s.deuceRule), () => act.settings({ deuceRule: s.deuceRule === 'GOLDEN_POINT' ? 'ADVANTAGE' : 'GOLDEN_POINT' })],
          [tr(s, 'FINAL SET', 'ÚLTIMO SET'), s.finalSetMatchTiebreak ? tr(s, 'SUPER TIEBREAK', 'SÚPER TIE-BREAK') : tr(s, 'FULL SET', 'SET COMPLETO'), () => act.settings({ finalSetMatchTiebreak: !s.finalSetMatchTiebreak })],
          [tr(s, 'PLAYERS', 'JUGADORES'), tr(s, 'NAMES & FORMAT', 'NOMBRES Y FORMATO'), () => go('add')],
        ])}
        <div class="section it">{tr(s, 'SOUND & LANGUAGE', 'SONIDO E IDIOMA')}</div>
        <div class="pcard" style={{ maxWidth: 560 }}>
          <div class="row"><h2 class="it" style={{ fontSize: 18 }}>{tr(s, 'UMPIRE VOLUME', 'VOLUMEN')}</h2><span class="it">{s.umpireLoudness}%</span></div>
          <input type="range" min={50} max={300} step={10} value={s.umpireLoudness} onChange={e => act.settings({ umpireLoudness: Number((e.target as HTMLInputElement).value) })} />
          <div class="row"><p style={{ flex: 1 }}>{tr(s, 'Call every point (off: games only)', 'Cantar cada punto (si no, solo juegos)')}</p><Switch on={!!s.announceEveryPoint} label="Every point" set={x => act.settings({ announceEveryPoint: x })} /></div>
          <div class="chips">
            <Chip label="English" on={s.language === 'EN'} onClick={() => act.settings({ language: 'EN', voiceLanguage: null, listenLanguage: null })} />
            <Chip label="Español" on={s.language === 'ES'} onClick={() => act.settings({ language: 'ES', voiceLanguage: null, listenLanguage: null })} />
          </div>
        </div>
        <div class="section it">{tr(s, 'MORE', 'MÁS')}</div>
        {grid([
          [tr(s, 'GOOGLE DRIVE', 'GOOGLE DRIVE'), tr(s, 'BACKUP · OFFLINE VOICE', 'COPIA · VOZ SIN CONEXIÓN'), () => go('backup')],
          [tr(s, 'VOICE COMMANDS', 'COMANDOS DE VOZ'), tr(s, 'WHAT TO SAY', 'QUÉ DECIR'), () => go('help')],
          [tr(s, 'YOUR MATCHES', 'TUS PARTIDOS'), tr(s, 'HISTORY', 'HISTORIAL'), () => go('history')],
        ])}
      </div>
    </div>
  )
}

// ---------- Player card ----------

function PlayerCard(p: { s: S; back: () => void }) {
  const { s } = p
  const [pr, setPr] = useState<Profile>(profileOf)
  const set = (patch: Partial<Profile>) => { const n = { ...pr, ...patch }; local.set('profile', n); setPr(n) }
  const pick = (label: string, list: string[], k: 'skin' | 'hair' | 'kit') => (
    <div class="pcard">
      <h2 class="it" style={{ fontSize: 16 }}>{label}</h2>
      <div class="chips">{list.map((c, i) => <button aria-label={`${label} ${i + 1}`} aria-pressed={pr[k] === i} onClick={() => set({ [k]: i })}
        style={{ width: 40, height: 40, borderRadius: 20, background: c, border: pr[k] === i ? '3px solid #E6FF1A' : '3px solid transparent' }} />)}</div>
    </div>
  )
  return (
    <div class="pop">
      <Bg />
      <div class="pop-scroll">
        <div class="cards">
          <Header title={tr(s, 'PLAYER CARD', 'TU TARJETA')} back={p.back} />
          <div class="card-you it" style={{ alignSelf: 'center', width: 'min(318px, 100%)', borderColor: KITS[pr.kit] }}>
            <Avatar look={profileLook(pr)} size={150} bg="#1A1440" ring={KITS[pr.kit]} label={pr.name || 'Player'} />
            <span class="name" style={{ textShadow: `0 0 14px ${KITS[pr.kit]}` }}>{(pr.name || tr(s, 'PLAYER', 'JUGADOR')).toUpperCase()}</span>
            {pr.level && <span class="lvl">LVL {pr.level}</span>}
          </div>
          <div class="pcard">
            <h2 class="it" style={{ fontSize: 16 }}>{tr(s, 'NAME', 'NOMBRE')}</h2>
            <input class="name-in it" value={pr.name} maxLength={16} placeholder={tr(s, 'YOUR NAME', 'TU NOMBRE')} onInput={e => set({ name: (e.target as HTMLInputElement).value.toUpperCase() })} />
            <h2 class="it" style={{ fontSize: 16 }}>{tr(s, 'LEVEL', 'NIVEL')}</h2>
            <input class="name-in it" value={pr.level} maxLength={5} placeholder="3.5" onInput={e => set({ level: (e.target as HTMLInputElement).value })} />
          </div>
          {pick(tr(s, 'SKIN', 'PIEL'), SKINS, 'skin')}
          {pick(tr(s, 'HAIR', 'PELO'), HAIRS, 'hair')}
          {pick(tr(s, 'KIT', 'EQUIPACIÓN'), KITS, 'kit')}
          <div class="pcard">
            <h2 class="it" style={{ fontSize: 16 }}>{tr(s, 'STYLE', 'ESTILO')}</h2>
            <div class="chips">{STYLES.map((st, i) => <Chip label={st.toUpperCase()} on={pr.style === i} onClick={() => set({ style: i })} />)}</div>
          </div>
          <p class="hint">{tr(s, 'Your card stays on this phone. A player named like you on Add players gets your look.', 'Tu tarjeta se queda en este móvil. Si un jugador se llama como tú, lleva tu look.')}</p>
        </div>
      </div>
    </div>
  )
}

// ---------- History & report ----------

function History(p: { s: S; open: (id: string) => void; back: () => void }) {
  const { s } = p
  const [rev, setRev] = useState(0)
  const items = useMemo(() => Object.values(store.history())
    .map((r: any) => { try { return JSON.parse(history.summary(JSON.stringify(r), s.language === 'ES' ? 'es' : 'en')) } catch { return null } })
    .filter(Boolean).sort((a: any, b: any) => b.startedAt - a.startedAt), [rev])
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <div class="cards">
          <Header title={tr(s, 'YOUR MATCHES', 'TUS PARTIDOS')} back={p.back} />
          {!items.length && <p class="hint">{tr(s, 'Finished and quit matches show up here.', 'Aquí aparecen los partidos terminados o abandonados.')}</p>}
          {items.map((m: any) => (
            <div class="match-row" key={m.id}>
              <button class="plain" onClick={() => p.open(m.id)}>
                <b class="it">{String(m.nameUs).toUpperCase()} · {String(m.nameThem).toUpperCase()}</b>
                <span>{new Date(m.startedAt).toLocaleString()} · {m.sets || m.compact}{m.quit ? ' · ' + tr(s, 'unfinished', 'sin terminar') : ''}</span>
              </button>
              <button class="x" aria-label="Delete" onClick={() => { if (confirm(tr(s, 'Delete this match?', '¿Borrar este partido?'))) { store.remove(m.id); setRev(rev + 1) } }}>✕</button>
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}

function Report(p: { s: S; id: string; back: () => void }) {
  const r = store.history()[p.id]
  const text = r ? history.report(JSON.stringify(r), p.s.language === 'ES' ? 'es' : 'en') : ''
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <div class="cards">
          <Header title={tr(p.s, 'MATCH REPORT', 'INFORME')} back={p.back} />
          <pre class="report-pop">{text}</pre>
          {'share' in navigator && <button class="slant it" onClick={() => navigator.share({ title: 'PadelPop match', text })}><span>{tr(p.s, 'SHARE', 'COMPARTIR')}</span><small>{tr(p.s, 'SEND THE REPORT', 'ENVIAR')}</small></button>}
        </div>
      </div>
    </div>
  )
}

// ---------- Google Drive backup and offline voice ----------

function Backup(p: { s: S; back: () => void; say: (m: string) => void }) {
  const { s } = p
  const [meta, setMeta] = useState(store.meta())
  const [busy, setBusy] = useState('')
  const [offline, setOffline] = useState<number | null>(null)
  const refresh = () => setMeta(store.meta())
  const run = async (label: string, f: () => Promise<any>, ok: (r: any) => string) => {
    setBusy(label)
    try { p.say(ok(await f())) } catch (e: any) { p.say(e.message ?? String(e)) } finally { setBusy(''); refresh() }
  }
  const folder = voiceFolder(s.voice, voiceLang(s))
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <div class="cards">
          <Header title="GOOGLE DRIVE" back={p.back} />
          <div class="pcard">
            <p>{tr(s,
              'Optional. Saves your matches and settings to a hidden PadelPop folder in your own Google Drive, so a new phone or browser gets them back. Nothing goes anywhere else.',
              'Opcional. Guarda tus partidos y ajustes en una carpeta oculta de PadelPop en tu propio Google Drive, para recuperarlos en otro móvil. No se envía a ningún otro sitio.')}</p>
            {meta.googleEmail ? (
              <>
                <p><b>{meta.googleName ?? ''} {meta.googleEmail}</b></p>
                <p>{meta.lastBackupAt ? tr(s, 'Last backup: ', 'Última copia: ') + new Date(meta.lastBackupAt).toLocaleString() : tr(s, 'No backup yet.', 'Aún no hay copia.')}</p>
                <div class="chips">
                  <Chip label={busy === 'b' ? '…' : tr(s, 'BACK UP NOW', 'GUARDAR AHORA')} on onClick={() => { if (!busy) void run('b', () => google.backup(true), () => tr(s, 'Backed up to Drive.', 'Copia guardada en Drive.')) }} />
                  <Chip label={busy === 'r' ? '…' : tr(s, 'RESTORE', 'RESTAURAR')} on={false} onClick={() => { if (!busy) void run('r', () => google.restore(true), n => tr(s, `Restored. ${n} new matches.`, `Restaurado. ${n} partidos nuevos.`)) }} />
                  <Chip label={tr(s, 'SIGN OUT', 'CERRAR SESIÓN')} on={false} onClick={() => { google.signOut(); refresh() }} />
                </div>
                <div class="row"><p style={{ flex: 1 }}>{tr(s, 'Back up after every match', 'Copia tras cada partido')}</p>
                  <Switch on={meta.autoBackup !== false} label="Auto backup" set={x => { store.saveMeta({ ...store.meta(), autoBackup: x }); refresh() }} /></div>
              </>
            ) : (
              <button class="google" disabled={!!busy || !google.clientId()} onClick={() => run('in', google.signIn, me => tr(s, `Signed in as ${me.email}.`, `Sesión iniciada: ${me.email}.`))}>
                <GoogleG /> {tr(s, 'Sign in with Google', 'Iniciar sesión con Google')}
              </button>
            )}
            {!google.clientId() && <p>{tr(s, 'Google sign-in is not switched on for this site yet.', 'El acceso con Google aún no está activado en este sitio.')}</p>}
          </div>
          {folder && (
            <div class="pcard">
              <div class="row"><h2 class="it" style={{ fontSize: 18 }}>{tr(s, 'OFFLINE VOICE', 'VOZ SIN CONEXIÓN')}</h2></div>
              <p>{tr(s, `Download every ${announcerName(s)} clip so the umpire works with no signal.`, `Descarga todos los clips de ${announcerName(s)} para que el árbitro funcione sin cobertura.`)}</p>
              <div class="chips">
                <Chip label={offline == null ? tr(s, 'SAVE FOR OFFLINE', 'GUARDAR SIN CONEXIÓN') : offline < 1 ? `${Math.round(offline * 100)}%` : tr(s, 'SAVED OFFLINE', 'GUARDADO')} on={offline === 1}
                  onClick={() => { if (offline == null) void announcer.saveOffline(folder, setOffline).then(n => p.say(tr(s, `Saved ${n} clips for offline use.`, `${n} clips guardados sin conexión.`))) }} />
              </div>
            </div>
          )}
          <p class="hint" style={{ textAlign: 'center' }}>PadelPop web · {tr(s, 'updates itself when online', 'se actualiza solo con conexión')}</p>
        </div>
      </div>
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
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <div class="cards">
          <Header title={tr(p.s, 'VOICE COMMANDS', 'COMANDOS DE VOZ')} back={p.back} />
          {guide.map(([h, lines]) => (
            <div class="pcard"><h2 class="it" style={{ fontSize: 18 }}>{h}</h2>{lines.map(l => <p>{l}</p>)}</div>
          ))}
        </div>
      </div>
    </div>
  )
}

// ---------- My voice: record the umpire's lines yourself ----------

/** The audio format this browser records best (Safari: MP4/AAC, Chrome and Firefox: WebM/Opus). */
const recMime = () => ['audio/mp4', 'audio/webm;codecs=opus', 'audio/webm'].find(m => typeof MediaRecorder !== 'undefined' && MediaRecorder.isTypeSupported(m)) ?? ''

function MyVoice(p: { s: S; act: any; back: () => void; say: (m: string) => void; stopMic: () => void }) {
  const { s } = p
  const lang = voiceLang(s)
  const lines: [string, string][] = useMemo(() => JSON.parse(history.recordList(lang === 'ES' ? 'es' : 'en', !!s.shortCalls)), [lang, s.shortCalls])
  const [have, setHave] = useState<Set<string>>(new Set())
  const [rec, setRec] = useState<string | null>(null)
  const recorder = useRef<MediaRecorder | null>(null)
  const stream = useRef<MediaStream | null>(null)
  const prefix = myClipKey(lang, '')
  const refresh = () => void files.keys(prefix).then(k => setHave(new Set(k.map(x => x.slice(prefix.length)))))
  useEffect(() => { refresh(); p.stopMic() }, [lang])
  const release = () => { stream.current?.getTracks().forEach(t => t.stop()); stream.current = null }
  useEffect(() => () => { try { recorder.current?.stop() } catch { /* not recording */ } release() }, [])
  const supported = typeof MediaRecorder !== 'undefined' && !!navigator.mediaDevices?.getUserMedia

  const stop = () => { try { recorder.current?.stop() } catch { /* already stopped */ } }
  const start = async (id: string) => {
    stop()
    announcer.stop()
    try {
      stream.current ??= await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true } })
    } catch {
      p.say(tr(s, 'Microphone blocked. Allow it in the browser settings.', 'Micrófono bloqueado. Permítelo en los ajustes del navegador.')); return
    }
    const mime = recMime()
    const r = new MediaRecorder(stream.current, mime ? { mimeType: mime } : undefined)
    const parts: Blob[] = []
    r.ondataavailable = e => { if (e.data.size) parts.push(e.data) }
    r.onstop = async () => {
      recorder.current = null; setRec(null)
      const blob = new Blob(parts, { type: r.mimeType || mime || 'audio/webm' })
      if (blob.size < 800) return
      const key = myClipKey(lang, id)
      await files.put(key, blob); announcer.forget(key); refresh()
    }
    recorder.current = r; setRec(id); r.start()
  }
  const play = async (id: string) => { const b = await files.get(myClipKey(lang, id)); if (b) void announcer.playBlob(b) }
  const del = async (id: string) => { const key = myClipKey(lang, id); await files.del(key); announcer.forget(key); refresh() }
  const done = lines.filter(([id]) => have.has(id)).length

  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <div class="cards">
          <Header title={tr(s, 'MY VOICE', 'MI VOZ')} back={() => { stop(); release(); p.back() }}>
            <span class="it" style={{ fontSize: 13, color: C.yellow }}>{done} / {lines.length}</span>
          </Header>
          <p class="hint">{tr(s,
            `Record the umpire calls in your own voice (${lang === 'ES' ? 'Spanish' : 'English'}). Tap REC, say the line, tap STOP. Any line you skip uses George. The most used lines are first, so a few minutes covers most of a match. Your clips stay on this phone. (This records your clips; it is not AI voice cloning.)`,
            `Graba las frases del árbitro con tu propia voz (${lang === 'ES' ? 'español' : 'inglés'}). Toca GRABAR, di la frase y toca PARAR. Las que no grabes las dice Álex. Las más usadas van primero, así que en pocos minutos cubres casi todo un partido. Tus clips se quedan en este móvil. (Esto graba tus clips; no es clonación de voz con IA.)`)}</p>
          {!supported && <p class="hint">{tr(s, 'This browser cannot record. Try Chrome or Safari.', 'Este navegador no puede grabar. Prueba Chrome o Safari.')}</p>}
          <div class="chips">
            <Chip label={tr(s, 'USE MY VOICE', 'USAR MI VOZ')} on={s.voice === 'mine'} onClick={() => p.act.settings({ voice: 'mine' })} />
          </div>
          <div class="rec-list">
            {lines.map(([id, text]) => {
              const has = have.has(id), on = rec === id
              return (
                <div class={`rec-row ${has ? 'has' : ''} ${on ? 'on' : ''}`} key={id}>
                  <span class="txt">{has ? '✓ ' : ''}{text}</span>
                  {on
                    ? <button class="rb stop it" onClick={stop}>{tr(s, 'STOP', 'PARAR')}</button>
                    : <button class="rb it" disabled={!supported || (!!rec && !on)} onClick={() => void start(id)}><i class="dot" />{tr(s, 'REC', 'GRABAR')}</button>}
                  {has && !on && <button class="rb ghost it" onClick={() => void play(id)} aria-label={tr(s, 'Play', 'Oír')}><Play size={12} color="#fff" /></button>}
                  {has && !on && <button class="rb ghost it" onClick={() => void del(id)} aria-label={tr(s, 'Delete', 'Borrar')}>✕</button>}
                </div>
              )
            })}
          </div>
        </div>
      </div>
    </div>
  )
}
