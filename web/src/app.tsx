import {ReadyCourt} from './ready-court'
import {Art,Lobby,takeLineup} from './beta-scenes'
import {playerKey} from './beta-keys'
import {LocalClub,Journal,PrivateComposer} from './beta-local'
import {signOut} from './social/api'
import {Athlete} from './beta-athlete'
import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { ComponentChildren } from 'preact'
import { WebMatch, WebHistory } from '@engine'
import { announcer, myClipKey, voiceFolder, type Seg } from './audio'
import { T, LANGS, langName, speechCode, type Lg } from './i18n'
import { files } from './idb'
import { music } from './music'
import { Listener, speechSupported } from './listen'
import { store } from './store'
import { CountryPicker, NameFlag, countryCode } from './country'
import { cartoonify, newId, roster, rosterLook, withSex, type Player, type Sex } from './roster'
import * as google from './google'
import { ComposerHost, Social, type MyCard } from './social/screens'
import { routeFromPath, call, currentUser, setSession, refreshMe, useMe } from './social/api'
import { CompetitionHub, compScore, inviteFromPath, type Competition, type Game } from './competition'
import type { User } from './social/types'
import { O as SO, f as sf } from './social/copy'
import { Avatar, Bg, C, Chip, Header, KITS, Logo, type Look, Play, STYLES, SKINS, HAIRS, Switch, Tile, VoltButton, lookForName, useViewport } from './kit'
import { Intro } from './intro'
import { Versus, type Duo } from './vs'
import { worldEnabled, webPresentationAvailable, presentationMode, storePresentationMode, type PresentationMode, WorldLogo, WorldGlobe, WorldCourt, WorldVersus, WorldAvatar } from './world'
import { AvatarControls, avatarKey, isProfileName, profileRosterName, readAppearance, saveAppearance, type RigAppearance, HAIRSTYLES, SKIN_COLORS, HAIR_COLORS, KIT_COLORS } from './world-rig'
import './world.css'
import { EditScore, ServeFirst, step, type Start } from './edit'
import { sfx, buttonClicks } from './sfx'
import { startRemote, stopRemote } from './remote'
import { inApp, nativeClicker, onWatch, publishWatch } from './native'
import { avatarPng } from './watchav'
import { Insights } from './insights/report'
import { f, W, type Row } from './insights/copy'
import { Studio } from './shorts/studio'
import { CourtCamScreen, RecPill } from './shorts/cam'
import { useCourtCam } from './shorts/courtcam'
import { V as SV } from './shorts/copy'

import { Training, trainingNav } from './training/train'
import { f as tf, W as TW } from './training/copy'
import { codeFromPath, FollowButton, LiveView, ShareScreen, shareStore, useHostRelay, type Share } from './live'

type Screen = 'setup' | 'competition' | 'train' | 'intro' | 'home' | 'add' | 'vs' | 'score' | 'paused' | 'announcer' | 'controls' | 'theme' | 'rules' | 'history' | 'report' | 'help' | 'card' | 'backup' | 'myvoice' | 'share' | 'follow' | 'social' | 'shorts' | 'courtcam'
type Theme = 'midnight' | 'sunlight' | 'clash' | 'arcade' | 'court' | 'aerial'
type View = Record<string, any>
type S = Record<string, any>
type Team = 'US' | 'THEM'
type PlayerSide = 'LEFT' | 'RIGHT'

// The scoring engine owns the rotation. Correcting a serving player changes only that team's
// starting player, never the court box, team serving or any of the points.
function serverPlayers(s: S, team: Team): { side: PlayerSide; name: string }[] {
  const L = s.lineup ?? {}
  return ([
    { side: 'LEFT', name: String(team === 'US' ? L.usLeft ?? '' : L.themLeft ?? '').trim() },
    { side: 'RIGHT', name: String(team === 'US' ? L.usRight ?? '' : L.themRight ?? '').trim() },
  ] as { side: PlayerSide; name: string }[]).filter(player => player.name)
}
function servingPlayerPatch(s: S, v: View, team: Team, side: PlayerSide): S | null {
  if (v.winner || v.askServe || v.server !== team) return null
  const player = serverPlayers(s, team).find(p => p.side === side)
  if (!player || player.name === String(v.serverName ?? '').trim()) return null
  const lineup = s.lineup ?? {}
  const key = team === 'US' ? 'firstServerUs' : 'firstServerThem'
  return { lineup: { ...lineup, [key]: lineup[key] === 'LEFT' ? 'RIGHT' : 'LEFT' } }
}

const history = WebHistory.getInstance()
const listener = new Listener()
const THEMES: Theme[] = ['court', 'aerial', 'midnight', 'sunlight', 'clash', 'arcade']
/** Aerial is a test copy of Court: the same board, but the serve half is shown as seen from above the court. */
const isCourt = (t: Theme) => t === 'court' || t === 'aerial'
const WEB_THEMES: Theme[] = ['aerial', 'court', 'midnight', 'sunlight', 'clash', 'arcade']
const displayTeams = (redFirst = worldEnabled()): [Team, Team] => redFirst ? ['THEM','US'] : ['US','THEM']
const displaySet = (label: string, redFirst: boolean) => redFirst ? String(label||'').replace(/^(\d+)([–-])(\d+)/, '$3$2$1') : label
const WEB_SETTINGS_SCREENS: Screen[] = ['paused','announcer','myvoice','controls','theme','rules','history','help','card','backup','share']
const themeClass = (t: Theme) => t === 'aerial' ? 'theme-court theme-aerial' : `theme-${t}`

// ---------- Small helpers ----------

function useNow(ms: number) {
  const [, set] = useState(0)
  useEffect(() => { const t = setInterval(() => set(x => x + 1), ms); return () => clearInterval(t) }, [ms])
}

const tr = (s: S, en: string, es: string) => T(s.language, en, es)
const voiceLang = (s: S): Lg => s.voiceLanguage ?? s.language ?? 'EN'
const listenLang = (s: S): Lg => s.listenLanguage ?? s.language ?? 'EN'
/** Català is recorded for short calls only. */
const shortOnly = (l: Lg) => l === 'CA'
/** The engine's language code ('en', 'es', 'ca'). */
const code = (l: Lg | null | undefined) => (l ?? 'EN').toLowerCase()

/** Small things the web app keeps for itself (not part of the shared match settings). */
function localKey(k:string){return ['profile','arcadeProfileUsed','teams','worldRigAppearance.v1'].includes(k)?playerKey('pp.'+k):'pp.'+k}
const local = {
  get<T>(k: string, d: T): T { try { const v = localStorage.getItem(localKey(k)); return v == null ? d : JSON.parse(v) } catch { return d } },
  set(k: string, v: unknown) { localStorage.setItem(localKey(k), JSON.stringify(v)) },
}
function useLocal<T>(k: string, d: T): [T, (v: T) => void] {
  const [v, setV] = useState<T>(() => local.get(k, d))
  return [v, (n: T) => { local.set(k, n); setV(n) }]
}
/** Court (the first app's green board) is the default theme; everyone moves to it once, then their own pick stays. */
const themeOf = (): Theme => {
  if (webPresentationAvailable()) {
    const saved = localStorage.getItem('pp.webTheme') as Theme
    if (THEMES.includes(saved)) return saved
    // Court was the previous automatic default, so move that default to Aerial.
    // Preserve other existing choices.
    const previous = localStorage.getItem('pp.theme') as Theme
    const initial: Theme = previous !== 'court' && THEMES.includes(previous) ? previous : 'aerial'
    localStorage.setItem('pp.webTheme', initial)
    return initial
  }
  if (!localStorage.getItem('pp.themeCourt')) { localStorage.setItem('pp.themeCourt', '1'); localStorage.setItem('pp.theme', 'court') }
  return (localStorage.getItem('pp.theme') as Theme) || 'court'
}

type Profile = { name: string; skin: number; hair: number; kit: number; style: number; level: string; country?: string }
const profileOf = (): Profile => local.get('profile', { name: '', skin: 1, hair: 1, kit: 0, style: 1, level: '' })
function playerCountry(name?: string): string {
  const n = (name ?? '').trim().toUpperCase()
  if (!n) return ''
  const online=local.get<Record<string,User>>('competitionPlayers',{})[n]
  if(online)return countryCode(online.country)
  const me = profileOf()
  if (((worldEnabled() || local.get('arcadeProfileUsed', false)) && isProfileName(n)) || (me.name.trim() && n === me.name.trim().toUpperCase())) return countryCode(me.country)
  return countryCode(roster.byName(n)?.country)
}
/** In portrait, the player's own end is nearest the phone holder. The score identities never move. */
function holderTeam(s: S): Team {
  const online=Object.entries(local.get<Record<string,User>>('competitionPlayers',{})).find(([,u])=>u.id===currentUser()?.id)?.[0]
  const me = online||profileOf().name.trim().toUpperCase()
  const name = me || (worldEnabled() || local.get('arcadeProfileUsed', false) ? profileRosterName(me) : '')
  if (!name) return 'US'
  const L = s.lineup ?? {}
  const has = (players: unknown[]) => players.some(n => String(n ?? '').trim().toUpperCase() === name)
  const a = has([L.usLeft, L.usRight]), b = has([L.themLeft, L.themRight])
  return b && !a ? 'THEM' : 'US'
}
function otherTeam(team: Team): Team { return team === 'US' ? 'THEM' : 'US' }
const profileLook = (p: Profile, shirt?: string): Look => ({ skin: SKINS[p.skin], hair: HAIRS[p.hair], shirt: shirt ?? KITS[p.kit], style: STYLES[p.style] })

const setsLabel = (s: S, n: number) => n === 1 ? tr(s, '1 SET', '1 SET') : tr(s, `BEST OF ${n * 2 - 1}`, `AL MEJOR DE ${n * 2 - 1}`)
const DEUCE_RULES = ['ADVANTAGE','GOLDEN_POINT','STAR_POINT']
const kindLabel=(s:S,k:string)=>k==='COMPETITIVE'?tr(s,'COMPETITIVE MATCH','PARTIDO COMPETITIVO'):tr(s,'FRIENDLY MATCH','PARTIDO AMISTOSO')
const ruleLabel = (s: S, r: string) => r === 'STAR_POINT' ? tr(s,'STAR POINT','PUNTO ESTRELLA') : r === 'GOLDEN_POINT' ? tr(s, 'GOLDEN POINT', 'PUNTO DE ORO') : tr(s, 'ADVANTAGE', 'VENTAJA')
function announcerName(s: S) {
  const es = voiceLang(s) === 'ES'
  switch (s.voice) {
    case 'arena': return 'ARENA'
    case 'george': return es ? 'ÁLEX' : 'GEORGE'
    case 'emma': return es ? 'DORA' : 'EMMA'
    case 'mine': return tr(s, 'MY VOICE', 'MI VOZ')
    case 'off': return tr(s, 'SILENT UMPIRE', 'ÁRBITRO EN SILENCIO')
    default: return es ? 'ÁLEX' : 'GEORGE'
  }
}
const backIcon = <svg aria-hidden="true" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="m15 18-6-6 6-6" /></svg>

// Browser tabs skip the splash (the apps keep PRESS START, the studio card and the logo).
// Moving stars stay on the intro, home, choose players and VS screens everywhere, like the website.
const browserOnly = () => !(window as any).PadelNative && !(window as any).Capacitor?.isNativePlatform?.() && !/PadelPopApp/i.test(navigator.userAgent) && !matchMedia('(display-mode: standalone)').matches && !(navigator as any).standalone
// ---------- The app ----------

export function App(props: { onUpdate: { ready: boolean; apply: () => void } }) {
  const match = useMemo(() => new WebMatch(store.active(), store.settings(), Date.now()), [])
  const [settings, setSettings] = useState<S>(() => JSON.parse(match.settingsJson()))
  const [view, setView] = useState<View>(() => JSON.parse(match.view()))
  // Opened from a live score link (gopadelpop.vercel.app/live/CODE): straight to that match's score.
  const [followCode, setFollowCode] = useState<string | null>(() => codeFromPath())
  // Opened from a profile or post link (/u/handle, /p/id): straight to it.
  const [socialStart] = useState(() => routeFromPath())
  const [inviteCode] = useState(()=>inviteFromPath())
  const [playerId,editPlayer]=useState<string|null>(null)
  const [avatarLogin,setAvatarLogin]=useState(false)
  const [competitionOrigin,setCompetitionOrigin]=useState(false)
  const [pendingCompetition,setPendingCompetition]=useState<{code:string;game:string;patch:S}|null>(null)
  const [screen, setScreen] = useState<Screen>(() => {
    if (presentationMode()!=='beta'&&(inviteCode || sessionStorage.getItem('pp.invite'))) return 'competition'
    if (followCode) return 'follow'
    if (socialStart) return 'social'
    // Straight back to the home screen after the app reloads to update itself.
    if (sessionStorage.getItem('pp.skipIntro')) { sessionStorage.removeItem('pp.skipIntro'); return 'home' }
    return browserOnly() ? 'home' : 'intro'
  })
  const [reportId, setReportId] = useState<string | null>(null)
  const [mic, setMic] = useState<'off' | 'listening' | 'paused' | 'error'>('off')
  const [micNote, setMicNote] = useState('')
  const [theme, setThemeState] = useState<Theme>(themeOf)
  const [mode, setModeState] = useState<PresentationMode>(presentationMode)
  const [calm,setCalm]=useLocal('betaCalm',false)
  const setMode = (next: PresentationMode) => { if (!webPresentationAvailable()) return; storePresentationMode(next); setModeState(next) }
  const [toast, setToast] = useState('')
  const [pausedFrom, setPausedFrom] = useState<Screen>('home')
  const [themeFrom, setThemeFrom] = useState<Screen>('paused')
  const [hub, setHub] = useState<Screen>('home')
  const [pausedAt, setPausedAt] = useState(Date.now())
  const sRef = useRef(settings); sRef.current = settings
  const readLater = useRef(0)

  const setTheme = (t: Theme) => { localStorage.setItem(webPresentationAvailable() ? 'pp.webTheme' : 'pp.theme', t); setThemeState(t) }

  /** Runs whatever the engine asked for: speak, save, archive, settings. */
  function flush(quiet = false) {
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
    if (s.voice !== 'off' && !quiet) for (const segs of fx.speak as Seg[][]) void announcer.say(segs, s.voice, voiceLang(s))
    const next=JSON.parse(match.view())
    const linked=compScore.get()
    if(linked && linked.matchId===next.id) {
      // Scores in online events are stored red/left first, while engine US is blue.
      const good=next.winner && linked.patch?.deuceRule===next.deuceRule && next.bestOf===(linked.patch?.setsToWin??0)*2-1 &&
        next.matchKind===linked.patch?.matchKind
      compScore.set({...linked,score:good?next.completedSets.map((x:any)=>[x.them,x.us]):undefined})
    }
    setView(next)
  }

  const now = () => Date.now()
  const act = {
    tap: (team: Team) => { clearTimeout(readLater.current); announcer.unlock(); match.tap(team, now()); flush(); navigator.vibrate?.(30) },
    undo: () => { announcer.unlock(); match.undo(now()); flush(); navigator.vibrate?.([20, 40, 20]) },
    /** A clicker press that joined the pattern before it: take that point back without a word. */
    undoQuiet: () => { announcer.stop(); match.undoQuiet(now()); flush() },
    firstServer: (t: Team) => { announcer.unlock(); match.chooseFirstServer(t, now()); flush() },
    skipServe: () => { match.dismissServe(); setView(JSON.parse(match.view())) },
    editStart: (): Start => JSON.parse(match.editStart()),
    editEngine: match,
    /** Sets the score by hand. Quiet for the inline number edits: the score is read once they settle. */
    setScore: (targetJson: string, quiet = false) => {
      announcer.unlock()
      const ok = match.setScore(targetJson, now()); flush(quiet)
      if (quiet && ok) { clearTimeout(readLater.current); readLater.current = window.setTimeout(() => act.read(), 1300) }
      return ok
    },
    read: () => { announcer.unlock(); match.readScore(now()); flush() },
    /** A new match starts without a word: the board shows who serves. */
    newMatch: () => {
      announcer.unlock(); announcer.stop(); match.newMatch(now());
      // Court positions are established at kickoff, not by a later presentation preference.
      if (webPresentationAvailable()) local.set("scorePresentation", { id: JSON.parse(match.view()).id, redFirst: worldEnabled() || !!pendingCompetition })
      flush(true)
    },
    quit: () => { match.quitMatch(now()); flush() },
    server: (t: Team) => { match.setServer(t, now()); flush() },
    serverPlayer: (t: Team, side: PlayerSide) => {
      const patch = servingPlayerPatch(sRef.current, JSON.parse(match.view()), t, side)
      if (patch) {
        act.settings(patch)
        if(mode==='beta'&&JSON.parse(match.view()).server!==t)act.server(t)
      }
    },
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
  // Korean was dropped: anyone who had picked it goes back to English (and voice / listening follow the app again).
  useEffect(() => {
    const was = (l: unknown) => l === 'KO'
    if (was(settings.language) || was(settings.voiceLanguage) || was(settings.listenLanguage)) {
      act.settings({ ...(was(settings.language) ? { language: 'EN' } : {}), ...(was(settings.voiceLanguage) ? { voiceLanguage: null } : {}), ...(was(settings.listenLanguage) ? { listenLanguage: null } : {}) })
    }
  }, [])
  useEffect(() => { listener.setLang(speechCode(listenLang(settings))) }, [settings.language, settings.listenLanguage])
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

  // The logo sound belongs to the intro: it may finish over the home screen, never later.
  useEffect(() => { if (screen !== 'intro' && screen !== 'home') sfx.stopLogo(0.5) }, [screen])
  // The VS screen has a sound for each move of the animation, and no music.
  useEffect(() => {
    if (screen === 'vs') { sfx.vs(); return () => sfx.stopVs() }
  }, [screen])
  useEffect(() => buttonClicks(), [])
  // The PadelPop watch app: the score goes to the wrist, and the watch's taps score here like taps on the phone.
  const actRef = useRef(act); actRef.current = act
  const viewRef = useRef(view); viewRef.current = view
  // Before the first point the watch shows who can serve with their avatars, drawn here as small pictures.
  const [watchAv, setWatchAv] = useState<string[]>([])
  const avKey = view.askServe ? JSON.stringify(settings.lineup ?? {}) : ''
  useEffect(() => {
    if (!avKey) { setWatchAv([]); return }
    const L = settings.lineup ?? {}, me = profileOf()
    const one = (n: string | undefined, kit: string, fb: string) => {
      const name = (n ?? '').trim().toUpperCase()
      if (!name) return Promise.resolve('')
      return avatarPng(rosterLook(name, kit, fb, me.name && name === me.name.toUpperCase() ? profileLook(me, kit) : undefined))
    }
    let live = true
    Promise.all([one(L.usLeft, C.blue, 'P0'), one(L.usRight, C.blue, 'P1'), one(L.themLeft, C.red, 'P2'), one(L.themRight, C.red, 'P3')])
      .then(a => { if (live) setWatchAv(a) })
    return () => { live = false }
  }, [avKey])
  const avRef = useRef(watchAv); avRef.current = watchAv
  useEffect(() => { publishWatch(watchScore(settings, view, watchAv)) }, [view, settings, watchAv, theme])
  const goRef = useRef<(to: Screen) => void>(() => {})
  useEffect(() => onWatch(cmd => {
    const a = actRef.current, v = viewRef.current, s = sRef.current
    const team = (t: string): Team => t === 'them' ? 'THEM' : 'US'
    const [verb, x, y, z] = cmd.split(':')
    switch (verb) {
      case 'point': if (!v.winner && !v.askServe) a.tap(team(x)); break
      case 'undo': a.undo(); break
      case 'serve': if (v.askServe) a.firstServer(team(x)); else a.server(team(x)); break
      case 'first': {
        // Who serves first, by team and player: the player is the side they play.
        const L = s.lineup ?? {}
        a.settings({ lineup: { ...L, [x === 'them' ? 'firstServerThem' : 'firstServerUs']: y === 'LEFT' ? 'LEFT' : 'RIGHT' } })
        actRef.current.firstServer(team(x))
        break
      }
      case 'serverplayer':
        if ((x === 'us' || x === 'them') && (y === 'LEFT' || y === 'RIGHT')) a.serverPlayer(team(x), y)
        break
      case 'skipserve': a.skipServe(); break
      case 'edit': {
        const kind = x as 'points' | 'games' | 'sets', delta = z === '-1' ? -1 : 1
        if (kind === 'points' && delta > 0) { if (!v.winner) a.tap(team(y)); break }
        const json = step(a.editStart(), kind, team(y), delta, a.editEngine)
        if (json) a.setScore(json, true)
        break
      }
      case 'new': a.newMatch(); goRef.current('score'); break
      case 'more': if (v.winner) a.oneMoreSet(); break
      case 'quit': a.quit(); goRef.current('home'); break
      case 'read': a.read(); break
      case 'voice':
        if (x === 'off' && s.voice !== 'off') { localStorage.setItem('pp.watch.voice', s.voice ?? 'george'); a.settings({ voice: 'off' }) }
        if (x === 'on' && s.voice === 'off') a.settings({ voice: localStorage.getItem('pp.watch.voice') || 'george' })
        break
      case 'vol': announcer.loudness = Math.min(400, Math.max(25, announcer.loudness + (x === '-' ? -25 : 25))); a.read(); break
      case 'lang': if (LANGS.some(l => l.id === x)) a.settings({ voiceLanguage: x }); break
      case 'hello': publishWatch(watchScore(s, v, avRef.current), true); break
    }
  }, json => { try { const m = JSON.parse(json); if (m?.matchId) localStorage.setItem('pp.watch.' + m.matchId, json) } catch {} }), [])
  // Live score sharing: the score goes to the relay, and taps from other phones score here (with the rally count
  // they saw, so a tap on a point that has already moved on is dropped).
  const [share, setShareState] = useState<Share | null>(() => shareStore.get())
  const setShare = (x: Share | null) => { shareStore.set(x); setShareState(x) }
  const liveSnap = useMemo(() => { const { avatars: _a, theme: _t, ...rest } = watchScore(settings, view); return rest }, [view, settings])
  const watchers = useHostRelay(share, liveSnap, cmd => {
    const a = actRef.current, v = viewRef.current
    const [verb, x, n] = cmd.split(':')
    const at = Number(verb === 'undo' ? x : n)
    if (at !== v.rallies) return
    if (verb === 'point' && !v.winner && !v.askServe) a.tap(x === 'them' ? 'THEM' : 'US')
    if (verb === 'undo' && v.rallies > 0) a.undo()
  }, () => { setShare(null); say(tr(sRef.current, 'Live sharing stopped: the link expired.', 'Se dejó de compartir: el enlace caducó.')) })

  // The phone voice is gone: anyone who had it gets George.
  useEffect(() => { if (settings.voice === 'system') act.settings({ voice: 'george' }) }, [])

  const live = view.rallies > 0 && !view.winner
  const say = (m: string) => { setToast(m); setTimeout(() => setToast(''), 3500) }

  const go = (to: Screen, from: Screen = screen) => {
    // Leaving a followed match: the address goes back to the app's own.
    if (from === 'follow' && to !== 'follow' && codeFromPath()) window.history.replaceState(null, '', import.meta.env.BASE_URL)
    if (from === 'competition' && to === 'home' && inviteFromPath()) window.history.replaceState(null,'',import.meta.env.BASE_URL)
    if (to === 'paused' && (from === 'score' || from === 'home')) { setPausedFrom(from); if (from === 'score') setPausedAt(Date.now()) }
    if(to==='add'&&!live)local.set('competitionPlayers',{})
    if (to === 'theme' && from !== 'theme') setThemeFrom(from)
    if (to !== 'social') setAvatarLogin(false)
    if(to!=='competition')editPlayer(null)
    if (to === 'home' || to === 'paused') setHub(to)
    if(from==='vs'&&to!=='score'){if(pendingCompetition)local.set('competitionPlayers',{});setPendingCompetition(null)}
    setScreen(to)
  }
  const back = (): Screen | null => {
    switch (screen) {
      case 'intro': case 'home': return null
      case 'setup': case 'add': return 'home'
      case 'vs': return pendingCompetition ? 'competition' : 'add'
      case 'score': return 'paused'
      case 'paused': return pausedFrom === 'score' ? 'score' : 'home'
      case 'theme': return themeFrom
      case 'report': return 'history'
      case 'myvoice': return 'announcer'
      case 'follow': return 'home'
      case 'shorts': return 'report'
      case 'courtcam': return 'paused'
      case 'train': return trainingNav.back() ? null : 'home'
      case 'competition': return 'home'
      case 'social': case 'card': return competitionOrigin ? 'competition' : 'home'
      default: return hub
    }
  }
  const goBack = () => { const b = back(); if (b) go(b) }

  // The phone's back button / swipe goes to the previous PadelPop screen instead of leaving the app.
  useEffect(() => {
    if (screen !== 'home' && screen !== 'intro' && screen !== 'follow' && screen !== 'social' && window.history.state?.screen !== screen) window.history.pushState({ screen }, '')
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
  goRef.current = to => go(to)
  const startMatch = () => {
    if(pendingCompetition) {
      act.newMatch()
      act.settings(pendingCompetition.patch)
      compScore.set({...pendingCompetition,matchId:JSON.parse(match.view()).id})
      setPendingCompetition(null)
    } else { local.set('competitionPlayers',{});act.newMatch() }
    go('score')
  }
  const startCompetition=(e:Competition,g:Game,users:Record<string,User>)=>{
    const existing=compScore.get()
    if(existing?.code===e.code&&existing.game===g.id&&existing.matchId===view.id&&live){go('score');return}
    if(live){say('Finish or quit the current match first.');return}
    const left=e.teams[g.a],right=e.teams[g.b]
    const ids=[...left,...right]
    const baseName=(id:string|null)=>id?(users[id]?.name||users[id]?.handle||'Player').toUpperCase():'PLAYER'
    const name=(id:string|null)=>ids.filter(x=>baseName(x)===baseName(id)).length>1 ? baseName(id)+' @'+(id?users[id]?.handle||id:'PLAYER') : baseName(id)
    const online:Record<string,User>={}
    for(const id of ids)if(id&&users[id]){
      const u=users[id];online[name(id).toUpperCase()]=u
      if(u.avatar)saveAppearance('account:'+id,{hairstyle:HAIRSTYLES.find(h=>h===u.avatar!.style)||'Short',skin:SKIN_COLORS[u.avatar.skin]||SKIN_COLORS[1],hair:HAIR_COLORS[u.avatar.hair]||HAIR_COLORS[1],kit:KIT_COLORS[u.avatar.kit]||KIT_COLORS[0]})
    }
    local.set('competitionPlayers',e.code.startsWith('local-')?{}:online)
    const patch={usName:e.names[g.b],themName:e.names[g.a],lineup:{usLeft:name(right[0]),usRight:name(right[1]),themLeft:name(left[0]),themRight:name(left[1]),firstServerUs:'RIGHT',firstServerThem:'RIGHT'},setsToWin:(e.bestOf+1)/2,deuceRule:e.deuce,matchKind:e.competitive?'COMPETITIVE':'FRIENDLY',finalSetMatchTiebreak:false}
    setPendingCompetition({code:e.code,game:g.id,patch})
    if(!e.code.startsWith('local-'))local.set('teams',{us:e.names[g.b],them:e.names[g.a]})
    go('vs')
  }

  const common = { s: settings, go }
  const [version,redraw]=useState(0)
  const clubPlayer=(playerId?roster.list().find(x=>x.id===playerId):undefined)
  const closePlayer=()=>{editPlayer(null);redraw(n=>n+1)}
  const beta=mode==='beta'
  let body: ComponentChildren = null
  switch (screen) {
    case 'intro': body = <Intro done={() => { announcer.unlock(); go('home') }} />; break
    case 'home': { const Landing = mode==='beta' ? BetaHome : mode==='arcade' ? WorldHome : Home; body = <Landing {...common} setMode={setMode} signIn={()=>{setAvatarLogin(true);go('social')}} live={live} mic={mic} update={props.onUpdate} follow={c => {
      setFollowCode(c)
      if (!inApp) window.history.replaceState(null, '', `${import.meta.env.BASE_URL}live/${c}`)
      go('follow')
    }} quick={() => {
      if (live) go('score')
      else { act.settings({ matchKind:'FRIENDLY',usName: 'Team A', themName: 'Team B', lineup: { ...(settings.lineup ?? {}), usLeft: '', usRight: '', themLeft: '', themRight: '' } }); startMatch() }
    }} />; break }
    case 'setup': body=<MatchSetup s={settings} back={()=>go('home')} apply={patch=>{act.settings(patch);go('add')}}/>;break
    case 'add': body = <AddPlayers {...common} act={act} back={goBack} />; break
    case 'vs': body = <Vs cup={!!pendingCompetition} s={pendingCompetition?{...settings,...pendingCompetition.patch}:settings} play={startMatch} />; break
    case 'score': body = <Score s={settings} v={view} theme={theme} act={act} mic={mic} micNote={micNote} toggleMic={toggleMic} go={go} />; break
    case 'paused': body = <Paused {...common} v={view} live={live} act={act} theme={theme} from={pausedFrom} since={pausedAt} sharing={share?.code ?? null} mode={mode} setMode={setMode} calm={calm} setCalm={setCalm} />; break
    case 'share': body = <ShareScreen s={settings} share={share} setShare={setShare} watchers={watchers} back={goBack} say={say} />; break
    case 'follow': body = followCode && <LiveView s={settings} code={followCode} back={() => go('home')} />; break
    case 'announcer': body = <Announcer s={settings} act={act} back={goBack} go={go} />; break
    case 'myvoice': body = <MyVoice s={settings} act={act} back={goBack} say={say} stopMic={() => { if (listener.on) { listener.stop(); say(tr(settings, 'Listening paused while you record.', 'Escucha en pausa mientras grabas.')) } }} />; break
    case 'controls': body = <Controls {...common} act={act} theme={theme} mic={mic} toggleMic={toggleMic} back={goBack} />; break
    case 'theme': body = <ThemePicker s={settings} theme={theme} setTheme={setTheme} back={goBack} />; break
    case 'rules': body = <Rules {...common} v={view} act={act} back={goBack} say={say} />; break
    case 'history': body = <History s={settings} resume={mode==='beta' && live ? ()=>go('score') : undefined} open={id => { setReportId(id); go('report') }} back={goBack} />; break
    case 'report': body = reportId && <Report s={settings} id={reportId} back={goBack} say={say} shorts={() => go('shorts')} />; break
    case 'shorts': body = reportId && store.history()[reportId] && <div class="pop"><Bg still /><div class="pop-scroll"><Studio lg={settings.language ?? 'EN'} record={store.history()[reportId]} back={goBack} say={say} /></div></div>; break
    case 'courtcam': body = <CourtCamScreen lg={settings.language ?? 'EN'} voiceOn={listener.on} back={goBack} started={() => go(live || pausedFrom === 'score' ? 'score' : 'paused')} />; break
    case 'help': body = <Help s={settings} back={goBack} />; break
    case 'card': body = <PlayerCard s={settings} back={()=>{goBack();setCompetitionOrigin(false)}} />; break
    case 'backup': body = <Backup s={settings} back={goBack} say={say} />; break
    case 'train': body = <Training lg={settings.language ?? 'EN'} back={() => go('home')} say={say} />; break
    case 'competition': body=beta?<><LocalClub me={profileRosterName()} back={()=>go('home')} start={(c,g)=>{
      const users:Record<string,User>={}
      for(const player of c.teams.flat())if(player)users[player]={id:player,handle:player,name:player,country:playerCountry(player),level:'',side:'',bio:'',club:'',look:null,at:0}
      startCompetition(c,g,users)
    }} play={()=>go(live?'score':'setup')} edit={editPlayer} live={live} version={version}/>
      {playerId!==null&&<PlayerSheet s={settings} entry={clubPlayer?{name:clubPlayer.name,player:clubPlayer}:undefined} saved={closePlayer} close={closePlayer}/>}</>:<CompetitionHub initialCode={inviteFromPath()} back={()=>{setPendingCompetition(null);go('home')}} signIn={()=>{setCompetitionOrigin(true);go('social')}} profile={()=>{setCompetitionOrigin(true);go('card')}} start={startCompetition}/>;break
    case 'social': body = beta&&!avatarLogin?<Journal back={()=>go('home')} matches={()=>go('history')} train={()=>go('train')}/>:<Social avatarLogin={avatarLogin} onAvatarReady={()=>{setAvatarLogin(false);go('card')}} lg={settings.language ?? 'EN'} back={() => {setAvatarLogin(false);go(competitionOrigin?'competition':'home');setCompetitionOrigin(false)}} start={socialStart} say={say} card={myCard()} />; break
  }
  return (
    <div class={`app ${beta&&calm?'beta-still':''} ${themeClass(theme)} ${!['intro','home','add','vs'].includes(screen) ? 'web-no-stars' : ''} ${mode==='beta' ? 'presentation-arcade presentation-beta' : mode==='arcade' ? 'presentation-arcade' : 'presentation-classic'} ${worldEnabled() && WEB_SETTINGS_SCREENS.includes(screen) ? 'web-settings' : ''}`}>
      {body}
      <RecPill lg={settings.language ?? 'EN'} show={screen !== 'courtcam'} open={() => go('courtcam')} say={say} />
      {beta?<PrivateComposer/>:<ComposerHost lg={settings.language ?? 'EN'} say={say} card={myCard()} />}
      {toast && <div class="toast">{toast}</div>}
    </div>
  )
}

/** The Player card, to start an online profile from. */
function myCard(): MyCard {
  const p = profileOf()
  return { name: p.name, level: p.level, look: { skin: p.skin, hair: p.hair, kit: p.kit, style: p.style } }
}

// ---------- Home (HomePop.dc.html) ----------

/** The card avatar shrinks on short landscape phones. */

type HomeProps = { s: S; go: (s: Screen) => void; live: boolean; mic: string; quick: () => void; follow: (code: string) => void; update: { ready: boolean; apply: () => void } } & { setMode: (m: PresentationMode) => void; signIn: () => void }



function HomeMode({s,setMode}: HomeProps) {
  if (!webPresentationAvailable()) return null
  const active = presentationMode()
  return <div class="home-mode" role="group" aria-label={tr(s,'Play mode','Modo de juego')}>
    {(['classic','arcade','beta'] as const).map(m => <button key={m} class={m==='beta'?'it beta-entry':'it'} aria-pressed={active===m}
      onClick={()=>setMode(m)}>{m==='beta'?'Beta':m==='arcade'?'Arcade':tr(s,'Classic','Clásico')}</button>)}
  </div>
}

function Home(p: HomeProps) {
  const { s, go } = p
  const v = useViewport()
  const micLine = (p.mic !== 'off' ? tr(s, 'LISTENING', 'ESCUCHANDO') : !s.voiceEnabled ? tr(s, 'VOICE OFF', 'VOZ APAGADA') : tr(s, 'MIC READY', 'MICRO LISTO'))
    + (s.needWakeWord && s.voiceEnabled ? tr(s, ' · SAY “UMPIRE”', ' · DI “ÁRBITRO”') : '')
  // Everything in one column in the middle of the screen, in both orientations.
  return (
    <div class="pop">
      <Bg />
      <div class={`pop-scroll center-col ${v.portrait ? 'tall' : 'wide'}`}>
        <div class="mid-col">
          <div class="logo-row center"><button class="logo-btn" onClick={() => go('home')} aria-label="PadelPop"><Logo width={v.portrait ? Math.min(300, v.w - 140) : Math.min(260, v.h * 0.6)} /></button><SoundToggle s={s} /></div>
          <HomeMode {...p}/>
          {p.update.ready && <button class="banner-pop it" onClick={p.update.apply}>{tr(s, 'A NEW VERSION IS READY · TAP TO UPDATE', 'HAY UNA VERSIÓN NUEVA · TOCA PARA ACTUALIZAR')}</button>}
          <VoltButton title={tr(s, 'PLAY MATCH', 'JUGAR PARTIDO')} sub={tr(s, 'Add players, then go', 'Añade jugadores y a jugar')} height={v.portrait ? 74 : 56} onClick={() => go('add')} />
          <button class="slant it" onClick={p.quick}>
            <span>{p.live ? tr(s, 'RESUME MATCH', 'SEGUIR PARTIDO') : tr(s, 'QUICK MATCH', 'PARTIDO RÁPIDO')}</span>
            <small>{p.live ? tr(s, 'BACK TO THE SCOREBOARD', 'AL MARCADOR') : tr(s, 'TEAM A VS TEAM B', 'EQUIPO A VS EQUIPO B')}</small>
          </button>
          <Tile class="tile-train" height={v.portrait ? 64 : 48} title={tf(s.language, TW.tile)} sub={tf(s.language, TW.tileSub)} subColor="#7BE33D" onClick={() => go('train')} />
          <div class="tiles2">
            <Tile height={v.portrait ? 64 : 48} title={tr(s,"MATCH CLUB","CLUB DE PARTIDOS")} sub={tr(s,"INVITES · TOURNAMENTS · ELO","INVITACIONES · TORNEOS · ELO")} onClick={()=>go("competition")} class="span2" />
            <Tile height={v.portrait ? 64 : 48} title={sf(s.language, SO.feed)} sub={sf(s.language, SO.tile)} onClick={() => go('social')} class="span2" />
            <Tile height={v.portrait ? 64 : 48} title={tr(s, 'MATCHES', 'PARTIDOS')} sub={tr(s, 'HISTORY', 'HISTORIAL')} onClick={() => go('history')} />
            <Tile height={v.portrait ? 64 : 48} title={tr(s, 'SETTINGS', 'AJUSTES')} sub={tr(s, 'CONTROLS · VOICE', 'CONTROLES · VOZ')} onClick={() => go('paused')} />
          </div>
          <button class="status it country-profile-link" onClick={() => go('card')}>{tr(s, 'MY AVATAR', 'MI AVATAR')}{profileOf().name ? <> · <NameFlag name={profileOf().name} country={profileOf().country} lg={s.language}/></> : ''}</button>
          <div class="chips center">
            <button class="status it" onClick={() => go('controls')}><i class={p.mic !== 'off' ? 'ok' : ''} />{micLine}</button>
            {!v.portrait && <FollowButton s={s} open={p.follow} />}
            {!v.portrait && <InstallButton s={s} />}
            {!v.portrait && <AndroidAppButton s={s} />}
            {!v.portrait && <WatchAppButton s={s} />}
          </div>
          {v.portrait && <FollowButton s={s} open={p.follow} />}
          {v.portrait && <InstallButton s={s} />}
          {v.portrait && <AndroidAppButton s={s} />}
          {v.portrait && <WatchAppButton s={s} />}
          <a class="pp-privacy" href={(inApp ? 'https://gopadelpop.vercel.app' : '') + '/privacy.html'} target={inApp ? '_blank' : undefined}>{sf(s.language, SO.privacy)}</a>
        </div>
      </div>
    </div>
  )
}

/** The browser homepage is a personal world. The native and installed PWA home remains untouched. */
function MatchSetup({s,back,apply}:{s:S;back:()=>void;apply:(v:S)=>void}){
 const [kind,pick]=useState(s.matchKind||'FRIENDLY'),[sets,format]=useState(s.setsToWin||2),[rule,change]=useState(s.deuceRule||'ADVANTAGE')
 return <div class="pop"><Bg still/><div class="pop-scroll"><div class="cards pp-local">
 <Header title={tr(s,'CREATE MATCH','CREAR PARTIDO')} back={back}/>
 <div class="pp-banner match"><b class="it">{tr(s,'LOCAL MATCH','PARTIDO LOCAL')}</b><small>{tr(s,'Play with simulated profiles','Juega con perfiles simulados')}</small></div>
 <section><h3 class="it">{tr(s,'MATCH TYPE','TIPO')}</h3><div class="pp-list">{['FRIENDLY','COMPETITIVE'].map(k=><button aria-pressed={kind===k} onClick={()=>pick(k)}>{kindLabel(s,k)}</button>)}</div>
 <h3 class="it">{tr(s,'FORMAT','FORMATO')}</h3><div class="pp-list">{[1,2,3].map(n=><button aria-pressed={sets===n} onClick={()=>format(n)}>{setsLabel(s,n)}</button>)}</div>
 <h3 class="it">{tr(s,'AT 40–40','EN 40–40')}</h3><div class="pp-list">{DEUCE_RULES.map(r=><button aria-pressed={rule===r} onClick={()=>change(r)}>{ruleLabel(s,r)}</button>)}</div>
 </section><Lobby onGo={()=>apply({setsToWin:sets,matchKind:kind,deuceRule:rule})}/><button class="run it" onClick={()=>apply({setsToWin:sets,matchKind:kind,deuceRule:rule})}>{tr(s,'CHOOSE PLAYERS','ELIGE JUGADORES')} ▶</button>
 </div></div></div>
}
function BetaHome(p: HomeProps) {
  const {s,go}=p
  const account=useMe()
  const profile=profileOf()
  const named=!!(account || local.get<Record<string,unknown>>('worldRigAppearance.v1',{})?.profile || profile.name || profile.country || local.get('arcadeProfileUsed',false))
  const tools=useRef<HTMLDialogElement>(null)
  const play=useRef<HTMLDialogElement>(null)
  const start=()=>p.live ? p.quick() : play.current?.showModal()
  const title=p.live ? tr(s,'RESUME MATCH','SEGUIR PARTIDO') : tr(s,'PLAY MATCH','JUGAR PARTIDO')
  const select=(title:string,subtitle:string,action:()=>void)=>(
    <button class="world-nav-action" onClick={action}><span><b class="it">{title}</b><small>{subtitle}</small></span><i class="play-arrow" aria-hidden="true"/></button>
  )
  const close=(ref:typeof tools)=><button aria-label={tr(s,'Close','Cerrar')} onClick={()=>ref.current?.close()}>×</button>
  return <div class="pop beta-home">
    <Bg/>
    <div class="beta-shell">
      <header class="world-top">
        <button class="world-brand" aria-label="PadelPop" onClick={()=>go('home')}><WorldLogo/></button>
        <HomeMode {...p}/>
        <div class="world-top-tools"><SoundToggle s={s}/><button class="beta-tools" aria-label={tr(s,'Menu','Menú')} onClick={()=>tools.current?.showModal()}>☰</button></div>
      </header>
      {p.update.ready && <button class="banner-pop it" onClick={p.update.apply}>{tr(s,'UPDATE AVAILABLE','ACTUALIZACIÓN DISPONIBLE')}</button>}
      <main class="beta-hub">
        <div class="beta-stage">
          <div class="pp-earth"><WorldGlobe/></div>
          <Athlete value={readAppearance('profile',profileLook(profile))} interactive es={s.language==='ES'}/>
          <button class="beta-player it" onClick={()=>account || named ? go('card') : p.signIn()}>
            {profile.name && <NameFlag name={profile.name} country={profile.country} lg={s.language}/>}
            <span>{account || named ? tr(s,'EDIT AVATAR','EDITAR AVATAR') : tr(s,'SIGN IN · CREATE AVATAR','ENTRAR · CREAR AVATAR')}</span>
          </button>
        </div>
        <section class="beta-actions">
          <h1 class="it">{tr(s,'Find your','Encuentra tu')} <em>{tr(s,'game.','juego.')}</em></h1>
          <button class="world-play it beta-start" onClick={start}>{title}<i class="play-arrow"/></button>
          <div class="beta-pair">
            <button onClick={()=>p.live?go('paused'):p.quick()}>{p.live?tr(s,'Match settings','Ajustes'):tr(s,'Quick score','Marcador rápido')}</button>
            <button onClick={()=>go('competition')}>{tr(s,'Match Club','Club de partidos')}</button>
          </div>
          <nav aria-label={tr(s,'Main navigation','Navegación principal')}>
            <button onClick={()=>go('train')}><svg viewBox="0 0 24 24"><path d="M3 9v6m4-9v12m10-12v12m4-9v6M7 12h10"/></svg>{tf(s.language,TW.tile)}</button>
            <button onClick={()=>go('social')}><svg viewBox="0 0 24 24"><path d="M4 4h16v13H9l-5 4zM8 9h8M8 13h5"/></svg>{tr(s,'Activity','Actividad')}</button>
            <button onClick={()=>go('history')}><svg viewBox="0 0 24 24"><path d="M4 5h16v15H4zM4 10h16M8 3v4m8-4v4"/></svg>{tr(s,'Matches','Partidos')}</button>
            <button onClick={()=>go('paused')}><svg viewBox="0 0 24 24"><path d="M3 8h18M3 16h18M8 5v6M16 13v6"/></svg>{tr(s,'Settings','Ajustes')}</button>
          </nav>
        </section>
      </main>
      <dialog class="play-sheet beta-sheet" ref={play} aria-labelledby="beta-play-title" onClick={e=>{if(e.target===play.current)play.current?.close()}}>
        <div><header><h2 id="beta-play-title" class="it">{tr(s,'PLAY','JUGAR')}</h2>{close(play)}</header><Art/>
          {select(tr(s,'CREATE MATCH','CREAR PARTIDO'),tr(s,'Choose players and match rules','Elige jugadores y reglas'),()=>go('setup'))}
          {select(tr(s,'QUICK SCORE','MARCADOR RÁPIDO'),tr(s,'Start without signing in','Juega sin registrarte'),p.quick)}
          {select(tr(s,'MATCH CLUB','CLUB DE PARTIDOS'),tr(s,'Local players, cups and standings','Jugadores y torneos locales'),()=>go('competition'))}
          <Lobby join onGo={()=>go('add')}/>
        </div>
      </dialog>
      <dialog class="play-sheet beta-sheet" ref={tools} aria-label={tr(s,'Menu','Menú')} onClick={e=>{if(e.target===tools.current)tools.current?.close()}}>
        <div><header><h2 class="it">PadelPop</h2>{close(tools)}</header>
          {select(tr(s,'SETTINGS','AJUSTES'),tr(s,'Mode, rules and controls','Modo, reglas y controles'),()=>go('paused'))}
          {select(tr(s,'MY AVATAR','MI AVATAR'),tr(s,'Customize on this device','Personaliza en este dispositivo'),()=>go('card'))}
          {account?select(tr(s,'SIGN OUT','SALIR'),'@'+account.handle,()=>{tools.current?.close();void signOut()}):select(tr(s,'SIGN IN','ENTRAR'),'PadelPop',p.signIn)}
          <InstallButton s={s}/><AndroidAppButton s={s}/><WatchAppButton s={s}/>
          <a class="pp-privacy" href="/privacy.html">{sf(s.language,SO.privacy)}</a>
        </div>
      </dialog>
    </div>
  </div>
}

function WorldHome(p: HomeProps) {
  const {s,go}=p
  const v=useViewport()
  const profile=profileOf()
  const [menu,setMenu]=useState(false)
  const micLine = p.mic !== 'off' ? tr(s,'LISTENING','ESCUCHANDO') : !s.voiceEnabled ? tr(s,'VOICE OFF','VOZ APAGADA') : tr(s,'MIC READY','MICRO LISTO')
  const action=(icon:string,title:string,sub:string,onClick:()=>void)=>(
    <button class="world-nav-action" onClick={onClick}><span class="world-nav-icon" aria-hidden="true">{icon}</span><span><b class="it">{title}</b><small>{sub}</small></span><i aria-hidden="true">›</i></button>
  )
  const dialog=useRef<HTMLDialogElement>(null)
  const play=()=>{if(p.live) p.quick(); else dialog.current?.showModal()}
  const account=useMe()
  const label=p.live?tr(s,'RESUME MATCH','SEGUIR PARTIDO'):tr(s,'PLAY','JUGAR')
  const routes = [
    ['train',tf(s.language,TW.tile),'M3 9v6m4-9v12m10-12v12m4-9v6M7 12h10'],
    ['social',sf(s.language,SO.feed),'M4 4h16v13H9l-5 4zM8 9h8M8 13h5'],
    ['history',tr(s,'Matches','Partidos'),'M4 5h16v15H4zM4 10h16M8 3v4m8-4v4']
  ] as const
  return <div class="pop world-home">
    <Bg/>
    <div class="world-home-shell">
      <header class="world-top">
        <button class="world-brand" onClick={()=>go('home')} aria-label="PadelPop"><WorldLogo/></button>
        <HomeMode {...p}/><div class="world-top-tools"><SoundToggle s={s}/><button class="world-menu-toggle it" onClick={()=>setMenu(!menu)} aria-expanded={menu} aria-label={tr(s,'Menu','Menú')}>☰</button></div>
      </header>
      <aside class={'world-nav '+(menu?'open':'')} aria-label={tr(s,'Main navigation','Navegación principal')}>
        {p.update.ready && <button class="banner-pop it" onClick={p.update.apply}>{tr(s,'UPDATE AVAILABLE','ACTUALIZACIÓN DISPONIBLE')}</button>}
        <button class="world-play world-action it" onClick={play}>{label} <i class="play-arrow" aria-hidden="true"/></button>
        {!p.live && action('⚡',tr(s,'QUICK SCORE','MARCADOR RÁPIDO'),tr(s,'Team A vs Team B','Equipo A vs Equipo B'),p.quick)}
        {action('✦',tr(s,'MATCH CLUB','CLUB DE PARTIDOS'),tr(s,'Invites · tournaments · ELO','Invitaciones · torneos · ELO'),()=>go('competition'))}
        {action('◎',tf(s.language,TW.tile),tf(s.language,TW.tileSub),()=>go('train'))}
        {action('♧',sf(s.language,SO.feed),sf(s.language,SO.tile),()=>go('social'))}
        {action('▤',tr(s,'MATCHES','PARTIDOS'),tr(s,'History & results','Historial y resultados'),()=>go('history'))}
        {action('⚙',tr(s,'SETTINGS','AJUSTES'),tr(s,'Controls & voice','Controles y voz'),()=>go('paused'))}
        <div class="world-nav-utilities">
          <button class="status it" onClick={()=>go('controls')}><i class={p.mic!=='off'?'ok':''}/>{micLine}</button>
          <FollowButton s={s} open={p.follow}/>
          <InstallButton s={s}/>
          <AndroidAppButton s={s}/>
          <WatchAppButton s={s}/>
          <a class="pp-privacy" href="/privacy.html">{sf(s.language,SO.privacy)}</a>
        </div>
      </aside>
      <main class="world-hero">
        <div class="world-orbit" aria-hidden="true"/>
        <div class="world-planet-wrap">
          <WorldGlobe/>
          <div class="world-player">
            <div class="world-avatar-idle"><WorldAvatar avatarKey="profile" personalKit look={profileLook(profile)} size={Math.round(Math.max(110,Math.min(v.w*.30,v.h*.33,320)))} pose="idle" label={profile.name||tr(s,'Player','Jugador')}/></div>
            <div class="world-player-shadow" aria-hidden="true"/>
            {(profile.name || profile.country) && <span class="world-player-name it"><NameFlag name={profile.name || tr(s,'YOUR PLAYER','TU JUGADOR')} country={profile.country} lg={s.language}/></span>}
            <button class="world-edit it" onClick={()=>account || profile.name || local.get('arcadeProfileUsed',false) ? go('card') : p.signIn()}>
              {account || profile.name || local.get('arcadeProfileUsed',false) ? tr(s,'EDIT AVATAR','EDITAR AVATAR') : tr(s,'SIGN IN · CREATE AVATAR','ENTRAR · CREAR AVATAR')}
            </button>
          </div>
        </div>
        <button class="world-mobile-play world-play world-action it" onClick={play}>{label} <i class="play-arrow" aria-hidden="true"/></button>
        <nav class="play-dock" aria-label={tr(s,'Shortcuts','Accesos rápidos')}>
          <button onClick={()=>p.live ? go('paused') : p.quick()} aria-label={p.live?tr(s,'Settings','Ajustes'):tr(s,'Quick score','Marcador rápido')}>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d={p.live?'M3 8h18M3 16h18M8 5v6M16 13v6':'M14 2 4 14h7l-1 8 10-12h-7z'}/></svg>
            {p.live?tr(s,'Settings','Ajustes'):tr(s,'Score','Marcar')}
          </button>
          {routes.map(([to,title,path],i)=><button key={to} onClick={()=>go(to)} style={{gridColumn:i===0?2:i+3}}>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d={path}/></svg>{title}
          </button>)}
          <button class="world-play it" onClick={play}>{p.live?tr(s,'Resume','Seguir'):label} <i class="play-arrow" aria-hidden="true"/></button>
        </nav>
      </main>
      <dialog ref={dialog} class="play-sheet" aria-labelledby="play-heading" onClick={e=>{if(e.target===dialog.current)dialog.current?.close()}}>
        <div>
          <header><h2 class="it" id="play-heading">{tr(s,'PLAY','JUGAR')}</h2>
            <button aria-label={tr(s,'Close','Cerrar')} onClick={()=>dialog.current?.close()}>×</button></header>
          <button class="world-play it" onClick={()=>go('add')}>{tr(s,'CREATE MATCH','CREAR PARTIDO')} <i class="play-arrow" aria-hidden="true"/></button>
          {action('⚡',tr(s,'QUICK SCORE','MARCADOR RÁPIDO'),tr(s,'No players or sign-in needed','Sin jugadores ni registro'),p.quick)}
          {action('✦',tr(s,'MATCH CLUB','CLUB DE PARTIDOS'),tr(s,'Invite players · join · tournaments','Invitar · unirse · torneos'),()=>go('competition'))}
        </div>
      </dialog>
    </div>
  </div>
}

/** "Install on phone / iPad": the browser's own install where it has one, else the steps for this device. Hidden once installed. */
function InstallButton(p: { s: S }) {
  const { s } = p
  const [evt, setEvt] = useState<any>((window as any).__installPrompt ?? null)
  const [help, setHelp] = useState(false)
  const [done, setDone] = useState(false)
  useEffect(() => {
    const h = (e: any) => { e.preventDefault(); (window as any).__installPrompt = e; setEvt(e) }
    const ok = () => setDone(true)
    window.addEventListener('beforeinstallprompt', h)
    window.addEventListener('appinstalled', ok)
    return () => { window.removeEventListener('beforeinstallprompt', h); window.removeEventListener('appinstalled', ok) }
  }, [])
  const standalone = matchMedia('(display-mode: standalone)').matches || (navigator as any).standalone
  if (standalone || done || inAndroidApp()) return null
  const ua = navigator.userAgent
  const ipad = /ipad/i.test(ua) || (/macintosh/i.test(ua) && navigator.maxTouchPoints > 1)
  const ios = ipad || /iphone|ipod/i.test(ua)
  const device = ipad ? 'iPad' : ios ? 'iPhone' : tr(s, 'phone', 'móvil')
  const click = async () => {
    if (evt) { evt.prompt(); const r = await evt.userChoice; (window as any).__installPrompt = null; setEvt(null); if (r?.outcome === 'accepted') setDone(true); return }
    setHelp(true)
  }
  return (
    <>
      <button class="install-btn it" onClick={click}>
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3v12m0 0-5-5m5 5 5-5M5 21h14" /></svg>
        {tr(s, `INSTALL ON ${device.toUpperCase()}`, `INSTALAR EN ${device.toUpperCase()}`)}
      </button>
      {help && (
        <div class="dim" onClick={e => e.target === e.currentTarget && setHelp(false)}>
          <div class="dlg ok" role="dialog" aria-modal="true">
            <h2 class="it">{tr(s, `INSTALL ON ${device.toUpperCase()}`, `INSTALAR EN ${device.toUpperCase()}`)}</h2>
            {ios ? (
              <p>{tr(s, ipad ? 'In Safari, tap Share (the square with the arrow up) at the top, then “Add to Home Screen”, then Add. PadelPop opens full screen from your home screen and works offline.'
                : 'In Safari, tap Share (the square with the arrow up) at the bottom, then “Add to Home Screen”, then Add. PadelPop opens full screen from your home screen and works offline.',
                `En Safari, toca Compartir (el cuadrado con la flecha)${ipad ? ' arriba' : ' abajo'}, luego “Añadir a pantalla de inicio” y Añadir. PadelPop se abre a pantalla completa y funciona sin conexión.`)}</p>
            ) : (
              <p>{tr(s, 'Open the browser menu (⋮ at the top right) and tap “Install app” or “Add to Home screen”. PadelPop then opens full screen and works offline.',
                'Abre el menú del navegador (⋮ arriba a la derecha) y toca “Instalar aplicación” o “Añadir a pantalla de inicio”. PadelPop se abre a pantalla completa y funciona sin conexión.')}</p>
            )}
            <div class="btns"><button class="keep it" onClick={() => setHelp(false)}>{tr(s, 'GOT IT', 'ENTENDIDO')}</button></div>
          </div>
        </div>
      )}
    </>
  )
}

declare const __APK_MB__: number
/** True inside PadelPop 4, the Android app that wraps this page. */
const inAndroidApp = () => /PadelPopApp\//.test(navigator.userAgent)

/** "Get the Android app": downloads the latest PadelPop 4 APK. Hidden on iPhone/iPad and inside the app itself. */
function AndroidAppButton(p: { s: S }) {
  const { s } = p
  const [open, setOpen] = useState(false)
  const ua = navigator.userAgent
  const apple = /iphone|ipad|ipod/i.test(ua) || (/macintosh/i.test(ua) && navigator.maxTouchPoints > 1)
  if (!__APK_MB__ || apple || inAndroidApp()) return null
  const android = /android/i.test(ua)
  const icon = <svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M6 9h12v8a1.5 1.5 0 0 1-1.5 1.5H15V21a1.2 1.2 0 0 1-2.4 0v-2.5h-1.2V21A1.2 1.2 0 0 1 9 21v-2.5H7.5A1.5 1.5 0 0 1 6 17zm-2.2 0a1.2 1.2 0 0 1 1.2 1.2v5a1.2 1.2 0 0 1-2.4 0v-5A1.2 1.2 0 0 1 3.8 9m16.4 0a1.2 1.2 0 0 1 1.2 1.2v5a1.2 1.2 0 0 1-2.4 0v-5A1.2 1.2 0 0 1 20.2 9M8.2 3.1l1.1 1.8A6.4 6.4 0 0 1 12 4.3c1 0 1.9.2 2.7.6l1.1-1.8a.4.4 0 0 1 .7.4l-1.1 1.8A5.9 5.9 0 0 1 18 8H6a5.9 5.9 0 0 1 2.6-2.7L7.5 3.5a.4.4 0 0 1 .7-.4M9.5 6a.7.7 0 1 0 0 1.4.7.7 0 0 0 0-1.4m5 0a.7.7 0 1 0 0 1.4.7.7 0 0 0 0-1.4" /></svg>
  return (
    <>
      <button class="install-btn it" onClick={() => setOpen(true)}>{icon}{tr(s, 'GET THE ANDROID APP', 'DESCARGAR APP ANDROID')}</button>
      {open && (
        <div class="dim" onClick={e => e.target === e.currentTarget && setOpen(false)}>
          <div class="dlg ok" role="dialog" aria-modal="true">
            <h2 class="it">{tr(s, 'PADELPOP FOR ANDROID', 'PADELPOP PARA ANDROID')}</h2>
            <p>{tr(s, 'The same PadelPop as here, as an Android app. It also reads a clicker that only sends volume up or down.',
              'El mismo PadelPop que aquí, como app de Android. Además lee los mandos que solo suben o bajan el volumen.')}</p>
            <p>{android ? tr(s, 'Tap Download, open the file, and allow your browser to install apps if Android asks. Install it again later to update.',
              'Toca Descargar, abre el archivo y deja que el navegador instale apps si Android lo pide. Para actualizar, vuelve a instalarla.')
              : tr(s, 'Open this page on your Android phone to install it there, or download the file and copy it to the phone.',
              'Abre esta página en tu móvil Android para instalarla allí, o descarga el archivo y cópialo al móvil.')}</p>
            <div class="btns">
              <button class="later it" onClick={() => setOpen(false)}>{tr(s, 'NOT NOW', 'AHORA NO')}</button>
              <a class="keep it" href={`${import.meta.env.BASE_URL}PadelPop.apk`} download="PadelPop.apk" onClick={() => setOpen(false)}>{tr(s, `DOWNLOAD · ${__APK_MB__} MB`, `DESCARGAR · ${__APK_MB__} MB`)}</a>
            </div>
          </div>
        </div>
      )}
    </>
  )
}

declare const __WATCH_MB__: number
/** "Get the watch app": downloads PadelPop for Wear OS watches. Hidden on iPhone/iPad and inside the app itself. */
function WatchAppButton(p: { s: S }) {
  const { s } = p
  const [open, setOpen] = useState(false)
  const ua = navigator.userAgent
  const apple = /iphone|ipad|ipod/i.test(ua) || (/macintosh/i.test(ua) && navigator.maxTouchPoints > 1)
  if (!__WATCH_MB__ || apple || inAndroidApp()) return null
  const icon = <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" aria-hidden="true"><path d="M9 2h6l1 4M9 2 8 6m1 16h6l1-4m-7 4-1-4" /><circle cx="12" cy="12" r="6" fill="currentColor" stroke="none" /><path d="M12 9.5V12l1.6 1" stroke="#1a1033" /></svg>
  return (
    <>
      <button class="install-btn it" onClick={() => setOpen(true)}>{icon}{tr(s, 'GET THE WATCH APP', 'APP PARA EL RELOJ')}</button>
      {open && (
        <div class="dim" onClick={e => e.target === e.currentTarget && setOpen(false)}>
          <div class="dlg ok" role="dialog" aria-modal="true">
            <h2 class="it">{tr(s, 'PADELPOP FOR YOUR WATCH', 'PADELPOP PARA TU RELOJ')}</h2>
            <p>{tr(s, 'For Wear OS watches like the Pixel Watch. It shows the score, scores with a tap, and counts swings and heart rate. It works with the PadelPop Android app open on your phone.',
              'Para relojes Wear OS como el Pixel Watch. Muestra el marcador, apunta con un toque y cuenta golpes y pulsaciones. Funciona con la app PadelPop de Android abierta en el móvil.')}</p>
            <p>{tr(s, 'Download it on a computer and install it on the watch with adb (Wireless debugging on the watch, then adb pair, adb connect and adb install).',
              'Descárgala en un ordenador e instálala en el reloj con adb (Depuración inalámbrica en el reloj, luego adb pair, adb connect y adb install).')}</p>
            {/android/i.test(ua) && <p style={{ color: '#FF8A9B', fontWeight: 700 }}>{tr(s, 'Do not open this file on your phone: it would replace the PadelPop phone app and stop it from opening. For the phone, use GET THE ANDROID APP.',
              'No abras este archivo en el móvil: sustituiría la app PadelPop del móvil y dejaría de abrirse. Para el móvil, usa DESCARGAR APP ANDROID.')}</p>}
            <div class="btns">
              <button class="later it" onClick={() => setOpen(false)}>{tr(s, 'NOT NOW', 'AHORA NO')}</button>
              <a class="keep it" href={`${import.meta.env.BASE_URL}PadelPopWatch.apk`} download="PadelPopWatch.apk" onClick={() => setOpen(false)}>{tr(s, `DOWNLOAD · ${__WATCH_MB__} MB`, `DESCARGAR · ${__WATCH_MB__} MB`)}</a>
            </div>
          </div>
        </div>
      )}
    </>
  )
}

/** Sound on or off for the app's music and effects. The umpire's voice has its own setting (Announcer). */
function SoundToggle(p: { s: S }) {
  const [muted, setMuted] = useState(music.muted)
  const flip = () => { music.unlock(); music.setMuted(!muted); setMuted(!muted) }
  return (
    <button class={`sound-btn ${muted ? 'off' : ''}`} onClick={flip} aria-pressed={!muted}
      aria-label={muted ? tr(p.s, 'Sound off. Tap to turn it on', 'Sonido apagado. Toca para encenderlo') : tr(p.s, 'Sound on. Tap to turn it off', 'Sonido encendido. Toca para apagarlo')}>
      <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <path d="M4 9h4l5-4v14l-5-4H4z" fill="currentColor" />
        {muted ? <path d="m17 9 5 6m0-6-5 6" /> : <><path d="M16.5 8.5a5 5 0 0 1 0 7" /><path d="M19.5 5.5a9 9 0 0 1 0 13" /></>}
      </svg>
    </button>
  )
}

// ---------- Character select (replaces Add players) ----------

type Entry = { name: string; player?: Player; isMe?: boolean }

function AddPlayers(p: { s: S; go: (s: Screen) => void; act: any; back: () => void }) {
  const { s, act } = p
  const v = useViewport()
  const world = worldEnabled()
  // Every new match starts with four empty slots; the saved players wait in the roster below.
  const [names, setNames] = useState<string[]>(()=>presentationMode()==='beta'?takeLineup():['','','',''])
  useEffect(()=>{if(presentationMode()==='beta')sessionStorage.removeItem(playerKey('pp.nextLineup'))},[])
  const [at, setAt] = useState(()=>Math.max(0,names.indexOf('')))
  const [sheet, setSheet] = useState<{ entry?: Entry } | null>(null)
  const [ver, setVer] = useState(0)
  useEffect(() => roster.onChange(() => setVer(x => x + 1)), [])
  const me = profileOf()
  // Everyone you can pick: you, the roster, then everyone you have played with in PadelPop before.
  const entries = useMemo(() => {
    const seen = new Set<string>(), out: Entry[] = []
    const add = (raw: string | undefined, player?: Player) => {
      const n = (raw ?? '').trim().toUpperCase()
      if (!n || seen.has(n)) return
      seen.add(n); out.push({ name: n, player: player ?? roster.byName(n) })
    }
    if(world || me.name.trim()){
      const name=world?profileRosterName(me.name):me.name.trim().toUpperCase()
      seen.add(name);out.push({name,isMe:true})
    }
    for (const pl of roster.list()) add(pl.name, pl)
    if(presentationMode()!=='beta')for (const r of Object.values<any>(store.history()).sort((a, b) => b.startedAt - a.startedAt)) {
      const l = r.lineup ?? {}
      for (const n of [l.usLeft, l.usRight, l.themLeft, l.themRight]) add(n)
    }
    for (const n of names) add(n)
    return out
  }, [ver, names, me.name, world])
  const look = (n: string, kit: string, fb: string) =>
    world&&isProfileName(n)?profileLook(me,kit):rosterLook(n, kit, fb, me.name && n === me.name.toUpperCase() ? profileLook(me, kit) : undefined)
  // Display red (THEM) first in the world preview, while preserving the engine's US=blue / THEM=red identity.
  const kitOf = (i: number) => (world ? i < 2 : i >= 2) ? [C.red, C.redDeep] : [C.blue, C.blueDeep]
  const beta=presentationMode()==='beta'
  const [picking,setPicking]=useState(names.includes(''))
  const chooseSeat=(i:number)=>{setAt(i);setPicking(true)}
  const pick = (name: string) => {
    const a = names.slice()
    const prev = a.indexOf(name)
    if (prev >= 0 && prev !== at) a[prev] = a[at]
    a[at] = name
    setNames(a)
    if(beta)setPicking(a.includes(''))
    for (let k = 1; k <= 4; k++) { const j = (at + k) % 4; if (!a[j]) { setAt(j); return } }
  }
  const tapSlot = (i: number) => {
    if (i === at && names[i]) { const a = names.slice(); a[i] = ''; setNames(a) }
    setAt(i)
  }
  // The world preview presents Red on the left and Blue on the right, matching the cinematic intro.
  const colW = Math.max(70, Math.floor((Math.min(v.w, world ? 1650 : 1400) - 32) * 0.23))
  const fsz = Math.round(world ? (v.portrait ? Math.min(colW * 1.35, v.h * .23) : Math.min(colW * 1.03, v.h * .30)) : v.portrait ? Math.min(colW * 1.7, v.h * 0.3) : Math.min(colW * 1.22, v.h * 0.42))
  const overlap = world ? 0 : Math.round(fsz * 0.26)
  const fighter = (i: number) => {
    const [kit] = kitOf(i)
    const n = names[i], onRight = i >= 2
    return (
      <button class={`cs-f ${onRight ? 'r' : 'l'} ${at === i ? 'on' : ''} ${n ? '' : 'empty'} ${world && (i === 1 || i === 2) ? 'world-back-fighter' : ''}`} style={{ '--c': kit, left: `${(world ? [7, 26, 51, 70] : [0, 23, 54, 77])[i]}%`, '--ov': `${overlap}px` } as any}
        onClick={() => tapSlot(i)} aria-pressed={at === i}
        aria-label={`P${i + 1}, ${i % 2 === 0 ? tr(s, 'left', 'izquierda') : tr(s, 'right', 'derecha')}: ${n || tr(s, 'empty', 'vacío')}`}>
        <span class="cs-glow" aria-hidden="true" />
        <div key={n || `empty${i}`} class={`cs-fig ${onRight ? 'inR' : 'inL'}`} style={{ animationDelay: `${(i % 2) * 0.08}s` }}>
          <div class="cs-breathe" style={{ animationDelay: `${-i * 0.7}s` }}>
            <div style={{ transform: onRight && n ? 'scaleX(-1)' : undefined }}>
              {n ? (world ? <WorldAvatar look={look(n, kit, `P${i}`)} size={fsz} pose="ready" label={n} avatarKey={avatarKey(n)}/> : <Avatar look={look(n, kit, `P${i}`)} size={fsz} bg={null} turn={1} label={n}/>)
                : <span class="cs-ghost it" style={{ width: fsz * 0.62, height: fsz * 0.62, fontSize: fsz * 0.3 }}>?</span>}
            </div>
          </div>
        </div>
        <span class="cs-cap">
          <span class="cs-pos it">P{i + 1} · {i % 2 === 0 ? tr(s, 'LEFT', 'IZQ') : tr(s, 'RIGHT', 'DER')}</span>
          <span class="cs-name it"><NameFlag name={n || '?'} country={playerCountry(n)} lg={s.language}/></span>
        </span>
      </button>
    )
  }
  // Hold a player (or right-click) to edit them.
  const held = useRef<{ t: number; fired: boolean }>({ t: 0, fired: false })
  const tile = (e: Entry) => {
    const i = names.indexOf(e.name)
    const [kit, deep] = i >= 0 ? kitOf(i) : [C.violet, '#1A1440']
    const edit = () => { held.current.fired = true; setSheet({ entry: e }) }
    return (
      <button class={`cs-tile ${i >= 0 ? 'in' : ''} ${world&&e.isMe?'cs-own':''}`} style={{ '--c': kit } as any} role="listitem"
        onPointerDown={() => { held.current.fired = false; clearTimeout(held.current.t); held.current.t = window.setTimeout(edit, 550) }}
        onPointerUp={() => clearTimeout(held.current.t)} onPointerLeave={() => clearTimeout(held.current.t)}
        onContextMenu={ev => { ev.preventDefault(); clearTimeout(held.current.t); edit() }}
        onClick={() => { if (!held.current.fired) pick(e.name) }}
        aria-label={`${e.name}${world&&e.isMe?' · '+tr(s,'YOUR AVATAR','TU AVATAR'):''}${i >= 0 ? `, P${i + 1}` : ''}`}>
        {world ? <WorldAvatar look={look(e.name, kit, e.name)} size={v.portrait ? 58 : 72} pose="idle" portrait label={e.name} avatarKey={e.isMe?'profile':avatarKey(e.name)} personalKit={i<0}/> : <Avatar look={look(e.name, kit, e.name)} size={v.portrait ? 58 : 72} bg={deep} label={e.name} />}
        {i >= 0 && <span class="cs-badge it">P{i + 1}</span>}
        <span class="cs-tn it"><NameFlag name={e.name} country={playerCountry(e.name)} lg={s.language}/></span>{world&&e.isMe&&<span class="cs-own-label">{tr(s,'YOUR AVATAR','TU AVATAR')}</span>}
      </button>
    )
  }
  const start = () => {
    if (world && names.includes(profileRosterName(me.name))) local.set('arcadeProfileUsed', true)
    const ordered = world ? [names[2], names[3], names[0], names[1]] : names
    const [usLeft, usRight, themLeft, themRight] = ordered.map(n => n.trim())
    const nm = (a: string, b: string, d: string) => [a, b].filter(Boolean).join(' · ') || d
    act.settings({
      usName: nm(usLeft, usRight, 'Team A'), themName: nm(themLeft, themRight, 'Team B'),
      lineup: { ...(s.lineup ?? {}), usLeft, usRight, themLeft, themRight },
    })
    p.go('vs')
  }
  const sets = s.setsToWin ?? 2
  const deuceIndex = Math.max(0,DEUCE_RULES.indexOf(s.deuceRule))
  /** One setting as a row: its name, then ‹ value › with a dash for each choice and the picked one lit. */
  const stepper = (label: string, choices: string[], at: number, pick: (i: number) => void) => {
    const go = (d: number) => pick((at + d + choices.length) % choices.length)
    return (
      <div class="stepper" role="group" aria-label={label}>
        <span class="st-l it">{label}</span>
        <button class="st-b" aria-label={`${label}: ${tr(s, 'previous', 'anterior')}`} onClick={() => go(-1)}>
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15 5 8 12l7 7" /></svg>
        </button>
        <span class="st-v" aria-live="polite">
          <span class="it">{choices[at]}</span>
          <span class="st-dots" aria-hidden="true">{choices.map((_, k) => <i class={k === at ? 'on' : ''} />)}</span>
        </span>
        <button class="st-b" aria-label={`${label}: ${tr(s, 'next', 'siguiente')}`} onClick={() => go(1)}>
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m9 5 7 7-7 7" /></svg>
        </button>
      </div>
    )
  }
  const rules = (
    <div class="rules-box">
      <span class="rules-t it">{tr(s, 'MATCH RULES', 'REGLAS DEL PARTIDO')}</span>
      {stepper(tr(s, 'MATCH', 'PARTIDO'), [1, 2, 3].map(n => setsLabel(s, n)), sets - 1, k => act.settings({ setsToWin: k + 1 }))}
      {stepper(tr(s,'MATCH TYPE','TIPO DE PARTIDO'),[kindLabel(s,'FRIENDLY'),kindLabel(s,'COMPETITIVE')],s.matchKind==='COMPETITIVE'?1:0,k=>act.settings({matchKind:k?'COMPETITIVE':'FRIENDLY'}))}
      {stepper(tr(s, 'AT 40–40', 'EN 40–40'), DEUCE_RULES.map(r=>ruleLabel(s,r)), deuceIndex,k=>act.settings({deuceRule:DEUCE_RULES[k]}))}
      {s.matchKind==='COMPETITIVE'&&<p class="hint">{presentationMode()==='beta'?'Practice only · No public rating changes':'Only confirmed online matches in Match Club affect ELO.'}</p>}
    </div>
  )
  return (
    <div class={`pop ${beta?'ready-select':world?'world-select':''}`}>
      <Bg still />
      <div class="pop-scroll">
        <Header title={tr(s, 'CHOOSE PLAYERS', 'ELIGE JUGADORES')} back={p.back} glow />
        {beta?<div class="ready-wrap">
          <ReadyCourt players={names.map((n,i)=>n?{...readAppearance(avatarKey(n),look(n,kitOf(i)[0],n)),kit:kitOf(i)[0]}:null)} choose={chooseSeat}/>
          <div class="ready-controls">
          {[0,2].map(j=>{
            const key=j===0?'them':'us'
            const custom=local.get<Record<string,string>>('teams',{})[key]?.trim()
            const label=custom||(j===0?tr(s,'Team Red','Equipo rojo'):tr(s,'Team Blue','Equipo azul'))
            return <section>
             <button class="ready-team" onClick={()=>{
              const n=window.prompt(tr(s,'Team name','Nombre del equipo'),custom||'')
              if(n!==null){local.set('teams',{...local.get('teams',{}),[key]:n.trim().slice(0,14)});setVer(x=>x+1)}
             }}>{j===0?tr(s,'Left','Izquierda'):tr(s,'Right','Derecha')} · {label} ✎</button>
             <div>{[j,j+1].map(i=><button class="ready-seat" aria-pressed={i===at&&picking} onClick={()=>chooseSeat(i)}>
             {names[i]?<NameFlag name={names[i]} country={playerCountry(names[i])} lg={s.language}/>:tr(s,'Choose P','Elegir P')+(i+1)}</button>)}</div>
            </section>
          })}
          {picking&&<div class="ready-choices">
            <div class="cs-grid" role="list">{entries.map(tile)}
             <button class="cs-tile add" onClick={()=>setSheet({})}><span class="cs-plus it">+</span><span class="cs-tn it">{tr(s,'ADD PLAYER','AÑADIR')}</span></button>
            </div>
            {names[at]&&<div class="ready-actions"><button onClick={()=>setSheet({entry:entries.find(e=>e.name===names[at])})}>{tr(s,'Edit','Editar')} · {names[at]}</button><button onClick={()=>tapSlot(at)}>{tr(s,'Remove','Quitar')}</button><button onClick={()=>setPicking(false)}>{tr(s,'Done','Listo')}</button></div>}
          </div>}
          <details class="ready-rules"><summary><span class="it">{kindLabel(s,s.matchKind||'FRIENDLY')} · {setsLabel(s,sets)}</span><small>{ruleLabel(s,s.deuceRule)}</small></summary>{rules}</details>
          </div>
        </div>:<>
        <div class={`cs-arena ${v.portrait ? 'tall' : ''} ${world ? 'world-arena' : ''}`}>
          <div class="cs-bg" aria-hidden="true"><i class="cs-beam1" /><i class="cs-beam2" /></div>
          <div class="cs-floor" style={{ height: Math.round(fsz * (world ? 1.74 : 1.12)) }}>
            {world && <WorldCourt />}
            {displayTeams(world).map(t => {
              const own = local.get<Record<string, string>>('teams', {})[t === 'US' ? 'us' : 'them']?.trim()
              const label = own ? own.toUpperCase() : t === 'US' ? tr(s, 'TEAM BLUE', 'EQUIPO AZUL') : tr(s, 'TEAM RED', 'EQUIPO ROJO')
              return <button key={t} class={`cs-team ${(world ? t === 'THEM' : t === 'US') ? 'l' : 'r'} it`} style={{ '--c': t === 'US' ? C.blue : C.red, pointerEvents: 'auto', cursor: 'pointer', border: 0 } as any}
                aria-label={tr(s, 'Rename team', 'Cambiar nombre del equipo') + ': ' + label}
                onClick={() => {
                  const n = window.prompt(tr(s, 'Team name (empty = Blue or Red)', 'Nombre del equipo (vacío = Azules o Rojos)'), own ?? '')
                  if (n == null) return
                  const all = local.get<Record<string, string>>('teams', {})
                  all[t === 'US' ? 'us' : 'them'] = n.trim().slice(0, 14)
                  local.set('teams', all); setVer(x => x + 1)
                }}>{label} ✎</button>
            })}
            {fighter(0)}{fighter(1)}{fighter(2)}{fighter(3)}
            <span class="cs-plaque it" style={world ? {top: 6} : v.portrait ? { top: 4 } : { bottom: overlap + 4 }}>{tr(s, `CHOOSE P${at + 1}`, `ELIGE P${at + 1}`)}</span>
          </div>
          <div class="cs-roster" style={{ marginTop: -overlap, paddingTop: v.portrait ? 6 : 10 }}>
            <div class="cs-grid" role="list">
              {entries.map(tile)}
              <button class="cs-tile add" role="listitem" onClick={() => setSheet({})}>
                <span class="cs-plus it" aria-hidden="true">+</span>
                <span class="cs-tn it">{tr(s, 'ADD PLAYER', 'AÑADIR')}</span>
              </button>
            </div>
            <p class="cs-hint">{world?tr(s,'Tap a fighter, then a player. Hold a player to customize their avatar.','Toca un luchador y luego un jugador. Mantén pulsado un jugador para personalizarlo.'):tr(s, 'Tap a fighter, then a player. Hold a player to edit or add a photo.', 'Toca un luchador y luego un jugador. Mantén pulsado un jugador para editarlo o añadir una foto.')}</p>
            {world&&names[at]&&<button class="rig-edit-selected it" onClick={()=>{const e=entries.find(x=>x.name===names[at]);if(e)setSheet({entry:e})}}>{tr(s,'EDIT PLAYER','EDITAR JUGADOR')} · {names[at]}</button>}
          </div>
        </div>
        {rules}
        </>}
        <div class="add-foot">
          <button class="start-btn it" onClick={start}>{beta?tr(s,'START MATCH','EMPEZAR PARTIDO'):tr(s, 'START', 'EMPEZAR')} <Play size={22} /></button>
        </div>
      </div>
      {sheet && <PlayerSheet s={s} entry={sheet.entry} close={() => setSheet(null)}
        saved={(n, old) => {
          setSheet(null)
          setVer(x=>x+1)
          if (old && old !== n) setNames(names.map(x => x === old ? n : x))
          else if (!sheet.entry) pick(n)
        }} />}
    </div>
  )
}

/** Add or edit one roster player: a name, and a photo from the camera or gallery turned into a cartoon on the phone. */
function PlayerSheet(p: { s: S; entry?: Entry; close: () => void; saved: (name: string, old?: string) => void }) {
  const { s } = p
  const pl = p.entry?.player,world=worldEnabled(),es=s.language==='ES'
  const own=!!p.entry?.isMe
  const [name, setName] = useState(own?profileOf().name:(p.entry?.name ?? ''))
  const [photo, setPhoto] = useState<string | undefined>(own?undefined:pl?.photo)
  const [sex, setSex] = useState<Sex | undefined>(pl?.sex)
  const [country, setCountry] = useState(() => countryCode(own ? profileOf().country : pl?.country))
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState('')
  const identity=own?'profile':pl?'roster:'+pl.id:avatarKey(p.entry?.name)
  const [appearance,setAppearance]=useState(()=>readAppearance(identity,own?profileLook(profileOf()):{...withSex(lookForName(p.entry?.name||'NEW',C.violet),sex),photo:undefined}))
  const cam = useRef<HTMLInputElement>(null), gal = useRef<HTMLInputElement>(null)
  const onFile = async (e: Event) => {
    const f = (e.target as HTMLInputElement).files?.[0]
    ;(e.target as HTMLInputElement).value = ''
    if (!f) return
    setBusy(true); setErr('')
    try { setPhoto(await cartoonify(f)) } catch { setErr(tr(s, 'That photo could not be opened.', 'No se pudo abrir esa foto.')) }
    setBusy(false)
  }
  const save = () => {
    const n = name.trim().toUpperCase().slice(0, 16)
    if (own && world) {
      try {saveAppearance('profile',appearance);local.set('profile',{...profileOf(),name:n,country:countryCode(country)});p.saved(profileRosterName(n),p.entry?.name)}
      catch {setErr(tr(s,'Unable to save your avatar.','No se pudo guardar tu avatar.'))}
      return
    }
    if (!n) { setErr(tr(s, 'Give the player a name.', 'Ponle un nombre.')); return }
    if (own) { local.set('profile', { ...profileOf(), name: n, country: countryCode(country) }); p.saved(n, p.entry?.name); return }
    if(world&&(isProfileName(n)||(roster.byName(n)&&roster.byName(n)?.id!==pl?.id))){setErr(tr(s,'That name is already in your roster. Choose a different name.','Ese nombre ya está en tu lista. Elige otro.'));return}
    try {
      const id=pl?.id??newId()
      if(world&&!photo)saveAppearance('roster:'+id,appearance)
      roster.save({ id, name: n, photo, sex, country: countryCode(country), added: pl?.added ?? Date.now() })
      p.saved(n, p.entry?.name)
    } catch { setErr(tr(s, 'No room left on this phone for more photos. Remove a photo first.', 'No queda espacio en el móvil para más fotos. Quita una foto antes.')) }
  }
  const look: Look = own?profileLook(profileOf()):{ ...withSex(lookForName(name || 'NEW', C.violet), sex), photo }
  return (
    <div class="cs-sheet-bg" onClick={p.close}>
      <div class={world ? "cs-sheet rig-sheet" : "cs-sheet"} role="dialog" aria-modal="true" aria-label={p.entry ? tr(s, 'Edit player', 'Editar jugador') : tr(s, 'Add player', 'Añadir jugador')}
        onClick={e => e.stopPropagation()}>
        <span class="cs-sh-t it">{own?tr(s,'YOUR AVATAR','TU AVATAR'):p.entry ? tr(s, 'EDIT PLAYER', 'EDITAR JUGADOR') : tr(s, 'NEW PLAYER', 'NUEVO JUGADOR')}</span>
        <div class="cs-sh-av">
          {world&&!photo?<WorldAvatar es={es} look={look} appearance={appearance} personalKit size={200} pose="idle" avatarKey={identity} label={name||'Player'}/>:<Avatar look={look} size={150} bg="#1A1440" ring={C.violet} label={name || 'Player'} />}
          {busy && <span class="cs-busy it">{tr(s, 'DRAWING…', 'DIBUJANDO…')}</span>}
        </div>
        <input class="name-in it" value={name} placeholder={tr(s, 'NAME', 'NOMBRE')} maxLength={16} autocomplete="off" aria-label={tr(s, 'Name', 'Nombre')}
          onInput={e => setName((e.target as HTMLInputElement).value.toUpperCase())} />
        <CountryPicker value={country} change={setCountry} lg={s.language}/>
        {world&&!photo&&<div class="rig-sheet-controls"><AvatarControls value={appearance} change={setAppearance} es={es} compact/></div>}
        {!own && !photo && !world && <div class="cs-sh-row" role="group" aria-label={tr(s, 'Character', 'Personaje')}>
          <Chip label={tr(s, 'MAN', 'HOMBRE')} on={sex === 'm'} onClick={() => setSex(sex === 'm' ? undefined : 'm')} />
          <Chip label={tr(s, 'WOMAN', 'MUJER')} on={sex === 'f'} onClick={() => setSex(sex === 'f' ? undefined : 'f')} />
        </div>}
        {!own&&<><div class="cs-sh-row">
          <button class="cs-sh-b it" onClick={() => cam.current?.click()}>{tr(s, 'TAKE PHOTO', 'HACER FOTO')}</button>
          <button class="cs-sh-b it" onClick={() => gal.current?.click()}>{tr(s, 'FROM GALLERY', 'DE LA GALERÍA')}</button>
          {photo && <button class="cs-sh-b ghost it" onClick={() => setPhoto(undefined)}>{tr(s, 'NO PHOTO', 'SIN FOTO')}</button>}
        </div>
        <input ref={cam} type="file" accept="image/*" capture="user" hidden onChange={onFile} />
        <input ref={gal} type="file" accept="image/*" hidden onChange={onFile} />
        <p class="cs-hint">{tr(s, 'The photo becomes a cartoon right here and stays on this phone. Ask before adding someone else’s photo.',
          'La foto se convierte en dibujo aquí mismo y se queda en este móvil. Pide permiso antes de añadir la foto de otra persona.')}</p></>}
        {err && <p class="cs-err" role="alert">{err}</p>}
        <div class="cs-sh-row">
          {pl && !own && <button class="cs-sh-b ghost it" onClick={() => { roster.remove(pl.id); p.close() }}>{tr(s, 'DELETE', 'BORRAR')}</button>}
          <button class="cs-sh-b ghost it" onClick={p.close}>{tr(s, 'CANCEL', 'CANCELAR')}</button>
          <button class="start-btn it" disabled={busy} onClick={save}>{tr(s, 'SAVE', 'GUARDAR')}</button>
        </div>
      </div>
    </div>
  )
}

// ---------- VS ----------

function Vs(p: { cup?:boolean;s: S; play: () => void }) {
  const { s } = p
  const L = s.lineup ?? {}
  const me = profileOf()
  const duo = (t: Team): Duo => {
    const kit = t === 'US' ? C.blue : C.red
    const firstSide = (t === 'US' ? L.firstServerUs : L.firstServerThem) ?? 'RIGHT'
    const name = (side: string): string => (t === 'US' ? (side === 'LEFT' ? L.usLeft : L.usRight) : (side === 'LEFT' ? L.themLeft : L.themRight)) ?? ''
    const a = name(firstSide), b = name(firstSide === 'LEFT' ? 'RIGHT' : 'LEFT')
    const look = (n: string, fb: string) => {
      const account=local.get<Record<string,User>>('competitionPlayers',{})[n.toUpperCase()]
      if(account?.look)return {skin:SKINS[account.look.skin]||SKINS[1],hair:HAIRS[account.look.hair]||HAIRS[1],shirt:kit,style:STYLES[account.look.style]||STYLES[0]}
      return worldEnabled()&&isProfileName(n)?profileLook(me,kit):rosterLook(n, kit, fb, me.name && n.toUpperCase() === me.name.toUpperCase() ? profileLook(me, kit) : undefined)
    }
    return { lead: a, partner: b, leadLook: look(a, `${t}1`), partnerLook: look(b, `${t}2`), leadCountry: playerCountry(a), partnerCountry: playerCountry(b) }
  }
  const names = (t: Team) => {
    if(p.cup)return t==='US'?s.usName:s.themName
    // Respect the actual team name entered on Choose Players in the web preview.
    const own = local.get<Record<string,string>>('teams', {})[t === 'US' ? 'us' : 'them']?.trim()
    if (own) return own.toUpperCase()
    const a = (t === 'US' ? [L.usLeft, L.usRight] : [L.themLeft, L.themRight]).filter(Boolean)
    return a.length ? a.join(' · ').toUpperCase() : t === 'US' ? tr(s, 'TEAM BLUE', 'EQUIPO AZUL') : tr(s, 'TEAM RED', 'EQUIPO ROJO')
  }
  const blue = duo('US'), red = duo('THEM')
  const format = setsLabel(s, s.setsToWin ?? 2), rule = ruleLabel(s, s.deuceRule)
  const Stage = worldEnabled() ? WorldVersus : Versus
  return (
    <Stage blue={blue} red={red} nameL={names('US')} nameR={names('THEM')} format={format} rule={rule}
      serves={rule} friendly={kindLabel(s,s.matchKind)}
      formatWord={tr(s, 'MATCH FORMAT', 'FORMATO')} tapLabel={presentationMode()==='beta'?tr(s,'CHOOSE SERVER','ELEGIR SAQUE'):tr(s, 'TAP TO PLAY', 'TOCA PARA JUGAR')} play={() => { announcer.unlock(); p.play() }} />
  )
}

// ---------- Scoreboard (the readable layout, five themes) ----------

/** Points, games and sets as numbers for the roll direction: 0 15 30 40 AD. */
const rank = (x: string | number) => ({ '0': 0, '15': 1, '30': 2, '40': 3, AD: 4 } as Record<string, number>)[String(x)] ?? Number(x)

/** A number that rolls like a slot machine when it changes: up when it grows, down when it falls. */
function Roll(p: { value: string | number }) {
  const r = useRef({ v: p.value, old: null as string | number | null, dir: 0, k: 0 })
  if (r.current.v !== p.value) {
    const dir = rank(p.value) >= rank(r.current.v) ? 1 : -1
    r.current = { v: p.value, old: r.current.v, dir, k: r.current.k + 1 }
  }
  const { old, dir, k } = r.current
  return (
    <span class="roll">
      {old != null && <span key={'o' + k} class={`ro ${dir > 0 ? 'up' : 'down'}`} aria-hidden="true">{old}</span>}
      <span key={'n' + k} class={`ri ${k ? (dir > 0 ? 'up' : 'down') : ''}`}>{p.value}</span>
    </span>
  )
}

type BoardProps = {
  s: S; v: View; portrait: boolean; embed?: boolean; tools?: ComponentChildren; overlay?: ComponentChildren; actions?: ComponentChildren; court?: boolean
  handlers?: Record<string, (e: any) => void>
  /** The Aerial test theme: the court seen from above. */
  aerial?: boolean
  redFirst?: boolean
  /** Tapping the serve ball gives the serve to the other team. */
  switchServer?: () => void
  /** Correct the current individual serving, without adding points or switching teams. */
  editServer?: (team: Team) => void
}

function hasServingPlayer(p: BoardProps, t: Team) {
  return !p.v.winner && p.v.server === t && !!(p.embed || p.editServer)
    && (!!String(p.v.serverName ?? '').trim() || serverPlayers(p.s, t).length > 0)
}
function ServerNameBubble(p: { board: BoardProps; team: Team; className: string }) {
  const { s, v, embed, editServer } = p.board
  const name = String(v.serverName ?? '').trim() || tr(s, 'CHOOSE PLAYER', 'ELEGIR JUGADOR')
  if (embed) return <span class={p.className}>{name}</span>
  return <button class={p.className} data-test="server-name" title={name}
    aria-label={tr(s, `${name}, edit serving player`, `${name}, cambiar jugador que saca`)}
    onPointerDown={stop} onPointerUp={stop} onWheel={stop} onKeyDown={stop} onKeyUp={stop}
    onClick={e => { e.stopPropagation(); editServer?.(p.team) }}><NameFlag name={name} country={playerCountry(String(v.serverName ?? ''))} lg={s.language}/></button>
}

/** The score as the PadelPop watch app shows it (the watch's WatchScore): Blue is "us", Red is "them". */
function watchScore(s: S, v: View, avatars: string[] = []) {
  const L = s.lineup ?? {}
  const word = (t: Team) => v.defaultNames ? defaultName(s, t) : String(t === 'US' ? v.nameUs : v.nameThem).toUpperCase()
  const title = (t: Team) => (t === 'US' ? [L.usLeft, L.usRight] : [L.themLeft, L.themRight]).map(n => (n ?? '').trim()).filter(Boolean).join(' · ').toUpperCase() || word(t)
  const team = (t: string | null | undefined) => t === 'US' ? 'us' : t === 'THEM' ? 'them' : null
  const server: Team = v.server === 'THEM' ? 'THEM' : 'US'
  const display = (n: string) => n.trim().toUpperCase()
  const currentName = String(v.serverName ?? '').trim()
  const currentSide = serverPlayers(s, server).find(p => p.name === currentName)?.side ?? null
  return {
    matchId: v.id, nameA: title('US'), nameB: title('THEM'),
    pointsA: v.pointsUs, pointsB: v.pointsThem, gamesA: v.gamesUs, gamesB: v.gamesThem,
    setsA: v.setsUs, setsB: v.setsThem, setNumber: v.setNumber,
    server: v.winner ? null : team(server),
    serverName: v.winner ? '' : display(currentName),
    serverPlayerSide: v.winner ? null : currentSide,
    box: v.box === 'LEFT' ? 'L' : v.box === 'RIGHT' ? 'R' : null,
    badge: v.winner ? '' : badgeOf(s, v),
    winner: team(v.winner),
    sets: (v.completedSets ?? []).map((c: any) => c.label).join(' '),
    rallies: v.rallies,
    lang: String(s.language ?? 'EN').toLowerCase(),
    askServe: !!v.askServe,
    playersA: [L.usLeft ?? '', L.usRight ?? ''].map(display),
    playersB: [L.themLeft ?? '', L.themRight ?? ''].map(display),
    countriesA: [L.usLeft, L.usRight].map(playerCountry),
    countriesB: [L.themLeft, L.themRight].map(playerCountry),
    serverCountry: v.winner ? '' : playerCountry(String(v.serverName ?? '')),
    nearTeam: holderTeam(s) === 'THEM' ? 'them' : 'us',
    voiceOn: s.voice !== 'off',
    voiceLang: voiceLang(s),
    voiceName: s.voice === 'off' ? '' : announcerName(s),
    teamA: teamName(s, 'US'), teamB: teamName(s, 'THEM'),
    avatars: v.askServe ? avatars : [],
    theme: themeOf(),
  }
}

/** A team's own name: BLUE and RED unless renamed (kept on this phone). */
function teamName(s: S, t: Team) {
  const own = local.get<Record<string, string>>('teams', {})[t === 'US' ? 'us' : 'them']?.trim()
  return (own || (t === 'US' ? tr(s, 'TEAM BLUE', 'EQUIPO AZUL') : tr(s, 'TEAM RED', 'EQUIPO ROJO'))).toUpperCase()
}

function badgeOf(s: S, v: View, court?: boolean, redFirst = false) {
  return v.winner ? tr(s, 'MATCH OVER', 'FIN DEL PARTIDO')
    : v.inMatchTiebreak ? tr(s, 'SUPER TIEBREAK', 'SÚPER TIE-BREAK')
    : v.inTiebreak ? 'TIEBREAK'
    : v.isStarPoint ? tr(s,'STAR POINT','PUNTO ESTRELLA')
    : v.isGoldenPoint ? tr(s, 'GOLDEN POINT', 'PUNTO DE ORO')
    : v.isDeuce ? tr(s, 'DEUCE', 'IGUALES')
    : v.advantage ? 'AD ' + (court ? ((v.advantage === 'US') !== redFirst ? 'A' : 'B') : v.advantage === 'US' ? tr(s, 'BLUE', 'AZUL') : tr(s, 'RED', 'ROJO'))
    : v.breakPoint ? tr(s, 'BREAK POINT', 'BOLA DE BREAK') : ''
}

/** The scoreboard itself, also drawn small in the theme picker. Every number has data-num, so it can be changed in place. */
function Board(p: BoardProps) {
  if (p.aerial) return <AerialBoard {...p} />
  if (p.court) return <CourtBoard {...p} />
  const { s, v } = p
  const [first, second] = displayTeams(!!p.redFirst)
  const near = p.embed ? 'US' : holderTeam(s)
  const upper: Team = p.portrait ? otherTeam(near) : first
  const lower: Team = otherTeam(upper)
  const team = (t: Team) => v.defaultNames ? defaultName(s, t) : String(t === 'US' ? v.nameUs : v.nameThem).toUpperCase()
  const box: 'RIGHT' | 'LEFT' | null = v.box ?? null
  const badge = badgeOf(s, v)
  const half = (t: Team) => {
    const serving = !v.winner && v.server === t
    const pts = t === 'US' ? v.pointsUs : v.pointsThem
    return (
      <div class={`half ${t === first ? 'a' : 'b'} ${serving ? 'serving' : ''}`} data-team={t} data-num={`points-${t}`} role="button" tabIndex={p.embed ? -1 : 0}
        aria-label={`${namesOf(s, v, t)}, ${pts}${serving ? ', serving' : ''}. Tap to score, double tap or swipe down to take one off.`}>
        {!v.winner && v.box && <i class="sdiv" aria-hidden="true" />}
        {serving && v.box && <i class={`szone ${(v.box === 'RIGHT') !== (p.portrait && t === upper) ? 'r' : 'l'}`} data-test="serveZone" aria-hidden="true" />}
        <i class="stripe" />
        <span class="name">{namesOf(s, v, t)}</span>
        <span class="pts"><Roll value={pts} /></span>
        <span class="foot">
          {serving && <span class={`serve-foot-group ${hasServingPlayer(p, t) ? 'named' : ''}`}>
            <span class="pill" role="button" data-test="serve" onPointerDown={stop} onPointerUp={stop} onWheel={stop} onClick={() => p.switchServer?.()}>
              <Ball />{hasServingPlayer(p, t) ? tr(s, 'SERVE', 'SAQUE') : `${team(t)} ${tr(s, 'SERVES', 'SACA')}`}
            </span>
            {hasServingPlayer(p, t) && <ServerNameBubble board={p} team={t} className="foot-server-name" />}
          </span>}
          {serving && box && <span class="from"><small>{tr(s, 'FROM', 'DESDE')}</small><b>{box === 'RIGHT' ? tr(s, 'RIGHT', 'DERECHA') : tr(s, 'LEFT', 'IZQUIERDA')}</b><Court side={box} /></span>}
        </span>
      </div>
    )
  }
  return (
    <div class={`board ${p.redFirst ? 'red-first' : ''} ${p.portrait ? 'tall' : 'wide'} ${p.embed ? 'embed' : ''} ${p.actions && p.portrait ? 'acts' : ''}`} {...p.handlers}>
      {half(upper)}
      <div class="strip">
        <span class="set">{tr(s, 'SET', 'SET')} {v.setNumber}</span>
        <span class="label">{tr(s, 'GAMES', 'JUEGOS')}</span>
        <span class="games">{[first,second].map(t=><b class={t==='US'?'ua':'ub'} data-num={`games-${t}`}><Roll value={t==='US'?v.gamesUs:v.gamesThem} /></b>)}</span>
        <span class="label">{tr(s, 'SETS', 'SETS')}</span>
        <span class="sets">{[first,second].map(t=><b data-num={`sets-${t}`}><Roll value={t==='US'?v.setsUs:v.setsThem} /></b>)}</span>
        {badge && <span class="badge">{badge}</span>}
        {p.tools}
        {!p.portrait && p.actions}
      </div>
      {half(lower)}
      {p.portrait && p.actions}
      {p.overlay}
    </div>
  )
}

/**
 * The Court theme: the first app's scoreboard, kept exactly: court green, Team A in ball yellow and Team B in sky blue,
 * giant points, and in the middle the set, games, sets and the finished sets. The serving side also shows a padel ball
 * and L or R for the side the serve goes from, and that half of the serving team's panel pulses (see .szone).
 */
function CourtBoard(p: BoardProps) {
  const { s, v } = p
  const [first, second] = displayTeams(!!p.redFirst)
  const near = p.embed ? 'US' : holderTeam(s)
  const upper: Team = p.portrait ? otherTeam(near) : first
  const lower: Team = otherTeam(upper)
  const badge = badgeOf(s, v, true, !!p.redFirst)
  const half = (t: Team) => {
    const serving = !v.winner && v.server === t
    const pts = t === 'US' ? v.pointsUs : v.pointsThem
    return (
      <div class={`chalf ${t === first ? 'a' : 'b'}`} data-team={t} data-num={`points-${t}`} role="button" tabIndex={p.embed ? -1 : 0}
        aria-label={`${namesOf(s, v, t, !p.redFirst)}, ${pts}${serving ? ', serving' : ''}`}>
        {!v.winner && v.box && <i class="sdiv" aria-hidden="true" />}
        {serving && v.box && <i class={`szone ${(v.box === 'RIGHT') !== (p.portrait && t === upper) ? 'r' : 'l'}`} data-test="serveZone" data-box={v.box} aria-hidden="true" />}
        <span class="cname"><span>{defaultName(s, t, !p.redFirst)}</span></span>
        <span class="cpts"><Roll value={pts} /></span>
        {serving && v.box && (() => {
          const serve = <button class="cserve" data-test="serve" tabIndex={p.embed ? -1 : 0} onPointerDown={stop} onPointerUp={stop} onWheel={stop}
            onClick={() => p.switchServer?.()} aria-label={`${tr(s, 'Serving from the', 'Saca desde la')} ${v.box === 'RIGHT' ? tr(s, 'right', 'derecha') : tr(s, 'left', 'izquierda')}. ${tr(s, 'Tap to give the serve to the other team.', 'Toca para dar el saque al otro equipo.')}`}>
            <Ball /><b>{v.box === 'RIGHT' ? tr(s, 'R', 'D') : tr(s, 'L', 'I')}</b></button>
          return hasServingPlayer(p, t) ? <span class="cserver-cluster">{serve}<ServerNameBubble board={p} team={t} className="court-server-name" /></span> : serve
        })()}
      </div>
    )
  }
  const pair = (kind: 'games' | 'sets', a: number, b: number) => (
    <span class={`cpair p-${kind}`}>
      <b class="ca" data-num={`${kind}-${first}`}><Roll value={first==='US'?a:b} /></b><i>–</i><b class="cb" data-num={`${kind}-${second}`}><Roll value={second==='US'?a:b} /></b>
    </span>
  )
  const hist = (v.completedSets ?? []).map((x: any) => displaySet(x.label, !!p.redFirst)).join('  ')
  return (
    <div class={`cboard ${p.portrait ? 'tall' : 'wide'} ${p.embed ? 'embed' : ''}`} {...p.handlers}>
      {half(upper)}
      <div class="cmid">
        <span class="cset">{tr(s, 'Set', 'Set')} {v.setNumber}</span>
        {badge && <span class="cbadge">{badge}</span>}
        <span class="clab cg">{tr(s, 'GAMES', 'JUEGOS')}</span>
        {pair('games', v.gamesUs, v.gamesThem)}
        <span class="clab cs">{tr(s, 'SETS', 'SETS')}</span>
        {pair('sets', v.setsUs, v.setsThem)}
        {hist && <span class="chist">{hist}</span>}
      </div>
      {half(lower)}
      {p.tools}
      {p.actions}
      {p.overlay}
    </div>
  )
}

/**
 * The Aerial theme (a test): the court seen from above in the Court colours. The net runs down the middle with the set,
 * games and sets on a card over it; each half has its back wall, service line and centre line. The box the server
 * serves from (behind the service line, on their left or right) is lit and pulses, with a SERVE LEFT or RIGHT pill.
 * In landscape Team A faces right, so its left is the top; Team B faces left, so its left is the bottom. In portrait
 * the holder’s team is below facing up; the opponent faces down, so their left is screen right.
 */
function AerialBoard(p: BoardProps) {
  const { s, v } = p
  const [first, second] = displayTeams(!!p.redFirst)
  const near = p.embed ? 'US' : holderTeam(s)
  const upper: Team = p.portrait ? otherTeam(near) : first
  const lower: Team = otherTeam(upper)
  const badge = badgeOf(s, v, true, !!p.redFirst)
  const half = (t: Team) => {
    const serving = !v.winner && v.server === t && !!v.box
    const pts = t === 'US' ? v.pointsUs : v.pointsThem
    const left = v.box === 'LEFT'
    // Which way the lit box sits across the half: top or bottom in landscape, right or left in portrait.
    const firstBox = t === upper ? left : !left
    const hasName = hasServingPlayer(p, t)
    const serveButton = (
      <button class="apill" data-test="serve" tabIndex={p.embed ? -1 : 0} onPointerDown={stop} onPointerUp={stop} onWheel={stop}
        onClick={() => p.switchServer?.()} aria-label={tr(s, 'Tap to give the serve to the other team.', 'Toca para dar el saque al otro equipo.')}>
        <Ball /><span>{left ? tr(s, 'SERVE LEFT', 'SAQUE IZQ.') : tr(s, 'SERVE RIGHT', 'SAQUE DER.')}</span>
      </button>
    )
    return (
      <div class={`ahalf ${t === first ? 'a' : 'b'} ${t === upper ? 'is-top' : 'is-bottom'}`} data-team={t} data-num={`points-${t}`} role="button" tabIndex={p.embed ? -1 : 0}
        aria-label={`${namesOf(s, v, t, !p.redFirst)}, ${pts}${serving ? `, ${tr(s, 'serving from the', 'saca desde la')} ${left ? tr(s, 'left', 'izquierda') : tr(s, 'right', 'derecha')}` : ''}`}>
        <i class="asvc" aria-hidden="true" /><i class="actr" aria-hidden="true" />
        {serving && <div class={`abox ${firstBox ? 'k1' : 'k2'} ${hasName ? 'has-server-name' : ''}`} data-test="serveZone" data-box={v.box}>
          {hasName ? <div class="aserver-cluster">{serveButton}<ServerNameBubble board={p} team={t} className="aserver-name" /></div> : serveButton}
        </div>}
        <span class="aname"><span>{defaultName(s, t, !p.redFirst)}</span>{presentationMode()==='beta'&&!p.embed&&namesOf(s,v,t)!==defaultName(s,t,!p.redFirst)&&<small>{serverPlayers(s,t).map(n=>n.name).join(' · ')}</small>}</span>
        <span class="apts"><Roll value={pts} /></span>
      </div>
    )
  }
  const pair = (kind: 'games' | 'sets', a: number, b: number) => (
    <span class={`apair p-${kind}`}>
      <b class="ca" data-num={`${kind}-${first}`}><Roll value={first==='US'?a:b} /></b><i>–</i><b class="cb" data-num={`${kind}-${second}`}><Roll value={second==='US'?a:b} /></b>
    </span>
  )
  const hist = (v.completedSets ?? []).map((x: any) => displaySet(x.label, !!p.redFirst)).join('  ')
  return (
    <div class={`aboard ${p.portrait ? 'tall' : 'wide'} ${p.embed ? 'embed' : ''}`} {...p.handlers}>
      <div class="acourt">
        {half(upper)}
        {half(lower)}
        <i class="anet" aria-hidden="true" /><i class="apost p1" aria-hidden="true" /><i class="apost p2" aria-hidden="true" />
        <div class="acard">
          <div class="ac-set"><span class="aset">SET {v.setNumber}</span>{badge && <span class="abadge">{badge}</span>}</div>
          <div class="ac-g"><span class="alab">{tr(s, 'GAMES', 'JUEGOS')}</span>{pair('games', v.gamesUs, v.gamesThem)}</div>
          <div class="ac-s"><span class="alab">SETS</span>{pair('sets', v.setsUs, v.setsThem)}{hist && <span class="ahist">{hist}</span>}</div>
        </div>
      </div>
      {p.tools}
      {p.actions}
      {p.overlay}
    </div>
  )
}

const CLICK_KEYS = new Set([' ', 'Enter', 'PageDown', 'PageUp', 'ArrowRight', 'ArrowLeft', 'ArrowUp', 'ArrowDown', 'MediaPlayPause', 'MediaTrackNext', 'MediaTrackPrevious', 'AudioVolumeUp', 'AudioVolumeDown'])
const stop = (e: Event) => e.stopPropagation()
/** How far a finger moves for one step of the slot machine. */
const STEP_PX = 44

function FirstPick({s,choose,skip}:{s:S;choose:(team:Team,us?:PlayerSide,them?:PlayerSide)=>void;skip:()=>void}){
 const [first,setFirst]=useState<Team>()
 const [picks,setPicks]=useState<Partial<Record<Team,PlayerSide>>>({})
 const teams=displayTeams(true)
 const second=first==='THEM'?'US':'THEM'
 const selected=(t:Team)=>picks[t]??(serverPlayers(s,t).length===1?serverPlayers(s,t)[0].side:undefined)
 const ok=!!first&&teams.every(t=>!serverPlayers(s,t).length||selected(t))
 const order=(t:Team)=>serverPlayers(s,t).sort((a,b)=>Number(b.side===selected(t))-Number(a.side===selected(t)))
 const sequence=first?[order(first)[0],order(second)[0],order(first)[1],order(second)[1]]:[]
 const title=!first?tr(s,'WHO SERVES FIRST?','¿QUIÉN SACA PRIMERO?'):!ok?tr(s,'WHO SERVES SECOND?','¿QUIÉN SACA SEGUNDO?'):tr(s,'SERVICE ORDER','ORDEN DE SAQUE')
 return <div class="dim pp-pick" role="dialog" aria-modal="true" data-test="serveFirst"><div class="pp-local">
 <div class="sf-top"><h2 class="it" aria-live="polite">{title}</h2><button class="sf-skip it" onClick={skip}>{tr(s,'SKIP','SALTAR')}</button></div>
 <div class="pick-banner"><ReadyCourt players={teams.flatMap(t=>[0,1].map(i=>{
  const n=serverPlayers(s,t)[i]?.name,kit=t==='THEM'?C.red:C.blue
  return n?{...readAppearance(avatarKey(n),isProfileName(n)?profileLook(profileOf(),kit):rosterLook(n,kit,n)),kit}:null
 }))} choose={i=>{
   const team=teams[i>>1],player=serverPlayers(s,team)[i%2]
   if(player){if(!first)setFirst(team);setPicks({...picks,[team]:player.side})}
 }}/></div>
 {teams.map(t=>{const names=serverPlayers(s,t);return <section><div class="pick-heading"><b class="it" style={{color:t==='THEM'?'#ff8b9d':'#80cfff'}}>{defaultName(s,t)}</b>
 {first&&<small>{tr(s,'Game','Juego')} {first===t?1:2}</small>}</div><div class="pp-list">
 {names.length?names.map(n=><button aria-pressed={!!first&&selected(t)===n.side} onClick={()=>{if(!first)setFirst(t);setPicks({...picks,[t]:n.side})}}><NameFlag name={n.name} country={playerCountry(n.name)} lg={s.language}/></button>):<button aria-pressed={first===t} onClick={()=>setFirst(t)}>{tr(s,'Serves','Saca')}</button>}</div></section>})}
 {first&&<div class="pick-heading"><span aria-live="polite">{ok&&sequence.every(Boolean)?sequence.map(p=>p.name).join(' → '):!ok?tr(s,'Pick the other team’s server','Elige quién saca por el otro equipo'):defaultName(s,first)}</span>
 <button class="reverse-order" onClick={()=>setFirst(second)}>{tr(s,'Swap order','Invertir orden')}</button></div>}
 <button class="run it" disabled={!ok} onClick={()=>ok&&first&&choose(first,selected('US'),selected('THEM'))}>{tr(s,'START MATCH','EMPEZAR')} ▶</button></div></div>
}
function Score(p: { s: S; v: View; theme: Theme; act: any; mic: string; micNote: string; toggleMic: () => void; go: (s: Screen) => void }) {
  const { s, v, act } = p
  const vp = useViewport()
  const court = isCourt(p.theme)
  const scorePresentation = local.get<{ id: string; redFirst: boolean } | null>("scorePresentation", null)
  const redFirst = webPresentationAvailable() && !!scorePresentation && scorePresentation.id === v.id && scorePresentation.redFirst
  const [panel, setPanel] = useState(false)
  const [askQuit, setAskQuit] = useState(false)
  const [editing, setEditing] = useState<Start | null>(null)
  const [editingServer, setEditingServer] = useState<Team | null>(null)
  const vRef = useRef(v); vRef.current = v
  const blocked = useRef(false); blocked.current = !!editing || !!editingServer || !!v.askServe
  useEffect(() => {
    if (!editingServer) return
    const close = (e: KeyboardEvent) => { if (e.key === 'Escape') setEditingServer(null) }
    window.addEventListener('keydown', close)
    return () => window.removeEventListener('keydown', close)
  }, [editingServer])
  const lastTap = useRef({ key: '', at: 0 })
  const drag = useRef<{ id: number; y0: number; x0: number; at: number; num: string | null; edge: boolean; steps: number } | null>(null)
  const wheel = useRef({ acc: 0, at: 0 })
  useNow(30_000)

  // ---- Every number changes in place: tap +1, double tap -1, swipe or scroll up and down like a slot machine. ----
  /** One step on a number ("points-US", "games-THEM", "sets-US"). True when it changed. */
  const change = (num: string, delta: number): boolean => {
    const [kind, t] = num.split('-') as ['points' | 'games' | 'sets', Team]
    if (kind === 'points' && delta > 0) {
      if (vRef.current.winner) return false
      act.tap(t); return true
    }
    const json = step(act.editStart(), kind, t, delta, act.editEngine)
    if (!json) { navigator.vibrate?.(80); sfx.nope(); return false }
    act.setScore(json, true)
    sfx.tick(delta)
    return true
  }
  const tap = (num: string) => {
    const n = Date.now(), last = lastTap.current
    if (last.key === num && n - last.at < 320) {
      // The second tap of a double: take the first one back, then one down.
      lastTap.current = { key: '', at: 0 }
      act.undoQuiet()
      change(num, -1)
      return
    }
    lastTap.current = change(num, 1) ? { key: num, at: n } : { key: '', at: 0 }
  }
  const numOf = (e: Event) => ((e.target as HTMLElement).closest('[data-num]') as HTMLElement | null)?.dataset.num ?? null

  const onDown = (e: PointerEvent) => {
    announcer.unlock()
    // A new touch always starts afresh: if the end of the last one was lost, it must not block the board.
    if (drag.current && drag.current.id === e.pointerId) return
    const num = numOf(e)
    drag.current = { id: e.pointerId, x0: e.clientX, y0: e.clientY, at: e.clientY, num, edge: e.clientY > window.innerHeight - 48, steps: 0 }
    // Keep the rest of a swipe on the board: the rolling number under the finger is replaced as it changes, and
    // Safari on iPad then stops sending the swipe's moves and its end. Buttons keep their own clicks.
    if (num && !(e.target as HTMLElement).closest('button')) {
      try { (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId) } catch { /* pointer already gone */ }
    }
  }
  const onMove = (e: PointerEvent) => {
    const d = drag.current
    if (!d || d.id !== e.pointerId || !d.num || d.edge) return
    const dy = e.clientY - d.at
    if (Math.abs(dy) < STEP_PX || Math.abs(e.clientY - d.y0) < Math.abs(e.clientX - d.x0)) return
    d.at = e.clientY
    d.steps++
    change(d.num, dy < 0 ? 1 : -1)
  }
  const onUp = (e: PointerEvent) => {
    const d = drag.current
    if (!d || d.id !== e.pointerId) return
    drag.current = null
    const dy = e.clientY - d.y0, dx = e.clientX - d.x0
    // A swipe up from the bottom edge shows the menu; it never scores.
    if (d.edge && dy < -30) { setPanel(true); return }
    if (panel) { setPanel(false); return }
    if (d.steps > 0 || !d.num || Math.hypot(dx, dy) > 24) return
    tap(d.num)
  }
  const onCancel = () => { drag.current = null }
  const onWheel = (e: WheelEvent) => {
    const num = numOf(e)
    if (!num) return
    e.preventDefault()
    const w = wheel.current, n = Date.now()
    if (n - w.at > 400) w.acc = 0
    // One wheel notch is one step; trackpads add up small moves. Firefox counts in lines.
    w.acc += e.deltaMode === 1 ? e.deltaY * 16 : e.deltaY
    if (Math.abs(w.acc) < 40 || n - w.at < 140) return
    w.at = n
    const dir = w.acc < 0 ? 1 : -1
    w.acc = 0
    change(num, dir)
  }
  const handlers = { onPointerDown: onDown, onPointerMove: onMove, onPointerUp: onUp, onPointerCancel: onCancel, onWheel }

  // On the website, a Bluetooth clicker or presenter remote, always on: 1 press = Blue, 2 = Red, 3 = undo, hold = read the score.
  // Before the first point it answers "Who serves first?" instead: 1 press Blue, 2 presses Red.
  // A press that comes just after a 1- or 2-press pattern was taken (within LATE ms) joins it, so three quick
  // presses with a slower last one still count as three: the point the first two gave is taken back in silence.
  useEffect(() => {
    if (inApp) return
    const GAP = 550, LATE = 450
    let count = 0, timer = 0, downAt = 0, held = false, holdTimer = 0
    let lastN = 0, lastAt = 0, lastWasServe = false, joined = 0
    const fire = () => {
      if (blocked.current && !vRef.current.askServe) { count = 0; joined = 0; return }
      const n = count + joined
      const late = joined > 0
      count = 0; joined = 0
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
    const mine = (e: KeyboardEvent) => CLICK_KEYS.has(e.key) && !(blocked.current && !vRef.current.askServe) && !(e.target as HTMLElement)?.closest?.('input, textarea, .edit')
    const down = (e: KeyboardEvent) => {
      if (!mine(e)) return
      e.preventDefault()
      if (e.repeat) return
      announcer.unlock()
      downAt = Date.now(); held = false
      clearTimeout(timer)
      holdTimer = window.setTimeout(() => { held = true; count = 0; joined = 0; lastN = 0; act.read() }, 800)
    }
    /** One finished press, from a key or a media button. */
    const press = () => {
      if (count === 0 && lastN > 0 && downAt - lastAt < LATE) joined = lastN
      lastN = 0
      count++
      clearTimeout(timer)
      timer = window.setTimeout(fire, GAP)
    }
    const up = (e: KeyboardEvent) => {
      if (!mine(e)) return
      e.preventDefault()
      clearTimeout(holdTimer)
      if (held || Date.now() - downAt > 800) return
      press()
    }
    // Media buttons (play/pause, next, previous) reach the page only while it plays media: see remote.ts.
    const media = () => {
      if (blocked.current && !vRef.current.askServe) return
      announcer.unlock()
      downAt = Date.now()
      press()
    }
    const arm = () => startRemote(media)
    arm()
    window.addEventListener('keydown', down)
    window.addEventListener('keyup', up)
    window.addEventListener('pointerdown', arm)
    return () => {
      window.removeEventListener('keydown', down); window.removeEventListener('keyup', up); window.removeEventListener('pointerdown', arm)
      clearTimeout(timer); clearTimeout(holdTimer); stopRemote()
    }
  }, [])

  // In the Android app the clicker is: short press = Blue, long press = Red, double press = undo.
  // The app hands over each button's down and up, so a hold can be timed. A short press scores Blue at once; if a
  // second short press follows within DOUBLE ms, that Blue point is taken back in silence and the last point undone.
  // A press held for LONG ms scores Red while still held. Before the first point: short = Blue serves, long = Red.
  useEffect(() => {
    if (!inApp) return
    const LONG = 450, DOUBLE = 400
    let downAt = 0, held = false, holdTimer = 0
    let lastShort = 0, lastWasPoint = false
    const mine = (e: KeyboardEvent) => CLICK_KEYS.has(e.key) && !(blocked.current && !vRef.current.askServe) && !(e.target as HTMLElement)?.closest?.('input, textarea, .edit')
    const down = (e: KeyboardEvent) => {
      if (!mine(e)) return
      e.preventDefault()
      if (e.repeat || downAt) return
      announcer.unlock()
      downAt = Date.now(); held = false
      clearTimeout(holdTimer)
      holdTimer = window.setTimeout(() => {
        held = true; lastShort = 0
        if (blocked.current && !vRef.current.askServe) return
        if (vRef.current.askServe) act.firstServer('THEM'); else if (!vRef.current.winner) act.tap('THEM')
      }, LONG)
    }
    const up = (e: KeyboardEvent) => {
      if (!mine(e)) { if (downAt) { clearTimeout(holdTimer); downAt = 0; held = false } return }
      e.preventDefault()
      clearTimeout(holdTimer)
      const wasHeld = held
      downAt = 0; held = false
      if (wasHeld) return
      const n = Date.now()
      if (lastShort && n - lastShort < DOUBLE) {
        // The second press of a double: take back the Blue point the first one gave, then undo the point before.
        lastShort = 0
        const before = vRef.current.rallies - (lastWasPoint ? 1 : 0)
        if (lastWasPoint) act.undoQuiet()
        if (before > 0) act.undo()
        return
      }
      lastShort = n
      if (vRef.current.askServe) { lastWasPoint = false; act.firstServer('US'); return }
      lastWasPoint = !vRef.current.winner
      if (lastWasPoint) act.tap('US')
    }
    nativeClicker(true)
    window.addEventListener('keydown', down)
    window.addEventListener('keyup', up)
    return () => {
      window.removeEventListener('keydown', down); window.removeEventListener('keyup', up)
      clearTimeout(holdTimer); nativeClicker(false)
    }
  }, [])

  const tools = <span class="tools"><button class={`chip mic ${p.mic}`} onPointerDown={stop} onPointerUp={stop} onClick={p.toggleMic} aria-label="Microphone">● MIC</button></span>
  // Undo and Edit are always on the board: one tap fixes a wrong point, Edit sets the whole score on one screen.
  const canUndo = v.rallies > 0 || v.canUndoEdit
  const openEdit = () => { setPanel(false); setEditing(act.editStart()) }
  const actions = (
    <div class={`acts-row ${vp.portrait ? 'tall' : ''}`} onPointerDown={stop} onPointerUp={stop} onWheel={stop}>
      <button class="b-undo it" data-test="undo" disabled={!canUndo} onClick={() => act.undo()} aria-label={tr(s, 'Undo', 'Deshacer')}>↶ {tr(s, 'UNDO', 'DESHACER')}</button>
      <button class="b-edit it" data-test="edit" onClick={openEdit} aria-label={tr(s, 'Edit score', 'Corregir marcador')}>✎{vp.portrait ? ' ' + tr(s, 'EDIT', 'EDITAR') : ''}</button>
    </div>
  )
  const nameA = namesOf(s, v, 'US', court && !redFirst), nameB = namesOf(s, v, 'THEM', court && !redFirst)
  const colA = court ? (redFirst?'#8FD8FF':'#E4F44A') : C.blue, colB = court ? (redFirst?'#E4F44A':'#8FD8FF') : C.red
  const overlay = (
    <>
      {(v.lastHeard || p.micNote) && <div class={`heard ${v.lastHeardWasCommand ? 'cmd' : ''}`}>{p.micNote || `“${v.lastHeard}”`}</div>}
      {!panel && <button class="handle" aria-label={tr(s, 'Show the menu', 'Mostrar el menú')} onPointerDown={stop} onPointerUp={stop} onClick={() => setPanel(true)}><i /></button>}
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
      <Board s={s} v={v} portrait={vp.portrait} court={court} aerial={p.theme === 'aerial'} redFirst={redFirst} tools={tools} actions={actions} overlay={overlay} handlers={handlers}
        switchServer={() => { act.server(v.server === 'US' ? 'THEM' : 'US'); sfx.tick(1) }}
        editServer={!v.askServe ? team => { setPanel(false); setEditingServer(team) } : undefined} />
      {presentationMode()==='beta'&&v.winner&&!editing&&<button class="pp-victory it" onClick={()=>p.go(compScore.get()?.matchId===v.id&&compScore.get()?.code.startsWith('local-')?'competition':'history')}>{v.winner==='US'?nameA:nameB} · {tr(s,'MATCH WON','VICTORIA')} ›</button>}
      {editingServer && <div class="server-picker" onClick={e => e.target === e.currentTarget && setEditingServer(null)}>
        <div class="server-picker-card" role="dialog" aria-modal="true" aria-label={tr(s, 'Who is serving?', '¿Quién saca?')} style={{ '--server-color': editingServer === 'US' ? colA : colB } as any}>
          <h2>{tr(s, 'WHO IS SERVING?', '¿QUIÉN SACA?')}</h2>
          {serverPlayers(s, editingServer).map(player => {
            const active = player.name === String(v.serverName ?? '').trim()
            return <button key={player.side} class={`server-picker-player ${active ? 'selected' : ''}`} aria-pressed={active}
              onClick={() => { act.serverPlayer(editingServer, player.side); setEditingServer(null) }}>
              <span><NameFlag name={player.name} country={playerCountry(player.name)} lg={s.language}/></span>{active && <span aria-hidden="true">✓</span>}
            </button>
          })}
          <button class="server-picker-cancel" onClick={() => setEditingServer(null)}>{tr(s, 'CANCEL', 'CANCELAR')}</button>
        </div>
      </div>}
      {v.askServe && !editing && (presentationMode()==='beta'?<FirstPick s={s} choose={(t,us,them)=>{if(us||them)act.settings({lineup:{...s.lineup,...(us?{firstServerUs:us}:{}),...(them?{firstServerThem:them}:{})}});act.firstServer(t)}} skip={()=>act.skipServe()}/>:<ServeFirst lang={s.language} nameA={nameA} nameB={nameB} colorA={redFirst?C.blue:colA} colorB={redFirst?C.red:colB} portrait={vp.portrait} nearTeam={holderTeam(s)} redFirst={redFirst} clicker
        choose={t => act.firstServer(t)} skip={() => act.skipServe()} />)}
      {editing && <EditScore lang={s.language} start={editing} engine={act.editEngine} nameA={nameA} nameB={nameB} colorA={colA} colorB={colB} redFirst={redFirst}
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
const defaultName = (s: S, t: Team, court = false) => {
  const cup=compScore.get()
  if(cup?.code.startsWith('local-')&&cup.patch?.usName===s.usName&&cup.patch?.themName===s.themName)return t==='US'?s.usName:s.themName
  const own = local.get<Record<string, string>>('teams', {})[t === 'US' ? 'us' : 'them']?.trim()
  if (own) return own.toUpperCase()
  return court ? (t === 'US' ? tr(s, 'TEAM A', 'EQUIPO A') : tr(s, 'TEAM B', 'EQUIPO B')) : t === 'US' ? tr(s, 'BLUE', 'AZULES') : tr(s, 'RED', 'ROJOS')
}

// ---------- Paused settings (SettingsPop.dc.html) ----------

function Paused(p: { calm:boolean;setCalm:(v:boolean)=>void;s: S; go: (s: Screen) => void; v: View; live: boolean; act: any; theme: Theme; from: Screen; since: number; sharing: string | null; mode: PresentationMode; setMode: (m: PresentationMode) => void }) {
  const { s, v, go, live } = p
  const vp = useViewport()
  const [askQuit, setAskQuit] = useState(false)
  const [askNew, setAskNew] = useState(false)
  const fromScore = p.from === 'score'
  const resume = () => go(fromScore || live ? 'score' : 'home')
  // Everything in one column in the middle; the tiles go two or three across with the screen.
  return (
    <div class={`pop ${worldEnabled() ? 'world-settings-menu' : ''}`}>
      <Bg still={worldEnabled()} />
      <div class={`pop-scroll center-col ${vp.portrait ? 'tall' : 'wide'}`}>
        <div class="mid-col">
          <div class="logo-row center">
            <button class="pback" onClick={resume} aria-label="Back">{backIcon}</button>
            <button class="logo-btn" onClick={() => go('home')} aria-label={tr(s, 'PadelPop home', 'Inicio de PadelPop')}><Logo width={vp.portrait ? Math.min(190, vp.w - 200) : 190} /></button>
            <span class="ptag it">{webPresentationAvailable() && !live && !fromScore ? tr(s, 'SETTINGS', 'AJUSTES') : tr(s, 'PAUSED', 'EN PAUSA')}</span>
            <SoundToggle s={s} />
          </div>
          {p.mode==='beta'&&<><Art scene={live?'court':'profile'}/>{live&&<details class="pp-room"><summary class="it">Watch preview</summary><div class="pp-round">{[otherTeam(holderTeam(s)),holderTeam(s)].map((t,i)=><>{i===1&&<span>Set {v.setNumber} · {v.gamesUs} – {v.gamesThem}</span>}<b>{v.server===t?'● ':''}{defaultName(s,t)}<br/>{namesOf(s,v,t)}</b><strong>{t==='US'?v.pointsUs:v.pointsThem}</strong></>)}</div></details>}</>}
          {live || fromScore ? (
            <>
              <VoltButton title={tr(s, 'RESUME MATCH', 'SEGUIR PARTIDO')} sub={tr(s, 'Back to the scoreboard', 'Volver al marcador')} height={vp.portrait ? 70 : 62} onClick={resume} />
              {live && <button class="slant quit it" onClick={() => setAskQuit(true)}><span>{tr(s, 'QUIT GAME', 'SALIR DEL PARTIDO')}</span><small>{tr(s, 'STOPS HERE · SAVED AS UNFINISHED', 'SE PARA AQUÍ · SE GUARDA SIN TERMINAR')}</small></button>}
            </>
          ) : (
            <VoltButton title={tr(s, 'PLAY MATCH', 'JUGAR PARTIDO')} sub={tr(s, 'Add players, then go', 'Añade jugadores y a jugar')} height={vp.portrait ? 70 : 62} onClick={() => go('add')} />
          )}
          {webPresentationAvailable() && <section class="presentation-setting" aria-label={tr(s,'Presentation mode','Modo de presentación')}>
            <span class="it presentation-heading">{tr(s,'PRESENTATION MODE','MODO DE PRESENTACIÓN')}</span>
            <div class="presentation-options" role="group" aria-label={tr(s,'Choose mode','Elige modo')}>
              <button type="button" class={p.mode==='classic'?'selected':''} aria-pressed={p.mode==='classic'} onClick={()=>p.setMode('classic')}><b class="it">{tr(s,'CLASSIC','CLÁSICO')}</b><small>{tr(s,'Simple and fast','Simple y rápido')}</small></button>
              <button type="button" class={p.mode==='arcade'?'selected':''} aria-pressed={p.mode==='arcade'} onClick={()=>p.setMode('arcade')}><b class="it">ARCADE</b><small>{tr(s,'Cosmic world & avatars','Mundo cósmico y avatares')}</small></button>
              <button type="button" class={p.mode==='beta'?'beta-entry selected':'beta-entry'} aria-pressed={p.mode==='beta'} onClick={()=>p.setMode('beta')}><b class="it">BETA</b><small>{tr(s,'Player hub','Zona de juego')}</small></button>
            </div>
            {p.mode==='beta'&&<button class="pp-motion it" aria-pressed={p.calm} onClick={()=>p.setCalm(!p.calm)}>{tr(s,'REDUCE MOTION','REDUCIR MOVIMIENTO')} · {p.calm?'ON':'OFF'}</button>}
          </section>}
          <div class={vp.portrait ? 'tiles2' : 'tiles3'}>
            <Tile height={58} title={tr(s, 'CONTROLS', 'CONTROLES')} sub={tr(s, 'TAP · SWIPE · VOICE', 'TOQUE · DESLIZAR · VOZ')} onClick={() => go('controls')} />
            <Tile height={58} title={tr(s, 'ANNOUNCER', 'LOCUTOR')} sub={announcerName(s)} subColor={C.yellow} onClick={() => go('announcer')} />
            <Tile height={58} title={tr(s, 'MATCH RULES', 'REGLAS')} sub={`${setsLabel(s, s.setsToWin)} · ${ruleLabel(s, s.deuceRule)}`} onClick={() => go('rules')} />
            <Tile height={58} title={tr(s, 'NEW MATCH', 'NUEVO PARTIDO')} sub={live ? tr(s, 'ENDS THIS ONE', 'TERMINA ESTE') : tr(s, 'ADD PLAYERS', 'AÑADE JUGADORES')} onClick={() => live ? setAskNew(true) : go('add')} />
            <Tile height={58} title={tr(s, 'YOUR MATCHES', 'TUS PARTIDOS')} sub={tr(s, 'HISTORY', 'HISTORIAL')} onClick={() => go('history')} />
            <Tile height={58} title={webPresentationAvailable()?tr(s,'SCORE THEME','MARCADOR'):tr(s, 'THEME', 'TEMA')} sub={p.theme.toUpperCase()} subColor={C.yellow} onClick={() => go('theme')} />
          </div>
          <CamButton s={s} go={go} />
          {(p.mode!=='beta'||p.sharing)&&<button class={`install-btn it ${p.sharing ? 'on' : ''}`} onClick={() => go('share')}>
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" aria-hidden="true"><circle cx="12" cy="12" r="2.5" fill="currentColor" /><path d="M7.8 7.8a6 6 0 0 0 0 8.4M16.2 7.8a6 6 0 0 1 0 8.4M4.9 4.9a10 10 0 0 0 0 14.2M19.1 4.9a10 10 0 0 1 0 14.2" /></svg>
            {p.sharing ? tr(s, `LIVE SCORE · ON · ${p.sharing}`, `EN DIRECTO · ACTIVO · ${p.sharing}`) : tr(s, 'SHARE THE LIVE SCORE', 'COMPARTIR EL MARCADOR')}
          </button>}
        </div>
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

function CamButton(p: { s: S; go: (s: Screen) => void }) {
  const cam = useCourtCam()
  return (
    <button class={`install-btn it ${cam.on ? 'on' : ''}`} onClick={() => p.go('courtcam')}>
      <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linejoin="round" aria-hidden="true"><rect x="2.5" y="6" width="13" height="12" rx="2.5" /><path d="m15.5 10.5 6-3.5v10l-6-3.5z" />{cam.on && <circle cx="9" cy="12" r="2.6" fill="currentColor" />}</svg>
      {f(p.s.language, cam.on ? SV.camStop : SV.cam)}
    </button>
  )
}

// ---------- Announcer (AnnouncerPop.dc.html) ----------

type VoiceCard = { id: string; lang: Lg | null; name: string; tag: string; line: string; full: string }

function Announcer(p: { s: S; act: any; back: () => void; go: (s: Screen) => void }) {
  const { s, act } = p
  const v = useViewport()
  const lang = voiceLang(s)
  const es = lang === 'ES'
  // Català: George, Emma and Arena in their own voices, short calls only.
  const other = ({
    CA: { en: 'CATALAN', es: 'CATALÁN', arena: 'Quaranta, zero. TRIPLET!', george: 'Trenta, quinze.', emma: 'Iguals.' },
  } as Record<string, { en: string; es: string; arena: string; george: string; emma: string }>)[lang]
  const short = !!s.shortCalls || !!other
  const voices: VoiceCard[] = [
    other ? { id: 'arena', lang, name: 'ARENA', tag: tr(s, `HYPE ANNOUNCER · ${other.en}`, `LOCUTOR ÉPICO · ${other.es}`), line: other.arena, full: other.arena }
    : { id: 'arena', lang, name: 'ARENA', tag: es ? tr(s, 'HYPE ANNOUNCER · SPANISH', 'LOCUTOR ÉPICO · ESPAÑOL') : tr(s, 'HYPE ANNOUNCER · ENGLISH', 'LOCUTOR ÉPICO · INGLÉS'),
      line: es ? 'Cuarenta, nada. ¡TRIPLETE!' : 'Forty, love. HAT TRICK!', full: es ? 'Cuarenta, nada. ¡Los azules van a por el triplete!' : 'Forty, love. Blue team on a hat trick!' },
    other ? { id: 'george', lang, name: 'GEORGE', tag: tr(s, `CALM UMPIRE · ${other.en}`, `ÁRBITRO · ${other.es}`), line: other.george, full: other.george }
    : es ? { id: 'george', lang, name: 'ÁLEX', tag: 'ÁRBITRO · ESPAÑOL', line: 'Treinta, quince.', full: 'Treinta, quince. Saca azul desde la izquierda.' }
      : { id: 'george', lang, name: 'GEORGE', tag: tr(s, 'CALM UMPIRE · ENGLISH', 'ÁRBITRO · INGLÉS'), line: 'Thirty, fifteen.', full: 'Thirty, fifteen. Blue serves from the left.' },
    other ? { id: 'emma', lang, name: 'EMMA', tag: tr(s, `CALM UMPIRE · ${other.en}`, `ÁRBITRA · ${other.es}`), line: other.emma, full: other.emma }
    : es ? { id: 'emma', lang, name: 'DORA', tag: 'ÁRBITRA · ESPAÑOL', line: 'Iguales.', full: 'Iguales. Punto de oro.' }
      : { id: 'emma', lang, name: 'EMMA', tag: tr(s, 'CALM UMPIRE · ENGLISH', 'ÁRBITRA · INGLÉS'), line: 'Deuce.', full: 'Deuce. Golden point coming up.' },
    { id: 'mine', lang: null, name: tr(s, 'MY VOICE', 'MI VOZ'), tag: tr(s, 'RECORD YOUR OWN CLIPS', 'GRABA TUS PROPIOS CLIPS'), line: tr(s, 'Record about 40 short calls once.', 'Graba unas 40 frases cortas una vez.'), full: tr(s, 'Record the calls once; lines you skip use George.', 'Graba las frases una vez; las que no grabes las dice Álex.') },
    { id: 'off', lang: null, name: tr(s, 'SILENT UMPIRE', 'ÁRBITRO EN SILENCIO'), tag: tr(s, 'NO VOICE · JUST THE SCOREBOARD', 'SIN VOZ · SOLO EL MARCADOR'), line: tr(s, 'The board keeps score without a word.', 'El marcador lleva la cuenta sin decir nada.'), full: tr(s, 'The board keeps score without a word.', 'El marcador lleva la cuenta sin decir nada.') },
  ]
  const isOn = (x: VoiceCard) => s.voice === x.id
  const pick = (x: VoiceCard) => act.settings({ voice: x.id })
  const sample = (x: VoiceCard) => {
    announcer.unlock()
    const ss = { ...s, voice: x.id }
    void announcer.say(JSON.parse(history.sample(JSON.stringify(ss))), x.id, voiceLang(ss))
  }
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <Header title={tr(s, 'ANNOUNCER', 'LOCUTOR')} back={p.back}>
          {!other && <span class="it" style={{ fontSize: 12, color: C.muted }}>{tr(s, 'CALLS', 'FRASES')}</span>}
          {!other && <div class="seg">
            <button class={`it ${s.shortCalls ? 'on' : ''}`} onClick={() => act.settings({ shortCalls: true })}>{tr(s, 'SHORT', 'CORTAS')}</button>
            <button class={`it ${!s.shortCalls ? 'on' : ''}`} onClick={() => act.settings({ shortCalls: false })}>{tr(s, 'FULL', 'LARGAS')}</button>
          </div>}
          <span class="it" style={{ fontSize: 12, color: C.muted }}>{tr(s, 'VOICE', 'VOZ')}</span>
          <div class="seg" data-test="voiceLang">
            {LANGS.map(l => <button class={`it ${lang === l.id ? 'on' : ''}`} onClick={() => act.settings({ voiceLanguage: l.id })}>{l.short}</button>)}
          </div>
        </Header>
        <div class={`voices ${v.portrait ? 'tall' : ''}`}>
          {voices.map(x => (
            <div class={`voice ${isOn(x) ? 'on' : ''} ${x.id === 'off' ? 'silent' : ''}`}>
              <button class="pick" aria-label={`Use ${x.name}`} onClick={() => pick(x)} />
              <div class="hd"><span class="nm it">{x.name}</span><span class="sel it">{isOn(x) ? tr(s, 'SELECTED', 'ELEGIDO') : ''}</span></div>
              <span class="tag it">{x.tag}</span>
              <span class="line">“{short ? x.line : x.full}”</span>
              {x.id === 'mine'
                ? <button class="sample it rec" onClick={() => p.go('myvoice')} aria-label={tr(s, 'Record my voice', 'Grabar mi voz')}><i class="dot" />{tr(s, 'RECORD', 'GRABAR')}</button>
                : x.id === 'off' ? <button class="sample it" onClick={() => pick(x)}>{isOn(x) ? tr(s, 'ON', 'ACTIVO') : tr(s, 'USE IT', 'USAR')}</button>
                : <button class="sample it" onClick={() => sample(x)} aria-label={`Play ${x.name} sample`}><Play size={12} color="#fff" />{tr(s, 'SAMPLE', 'ESCUCHAR')}</button>}
            </div>
          ))}
        </div>
        <p class="it" style={{ fontSize: 12, color: '#E9E3FF', margin: '10px 0 0' }}>
          {other ? tr(s, 'Català uses short calls.', 'El catalán usa frases cortas.') + ' ' : ''}
          {short ? tr(s, 'Short calls: just the score, plus one hype line on big moments with Arena.', 'Frases cortas: solo el marcador y una frase épica en los grandes momentos con Arena.')
            : tr(s, 'Full calls: score plus who serves and from which side.', 'Frases largas: marcador, quién saca y desde qué lado.')}
        </p>
      </div>
    </div>
  )
}

// ---------- Controls (Controls.dc.html) ----------

/**
 * Press your clicker and see what the page receives. Volume buttons never reach a web page (the phone changes
 * the volume first), so a clicker that only sends volume needs its keyboard or media mode, or the Android app.
 */
function ClickerTest(p: { s: S }) {
  const { s } = p
  const [state, setState] = useState<'idle' | 'wait' | 'none' | string>('idle')
  useEffect(() => {
    if (state !== 'wait') return
    const name = (k: string) => ({ ' ': 'SPACE', AudioVolumeUp: 'VOLUME UP', AudioVolumeDown: 'VOLUME DOWN', MediaPlayPause: 'PLAY/PAUSE', MediaTrackNext: 'NEXT', MediaTrackPrevious: 'PREVIOUS' } as Record<string, string>)[k] ?? k.toUpperCase()
    const key = (e: KeyboardEvent) => {
      if (!inApp && (e.key === 'AudioVolumeUp' || e.key === 'AudioVolumeDown')) { setState('volume'); return }
      e.preventDefault(); setState('ok:' + name(e.key))
    }
    if (inApp) nativeClicker(true); else startRemote(src => setState('ok:' + src.replace('media:', '').toUpperCase()))
    window.addEventListener('keydown', key)
    const t = window.setTimeout(() => setState(x => x === 'wait' ? 'none' : x), 10_000)
    return () => { window.removeEventListener('keydown', key); clearTimeout(t); if (inApp) nativeClicker(false); else stopRemote() }
  }, [state === 'wait'])
  const ok = state.startsWith('ok:')
  return (
    <div class="ctest">
      <button class="pchip it" data-test="clickerTest" onClick={() => setState('wait')}>{state === 'wait' ? tr(s, 'PRESS YOUR CLICKER…', 'PULSA TU MANDO…') : tr(s, 'TEST MY CLICKER', 'PROBAR MI MANDO')}</button>
      {ok && <p class="ok">✓ {tr(s, 'Works', 'Funciona')}: {state.slice(3)}</p>}
      {inApp && state === 'none' && <p class="warn">{tr(s,
        'Nothing reached the app. Check the clicker is connected to this phone in Bluetooth settings, then try again.',
        'No llegó nada a la app. Comprueba que el mando está conectado a este teléfono en los ajustes de Bluetooth y vuelve a probar.')}</p>}
      {!inApp && (state === 'none' || state === 'volume') && <p class="warn">{tr(s,
        'Nothing reached the app. If your clicker only turns the phone volume up or down, a web page can’t read it: phones keep the volume buttons to themselves. Switch the clicker to its keyboard or media mode (many have an Android or “key” button that sends Enter), use a presenter remote, or use the PadelPop Android app, which reads volume buttons.',
        'No llegó nada a la app. Si tu mando solo sube o baja el volumen, una página web no puede leerlo: el teléfono se queda los botones de volumen. Cambia el mando a modo teclado o multimedia (muchos tienen un botón Android que envía Enter), usa un mando de presentaciones o la app PadelPop de Android, que sí lee el volumen.')}</p>}
    </div>
  )
}

function Controls(p: { s: S; go: (s: Screen) => void; act: any; theme: Theme; mic: string; toggleMic: () => void; back: () => void }) {
  const { s, act } = p
  const voiceOk = speechSupported()
  return (
    <div class="pop">
      <div class="ctl-dark" />
      <div class="pop-scroll">
        <div class="cards">
          <Header title={tr(s, 'CONTROLS', 'CONTROLES')} back={p.back} /><Art/>
          <p class="hint">{tr(s, 'Tap, swipe, scroll, clicker and voice all work at the same time. Nothing to switch.', 'Tocar, deslizar, rueda, mando y voz funcionan a la vez. No hay nada que activar.')}</p>
          <button class="slant it" style={{ background: '#17142A' }} onClick={() => p.go('theme')}>
            <span>{tr(s, 'SCOREBOARD THEME', 'TEMA DEL MARCADOR')}</span><small style={{ color: C.yellow }}>{p.theme.toUpperCase()} ›</small>
          </button>
          <div class="pcard">
            <div class="row"><h2 class="it">{tr(s, 'TOUCH THE NUMBERS', 'TOCA LOS NÚMEROS')}</h2></div>
            <div class="taps"><span class="b it">{tr(s, 'TAP · +1', 'TOCA · +1')}</span><span class="r it">{tr(s, 'DOUBLE TAP · −1', 'DOBLE TOQUE · −1')}</span></div>
            <p>{tr(s, 'Works on points, games and sets. Swipe a number up or down, or scroll the wheel over it, to roll it like a slot machine.', 'Funciona en puntos, juegos y sets. Desliza un número arriba o abajo, o usa la rueda encima, para girarlo como una tragaperras.')}</p>
            <p>{tr(s, 'Tap anywhere else on a team’s side to give them the point.', 'Toca cualquier otra parte del lado de un equipo para darle el punto.')}</p>
          </div>
          <div class="pcard">
            <div class="row"><h2 class="it">{tr(s, 'CLICKER', 'MANDO')}</h2><span class="it" style={{ color: C.yellow, fontSize: 13 }}>{tr(s, 'ALWAYS ON', 'SIEMPRE ACTIVO')}</span></div>
            {inApp ? <>
              <p><span class="key it">{tr(s, 'Short', 'Corta')}</span>{tr(s, 'Blue point', 'Punto azul')} <span class="key it">{tr(s, 'Long', 'Larga')}</span>{tr(s, 'Red point', 'Punto rojo')} <span class="key it">2×</span>{tr(s, 'Undo', 'Deshacer')}</p>
              <p>{tr(s, 'A Bluetooth clicker, media remote or keyboard, while the scoreboard is open. A long press is held about half a second: Red scores while you still hold it.', 'Un mando Bluetooth, de música o un teclado, con el marcador abierto. Una pulsación larga dura medio segundo: el punto rojo entra mientras aún mantienes.')}</p>
            </> : <>
              <p><span class="key it">1×</span>{tr(s, 'Blue point', 'Punto azul')} <span class="key it">2×</span>{tr(s, 'Red point', 'Punto rojo')} <span class="key it">3×</span>{tr(s, 'Undo', 'Deshacer')} <span class="key it">{tr(s, 'Hold', 'Mantener')}</span>{tr(s, 'Read score', 'Leer marcador')}</p>
              <p>{tr(s, 'A Bluetooth presenter remote, media remote or keyboard, while the scoreboard is open. Presses within 0.55 s count as one group.', 'Un mando de presentaciones, de música o un teclado Bluetooth, con el marcador abierto. Las pulsaciones en 0,55 s cuentan juntas.')}</p>
            </>}
            <ClickerTest s={s} />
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
              {LANGS.map(l => <Chip label={l.label} on={listenLang(s) === l.id} onClick={() => act.settings({ listenLanguage: l.id })} />)}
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
    <div ref={ref} class={`mini ${themeClass(p.theme)}`}>
      <div style={{ transform: `scale(${k})` }}><Board s={{ ...p.s, lineup: SAMPLE_LINEUP }} v={p.v} portrait={false} embed court={isCourt(p.theme)} aerial={p.theme === 'aerial'} redFirst={worldEnabled()} /></div>
    </div>
  )
}

function ThemePicker(p: { s: S; theme: Theme; setTheme: (t: Theme) => void; back: () => void }) {
  const { s } = p
  const vp = useViewport()
  const [tryV, setTryV] = useState<View>(SAMPLE_VIEW)
  const about: Record<Theme, string> = {
    midnight: tr(s, 'White on black, the serving team boxed in volt yellow. The most readable from far away, indoors or under lights.', 'Blanco sobre negro, el equipo que saca enmarcado en amarillo. El más legible de lejos, en interior o con focos.'),
    sunlight: tr(s, 'Black on white. Dark screens wash out in direct sun, so this is the one for outdoor courts at midday.', 'Negro sobre blanco. Las pantallas oscuras no se ven al sol, así que este es para pistas exteriores a mediodía.'),
    clash: tr(s, 'Solid blue and orange halves, so you know whose side is whose at a glance.', 'Mitades azul y naranja sólidas, para saber de un vistazo de quién es cada lado.'),
    arcade: tr(s, 'Neon digits on black: cyan for Blue, amber for Red. For fun nights.', 'Cifras neón sobre negro: cian para azules, ámbar para rojos. Para noches divertidas.'),
    aerial: webPresentationAvailable() ? tr(s, 'The default: a court seen from above. Your team is nearest you in portrait and the active service box lights up.', 'La pista vista desde arriba. Tu equipo queda abajo en vertical y se ilumina la zona de saque.') : tr(s, 'Test: the court seen from above, in the Court colours. The score card sits on the net, and the box the server serves from lights up with SERVE LEFT or SERVE RIGHT. Team A faces right, so its left is the top; Team B faces left, so its left is the bottom.', 'Prueba: la pista vista desde arriba, con los colores de Court. El marcador está sobre la red y se ilumina la zona desde donde se saca, con SAQUE IZQ. o SAQUE DER. El Equipo A mira a la derecha, así que su izquierda es arriba; el Equipo B mira a la izquierda, así que su izquierda es abajo.'),
    court: webPresentationAvailable() ? tr(s, 'The original scoreboard: court green, yellow and sky blue numbers, and finished sets in the middle.', 'El marcador original: verde pista, números amarillo y azul cielo y sets terminados en el centro.') : tr(s, 'The first app’s scoreboard: court green, Team A in ball yellow, Team B in sky blue, and the finished sets in the middle. The default.', 'El marcador de la primera app: verde pista, Equipo A en amarillo pelota, Equipo B en azul cielo y los sets terminados en el centro. El predeterminado.'),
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
          {(webPresentationAvailable()?WEB_THEMES:THEMES).map(x => (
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
          [tr(s,'MATCH TYPE','TIPO DE PARTIDO'),kindLabel(s,s.matchKind),()=>act.settings({matchKind:s.matchKind==='COMPETITIVE'?'FRIENDLY':'COMPETITIVE'})],
          [tr(s, 'NUMBER OF SETS', 'NÚMERO DE SETS'), setsLabel(s, s.setsToWin), () => act.settings({ setsToWin: (s.setsToWin ?? 2) % 3 + 1 })],
          [tr(s, 'SCORING', 'PUNTUACIÓN'), ruleLabel(s, s.deuceRule), () => act.settings({ deuceRule: DEUCE_RULES[(DEUCE_RULES.indexOf(s.deuceRule)+1)%3] })],
          [tr(s, 'FINAL SET', 'ÚLTIMO SET'), s.finalSetMatchTiebreak ? tr(s, 'SUPER TIEBREAK', 'SÚPER TIE-BREAK') : tr(s, 'FULL SET', 'SET COMPLETO'), () => act.settings({ finalSetMatchTiebreak: !s.finalSetMatchTiebreak })],
          [tr(s, 'PLAYERS', 'JUGADORES'), tr(s, 'NAMES & FORMAT', 'NOMBRES Y FORMATO'), () => go('add')],
        ])}
        <div class="section it">{tr(s, 'SOUND & LANGUAGE', 'SONIDO E IDIOMA')}</div>
        <div class="pcard" style={{ maxWidth: 560 }}>
          <div class="row"><h2 class="it" style={{ fontSize: 18 }}>{tr(s, 'UMPIRE VOLUME', 'VOLUMEN')}</h2><span class="it">{s.umpireLoudness}%</span></div>
          <input type="range" min={50} max={300} step={10} value={s.umpireLoudness} onChange={e => act.settings({ umpireLoudness: Number((e.target as HTMLInputElement).value) })} />
          <div class="row"><p style={{ flex: 1 }}>{tr(s, 'Call every point (off: games only)', 'Cantar cada punto (si no, solo juegos)')}</p><Switch on={!!s.announceEveryPoint} label="Every point" set={x => act.settings({ announceEveryPoint: x })} /></div>
          <div class="chips">
            {LANGS.map(l => <Chip label={l.label} on={(s.language ?? 'EN') === l.id} onClick={() => act.settings({ language: l.id, voiceLanguage: null, listenLanguage: null })} />)}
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

function ProfileSync(p:{pr:Profile;appearance:RigAppearance;apply:(pr:Profile,a:RigAppearance)=>void}) {
  const account=useMe(),[status,setStatus]=useState(''),[busy,setBusy]=useState(false)
  const run=async(upload:boolean)=>{
    if(!account||busy)return
    setBusy(true);setStatus('')
    try{
      if(upload) {
        const a=p.appearance
        const r=await call<{me:User}>('profile',{name:p.pr.name||account.name,level:p.pr.level,country:p.pr.country||'',look:{skin:p.pr.skin,hair:p.pr.hair,kit:p.pr.kit,style:p.pr.style},avatar:{style:a.hairstyle,skin:SKIN_COLORS.indexOf(a.skin),hair:HAIR_COLORS.indexOf(a.hair),kit:KIT_COLORS.indexOf(a.kit)}})
        setSession(undefined,r.me);setStatus('Saved to your PadelPop account.')
      }else{
        await refreshMe();const u=currentUser();if(!u)throw Error('auth')
        const pr={...p.pr,...(u.look||{}),name:u.name,level:u.level,country:u.country||''}
        const a=u.avatar?{hairstyle:HAIRSTYLES.find(h=>h===u.avatar!.style)||'Short',skin:SKIN_COLORS[u.avatar.skin]||SKIN_COLORS[1],hair:HAIR_COLORS[u.avatar.hair]||HAIR_COLORS[1],kit:KIT_COLORS[u.avatar.kit]||KIT_COLORS[0]}:p.appearance
        p.apply(pr,a);setStatus('Account profile loaded on this device.')
      }
    }catch{setStatus('Unable to sync. Sign in and check your connection.')}finally{setBusy(false)}
  }
  return <section class="pcard"><h2 class="it">ACCOUNT PROFILE</h2>{account?<><p>Signed in as @{account.handle}. Sync your avatar across devices.</p><div class="chips"><button class="status it" disabled={busy} onClick={()=>void run(true)}>SAVE TO ACCOUNT</button><button class="status it" disabled={busy} onClick={()=>{if(confirm('Replace the local profile with the account profile?'))void run(false)}}>LOAD FROM ACCOUNT</button></div></>:<p>Sign in from Match Club or Feed to sync this profile.</p>}{status&&<p role="status">{status}</p>}</section>
}

function PlayerCard(p: { s: S; back: () => void }) {
  return worldEnabled() ? <WorldPlayerCard {...p}/> : <LegacyPlayerCard {...p}/>
}

function WorldPlayerCard(p: { s: S; back: () => void }) {
  const {s}=p,es=s.language==='ES'
  const [pr,setPr]=useState<Profile>(profileOf)
  const [appearance,setAppearance]=useState(()=>readAppearance('profile',profileLook(pr)))
  const change=(v:RigAppearance)=>{saveAppearance('profile',v);setAppearance(v)}
  const set=(patch:Partial<Profile>)=>{const n={...pr,...patch};local.set('profile',n);setPr(n)}
  return <div class="pop rig-editor">
    <Bg still/>
    <div class="pop-scroll"><div class="rig-editor-wrap">
      <Header title={tr(s,'EDIT AVATAR','EDITAR AVATAR')} back={p.back} glow/>
      <div class="rig-editor-grid">
        <section class="rig-stage">
          <div class="rig-stage-glow" aria-hidden="true"/>
          <WorldAvatar es={es} look={profileLook(pr)} appearance={appearance} avatarKey="profile" personalKit size={370} pose="idle" label={pr.name||'Player'}/>
           {presentationMode()==='beta'&&<small class="pp-tip">{es?'Toca para guiñar un ojo':'Tap to wink'}</small>}
          <div class="rig-stage-name it"><NameFlag name={pr.name||tr(s,'YOUR PLAYER','TU JUGADOR')} country={pr.country} lg={s.language}/></div>
          
        </section>
        <div class="rig-panel">
          <div class="rig-name-fields">
            <label><span class="it">{tr(s,'NAME','NOMBRE')}</span><input class="name-in it" value={pr.name} maxLength={16} placeholder={tr(s,'YOUR NAME','TU NOMBRE')} onInput={e=>set({name:(e.target as HTMLInputElement).value.toUpperCase()})}/></label>
            <label><span class="it">{tr(s,'LEVEL','NIVEL')}</span><input class="name-in it" value={pr.level} maxLength={5} placeholder="3.5" onInput={e=>set({level:(e.target as HTMLInputElement).value})}/></label>
          </div>
          <CountryPicker value={pr.country} change={country => set({country})} lg={s.language}/>
          <AvatarControls value={appearance} change={change} es={es}/>
           {presentationMode()==='beta'?<p class="hint">Saved on this device · Changes stay local</p>:<ProfileSync pr={pr} appearance={appearance} apply={(n,a)=>{local.set('profile',n);setPr(n);change(a)}}/>}
          <button class="world-play world-action it rig-done" onClick={p.back}>{tr(s,'DONE','LISTO')} ✓</button>
        </div>
      </div>
    </div></div>
  </div>
}

function LegacyPlayerCard(p: { s: S; back: () => void }) {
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
            <span class="name" style={{ textShadow: `0 0 14px ${KITS[pr.kit]}` }}><NameFlag name={(pr.name || tr(s, 'PLAYER', 'JUGADOR')).toUpperCase()} country={pr.country} lg={s.language}/></span>
            {pr.level && <span class="lvl">LVL {pr.level}</span>}
          </div>
          <div class="pcard">
            <h2 class="it" style={{ fontSize: 16 }}>{tr(s, 'NAME', 'NOMBRE')}</h2>
            <input class="name-in it" value={pr.name} maxLength={16} placeholder={tr(s, 'YOUR NAME', 'TU NOMBRE')} onInput={e => set({ name: (e.target as HTMLInputElement).value.toUpperCase() })} />
            <h2 class="it" style={{ fontSize: 16 }}>{tr(s, 'LEVEL', 'NIVEL')}</h2>
            <input class="name-in it" value={pr.level} maxLength={5} placeholder="3.5" onInput={e => set({ level: (e.target as HTMLInputElement).value })} />
            <CountryPicker value={pr.country} change={country => set({ country })} lg={s.language}/>
          </div>
          {pick(tr(s, 'SKIN', 'PIEL'), SKINS, 'skin')}
          {pick(tr(s, 'HAIR', 'PELO'), HAIRS, 'hair')}
          {pick(tr(s, 'KIT', 'EQUIPACIÓN'), KITS, 'kit')}
          <div class="pcard">
            <h2 class="it" style={{ fontSize: 16 }}>{tr(s, 'STYLE', 'ESTILO')}</h2>
            <div class="chips">{STYLES.map((st, i) => <Chip label={st.toUpperCase()} on={pr.style === i} onClick={() => set({ style: i })} />)}</div>
          </div>
          <ProfileSync pr={pr} appearance={readAppearance('profile',profileLook(pr))} apply={(n,a)=>{local.set('profile',n);setPr(n);saveAppearance('profile',a)}}/>
          <p class="hint">{tr(s, 'Your card stays on this phone. A player named like you on Add players gets your look.', 'Tu tarjeta se queda en este móvil. Si un jugador se llama como tú, lleva tu look.')}</p>
        </div>
      </div>
    </div>
  )
}

// ---------- History & report ----------

function History(p: { s: S; resume?: () => void; open: (id: string) => void; back: () => void }) {
  const { s } = p
  const [rev, setRev] = useState(0)
  const items = useMemo(() => Object.values(store.history())
    .map((r: any) => { try { return JSON.parse(history.summary(JSON.stringify(r), code(s.language))) } catch { return null } })
    .filter(Boolean).sort((a: any, b: any) => b.startedAt - a.startedAt), [rev])
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        <div class="cards">
          <Header title={tr(s, 'YOUR MATCHES', 'TUS PARTIDOS')} back={p.back} />
          {p.resume && <VoltButton title={tr(s,'RESUME MATCH','SEGUIR PARTIDO')} onClick={p.resume} />}
          {presentationMode()==='beta'&&<div class="pp-banner friends"><b class="it">{items.length} {tr(s,'matches','partidos')}</b></div>}
          {!items.length && <p class="hint matches-empty">{tr(s, 'Finished and quit matches show up here.', 'Aquí aparecen los partidos terminados o abandonados.')}</p>}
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

function Report(p: { s: S; id: string; back: () => void; say: (m: string) => void; shorts: () => void }) {
  const r = store.history()[p.id]
  const text = r ? history.report(JSON.stringify(r), code(p.s.language)) : ''
  const pr = profileOf()
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">
        {r ? <Insights lg={p.s.language ?? 'EN'} record={r} level={pr.level} me={pr.name} say={p.say} textReport={text}
          header={<><Header title={f(p.s.language, W.title as Row)} back={p.back} />
            {presentationMode()==='beta'&&<div class="pp-banner match"><b class="it">{r.quit?'Practice':tr(p.s,'MATCH REPORT','INFORME')}</b></div>}
            <VoltButton title={f(p.s.language, SV.open)} sub={f(p.s.language, SV.openSub)} height={64} size={22} onClick={p.shorts} /></>} /> : <div class="cards"><Header title={tr(p.s, 'MATCH REPORT', 'INFORME')} back={p.back} /></div>}
      </div>
    </div>
  )
}

/** A report someone shared as a link (#r=...): the match is inside the link, nothing is fetched. */
export function SharedReport(p: { lg: Lg; data: { record: any; level: string; watch: any } | 'bad'; close: () => void }) {
  const [toast, setToast] = useState('')
  const say = (m: string) => { setToast(m); setTimeout(() => setToast(''), 3000) }
  const lg = p.lg
  return (
    <div class="app theme-court web-no-stars">
      <div class="pop">
        <Bg still />
        <div class="pop-scroll">
          {p.data === 'bad' ? <div class="cards"><Logo width={180} /><p class="hint">{f(lg, W.badLink as Row)}</p>
            <VoltButton title={T(lg, 'OPEN PADELPOP', 'ABRIR PADELPOP')} onClick={p.close} /></div> :
            <Insights lg={lg} record={p.data.record} level={p.data.level} watch={p.data.watch} shared say={say}
              header={<div class="pop-head"><Logo width={150} /><span class="grow" /><span class="ptag it">{f(lg, W.sharedBy as Row)}</span></div>} />}
          {p.data !== 'bad' && <div class="cards" style={{ marginTop: 12 }}><VoltButton title={f(lg, W.getApp as Row)} sub={f(lg, W.getAppSub as Row)} onClick={p.close} /></div>}
        </div>
      </div>
      {toast && <div class="toast">{toast}</div>}
    </div>
  )
}

/** What the PadelPop watch measured in this match (sent by the watch when the match ends): swings, power, heart rate. */
function WatchStats(p: { s: S; id: string }) {
  const { s } = p
  let m: any = null
  try { m = JSON.parse(localStorage.getItem('pp.watch.' + p.id) ?? 'null') } catch {}
  const shots: any[] = m?.shots ?? [], heart: any[] = m?.heart ?? []
  if (!shots.length && !heart.length) return null
  const power = (sh: any) => Math.max(0, Math.min(100, Math.floor((sh.swing?.peakGyro ?? 0) / 30 * 100)))
  const sets = [...new Set([...shots.map(x => x.set), ...heart.map(h => h.set)])].sort((a, b) => a - b)
  const line = (label: string, list: any[], hr?: any) => {
    const parts = [`${list.length} ${tr(s, 'swings', 'golpes')}`]
    if (list.length) parts.push(`${tr(s, 'top power', 'potencia máx.')} ${Math.max(...list.map(power))}`)
    if (hr?.count) parts.push(`♥ ${Math.round(hr.sum / hr.count)} ${tr(s, 'avg', 'media')} · ${hr.max} ${tr(s, 'max', 'máx.')}`)
    return <p key={label}><b>{label}</b> · {parts.join(' · ')}</p>
  }
  return (
    <div class="pcard watch-stats">
      <h3 class="it">{tr(s, 'FROM YOUR WATCH', 'DE TU RELOJ')}</h3>
      {line(tr(s, 'MATCH', 'PARTIDO'), shots)}
      {sets.map(n => line(`${tr(s, 'SET', 'SET')} ${n}`, shots.filter(x => x.set === n), heart.find(h => h.set === n)))}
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
  const guide: [string, string[]][] = JSON.parse(history.commandGuide(code(p.s.language)))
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
  const lines: [string, string][] = useMemo(() => JSON.parse(history.recordList(code(lang), !!s.shortCalls || shortOnly(lang))), [lang, s.shortCalls])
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
            `Record the umpire calls in your own voice (${langName(lang, s.language)}). Tap REC, say the line, tap STOP. Any line you skip uses George. The most used lines are first, so a few minutes covers most of a match. Your clips stay on this phone. (This records your clips; it is not AI voice cloning.)`,
            `Graba las frases del árbitro con tu propia voz (${langName(lang, s.language)}). Toca GRABAR, di la frase y toca PARAR. Las que no grabes las dice Álex. Las más usadas van primero, así que en pocos minutos cubres casi todo un partido. Tus clips se quedan en este móvil. (Esto graba tus clips; no es clonación de voz con IA.)`)}</p>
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

