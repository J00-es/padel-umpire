import {Art} from '../beta-scenes'
import {presentationMode} from '../world'
// Training: pick a padel or tennis program, follow guided sessions with moving figures, log how it went, see your
// progress and share it. Everything stays on the phone; posting to the feed appears once accounts are available.
import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { ComponentChildren } from 'preact'
import type { Lg } from '../i18n'
import { Bg, Chip, Header, Tile, VoltButton } from '../kit'
import { sfx } from '../sfx'
import { music } from '../music'
import { shareImage, shareOrCopy, SITE } from '../insights/share'
import { f, W, type Row } from './copy'
import { EX, EXI, type Area } from './exercises'
import { Figure } from './figure'
import { build, COOL_DOWN, isEasyWeek, MATCH_WARMUP, planSession, PROG, PROGRAMS, weekOf, weekStart, type Built, type Intensity, type Level, type Plan, type Sport } from './plan'
import { training, toPost, type Kind, type Session, type State } from './data'
import { drawProgressCard, drawSessionCard, sessionTitle, type WeekBar } from './card'
import './training.css'
import { trainingNav } from './nav'

// ---------- Feed (from the accounts feature, when it is part of the app) ----------

const socialApi = import.meta.glob('../social/api.ts')['../social/api.ts'] as undefined | (() => Promise<any>)
const socialCards = import.meta.glob('../social/cards.tsx')['../social/cards.tsx'] as undefined | (() => Promise<any>)
socialCards?.().then(m => m.registerCard?.('training', TrainingPost)).catch(() => {})

/** How a training post looks in the feed. */
export function TrainingPost(p: { post?: any; data?: any; lg?: Lg }) {
  const d = p.post?.data ?? p.data ?? {}
  const lg = p.lg ?? 'EN'
  const prog = d.program ? PROG[d.program] : null
  return (
    <div class="tr-post" style={{ '--c': prog?.color ?? '#7BE33D' } as any}>
      <Figure id={d.fig ?? prog?.cover ?? 'squat'} size={64} still />
      <div class="grow">
        <b class="it">{d.title ?? ''}</b>
        <span>{[prog ? f(lg, prog.name) : '', d.minutes ? f(lg, W.min, d.minutes) : '', d.rpe ? `${f(lg, W.cardEffort)} ${d.rpe}/10` : ''].filter(Boolean).join(' · ')}</span>
      </div>
    </div>
  )
}

// ---------- Numbers ----------

const WEEK = 7 * 86400_000
export function weekBars(log: Session[], n = 8): WeekBar[] {
  const now = weekStart(Date.now())
  return Array.from({ length: n }, (_, i) => {
    const start = now - (n - 1 - i) * WEEK
    return { start, minutes: log.filter(x => x.at >= start && x.at < start + WEEK).reduce((a, x) => a + x.minutes, 0) }
  })
}
/** Weeks in a row with at least one session, counting back from this week (or last week if this one is empty so far). */
export function streak(log: Session[]) {
  let w = weekStart(Date.now()), n = 0
  const has = (s: number) => log.some(x => x.at >= s && x.at < s + WEEK)
  if (!has(w)) w -= WEEK
  while (has(w)) { n++; w -= WEEK }
  return n
}
const mmss = (s: number) => `${Math.floor(s / 60)}:${String(Math.max(0, s) % 60).padStart(2, '0')}`
const letter = (i: number) => String.fromCharCode(65 + i)

// ---------- Navigation ----------

type Draft = { built: Built; kind: Kind; program?: string; template?: number; week?: number; weeks?: number; startedAt: number }
type View =
  | { v: 'hub' } | { v: 'programs' } | { v: 'setup'; id: string } | { v: 'library' } | { v: 'log' }
  | { v: 'play'; draft: Draft } | { v: 'finish'; draft: Draft; seconds: number; partial: boolean; steps: number }
  | { v: 'share'; id: string } | { v: 'progress' }

/** Lets the phone's back button step back inside training before leaving it. */
export { trainingNav }

export function Training(p: { lg: Lg; back: () => void; say: (m: string) => void }) {
  const { lg } = p
  const t = (row: Row, ...a: (string | number)[]) => f(lg, row, ...a)
  const [st, setSt] = useState<State>(() => training.get())
  const [stack, setStack] = useState<View[]>([{ v: 'hub' }])
  const view = stack[stack.length - 1]
  const push = (x: View) => { setStack(s => [...s, x]); window.history.pushState({ screen: 'train', depth: stack.length }, '') }
  const replace = (x: View) => setStack(s => [...s.slice(0, -1), x])
  const home = () => setStack([{ v: 'hub' }])
  const pop = () => {
    if (view.v === 'play' && !confirm(t(W.endEarly))) return true
    if (stack.length > 1) { setStack(s => s.slice(0, -1)); return true }
    return false
  }
  trainingNav.back = pop
  useEffect(() => () => { trainingNav.back = () => false }, [])
  const refresh = (s: State) => setSt({ ...s })
  const header = (title: string, extra?: ComponentChildren) => <Header title={title} back={() => { if (!pop()) p.back() }}>{extra}</Header>

  const startPlanSession = () => {
    const plan = st.plan!
    const week = Math.min(weekOf(plan), plan.weeks)
    const b = planSession(plan, training.done(st), week)
    push({ v: 'play', draft: { built: b, kind: 'program', program: plan.program, template: b.template, week, weeks: plan.weeks, startedAt: Date.now() } })
  }
  const quick = (kind: 'warmup' | 'cooldown') => {
    const tpl = kind === 'warmup' ? MATCH_WARMUP : COOL_DOWN
    const b = kind === 'warmup' ? build(tpl, 'int', 'mod', 1, [], [], true) : build({ ...tpl, ex: [] }, 'int', 'mod', 1, [], tpl.ex)
    const steps = kind === 'warmup' ? b.steps : b.steps.filter(s => s.phase === 'cool')
    push({ v: 'play', draft: { built: { ...b, title: tpl.name, steps, seconds: steps.reduce((a, s) => a + (s.kind === 'reps' ? s.amount * 3.5 : s.amount) * (s.side ? 2 : 1) + s.rest, 0) }, kind, startedAt: Date.now() } })
  }

  let body: ComponentChildren = null
  switch (view.v) {
    case 'hub': body = <Hub lg={lg} st={st} header={header(t(W.title))} start={startPlanSession} quick={quick} go={push} refresh={refresh} />; break
    case 'programs': body = <Programs lg={lg} header={header(t(W.programs))} pick={id => push({ v: 'setup', id })} />; break
    case 'setup': body = <Setup lg={lg} id={view.id} st={st} header={header(t(PROG[view.id].name).toUpperCase())} done={s => { refresh(s); home() }} />; break
    case 'library': body = <Library lg={lg} header={header(t(W.library))} />; break
    case 'log': body = <LogOther lg={lg} header={header(t(W.logTitle))} save={x => { refresh(training.add(x)); p.say(t(W.saved)); replace({ v: 'share', id: x.id }) }} />; break
    case 'play': body = <Player lg={lg} draft={view.draft} quit={(seconds, steps) => replace({ v: 'finish', draft: view.draft, seconds, partial: true, steps })}
      finish={seconds => replace({ v: 'finish', draft: view.draft, seconds, partial: false, steps: view.draft.built.steps.length })} />; break
    case 'finish': body = <Finish lg={lg} {...view} header={header(t(W.sessionDone))} save={x => { refresh(training.add(x)); p.say(t(W.saved)); setStack([{ v: 'hub' }, { v: 'share', id: x.id }]) }} />; break
    case 'share': body = <ShareSession lg={lg} st={st} id={view.id} header={header(t(W.share))} say={p.say} done={home} />; break
    case 'progress': body = <ShareProgress lg={lg} st={st} header={header(t(W.shareProgress))} say={p.say} />; break
  }
  return (
    <div class="pop">
      <Bg still />
      <div class={`pop-scroll ${view.v === 'play' ? 'tr-playing' : ''}`}>{body}</div>
    </div>
  )
}

// ---------- Hub ----------

function Hub(p: { lg: Lg; st: State; header: ComponentChildren; start: () => void; quick: (k: 'warmup' | 'cooldown') => void; go: (v: View) => void; refresh: (s: State) => void }) {
  const { lg, st } = p
  const t = (row: Row, ...a: (string | number)[]) => f(lg, row, ...a)
  const plan = st.plan
  const bars = weekBars(st.log)
  const stk = streak(st.log)
  const thisWeek = st.log.filter(x => x.at >= weekStart(Date.now()))
  const effort = st.log.filter(x => x.rpe).slice(0, 5)
  const avgEffort = effort.length ? (effort.reduce((a, x) => a + x.rpe!, 0) / effort.length).toFixed(1) : '·'
  return (
    <div class="cards tr">
      {p.header}
      <Tactics lg={lg} />
      {plan ? <PlanCard lg={lg} st={st} plan={plan} start={p.start} change={() => p.go({ v: 'programs' })} end={() => {
        if (!confirm(t(W.endConfirm))) return
        p.refresh(training.update(s => { s.past = [...(s.past ?? []), { plan: s.plan!, endedAt: Date.now(), done: training.done(s) }]; s.plan = null }))
      }} /> : <>
        <div class="pcard tr-hero">
          <div class="tr-hero-figs"><Figure id="smash" size={86} /><Figure id="shuffle" size={86} /><Figure id="squat" size={86} /></div>
          <h2 class="it">{t(W.heroTitle)}</h2>
          <p>{t(W.heroText)}</p>
        </div>
        <h3 class="tr-h it">{t(W.choose)}</h3>
        <ProgramList lg={lg} pick={id => p.go({ v: 'setup', id })} />
      </>}

      <h3 class="tr-h it">{t(W.quick)}</h3>
      <div class="tiles2">
        <Tile height={60} title={t(W.kinds.warmup).toUpperCase()} sub={`${t(W.aboutMin, 10)} · ${t(W.warmSub)}`} onClick={() => p.quick('warmup')} />
        <Tile height={60} title={t(W.kinds.cooldown).toUpperCase()} sub={`${t(W.aboutMin, 8)} · ${t(W.coolSub)}`} onClick={() => p.quick('cooldown')} />
      </div>
      <div class="tiles2">
        <Tile height={60} title={t(W.logTile)} sub={t(W.logSub)} onClick={() => p.go({ v: 'log' })} />
        <Tile height={60} title={t(W.library)} sub={t(W.librarySub, EX.length)} onClick={() => p.go({ v: 'library' })} />
      </div>

      <div class="pcard">
        <div class="row"><h2 class="it">{t(W.progress)}</h2>{st.log.length > 0 && <button class="tr-mini it" onClick={() => p.go({ v: 'progress' })}>{t(W.share)}</button>}</div>
        <div class="tr-stats">
          <div><b class="it">{thisWeek.length}</b><span>{t(W.stWeek)}</span></div>
          <div><b class="it">{stk}</b><span>{t(W.stStreak)}</span></div>
          <div><b class="it">{bars.reduce((a, b) => a + b.minutes, 0)}</b><span>{t(W.stMinutes)}</span></div>
          <div><b class="it">{avgEffort}</b><span>{t(W.stEffort)}</span></div>
        </div>
        <Bars lg={lg} bars={bars} color={plan ? PROG[plan.program].color : '#7BE33D'} />
        <p class="tr-small">{t(W.chartHint)}</p>
      </div>

      <div class="pcard">
        <h2 class="it">{t(W.recent)}</h2>
        {!st.log.length && <p>{t(W.none)}</p>}
        {st.log.slice(0, 12).map(x => (
          <div class="tr-log" key={x.id} style={{ '--c': x.program ? PROG[x.program]?.color : '#8F86C8' } as any}>
            <button class="plain" onClick={() => p.go({ v: 'share', id: x.id })}>
              <b class="it">{sessionTitle(lg, x)}</b>
              <span>{[new Date(x.at).toLocaleDateString(), t(W.min, x.minutes), x.rpe ? `${t(W.cardEffort)} ${x.rpe}/10` : '', x.place ?? '', x.partial ? t(W.partial) : ''].filter(Boolean).join(' · ')}</span>
            </button>
            <button class="x" aria-label="Delete" onClick={() => { if (confirm(t(W.deleteQ))) p.refresh(training.remove(x.id)) }}>✕</button>
          </div>
        ))}
      </div>
      <p class="hint tr-foot">{t(W.foot)}</p>
    </div>
  )
}

function PlanCard(p: { lg: Lg; st: State; plan: Plan; start: () => void; change: () => void; end: () => void }) {
  const { lg, st, plan } = p
  const t = (row: Row, ...a: (string | number)[]) => f(lg, row, ...a)
  const prog = PROG[plan.program]
  const done = training.done(st)
  const total = plan.perWeek * plan.weeks
  const week = weekOf(plan)
  const finished = done >= total || week > plan.weeks
  const inWeek = st.log.filter(x => x.kind === 'program' && x.program === plan.program && x.at >= Math.max(plan.startedAt, weekStart(Date.now()))).length
  const next = useMemo(() => planSession(plan, done, Math.min(week, plan.weeks)), [plan, done, week])
  const main = next.steps.filter(s => s.phase === 'main' && s.round === 1)
  const rounds = next.steps.find(s => s.phase === 'main')?.rounds ?? 1
  return (
    <div class="pcard tr-plan" style={{ '--c': prog.color } as any}>
      <div class="row">
        <div class="grow">
          <span class="tr-kicker it">{t(prog.name).toUpperCase()}</span>
          <h2 class="it">{finished ? t(W.complete) : t(W.weekOf, Math.min(week, plan.weeks), plan.weeks)}</h2>
        </div>
        {!finished && isEasyWeek(Math.min(week, plan.weeks)) && <span class="ins-chip volt">{t(W.easyWeek)}</span>}
      </div>
      <div class="tr-track" aria-label={t(W.thisWeek, inWeek, plan.perWeek)}>
        {Array.from({ length: plan.perWeek }, (_, i) => <i class={i < inWeek ? 'on' : ''} />)}
        <span>{t(W.thisWeek, Math.min(inWeek, plan.perWeek), plan.perWeek)}</span>
      </div>
      <div class="tr-bar"><i style={{ width: `${Math.min(100, (done / total) * 100)}%` }} /></div>
      {finished ? <>
        <p>{t(W.completeText, t(prog.name), done)}</p>
        <VoltButton title={t(W.choose)} height={60} size={22} onClick={p.change} />
      </> : <>
        {isEasyWeek(Math.min(week, plan.weeks)) && <p>{t(W.easyWeekHint)}</p>}
        <div class="tr-next">
          <span class="tr-kicker it">{t(W.next)} · {t(W.letter, letter(next.template))}</span>
          <b class="it">{t(next.title).toUpperCase()}</b>
          <span class="tr-sub">{t(W.aboutMin, Math.round(next.seconds / 60))} · {t(W.shape, rounds, main.length)}</span>
          <div class="tr-thumbs">{main.map(s => <div title={t(EXI[s.ex].name)}><Figure id={s.ex} size={52} still /></div>)}</div>
        </div>
        <VoltButton title={t(W.start)} sub={t(next.title)} height={68} onClick={p.start} />
      </>}
      <div class="chips">
        <button class="tr-mini it" onClick={p.change}>{t(W.change)}</button>
        <button class="tr-mini ghost it" onClick={p.end}>{t(W.end)}</button>
      </div>
    </div>
  )
}

function Bars(p: { lg: Lg; bars: WeekBar[]; color: string }) {
  const max = Math.max(30, ...p.bars.map(b => b.minutes))
  return (
    <div class="tr-bars" role="img" aria-label={f(p.lg, W.chart)}>
      {p.bars.map((b, i) => (
        <div class="col">
          <span class="v">{b.minutes || ''}</span>
          <i style={{ height: `${Math.max(4, (b.minutes / max) * 100)}%`, background: i === p.bars.length - 1 ? p.color : undefined }} />
          <span class="d">{new Date(b.start).toLocaleDateString(undefined, { day: 'numeric', month: 'numeric' })}</span>
        </div>
      ))}
    </div>
  )
}

// ---------- Programs ----------

function ProgramList(p: { lg: Lg; pick: (id: string) => void }) {
  const t = (row: Row, ...a: (string | number)[]) => f(p.lg, row, ...a)
  return (
    <>
      {PROGRAMS.map(pr => (
        <button class="pcard tr-prog" style={{ '--c': pr.color } as any} onClick={() => p.pick(pr.id)}>
          <Figure id={pr.cover} size={84} />
          <div class="grow">
            <b class="it">{t(pr.name).toUpperCase()}</b>
            <span class="tr-focus">{t(pr.focus)}</span>
            <span class="tr-blurb">{t(pr.blurb)}</span>
            <span class="tr-tags">{pr.sports.map(s => <em>{t(W.sport[s])}</em>)}<em>{t(W.sessionsN, pr.sessions.length)}</em></span>
          </div>
        </button>
      ))}
    </>
  )
}

function Programs(p: { lg: Lg; header: ComponentChildren; pick: (id: string) => void }) {
  return <div class="cards tr">{p.header}<ProgramList lg={p.lg} pick={p.pick} /></div>
}

function Setup(p: { lg: Lg; id: string; st: State; header: ComponentChildren; done: (s: State) => void }) {
  const { lg } = p
  const t = (row: Row, ...a: (string | number)[]) => f(lg, row, ...a)
  const prog = PROG[p.id]
  const prev = p.st.plan ?? p.st.past?.[p.st.past.length - 1]?.plan
  const [sport, setSport] = useState<Sport>(prev?.sport ?? prog.sports[0])
  const [perWeek, setPerWeek] = useState(prev?.perWeek ?? 3)
  const [level, setLevel] = useState<Level>(prev?.level ?? 'beg')
  const [intensity, setIntensity] = useState<Intensity>(prev?.intensity ?? 'mod')
  const [weeks, setWeeks] = useState(6)
  const [safety, setSafety] = useState(false)
  const avg = Math.round(prog.sessions.reduce((a, s) => a + build(s, level, intensity, 1, prog.warm, prog.cool).seconds, 0) / prog.sessions.length / 60)
  const go = () => {
    if (!p.st.safetyOk && !safety) { setSafety(true); return }
    const plan: Plan = { id: 'p' + Date.now(), program: prog.id, sport, perWeek, level, intensity, weeks, startedAt: Date.now() }
    p.done(training.update(s => {
      if (s.plan) s.past = [...(s.past ?? []), { plan: s.plan, endedAt: Date.now(), done: training.done(s) }]
      s.plan = plan; s.safetyOk = true
    }))
  }
  return (
    <div class="cards tr">
      {p.header}
      <div class="pcard tr-prog static" style={{ '--c': prog.color } as any}>
        <Figure id={prog.cover} size={96} />
        <div class="grow"><span class="tr-focus">{t(prog.focus)}</span><span class="tr-blurb">{t(prog.blurb)}</span></div>
      </div>
      <div class="pcard">
        <h3 class="tr-h it">{t(W.setSport)}</h3>
        <div class="chips">{(['padel', 'tennis'] as Sport[]).map(s => <Chip label={t(W.sport[s])} on={sport === s} onClick={() => setSport(s)} />)}</div>
        <h3 class="tr-h it">{t(W.setFreq)}</h3>
        <div class="chips">{[2, 3, 4, 5].map(n => <Chip label={t(W.perWeek, n)} on={perWeek === n} onClick={() => setPerWeek(n)} />)}</div>
        <h3 class="tr-h it">{t(W.setLevel)}</h3>
        <div class="tr-opts">{(['beg', 'int', 'adv'] as Level[]).map(l => (
          <button class={`tr-opt ${level === l ? 'on' : ''}`} aria-pressed={level === l} onClick={() => setLevel(l)}><b class="it">{t(W.level[l][0])}</b><span>{t(W.level[l][1])}</span></button>
        ))}</div>
        <h3 class="tr-h it">{t(W.setInt)}</h3>
        <div class="tr-opts">{(['easy', 'mod', 'hard'] as Intensity[]).map(l => (
          <button class={`tr-opt ${intensity === l ? 'on' : ''}`} aria-pressed={intensity === l} onClick={() => setIntensity(l)}><b class="it">{t(W.intensity[l][0])}</b><span>{t(W.intensity[l][1])}</span></button>
        ))}</div>
        <h3 class="tr-h it">{t(W.setLen)}</h3>
        <div class="chips">{[4, 6, 8].map(n => <Chip label={t(W.weeksN, n)} on={weeks === n} onClick={() => setWeeks(n)} />)}</div>
        <p class="tr-summary">{t(W.summary, avg, perWeek * weeks)}</p>
      </div>
      <div class="pcard">
        <h3 class="tr-h it">{t(W.inside)}</h3>
        {prog.sessions.map((s, i) => (
          <div class="tr-inside">
            <b class="it">{t(W.letter, letter(i))} · {t(s.name)}</b>
            <div class="tr-thumbs">{s.ex.map(id => <div title={t(EXI[id].name)}><Figure id={id} size={46} still /><small>{t(EXI[id].name)}</small></div>)}</div>
          </div>
        ))}
        <p class="tr-small">{t(W.noKit)}</p>
      </div>
      <VoltButton title={t(W.startProgram)} sub={t(W.startProgramSub)} height={70} size={24} onClick={go} />
      <p class="hint tr-foot">{t(W.foot)}</p>
      {safety && (
        <div class="dim" onClick={e => e.target === e.currentTarget && setSafety(false)}>
          <div class="dlg ok" role="dialog" aria-modal="true">
            <h2 class="it">{t(W.safetyTitle)}</h2>
            <p>{t(W.safetyText)}</p>
            <div class="btns"><button class="keep it" onClick={() => { setSafety(false); training.update(s => { s.safetyOk = true }); p.st.safetyOk = true; go() }}>{t(W.understand)}</button></div>
          </div>
        </div>
      )}
    </div>
  )
}

// ---------- Library ----------

function Library(p: { lg: Lg; header: ComponentChildren }) {
  const t = (row: Row, ...a: (string | number)[]) => f(p.lg, row, ...a)
  const [area, setArea] = useState<Area | 'all'>('all')
  const areas: (Area | 'all')[] = ['all', 'warm', 'legs', 'core', 'arms', 'speed', 'cool']
  return (
    <div class="cards tr">
      {p.header}
      <Art scene="practice"/><div class="chips tr-scroll">{areas.map(a => <Chip label={t(W.areas[a])} on={area === a} onClick={() => setArea(a)} />)}</div>
      {EX.filter(e => area === 'all' || e.area === area).map(e => (
        <div class="pcard tr-ex">
          <Figure id={e.id} size={110} />
          <div class="grow">
            <b class="it">{t(e.name).toUpperCase()}</b>
            <span class="tr-tags"><em>{t(W.areas[e.area])}</em>{e.kit && <em>{t(W.kit[e.kit])}</em>}</span>
            <ol class="tr-cues">{e.cues.map(c => <li>{t(c)}</li>)}</ol>
            <span class="tr-why"><b>{t(W.why)}:</b> {t(e.why)}</span>
          </div>
        </div>
      ))}
    </div>
  )
}

// ---------- Session player ----------

function wakeLock() {
  let lock: any = null
  const get = () => { if (document.visibilityState === 'visible') (navigator as any).wakeLock?.request('screen').then((l: any) => (lock = l)).catch(() => {}) }
  get()
  document.addEventListener('visibilitychange', get)
  return () => { document.removeEventListener('visibilitychange', get); lock?.release?.().catch?.(() => {}) }
}

type Mode = 'ready' | 'work' | 'rest'

function Player(p: { lg: Lg; draft: Draft; finish: (seconds: number) => void; quit: (seconds: number, steps: number) => void }) {
  const { lg } = p
  const t = (row: Row, ...a: (string | number)[]) => f(lg, row, ...a)
  const steps = p.draft.built.steps
  const [i, setI] = useState(0)
  const [mode, setMode] = useState<Mode>('ready')
  const [left, setLeft] = useState(5)
  const [paused, setPaused] = useState(false)
  const [flash, setFlash] = useState(false)
  const s = steps[i]
  const e = EXI[s.ex]
  const total = (x = s) => x.kind === 'time' ? x.amount * (x.side ? 2 : 1) : 0
  const elapsed = () => Math.round((Date.now() - p.draft.startedAt) / 1000)
  useEffect(wakeLock, [])

  const startWork = (n: number) => { setI(n); setMode('work'); setLeft(total(steps[n])); sfx.beep(true) }
  const endWork = () => {
    if (i === steps.length - 1) { sfx.beep(true); p.finish(elapsed()); return }
    if (s.rest > 0) { setMode('rest'); setLeft(s.rest) } else startWork(i + 1)
  }
  const timed = mode !== 'work' || s.kind === 'time'
  const ref = useRef({ left, mode, i, endWork, startWork })
  ref.current = { left, mode, i, endWork, startWork }
  useEffect(() => {
    if (paused || !timed) return
    const id = setInterval(() => {
      const r = ref.current
      const n = r.left - 1
      if (n <= 0) {
        if (r.mode === 'work') r.endWork()
        else r.startWork(r.mode === 'ready' ? r.i : r.i + 1)
        return
      }
      if (n <= 3) sfx.beep(false)
      const st = steps[r.i]
      if (r.mode === 'work' && st.side && st.kind === 'time' && n === st.amount) { sfx.beep(true); setFlash(true); setTimeout(() => setFlash(false), 2500) }
      setLeft(n)
    }, 1000)
    return () => clearInterval(id)
  }, [paused, timed, mode, i])
  useEffect(() => { music.unlock() }, [])

  const nextIdx = mode === 'ready' ? i : i + 1
  const showing = mode === 'work' ? s : steps[nextIdx] ?? s
  // While resting, the label already names what comes next.
  const shownIdx = mode === 'work' ? i : Math.min(nextIdx, steps.length - 1)
  const phase = showing.phase === 'warm' ? t(W.warmup) : showing.phase === 'cool' ? t(W.cool) : t(W.round, showing.round, showing.rounds)
  const ex = EXI[showing.ex]
  const amountLine = (x: typeof s) => x.kind === 'reps' ? `${x.amount} ${t(W.reps)}${x.side ? ' · ' + t(W.each) : ''}` : `${x.amount} ${t(W.secs)}${x.side ? ' · ' + t(W.each) : ''}`
  useEffect(()=>{
    const detail=[paused?'paused':mode,t(ex.name),timed?mmss(left):amountLine(s),phase].join('|')
    window.dispatchEvent(new CustomEvent('pp-drill',{detail}))
  },[mode,left,i,paused])
  useEffect(()=>{
    const toggle=(e:Event)=>setPaused((e as CustomEvent).detail==='pause')
    window.addEventListener('pp-drill-control',toggle)
    return ()=>{window.removeEventListener('pp-drill-control',toggle);window.dispatchEvent(new CustomEvent('pp-drill',{detail:''}))}
  },[])
  const pct = ((i + (mode === 'work' ? 0.5 : mode === 'rest' ? 1 : 0)) / steps.length) * 100

  return (
    <div class={`tr-player mode-${mode}`}>
      <div class="tr-ptop">
        <button class="pback" aria-label={t(W.endBtn)} onClick={() => { if (confirm(t(W.endEarly))) p.quit(elapsed(), i) }}>
          <svg aria-hidden="true" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round"><path d="M6 6l12 12M18 6 6 18" /></svg>
        </button>
        <div class="grow">
          <span class="tr-kicker it">{phase} · {t(W.stepOf, shownIdx + 1, steps.length)}</span>
          <div class="tr-bar"><i style={{ width: `${pct}%` }} /></div>
        </div>
      </div>

      {mode !== 'work' && <div class="tr-rest it">{mode === 'ready' ? t(W.getReady) : t(W.rest)}<b>{left}</b><span>{t(W.upNext)}</span></div>}
      <div class={`tr-stage ${mode !== 'work' ? 'small' : ''}`}>
        <Figure id={showing.ex} class="tr-big" still={paused} />
        {flash && <div class="tr-flash it">{t(W.switchSides)}</div>}
      </div>
      <h2 class="tr-name it">{t(ex.name).toUpperCase()}</h2>
      {mode === 'work'
        ? (s.kind === 'time' ? <div class="tr-count it">{mmss(left)}<small>{amountLine(s)}</small></div>
          : <div class="tr-count it">{s.amount}<small>{amountLine(s)}</small></div>)
        : <div class="tr-amount it">{amountLine(showing)}</div>}
      <ol class="tr-cues big">{ex.cues.map(c => <li>{t(c)}</li>)}</ol>
      {mode === 'work' && <p class="tr-why">{t(e.why)}</p>}
      {mode === 'work' && s.kind === 'reps' && <p class="tr-small">{t(W.tapDone)}</p>}

      <div class="tr-controls">
        <button class="tr-ctl it" disabled={i === 0 && mode !== 'rest'} onClick={() => { sfx.click(); startWork(mode === 'work' ? Math.max(0, i - 1) : i) }}>{t(W.back)}</button>
        {timed && <button class="tr-ctl it" onClick={() => setPaused(!paused)}>{paused ? t(W.resume) : t(W.pause)}</button>}
        {mode === 'rest' && <button class="tr-ctl it" onClick={() => setLeft(left + 15)}>{t(W.plus)}</button>}
        {mode === 'work' && s.kind === 'reps'
          ? <button class="tr-ctl go it" onClick={endWork}>{t(W.done)}</button>
          : <button class="tr-ctl go it" onClick={() => mode === 'work' ? endWork() : startWork(nextIdx)}>{t(W.skip)}</button>}
      </div>
    </div>
  )
}

// ---------- Finish and log ----------

function Effort(p: { lg: Lg; v: number; set: (n: number) => void }) {
  return (
    <>
      <div class="tr-effort" role="radiogroup" aria-label={f(p.lg, W.effort)}>
        {Array.from({ length: 10 }, (_, k) => k + 1).map(n => (
          <button role="radio" aria-checked={p.v === n} class={`it ${p.v === n ? 'on' : ''} ${p.v >= n ? 'fill' : ''}`} style={{ '--h': `${130 - n * 13}` } as any} onClick={() => p.set(n)}>{n}</button>
        ))}
      </div>
      <p class="tr-small">{p.v ? `${p.v} · ${f(p.lg, W.effortL[p.v])}` : f(p.lg, W.effortQ)}</p>
    </>
  )
}

function Extras(p: { lg: Lg; place: string; setPlace: (s: string) => void; hr: string; setHr: (s: string) => void; notes: string; setNotes: (s: string) => void }) {
  const t = (row: Row) => f(p.lg, row)
  return (
    <>
      <label class="tr-field"><span class="it">{t(W.where)}</span><input class="text-in" value={p.place} maxLength={60} placeholder={t(W.wherePh)} onInput={e => p.setPlace((e.target as HTMLInputElement).value)} /></label>
      <label class="tr-field"><span class="it">{t(W.hr)}</span><input class="text-in" inputMode="numeric" value={p.hr} maxLength={3} placeholder={t(W.hrPh)} onInput={e => p.setHr((e.target as HTMLInputElement).value.replace(/\D/g, ''))} /></label>
      <label class="tr-field"><span class="it">{t(W.notes)}</span><textarea class="text-in" rows={2} maxLength={280} value={p.notes} onInput={e => p.setNotes((e.target as HTMLTextAreaElement).value)} /></label>
    </>
  )
}

const hrOk = (s: string) => { const n = parseInt(s); return n >= 40 && n <= 230 ? n : undefined }

function Finish(p: { lg: Lg; draft: Draft; seconds: number; partial: boolean; steps: number; header: ComponentChildren; save: (x: Session) => void }) {
  const { lg, draft } = p
  const t = (row: Row, ...a: (string | number)[]) => f(lg, row, ...a)
  const [rpe, setRpe] = useState(0)
  const [place, setPlace] = useState('')
  const [hr, setHr] = useState('')
  const [notes, setNotes] = useState('')
  const minutes = Math.max(1, Math.round(p.seconds / 60))
  const done = draft.built.steps.slice(0, p.partial ? p.steps : undefined)
  const exercises = new Set(done.map(s => s.ex)).size
  const rounds = draft.built.steps.find(s => s.phase === 'main')?.rounds
  const fig = draft.built.steps.find(s => s.phase === 'main')?.ex ?? draft.built.steps[0].ex
  const save = () => p.save({
    id: 't' + draft.startedAt, at: draft.startedAt, minutes, kind: draft.kind, title: draft.built.title, program: draft.program, template: draft.template,
    week: draft.week, weeks: draft.weeks, exercises, rounds, rpe: rpe || undefined, place: place.trim() || undefined, hr: hrOk(hr), notes: notes.trim() || undefined, partial: p.partial || undefined,
  })
  return (
    <div class="cards tr">
      {p.header}
      <Art scene="club"/><div class="pcard tr-done" style={{ '--c': draft.program ? PROG[draft.program].color : '#7BE33D' } as any}>
        <Figure id={fig} size={120} />
        <div class="grow">
          <b class="it">{t(draft.built.title).toUpperCase()}</b>
          <div class="tr-stats">
            <div><b class="it">{minutes}</b><span>{t(W.stMinutes)}</span></div>
            <div><b class="it">{exercises}</b><span>{t(W.cardEx)}</span></div>
          </div>
          {p.partial && <span class="ins-chip warn">{t(W.partial)}</span>}
        </div>
      </div>
      <div class="pcard">
        <h3 class="tr-h it">{t(W.effort)}</h3>
        <Effort lg={lg} v={rpe} set={setRpe} />
        <Extras lg={lg} place={place} setPlace={setPlace} hr={hr} setHr={setHr} notes={notes} setNotes={setNotes} />
      </div>
      <VoltButton title={t(W.save)} height={64} onClick={save} />
    </div>
  )
}

function LogOther(p: { lg: Lg; header: ComponentChildren; save: (x: Session) => void }) {
  const { lg } = p
  const t = (row: Row, ...a: (string | number)[]) => f(lg, row, ...a)
  const kinds: Kind[] = ['match', 'class', 'tennis', 'gym', 'run', 'other']
  const [kind, setKind] = useState<Kind>('match')
  const [minutes, setMinutes] = useState('90')
  const [day, setDay] = useState(0)
  const [rpe, setRpe] = useState(0)
  const [place, setPlace] = useState('')
  const [hr, setHr] = useState('')
  const [notes, setNotes] = useState('')
  const save = () => {
    const at = Date.now() - day * 86400_000 - Math.max(1, parseInt(minutes) || 60) * 60_000
    p.save({ id: 'o' + Date.now(), at, minutes: Math.max(1, Math.min(600, parseInt(minutes) || 60)), kind, rpe: rpe || undefined, place: place.trim() || undefined, hr: hrOk(hr), notes: notes.trim() || undefined })
  }
  return (
    <div class="cards tr">
      {p.header}
      <div class="pcard">
        <h3 class="tr-h it">{t(W.what)}</h3>
        <div class="chips">{kinds.map(k => <Chip label={t(W.kinds[k])} on={kind === k} onClick={() => setKind(k)} />)}</div>
        <h3 class="tr-h it">{t(W.minutes)}</h3>
        <div class="chips">
          {[30, 45, 60, 90, 120].map(n => <Chip label={String(n)} on={minutes === String(n)} onClick={() => setMinutes(String(n))} />)}
          <input class="text-in tr-num" inputMode="numeric" value={minutes} maxLength={3} onInput={e => setMinutes((e.target as HTMLInputElement).value.replace(/\D/g, ''))} aria-label={t(W.minutes)} />
        </div>
        <h3 class="tr-h it">{t(W.when)}</h3>
        <div class="chips"><Chip label={t(W.today)} on={day === 0} onClick={() => setDay(0)} /><Chip label={t(W.yesterday)} on={day === 1} onClick={() => setDay(1)} /></div>
        <h3 class="tr-h it">{t(W.effort)}</h3>
        <Effort lg={lg} v={rpe} set={setRpe} />
        <Extras lg={lg} place={place} setPlace={setPlace} hr={hr} setHr={setHr} notes={notes} setNotes={setNotes} />
      </div>
      <VoltButton title={t(W.save)} height={64} onClick={save} />
    </div>
  )
}

// ---------- Sharing ----------

function useCard(make: () => Promise<Blob>, deps: any[]) {
  const [card, setCard] = useState<{ blob: Blob; url: string } | null>(null)
  useEffect(() => {
    let url = ''
    make().then(blob => { url = URL.createObjectURL(blob); setCard({ blob, url }) }).catch(() => {})
    return () => { if (url) URL.revokeObjectURL(url) }
  }, deps)
  return card
}

function ShareButtons(p: { lg: Lg; card: { blob: Blob } | null; text: string; name: string; say: (m: string) => void; post?: () => void }) {
  const t = (row: Row) => f(p.lg, row)
  return (
    <div class="tr-share-btns">
      <button class="tr-ctl go it" disabled={!p.card} onClick={async () => { if (!p.card) return; const r = await shareImage(p.card.blob, p.name, p.text); if (r === 'saved') p.say(t(W.imageSaved)) }}>{t(W.shareImage)}</button>
      <button class="tr-ctl it" onClick={async () => { const r = await shareOrCopy(p.text, SITE); if (r === 'copied') p.say(t(W.copied)) }}>{t(W.shareText)}</button>
      {p.post && <button class="tr-ctl it" onClick={p.post}>{presentationMode()==='arcade'?(p.lg==='ES'?'MI DIARIO':'MY JOURNAL'):f(p.lg, ['POST TO FEED', 'PUBLICAR EN EL FEED', 'PUBLICAR AL FEED'])}</button>}
    </div>
  )
}

function ShareSession(p: { lg: Lg; st: State; id: string; header: ComponentChildren; say: (m: string) => void; done: () => void }) {
  const { lg, st } = p
  const t = (row: Row, ...a: (string | number)[]) => f(lg, row, ...a)
  const x = st.log.find(y => y.id === p.id)
  const fig = x?.program && x.template != null ? PROG[x.program].sessions[x.template]?.ex[0] : x?.kind === 'warmup' ? 'splitstep' : x?.kind === 'cooldown' ? 'hipflexor' : x?.kind === 'run' ? 'shuttle' : 'smash'
  const card = useCard(() => x ? drawSessionCard(lg, x, weekBars(st.log), fig ?? 'smash', streak(st.log)) : Promise.reject(), [p.id, lg])
  if (!x) return <div class="cards tr">{p.header}</div>
  const title = sessionTitle(lg, x)
  const text = x.rpe ? t(W.shareLine, title, x.minutes, x.rpe) : t(W.shareLineNoRpe, title, x.minutes)
  // Place and heart rate are offered in the composer, unticked; they leave the post's data unless ticked there.
  const { place: _place, ...data } = { ...toPost(x), fig }
  const post = socialApi && (() => socialApi!().then(m => m.openComposer?.({
    kind: 'training', title, text, data,
    vitals: { mins: x.minutes, ...(x.hr ? { hrAvg: x.hr } : {}) }, ...(x.place ? { place: { name: x.place } } : {}),
    stripVitals: (d: any) => { const { hr: _hr, ...rest } = d; return rest },
    preview: () => <TrainingPost data={data} lg={lg} />,
  })).catch(() => {}))
  return (
    <div class="cards tr">
      {p.header}
      <div class="tr-card-preview">{card ? <img src={card.url} alt={title} /> : <div class="tr-card-ph" />}</div>
      <ShareButtons lg={lg} card={card} text={text} name={`padelpop-training-${new Date(x.at).toISOString().slice(0, 10)}.png`} say={p.say} post={post || undefined} />
      {x.notes && <p class="hint">{x.notes}</p>}
      <VoltButton title={t(W.done)} height={56} size={22} onClick={p.done} />
    </div>
  )
}

function ShareProgress(p: { lg: Lg; st: State; header: ComponentChildren; say: (m: string) => void }) {
  const { lg, st } = p
  const t = (row: Row, ...a: (string | number)[]) => f(lg, row, ...a)
  const bars = weekBars(st.log)
  const since = bars[0].start
  const sessions = st.log.filter(x => x.at >= since).length
  const minutes = bars.reduce((a, b) => a + b.minutes, 0)
  const stk = streak(st.log)
  const prog = st.plan ? PROG[st.plan.program] : null
  const card = useCard(() => drawProgressCard(lg, bars, sessions, minutes, stk, prog ? t(prog.name) : '', prog?.color ?? '#7BE33D'), [lg])
  const text = t(W.progressLine, sessions, minutes, stk)
  return (
    <div class="cards tr">
      {p.header}
      <Art scene="club"/><div class="tr-card-preview">{card ? <img src={card.url} alt={t(W.cardMine)} /> : <div class="tr-card-ph" />}</div>
      <ShareButtons lg={lg} card={card} text={text} name={`padelpop-progress-${new Date().toISOString().slice(0, 10)}.png`} say={p.say} />
    </div>
  )
}

function Tactics({lg}:{lg:Lg}) {
  const t=(a:string,b:string,c:string)=>lg==='ES'?b:lg==='CA'?c:a
  const [mode,set]=useState(0), [index,go]=useState(0), [answer,pick]=useState(-1)
  const [score,mark]=useState(0), [order,sort]=useState<number[]>([])
  // Cue, shot, recovery, contact depth, opponent depth, target, paired movement, alternatives
  const cards:[string,string,string,number,number,number,number,number,number,number][]=[
    [t('Fast ball at your body','Bola rápida al cuerpo','Bola ràpida al cos'),t('Block low through the middle','Bloquea bajo al centro','Bloqueja baix al centre'),t('Short swing. Recover your balance.','Gesto corto. Recupera el equilibrio.','Gest curt. Recupera l’equilibri.'),171,78,50,68,171,4,9],
    [t('Deep drive reaching the glass','Bola profunda al cristal','Bola profunda al vidre'),t('Let it rebound','Espera el rebote','Espera el rebot'),t('Make space, then return low through the middle.','Deja espacio y devuelve bajo al centro.','Fes espai i torna baix al centre.'),171,76,50,65,171,10,7],
    [t('Lob beyond your reach','Globo que te supera','Globus que et supera'),t('Turn and retreat','Gira y retrocede','Gira i recula'),t('Move back together. Play after the bounce.','Volved juntos. Juega tras el bote.','Reculeu junts. Juga després del bot.'),124,29,25,184,171,7,10],
    [t('Low ball while moving forward','Bola baja al avanzar','Bola baixa en avançar'),t('Soft block to the feet','Bloqueo suave a los pies','Bloqueig suau als peus'),t('Stop and split-step before their reply.','Frena y haz un salto de ajuste antes de su golpe.','Atura’t i fes un salt d’ajust abans del cop.'),145,72,74,79,145,10,9],
    [t('Both crowd the net. You have time.','Ambos pegados a la red. Tienes tiempo.','Tots dos a la xarxa. Tens temps.'),t('Lob deep','Globo profundo','Globus profund'),t('Advance together if they turn back.','Subid juntos si retroceden.','Pugeu junts si reculen.'),172,89,68,16,125,10,1],
    [t('Low ball. They stand off the net.','Bola baja. Dejan espacio ante la red.','Bola baixa. Deixen espai davant la xarxa.'),t('Chiquita to the feet','Chiquita a los pies','Chiquita als peus'),t('Step in if they volley upwards.','Avanza si volean hacia arriba.','Avança si volegen cap amunt.'),170,65,74,73,141,10,7],
    [t('Volley below the tape','Volea por debajo de la cinta','Volea per sota de la cinta'),t('Controlled volley down the middle','Volea controlada al centro','Volea controlada al centre'),t('Give it clearance. Hold the net.','Deja margen sobre la red y mantén la posición.','Deixa marge sobre la xarxa i mantén la posició.'),126,30,50,34,126,10,2],
    [t('Medium lob within reach','Globo medio a tu alcance','Globus mitjà al teu abast'),t('Bandeja deep','Bandeja profunda','Safata profunda'),t('Use a controlled overhead. Recover the net if they stay back.','Controla el golpe y recupera la red si siguen atrás.','Controla el cop i recupera la xarxa si segueixen al fons.'),146,26,82,15,125,10,1],
    [t('High volley. They cover the corners.','Volea alta. Cubren las esquinas.','Volea alta. Cobreixen les cantonades.'),t('Volley into the gap','Volea al hueco','Volea al forat'),t('Aim between them and cover the reply.','Apunta entre ambos y cubre la respuesta.','Apunta entre tots dos i cobreix la resposta.'),120,27,50,20,120,4,2],
    [t('High volley. Both pinned deep.','Volea alta. Ambos muy al fondo.','Volea alta. Tots dos molt al fons.'),t('Short angled volley','Volea corta cruzada','Volea curta creuada'),t('Use the empty space in front of them.','Usa el espacio libre delante de ellos.','Aprofita l’espai lliure davant seu.'),119,12,89,71,119,4,2],
    [t('Easy short lob in front of you','Globo corto y fácil delante de ti','Globus curt i fàcil davant teu'),t('Controlled smash','Remate controlado','Rematada controlada'),t('Stay balanced and watch for the rebound.','Mantén el equilibrio y observa el rebote.','Mantén l’equilibri i vigila el rebot.'),119,33,49,49,119,1,2],
    [t('High back-glass rebound. You are set.','Rebote alto de fondo. Estás en equilibrio.','Rebot alt de fons. Tens equilibri.'),t('Bajada through the gap','Bajada por el hueco','Baixada pel forat'),t('Drive down the middle. Advance on a weak reply.','Ataca el centro. Sube si responden flojo.','Ataca el centre. Puja si responen fluix.'),162,73,50,65,139,2,9]
  ]
  const quiz=mode===2, id=quiz?order[index]:index
  const [cue,shot,tip,y,o,x,z,end,a,b]=cards[id]
  const reveal=!quiz||answer>=0, phase=Math.floor(id/4)
  const color=['#ff858d','#ffd460','#96f88d'][phase]
  const label=[t('Defend','Defiende','Defensa'),t('Build','Construye','Construeix'),t('Attack','Ataca','Ataca')][phase]
  const start=(m:number)=>{
    const deck=cards.map((_,i)=>i)
    for(let i=11;i>0;i--){const j=Math.floor(Math.random()*(i+1));[deck[i],deck[j]]=[deck[j],deck[i]]}
    sort(deck);go(0);mark(0);pick(-1);set(m)
  }
  const learn=t('Playbook','Jugadas','Jugades'), test=t('Quiz','Test','Test')
  const options=[a,b]; options.splice((index+id)%3,0,id)
  const incoming=id===1||id===11?'M74 '+o+' L36 170 L30 199 L26 '+y:'M74 '+o+' L26 '+(id===2?184:y)
  return <section class="pcard ppTac">
    <style>{`
    .ppTac button{font:600 14px/1.25 Rubik,sans-serif;min-height:44px;border:0;border-radius:13px;background:#302951;color:white;padding:10px;flex:1;cursor:pointer}
    .ppTac button[aria-pressed=true],.ppTac button.right{background:#ceff46;color:#14132c}
    .ppTac button.wrong{background:#94394c}
    .ppTac .pair{display:flex;gap:7px;margin:6px 0}
    .ppTac .choices{display:grid;gap:6px}
    .ppTac .field{display:grid;grid-template-columns:37% 1fr;align-items:center;gap:12px;margin:12px 0}
    .ppTac .field svg{width:100%;max-width:145px;margin:auto;height:auto}
    .ppTac .field p{font:500 14px/1.35 Rubik,sans-serif;margin:7px 0;color:#e4def9}
    .ppTac button:disabled{opacity:.55}
    `}</style>
    <div class="pair"><button onClick={()=>start(mode?0:1)} style={{textAlign:'left',background:'transparent',fontSize:18,padding:0}}>{t('Padel tactics','Táctica de pádel','Tàctica de pàdel')} {mode?'−':'+'}</button>
    {!mode&&<button style={{flex:'0 0 auto'}} onClick={()=>start(2)}>{test} →</button>}</div>
    {!!mode&&<>
      <div class="pair">{[learn,test].map((v,i)=><button key={v} aria-pressed={mode===i+1} onClick={()=>{if(mode!==i+1)start(i+1)}}>{v}</button>)}</div>
      <div class="field">
        <svg viewBox="-4 -4 108 208" role="img" aria-label={cue+(reveal?' · '+shot:'')}>
          <rect width="100" height="200" rx="2" fill="#115570" stroke="#9cd5ec"/>
          <path d="M0 30H100M0 170H100M50 30V170" stroke="#9cd5ec" fill="none" stroke-width=".7"/>
          <path d="M-3 100H103" stroke="white" stroke-width="2"/>
          <path d={incoming} fill="none" stroke="#ffb5a9" stroke-dasharray="3 3" stroke-width="1.5"/>
          {reveal&&end!==y&&[26,74].map(k=><path key={k} d={'M'+(k-7)+' '+y+' V'+end+' l-3 '+(end<y?5:-5)+' m3 '+(end<y?-5:5)+' l3 '+(end<y?5:-5)} fill="none" stroke="#76eaff" stroke-width="2"/>)}
          {reveal&&id!==2&&<><path d={'M26 '+y+' L'+x+' '+z} stroke="#dcff50" stroke-width="2.2"/><circle cx={x} cy={z} r="6" fill="#dcff5044" stroke="#dcff50"/></>}
          {[26,74].map(k=><g key={k}><circle cx={k} cy={o} r="5" fill="#ff907e"/><circle cx={k} cy={y} r="5" fill="#54dcff" stroke={k===26?'white':'none'} stroke-width="2"/></g>)}
          {typeof matchMedia!=='undefined'&&!matchMedia('(prefers-reduced-motion: reduce)').matches?
            <circle r="2.9" fill="#ecff69" key={id+'ball'}><animateMotion {...({ path: incoming } as Record<string, string>)} dur={id===0?'0.45s':'1.1s'} fill="freeze"/></circle>:
            <circle r="2.9" fill="#ecff69" cx={26} cy={id===2?184:y-7}/>}
        </svg>
        <div aria-live="polite">
          <small>{index+1} / 12 {quiz?' · '+score+' ✓':''}</small>
          <p>{cue}</p>
          {reveal?<><strong style={{color}}>{label} · {shot}</strong><p>{tip}</p></>:<strong>{t('Your shot?','¿Qué juegas?','Què jugues?')}</strong>}
        </div>
      </div>
      <div style={{fontSize:12,marginBottom:10}}><span style={{color:'#76eaff'}}>● {t('You & partner','Tu pareja y tú','La parella i tu')}</span>　<span style={{color:'#ffad9f'}}>┄ {t('Incoming','Entrada','Entrada')}</span>　{reveal&&id!==2&&<span style={{color:'#dcff50'}}>━ {t('Shot','Golpe','Cop')}</span>}</div>
      {quiz&&<div class="choices">{options.map(k=><button key={k} class={reveal?k===id?'right':answer===k?'wrong':'':''} aria-disabled={reveal} onClick={()=>{if(!reveal){pick(k);if(k===id)mark(score+1)}}}>{reveal?k===id?'✓ ':answer===k?'× ':'':''}{cards[k][1]}</button>)}</div>}
      <div class="pair">
        {!quiz&&<button disabled={!index} onClick={()=>go(index-1)}>← {t('Back','Atrás','Enrere')}</button>}
        {reveal&&<button onClick={()=>{if(index===11)start(2);else{go(index+1);pick(-1)}}}>{index===11?quiz?t('Play again','Repetir','Repeteix'):test:t('Next','Siguiente','Següent')} →</button>}
      </div>
    </>}
  </section>
}
