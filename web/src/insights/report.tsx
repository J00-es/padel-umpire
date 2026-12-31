import {presentationMode} from '../world'
// The post-match insights report: the match's story, every number that mattered, each player's serve and return,
// a coach that adapts to your level, and your progress over time. Shareable as a picture or a live link.
import { useMemo, useRef, useState } from 'preact/hooks'
import type { ComponentChildren } from 'preact'
import { WebHistory } from '@engine'
import type { Lg } from '../i18n'
import { store } from '../store'
import {
  bandOf, BENCH, coach, games, moments, momentum, pct, playerStats, progressPoint, rp, story, teamOfName, teamStats,
  type Band, type Game, type MatchPoint, type Ratio, type Team, type Timeline,
} from './analyze'
import { f, SIG, STORY, W, type Row } from './copy'
import { drawCard } from './card'
import { localWatch, pack, reportLink, shareImage, shareOrCopy, type WatchSum } from './share'
import { openComposer } from '../social/api'
import { O as SO, f as sf } from '../social/copy'
import './insights.css'

const BLUE = '#2F8BFF', RED = '#FF3550'
const history = WebHistory.getInstance()
const tcol = (t: Team) => t === 'US' ? BLUE : RED

export function timelineOf(record: any, lg: Lg): Timeline {
  return JSON.parse(history.timeline(JSON.stringify(record), (lg ?? 'EN').toLowerCase()))
}

type Tab = 'story' | 'stats' | 'players' | 'coach' | 'progress'

export function Insights(p: {
  lg: Lg; record: any; watch?: WatchSum | null; level: string; me?: string; shared?: boolean
  header: ComponentChildren; say: (m: string) => void; textReport?: string
}) {
  const { lg } = p
  const t = (row: any, ...a: (string | number)[]) => f(lg, row as Row, ...a)
  const tl = useMemo(() => timelineOf(p.record, lg), [p.record, lg])
  const watch = p.watch === undefined ? localWatch(p.record.id) : p.watch
  const us = useMemo(() => teamStats(tl, 'US'), [tl]), them = useMemo(() => teamStats(tl, 'THEM'), [tl])
  const st = story(tl, us, them)
  const [tab, setTab] = useState<Tab>('story')
  const [sel, setSel] = useState<number | null>(null)
  const myTeam: Team = (p.me && teamOfName(tl, p.me)) || 'US'
  const name = (x: Team) => x === 'US' ? tl.nameUs : tl.nameThem
  const mins = tl.points.length >= 2 ? Math.round(((tl.endedAt ?? tl.points[tl.points.length - 1].t) - tl.startedAt) / 60000) : null
  const tabs: Tab[] = p.shared ? ['story', 'stats', 'players', 'coach'] : ['story', 'stats', 'players', 'coach', 'progress']

  return (
    <div class="cards ins">
      {p.header}
      <Hero tl={tl} lg={lg} storyText={f(lg, STORY[st.key] ?? STORY.won, ...st.args)} mins={mins} />
      <div class="ins-tabs" role="tablist">
        {tabs.map(x => <button role="tab" aria-selected={tab === x} class={`it ${tab === x ? 'on' : ''}`} onClick={() => setTab(x)}>{t(W.tabs[x])}</button>)}
      </div>
      {tab === 'story' && <>
        <Momentum tl={tl} lg={lg} sel={sel} setSel={setSel} />
        <Moments tl={tl} lg={lg} sel={sel} pick={setSel} />
        <GameGrid tl={tl} lg={lg} />
      </>}
      {tab === 'stats' && <>
        <HeadToHead tl={tl} lg={lg} />
        <BySet tl={tl} lg={lg} />
        <Reasons tl={tl} lg={lg} us={us} them={them} />
        {watch && <Watch w={watch} lg={lg} tl={tl} />}
      </>}
      {tab === 'players' && <Players tl={tl} lg={lg} />}
      {tab === 'coach' && <Coach tl={tl} lg={lg} level={p.level} team={myTeam} />}
      {tab === 'progress' && <Progress lg={lg} me={p.me ?? ''} current={tl} />}
      <ShareBar lg={lg} tl={tl} record={p.record} us={us} them={them} st={st} level={p.level} watch={watch} say={p.say} text={p.textReport} shared={p.shared} />
      {p.textReport && <details class="pcard ins-text"><summary class="it">{t(W.textReport)}</summary><pre class="report-pop">{p.textReport}</pre></details>}
      <p class="hint ins-foot">{name('US')} · {name('THEM')}</p>
    </div>
  )
}

// ---------- Hero ----------

function Hero(p: { tl: Timeline; lg: Lg; storyText: string; mins: number | null }) {
  const { tl, lg } = p
  const L = tl.lineup
  const sets = tl.sets.length ? tl.sets : []
  const live = !tl.winner && tl.points.length > 0
  const row = (x: Team) => {
    const names = (x === 'US' ? [L.usLeft, L.usRight] : [L.themLeft, L.themRight]).filter(n => n?.trim()).join(' · ')
    return (
      <div class={`ins-team ${tl.winner === x ? 'win' : ''}`} style={{ '--c': tcol(x) } as any}>
        <i />
        <div class="who"><b class="it">{(x === 'US' ? tl.nameUs : tl.nameThem).toUpperCase()}</b>{names && <span>{names}</span>}</div>
        {tl.winner === x && <span class="ins-won it">✓</span>}
        <div class="sets">
          {sets.map(s => {
            const mine = x === 'US' ? (s.mtb ? s.tbUs : s.us) : (s.mtb ? s.tbThem : s.them)
            const theirs = x === 'US' ? (s.mtb ? s.tbThem : s.them) : (s.mtb ? s.tbUs : s.us)
            const tb = !s.mtb && s.tbUs != null && (mine ?? 0) < (theirs ?? 0) ? (x === 'US' ? s.tbUs : s.tbThem) : null
            return <span class={`it ${(mine ?? 0) > (theirs ?? 0) ? 'hi' : ''}`}>{mine}{tb != null && <sup>{tb}</sup>}</span>
          })}
          {live && <span class="it now">{x === 'US' ? tl.gamesUs : tl.gamesThem}</span>}
        </div>
      </div>
    )
  }
  return (
    <div class="pcard ins-hero">
      {row('US')}
      {row('THEM')}
      <p class="ins-story it">{p.storyText}</p>
      <div class="chips">
        <span class="ins-chip">{new Date(tl.startedAt).toLocaleDateString()}</span>
        {p.mins != null && <span class="ins-chip">{f(lg, W.minutes as Row, p.mins)}</span>}
        <span class="ins-chip">{f(lg, W.points as Row, tl.points.length)}</span>
        {tl.golden && <span class="ins-chip">{f(lg, W.goldenP as Row)}</span>}
        {!tl.winner && <span class="ins-chip warn">{f(lg, W.unfinished as Row)}</span>}
      </div>
    </div>
  )
}

// ---------- Momentum ----------

function Momentum(p: { tl: Timeline; lg: Lg; sel: number | null; setSel: (i: number | null) => void }) {
  const { tl, lg } = p
  const [set, setSet] = useState(0)
  const svg = useRef<SVGSVGElement>(null)
  const m = useMemo(() => momentum(tl), [tl])
  const P = tl.points
  if (!P.length) return null
  const setsPlayed = Math.max(...P.map(x => x.s))
  const idx = P.map((_, i) => i).filter(i => !set || P[i].s === set)
  const from = idx[0], to = idx[idx.length - 1]
  const base = from > 0 ? m[from - 1] : 0
  const vals = [base, ...idx.map(i => m[i])]
  const lo = Math.min(0, ...vals), hi = Math.max(0, ...vals)
  const span = Math.max(4, hi - lo)
  const Wd = 340, H = 150, pad = 8
  const X = (k: number) => pad + (k / Math.max(1, vals.length - 1)) * (Wd - 2 * pad)
  const Y = (v: number) => pad + ((hi + (span - (hi - lo)) / 2) - v) / span * (H - 2 * pad)
  const line = vals.map((v, k) => `${k ? 'L' : 'M'}${X(k).toFixed(1)},${Y(v).toFixed(1)}`).join('')
  const areaPath = `${line}L${X(vals.length - 1).toFixed(1)},${Y(0).toFixed(1)}L${X(0).toFixed(1)},${Y(0).toFixed(1)}Z`
  const pick = (clientX: number) => {
    const r = svg.current!.getBoundingClientRect()
    const k = Math.round(((clientX - r.left) / r.width * Wd - pad) / (Wd - 2 * pad) * (vals.length - 1))
    p.setSel(idx[Math.max(0, Math.min(idx.length - 1, k - 1))] ?? null)
  }
  const selK = p.sel != null ? idx.indexOf(p.sel) + 1 : 0
  const sp = p.sel != null ? P[p.sel] : null
  const serverName = (x: typeof sp) => {
    if (!x) return ''
    const L = tl.lineup
    const n = x.sv === 'US' ? (x.ss === 'LEFT' ? L.usLeft : L.usRight) : (x.ss === 'LEFT' ? L.themLeft : L.themRight)
    return n?.trim() || (x.sv === 'US' ? tl.nameUs : tl.nameThem)
  }
  const tags = (x: NonNullable<typeof sp>) => [x.mp && 'MATCH POINT', !x.mp && x.sp && 'SET POINT', x.bp && 'BREAK POINT', x.gp && f(lg, W.goldenP as Row).toUpperCase(), x.tb && 'TIEBREAK'].filter(Boolean) as string[]
  return (
    <div class="pcard">
      <div class="row"><h2 class="it">{f(lg, W.momentum as Row)}</h2></div>
      {setsPlayed > 1 && <div class="chips">
        {[0, ...Array.from({ length: setsPlayed }, (_, i) => i + 1)].map(n => <button class={`pchip ${set === n ? 'on' : ''}`} onClick={() => { setSet(n); p.setSel(null) }}>{n ? f(lg, W.set as Row, n) : f(lg, W.all as Row)}</button>)}
      </div>}
      <svg ref={svg} class="ins-mom" viewBox={`0 0 ${Wd} ${H}`} role="img" aria-label={f(lg, W.momentum as Row)}
        onPointerDown={e => { (e.target as Element).setPointerCapture?.(e.pointerId); pick(e.clientX) }}
        onPointerMove={e => { if (e.buttons || e.pointerType === 'mouse') pick(e.clientX) }}>
        <defs>
          <clipPath id="mup"><rect x="0" y="0" width={Wd} height={Y(0)} /></clipPath>
          <clipPath id="mdn"><rect x="0" y={Y(0)} width={Wd} height={H} /></clipPath>
        </defs>
        {/* Set boundaries */}
        {idx.map((i, k) => P[i].sw && k < idx.length - 1 ? <line x1={X(k + 1)} x2={X(k + 1)} y1={pad} y2={H - pad} class="ins-grid" /> : null)}
        <line x1={pad} x2={Wd - pad} y1={Y(0)} y2={Y(0)} class="ins-axis" />
        <path d={areaPath} fill={BLUE} opacity=".16" clip-path="url(#mup)" />
        <path d={areaPath} fill={RED} opacity=".16" clip-path="url(#mdn)" />
        <path d={line} fill="none" stroke={BLUE} stroke-width="2" stroke-linejoin="round" stroke-linecap="round" clip-path="url(#mup)" />
        <path d={line} fill="none" stroke={RED} stroke-width="2" stroke-linejoin="round" stroke-linecap="round" clip-path="url(#mdn)" />
        {/* Breaks of serve */}
        {idx.map((i, k) => P[i].gw && !P[i].tb && P[i].gw !== P[i].sv ? <circle cx={X(k + 1)} cy={Y(vals[k + 1])} r="4" fill={tcol(P[i].gw!)} stroke="#17142A" stroke-width="2" /> : null)}
        {sp && selK > 0 && <>
          <line x1={X(selK)} x2={X(selK)} y1={pad} y2={H - pad} class="ins-cross" />
          <circle cx={X(selK)} cy={Y(vals[selK])} r="6" fill={tcol(sp.w)} stroke="#fff" stroke-width="2" />
        </>}
        <text x={pad + 2} y={pad + 12} class="ins-svg-l">{tl.nameUs}</text>
        <text x={pad + 2} y={H - pad - 4} class="ins-svg-l">{tl.nameThem}</text>
      </svg>
      {sp ? (
        <div class="ins-read" style={{ '--c': tcol(sp.w) } as any}>
          <b class="it">{f(lg, W.pointN as Row, p.sel! + 1)} · {f(lg, W.set as Row, sp.s)} · {sp.gu}–{sp.gt} · {sp.l}</b>
          <span>{f(lg, W.serving as Row, serverName(sp))} · <em>{f(lg, W.wonBy as Row, sp.w === 'US' ? tl.nameUs : tl.nameThem)}</em>{sp.r ? ` · “${sp.r}”` : ''}</span>
          {tags(sp).length > 0 && <div class="chips">{tags(sp).map(x => <span class="ins-chip volt">{x}</span>)}</div>}
        </div>
      ) : <p class="hint">{f(lg, W.momentumHint as Row, tl.nameUs, tl.nameThem)}</p>}
    </div>
  )
}

function Moments(p: { tl: Timeline; lg: Lg; sel: number | null; pick: (i: number) => void }) {
  const { tl, lg } = p
  const [all, setAll] = useState(false)
  const every = useMemo(() => moments(tl).filter(m => m.kind !== 'golden'), [tl])
  // The biggest moments first when there are many: sets, comebacks, saved set points, runs, then breaks.
  const rank: Record<string, number> = { match: 0, comeback: 1, set: 2, tiebreak: 2, savedSet: 3, run: 4, break: 5 }
  const top = new Set([...every].sort((a, b) => rank[a.kind] - rank[b.kind] || (b.n ?? 0) - (a.n ?? 0)).slice(0, 8))
  const ms = all ? every : every.filter(m => top.has(m))
  if (!every.length) return null
  const nm = (x: Team) => x === 'US' ? tl.nameUs : tl.nameThem
  return (
    <div class="pcard">
      <h2 class="it">{f(lg, W.keyMoments as Row)}</h2>
      <ol class="ins-moments">
        {ms.map(m => (
          <li><button class={`plain ${p.sel === m.i ? 'on' : ''}`} style={{ '--c': tcol(m.team) } as any} onClick={() => p.pick(m.i)}>
            <i class={`k-${m.kind}`} />
            <span>{f(lg, W.m[m.kind] as Row, nm(m.team), m.n ?? '')}</span>
            <small>{f(lg, W.set as Row, tl.points[m.i].s)} · {m.score}</small>
          </button></li>
        ))}
      </ol>
      {every.length > ms.length || all ? <button class="pchip" onClick={() => setAll(!all)}>{all ? '−' : `+${every.length - ms.length}`}</button> : null}
    </div>
  )
}

function GameGrid(p: { tl: Timeline; lg: Lg }) {
  const { tl, lg } = p
  const gs = useMemo(() => games(tl), [tl])
  const [open, setOpen] = useState<Game | null>(null)
  if (!gs.length) return null
  const sets = [...new Set(gs.map(g => g.set))]
  const L = tl.lineup
  const who = (g: Game) => (g.server === 'US' ? (g.serverSide === 'LEFT' ? L.usLeft : L.usRight) : (g.serverSide === 'LEFT' ? L.themLeft : L.themRight))?.trim() || (g.server === 'US' ? tl.nameUs : tl.nameThem)
  return (
    <div class="pcard">
      <h2 class="it">{f(lg, W.games as Row)}</h2>
      {sets.map(n => (
        <div class="ins-gset">
          <span class="lbl it">{f(lg, W.set as Row, n)}</span>
          <div class="ins-gcells">
            {gs.filter(g => g.set === n).map(g => (
              <button aria-label={`${who(g)} ${g.winner ?? ''}`} class={`ins-g ${g.winner && g.winner !== g.server && !g.tiebreak ? 'brk' : ''} ${open === g ? 'on' : ''} ${g.tiebreak ? 'tb' : ''}`}
                style={{ '--c': g.winner ? tcol(g.winner) : '#3A3466' } as any} onClick={() => setOpen(open === g ? null : g)}>
                {g.tiebreak ? 'TB' : (who(g)[0] ?? '').toUpperCase()}{(g.deuce || g.golden) && <sup>•</sup>}
              </button>
            ))}
          </div>
        </div>
      ))}
      {open ? (
        <div class="ins-gdetail">
          <b class="it">{open.tiebreak ? f(lg, W.tiebreak as Row) : `${f(lg, W.serving as Row, who(open))} · ${open.gu}–${open.gt}`}{open.winner && !open.tiebreak ? ` · ${open.winner === open.server ? f(lg, W.held as Row) : f(lg, W.broken as Row)}` : ''}{open.golden ? ` · ${f(lg, W.goldenP as Row)}` : open.deuce ? ` · ${f(lg, W.deuce as Row)}` : ''}</b>
          <div class="ins-dots">{tl.points.slice(open.from, open.to + 1).map(x => <span style={{ background: tcol(x.w) }} title={x.l}>{x.l}</span>)}</div>
        </div>
      ) : <p class="hint">{f(lg, W.gamesHint as Row)}</p>}
    </div>
  )
}

// ---------- Stats ----------

function HeadToHead(p: { tl: Timeline; lg: Lg }) {
  const { tl, lg } = p
  const a = teamStats(tl, 'US'), b = teamStats(tl, 'THEM')
  type R = { k: keyof typeof W.st; us: Ratio | number; them: Ratio | number; note?: Row }
  const rows: R[] = [
    { k: 'points', us: { n: a.won, d: a.total }, them: { n: b.won, d: b.total } },
    { k: 'serve', us: a.serve, them: b.serve },
    { k: 'ret', us: a.ret, them: b.ret },
    { k: 'holds', us: a.holds, them: b.holds },
    { k: 'bp', us: a.bpWon, them: b.bpWon },
    { k: 'pressure', us: a.pressure, them: b.pressure, note: W.pressureNote as Row },
    { k: 'closing', us: a.closing, them: b.closing },
    { k: 'golden', us: a.golden, them: b.golden },
    { k: 'deuce', us: a.deuceGames, them: b.deuceGames },
    { k: 'tb', us: a.tiebreaks, them: b.tiebreaks },
    { k: 'run', us: a.runPoints, them: b.runPoints },
    { k: 'quick', us: a.quick, them: b.quick, note: W.longNote as Row },
    { k: 'long', us: a.long, them: b.long },
  ]
  const [open, setOpen] = useState<string | null>(null)
  const show = rows.filter(r => typeof r.us === 'number' ? (r.us || (r.them as number)) : (r.us as Ratio).d + (r.them as Ratio).d > 0)
  return (
    <div class="pcard">
      <div class="row"><h2 class="it">{f(lg, W.head as Row)}</h2></div>
      <div class="ins-legend"><span style={{ '--c': BLUE } as any}>{tl.nameUs}</span><span style={{ '--c': RED } as any}>{tl.nameThem}</span></div>
      {show.map(r => {
        const num = typeof r.us === 'number'
        const pu = num ? r.us as number : rp(r.us as Ratio), pt = num ? r.them as number : rp(r.them as Ratio)
        const max = num ? Math.max(1, pu, pt) : 100
        const lab = (v: Ratio | number) => typeof v === 'number' ? String(v) : `${rp(v)}%`
        const better = pu === pt ? null : pu > pt ? 'US' : 'THEM'
        return (
          <button class="plain ins-h2h" onClick={() => setOpen(open === r.k ? null : r.k)} aria-expanded={open === r.k}>
            <span class={`v it ${better === 'US' ? 'hi' : ''}`}>{lab(r.us)}</span>
            <span class="bars">
              <span class="l"><i style={{ width: `${pu / max * 100}%`, background: BLUE }} /></span>
              <span class="lab">{f(lg, W.st[r.k] as Row)}</span>
              <span class="r"><i style={{ width: `${pt / max * 100}%`, background: RED }} /></span>
            </span>
            <span class={`v it ${better === 'THEM' ? 'hi' : ''}`}>{lab(r.them)}</span>
            {open === r.k && <span class="more">
              {!num && `${(r.us as Ratio).n}/${(r.us as Ratio).d} · ${(r.them as Ratio).n}/${(r.them as Ratio).d}`}
              {r.note && <><br />{f(lg, r.note)}</>}
            </span>}
          </button>
        )
      })}
    </div>
  )
}

function BySet(p: { tl: Timeline; lg: Lg }) {
  const { tl, lg } = p
  const a = teamStats(tl, 'US')
  if (a.bySet.length < 1) return null
  return (
    <div class="pcard">
      <h2 class="it">{f(lg, W.bySet as Row)}</h2>
      {a.bySet.map((r, i) => {
        const u = r.n, th = r.d - r.n, res = tl.sets[i]
        return (
          <div class="ins-setbar">
            <span class="lbl it">{f(lg, W.set as Row, i + 1)}</span>
            <span class="bar">
              <i style={{ flex: u, background: BLUE }}><b>{u}</b></i>
              <i style={{ flex: th, background: RED }}><b>{th}</b></i>
            </span>
            <span class="res it">{res?.label ?? ''}</span>
          </div>
        )
      })}
    </div>
  )
}

function Reasons(p: { tl: Timeline; lg: Lg; us: any; them: any }) {
  const { tl, lg, us, them } = p
  const list = (m: Record<string, number>) => Object.entries(m).sort((a, b) => b[1] - a[1]).slice(0, 6)
  const lu = list(us.reasonsWon), lt = list(them.reasonsWon)
  if (!lu.length && !lt.length) return null
  const max = Math.max(1, ...lu.map(x => x[1]), ...lt.map(x => x[1]))
  const col = (title: string, l: [string, number][], c: string) => (
    <div class="ins-rcol">
      <b class="it">{title}</b>
      {l.map(([k, v]) => <div class="ins-rrow"><span>{k}</span><i style={{ width: `${v / max * 100}%`, background: c }} /><em>{v}</em></div>)}
    </div>
  )
  return (
    <div class="pcard">
      <h2 class="it">{f(lg, W.reasons as Row)}</h2>
      <div class="ins-rgrid">
        {lu.length > 0 && col(f(lg, W.wonWith as Row, tl.nameUs), lu, BLUE)}
        {lt.length > 0 && col(f(lg, W.wonWith as Row, tl.nameThem), lt, RED)}
      </div>
      <p class="hint">{f(lg, W.reasonsHint as Row)}</p>
    </div>
  )
}

const SHOT: Record<string, Row> = {
  FOREHAND: ['Forehand', 'Derecha', 'Dreta'], BACKHAND: ['Backhand', 'Revés', 'Revés'], VOLLEY: ['Volley', 'Volea', 'Volea'],
  BANDEJA: ['Bandeja', 'Bandeja', 'Safata'], SMASH: ['Smash', 'Remate', 'Remat'], LOB: ['Lob', 'Globo', 'Globus'], SERVE: ['Serve', 'Saque', 'Servei'],
}

function Watch(p: { w: WatchSum; lg: Lg; tl: Timeline }) {
  const { w, lg, tl } = p
  const types = Object.entries(w.total.byType).sort((a, b) => b[1] - a[1])
  const max = Math.max(1, ...types.map(x => x[1]))
  const us = teamStats(tl, 'US')
  return (
    <div class="pcard">
      <h2 class="it">{f(lg, W.watch as Row)}</h2>
      <p><b>{f(lg, W.shots as Row, w.total.shots)}</b> · {f(lg, W.power as Row, w.total.avgPower, w.total.topPower)}{w.total.hrAvg ? ` · ${f(lg, W.heart as Row, w.total.hrAvg, w.total.hrMax)}` : ''}</p>
      {types.length > 0 && types.map(([k, v]) => (
        <div class="ins-rrow"><span>{SHOT[k] ? f(lg, SHOT[k]) : f(lg, W.unnamed as Row)}</span><i style={{ width: `${v / max * 100}%`, background: '#7B5CFF' }} /><em>{pct(v, w.total.shots)}%</em></div>
      ))}
      {w.sets.length > 1 && <div class="ins-wsets">
        {w.sets.map(s => {
          const share = us.bySet[s.set - 1] ? rp(us.bySet[s.set - 1]) : null
          return <div><b class="it">{f(lg, W.set as Row, s.set)}</b><span>{f(lg, W.shots as Row, s.shots)}</span><span>{f(lg, W.power as Row, s.avgPower, s.topPower)}</span>{s.hrAvg > 0 && <span>{f(lg, W.heart as Row, s.hrAvg, s.hrMax)}</span>}{share != null && <span>{f(lg, W.st.points as Row)}: {share}%</span>}</div>
        })}
      </div>}
      <p class="hint">{f(lg, W.watchHint as Row)}</p>
    </div>
  )
}

// ---------- Players ----------

function Players(p: { tl: Timeline; lg: Lg }) {
  const { tl, lg } = p
  const ps = useMemo(() => playerStats(tl), [tl])
  const named = ps.filter(x => x.name.trim())
  const bestS = [...named].filter(x => x.servePts.d >= 6).sort((a, b) => rp(b.servePts) - rp(a.servePts))[0]
  const bestR = [...named].filter(x => x.returnPts.d >= 6).sort((a, b) => rp(b.returnPts) - rp(a.returnPts))[0]
  const bar = (r: Ratio, c: string) => <span class="ins-pbar"><i style={{ width: `${rp(r)}%`, background: c }} /></span>
  return (
    <>
      {(bestS || bestR) && <div class="pcard ins-callouts">
        {bestS && <p>🎯 <b>{f(lg, W.bestServer as Row, bestS.name, rp(bestS.servePts))}</b></p>}
        {bestR && <p>🛡️ <b>{f(lg, W.bestReturner as Row, bestR.name, rp(bestR.returnPts))}</b></p>}
      </div>}
      {(['US', 'THEM'] as Team[]).map(team => (
        <div class="pcard">
          <div class="row"><i class="ins-swatch" style={{ background: tcol(team) }} /><h2 class="it">{(team === 'US' ? tl.nameUs : tl.nameThem).toUpperCase()}</h2></div>
          {ps.filter(x => x.team === team).map(x => (
            <div class="ins-player">
              <div class="nm"><b class="it">{x.name.trim() || '—'}</b><small>{x.side === 'RIGHT' ? f(lg, W.drive as Row) : f(lg, W.reves as Row)}</small></div>
              <div class="col"><small>{f(lg, W.serveCol as Row)}</small>{bar(x.servePts, tcol(team))}<span>{x.servePts.d ? `${rp(x.servePts)}%` : '–'} · {f(lg, W.gamesHeld as Row, x.serveGames.n, x.serveGames.d)}</span></div>
              <div class="col"><small>{f(lg, W.returnCol as Row)}</small>{bar(x.returnPts, tcol(team))}<span>{x.returnPts.d ? `${rp(x.returnPts)}%` : '–'} · {x.returnPts.n}/{x.returnPts.d}</span></div>
            </div>
          ))}
        </div>
      ))}
      <p class="hint">{f(lg, W.playersHint as Row)}</p>
      {!named.length && <p class="hint">{f(lg, W.noNames as Row)}</p>}
    </>
  )
}

// ---------- Coach ----------

function Coach(p: { tl: Timeline; lg: Lg; level: string; team: Team }) {
  const { tl, lg } = p
  const [team, setTeam] = useState<Team>(p.team)
  const [band, setBand] = useState<Band>(bandOf(p.level) ?? 'club')
  const c = useMemo(() => coach(tl, team, band), [tl, team, band])
  const card = (s: typeof c.all[number], strong: boolean) => {
    const cp = SIG[s.key]
    const [tip, drill] = cp.tips[band]
    return (
      <div class={`ins-tip ${strong ? 'good' : 'work'}`}>
        <b class="it">{f(lg, strong ? cp.strong : cp.weak)}</b>
        <p>{f(lg, cp.ev, ...s.args)}</p>
        {strong ? <p class="how"><em class="it">{f(lg, W.keep as Row)}</em> {f(lg, cp.keep)}</p> : <>
          <p class="how">{f(lg, tip)}</p>
          <p class="drill"><em class="it">{f(lg, W.drill as Row)}</em> {f(lg, drill)}</p>
        </>}
      </div>
    )
  }
  return (
    <>
      <div class="pcard">
        <small class="it ins-lbl">{f(lg, W.insightsFor as Row)}</small>
        <div class="chips">{(['US', 'THEM'] as Team[]).map(x => <button class={`pchip ${team === x ? 'on' : ''}`} onClick={() => setTeam(x)}>{x === 'US' ? tl.nameUs : tl.nameThem}</button>)}</div>
        <small class="it ins-lbl">{f(lg, W.level as Row)}</small>
        <div class="chips">{(['starter', 'club', 'advanced'] as Band[]).map(b => <button class={`pchip ${band === b ? 'on' : ''}`} onClick={() => setBand(b)}>{f(lg, W.band[b] as Row)}</button>)}</div>
        <p class="hint">{f(lg, W.levelHint as Row)}</p>
      </div>
      {tl.points.length < 16 ? <p class="hint">{f(lg, W.tooShort as Row)}</p> : <>
        <div class="pcard"><h2 class="it ins-good">{f(lg, W.strengths as Row)}</h2>{c.strengths.length ? c.strengths.map(s => card(s, true)) : c.best ? card(c.best, true) : <p>{f(lg, W.noStrength as Row)}</p>}</div>
        <div class="pcard"><h2 class="it ins-work">{f(lg, W.workOn as Row)}</h2>{c.work.length ? c.work.map(s => card(s, false)) : <p>{f(lg, W.noWork as Row)}</p>}</div>
        <BenchNote lg={lg} band={band} />
      </>}
    </>
  )
}

function BenchNote(p: { lg: Lg; band: Band }) {
  const b = BENCH[p.band]
  return <p class="hint">{f(p.lg, W.st.holds as Row)}: {f(p.lg, W.typical as Row, b.hold)} · {f(p.lg, W.st.serve as Row)}: {f(p.lg, W.typical as Row, b.serve)}</p>
}

// ---------- Progress ----------

type Metric = 'share' | 'hold' | 'ret' | 'pressure' | 'golden'

function Progress(p: { lg: Lg; me: string; current: Timeline }) {
  const { lg } = p
  const [metric, setMetric] = useState<Metric>('share')
  const [sel, setSel] = useState<number | null>(null)
  const pts = useMemo(() => {
    const out: MatchPoint[] = []
    for (const r of Object.values<any>(store.history())) {
      if (!r?.rallies?.length || r.rallies.length < 8) continue
      try {
        const tl = timelineOf(r, lg)
        const team = (p.me && teamOfName(tl, p.me)) || (p.me ? null : 'US')
        if (team) out.push(progressPoint(tl, team))
      } catch {}
    }
    return out.sort((a, b) => a.at - b.at).slice(-12)
  }, [lg, p.me])
  if (pts.length < 2) return <div class="pcard"><h2 class="it">{f(lg, W.progressTitle as Row)}</h2><p>{f(lg, W.progressNeed as Row)}</p></div>
  const wins = pts.filter(x => x.won === true).length, losses = pts.filter(x => x.won === false).length
  const vals = pts.map(x => x[metric] as number | null)
  const known = vals.filter((v): v is number => v != null)
  const avg = known.length ? Math.round(known.reduce((a, b) => a + b, 0) / known.length) : 0
  const best = known.length ? Math.max(...known) : 0
  const cur = pts.find(x => x.id === p.current.id)
  const curV = cur ? cur[metric] as number | null : null
  const Wd = 340, H = 150, pad = 14
  const X = (i: number) => pad + i / Math.max(1, pts.length - 1) * (Wd - 2 * pad)
  const Y = (v: number) => pad + (100 - v) / 100 * (H - 2 * pad)
  let d = ''
  vals.forEach((v, i) => { if (v != null) d += `${d ? 'L' : 'M'}${X(i).toFixed(1)},${Y(v).toFixed(1)}` })
  const s = sel != null ? pts[sel] : null
  const VIOLET = '#9B7BFF'
  return (
    <>
      <div class="pcard">
        <h2 class="it">{f(lg, W.progressTitle as Row)}</h2>
        <p class="hint">{p.me ? f(lg, W.progressWho as Row, p.me) : f(lg, W.progressTeamA as Row)}</p>
        <div class="ins-tiles">
          <div><small>{f(lg, W.record as Row)}</small><b class="it">{f(lg, W.wl as Row, wins, losses)}</b></div>
          <div><small>{f(lg, W.pm[metric] as Row)}</small><b class="it">{f(lg, W.avg as Row, avg)}</b></div>
          <div><small>&nbsp;</small><b class="it">{f(lg, W.best as Row, best)}</b></div>
          {curV != null && <div><small>{f(lg, W.thisMatch as Row)}</small><b class={`it ${curV >= avg ? 'up' : 'down'}`}>{curV}% {curV >= avg ? '▲' : '▼'}</b></div>}
        </div>
        <div class="chips">{(['share', 'hold', 'ret', 'pressure', 'golden'] as Metric[]).map(m => <button class={`pchip ${metric === m ? 'on' : ''}`} onClick={() => setMetric(m)}>{f(lg, W.pm[m] as Row)}</button>)}</div>
        <svg class="ins-mom" viewBox={`0 0 ${Wd} ${H}`} role="img" aria-label={f(lg, W.progressTitle as Row)}>
          {[25, 50, 75].map(v => <line x1={pad} x2={Wd - pad} y1={Y(v)} y2={Y(v)} class="ins-grid" />)}
          <line x1={pad} x2={Wd - pad} y1={Y(avg)} y2={Y(avg)} class="ins-ref" />
          <text x={Wd - pad} y={Y(avg) - 4} text-anchor="end" class="ins-svg-l">{f(lg, W.avg as Row, avg)}</text>
          <path d={d} fill="none" stroke={VIOLET} stroke-width="2" stroke-linejoin="round" />
          {vals.map((v, i) => v == null ? null : (
            <g onClick={() => setSel(sel === i ? null : i)} style={{ cursor: 'pointer' }}>
              <circle cx={X(i)} cy={Y(v)} r="14" fill="transparent" />
              <circle cx={X(i)} cy={Y(v)} r={sel === i ? 6 : 4.5} fill={pts[i].won ? VIOLET : '#17142A'} stroke={VIOLET} stroke-width="2" />
            </g>
          ))}
        </svg>
        {s ? <p><b>{new Date(s.at).toLocaleDateString()}</b> · {s.won == null ? f(lg, W.unfinished as Row) : s.won ? '✓' : '✕'} {s.label} · {f(lg, W.pm[metric] as Row)} {(s[metric] ?? '–') + (s[metric] != null ? '%' : '')}</p>
          : <p class="hint">● = W · ○ = L</p>}
      </div>
    </>
  )
}

// ---------- Share ----------

function ShareBar(p: { lg: Lg; tl: Timeline; record: any; us: any; them: any; st: any; level: string; watch: WatchSum | null; say: (m: string) => void; text?: string; shared?: boolean }) {
  const { lg } = p
  const [busy, setBusy] = useState('')
  const title = `${p.tl.nameUs} vs ${p.tl.nameThem} · PadelPop`
  const run = async (k: string, fn: () => Promise<void>) => { if (busy) return; setBusy(k); try { await fn() } catch (e) { console.warn(e) } finally { setBusy('') } }
  return (
    <div class="pcard ins-share">
      <h2 class="it">{f(lg, W.share as Row)}</h2>
      {!p.shared && <button class="slant it" onClick={() => {
        const data = pack(p.record, p.level, p.watch)
        openComposer({
          kind: 'match', title: `${p.tl.nameUs} vs ${p.tl.nameThem}`, data,
          // Heart rate rides inside the watch summary: it goes only if the person ticks it.
          vitals: p.watch?.total?.hrAvg ? { hrAvg: p.watch.total.hrAvg, hrMax: p.watch.total.hrMax } : undefined,
          stripVitals: (d: any) => {
            if (!d.wt) return d
            const noHr = (x: any) => ({ ...x, hrAvg: 0, hrMax: 0 })
            return { ...d, wt: { sets: d.wt.sets.map(noHr), total: noHr(d.wt.total) } }
          },
        })
      }}><span>{presentationMode()==='arcade'?(lg==='ES'?'MI DIARIO':'MY JOURNAL'):sf(lg, SO.postToFeed)}</span><small>{presentationMode()==='arcade'?(lg==='ES'?'Añade una nota privada':'Add a private note'):sf(lg, SO.postToFeedSub)}</small></button>}
      <button class="slant it" disabled={!!busy} onClick={() => run('img', async () => {
        const blob = await drawCard(lg, p.tl, p.us, p.them, p.st)
        const r = await shareImage(blob, `padelpop-${new Date(p.tl.startedAt).toISOString().slice(0, 10)}.png`, title)
        if (r === 'saved') p.say(f(lg, W.saved as Row))
      })}><span>{busy === 'img' ? '…' : f(lg, W.shareImage as Row)}</span><small>{f(lg, W.shareImageSub as Row)}</small></button>
      <button class="slant it" disabled={!!busy} onClick={() => run('link', async () => {
        const url = p.shared ? location.href : await reportLink(p.record, p.level, p.watch)
        const r = await shareOrCopy(title, url)
        if (r === 'copied') p.say(f(lg, W.linkCopied as Row))
      })}><span>{busy === 'link' ? '…' : f(lg, W.shareLink as Row)}</span><small>{f(lg, W.shareLinkSub as Row)}</small></button>
      {p.text && <button class="slant it" onClick={() => run('text', async () => { await navigator.clipboard?.writeText(p.text!); p.say(f(lg, W.copied as Row)) })}>
        <span>{f(lg, W.shareText as Row)}</span><small>{f(lg, W.shareTextSub as Row)}</small></button>}
      <p class="hint">{f(lg, W.privacy as Row)}</p>
    </div>
  )
}

