// The numbers behind the post-match insights report. Everything is worked out on the phone from the engine's
// point-by-point timeline (WebHistory.timeline): who won each point, at what score, who served and from which box.

export type Team = 'US' | 'THEM'
export type Side = 'LEFT' | 'RIGHT'

/** One point, as the engine's timeline gives it (short keys keep share links small). */
export type Pt = {
  w: Team; t: number; r?: string; e?: boolean
  s: number; gu: number; gt: number; l: string
  sv: Team; ss: Side; bx: Side
  tb?: boolean; mtb?: boolean; bp?: boolean; gp?: boolean; du?: boolean; pr?: boolean; sp?: boolean; mp?: boolean
  gpu?: boolean; gpt?: boolean
  gw?: Team; sw?: Team; mw?: Team
}
export type SetRes = { us: number; them: number; label: string; tbUs?: number; tbThem?: number; mtb: boolean }
export type Timeline = {
  id: string; startedAt: number; endedAt?: number; quit: boolean; undos: number
  nameUs: string; nameThem: string
  lineup: { usLeft: string; usRight: string; themLeft: string; themRight: string }
  bestOf: number; golden: boolean; winner: Team | null
  setsUs: number; setsThem: number; gamesUs: number; gamesThem: number; now: string
  sets: SetRes[]; points: Pt[]
}

export const other = (t: Team): Team => t === 'US' ? 'THEM' : 'US'
export const pct = (n: number, d: number) => d ? Math.round(n * 100 / d) : 0
export type Ratio = { n: number; d: number }
export const ratio = (n = 0, d = 0): Ratio => ({ n, d })
export const rp = (r: Ratio) => pct(r.n, r.d)

/** A game as a whole: who served it, who won it, and its points. */
export type Game = { set: number; index: number; server: Team; serverSide: Side; winner: Team; tiebreak: boolean; deuce: boolean; golden: boolean; from: number; to: number; gu: number; gt: number }

export function games(tl: Timeline): Game[] {
  const out: Game[] = []
  let from = 0
  let deuce = false, golden = false
  tl.points.forEach((p, i) => {
    if (p.du) deuce = true
    if (p.gp) golden = true
    if (p.gw) {
      const f = tl.points[from]
      out.push({ set: f.s, index: out.filter(g => g.set === f.s).length, server: f.sv, serverSide: f.ss, winner: p.gw, tiebreak: !!f.tb, deuce, golden, from, to: i, gu: f.gu, gt: f.gt })
      from = i + 1; deuce = false; golden = false
    }
  })
  // The game being played when the match stopped.
  if (from < tl.points.length) {
    const f = tl.points[from]
    out.push({ set: f.s, index: out.filter(g => g.set === f.s).length, server: f.sv, serverSide: f.ss, winner: null as any, tiebreak: !!f.tb, deuce, golden, from, to: tl.points.length - 1, gu: f.gu, gt: f.gt })
  }
  return out
}

export type TeamStats = {
  won: number; total: number
  serve: Ratio; ret: Ratio; holds: Ratio; breaks: Ratio
  bpWon: Ratio; bpSaved: Ratio; golden: Ratio; pressure: Ratio; closing: Ratio; deuceGames: Ratio; tiebreaks: Ratio
  bounce: Ratio; quick: Ratio; long: Ratio; early: Ratio; late: Ratio
  runPoints: number; runGames: number
  bySet: Ratio[]
  reasonsWon: Record<string, number>; reasonsLost: Record<string, number>
}

/** Seconds between two scores: a stand-in for how long the rally took (only points inside a game count). */
export function gaps(tl: Timeline): (number | null)[] {
  return tl.points.map((p, i) => {
    if (i === 0) return null
    const prev = tl.points[i - 1]
    if (prev.gw || p.e || prev.e) return null
    const g = (p.t - prev.t) / 1000
    return g >= 3 && g <= 150 ? g : null
  })
}

export function teamStats(tl: Timeline, T: Team): TeamStats {
  const P = tl.points
  const gs = games(tl)
  const s: TeamStats = {
    won: 0, total: P.length, serve: ratio(), ret: ratio(), holds: ratio(), breaks: ratio(), bpWon: ratio(), bpSaved: ratio(),
    golden: ratio(), pressure: ratio(), closing: ratio(), deuceGames: ratio(), tiebreaks: ratio(), bounce: ratio(),
    quick: ratio(), long: ratio(), early: ratio(), late: ratio(), runPoints: 0, runGames: 0, bySet: [], reasonsWon: {}, reasonsLost: {},
  }
  let run = 0, runT: Team | null = null
  P.forEach((p, i) => {
    const won = p.w === T
    if (won) s.won++
    if (p.w === runT) run++; else { runT = p.w; run = 1 }
    if (p.w === T) s.runPoints = Math.max(s.runPoints, run)
    const set = (s.bySet[p.s - 1] ??= ratio()); set.d++; if (won) set.n++
    if (!p.tb) {
      const r = p.sv === T ? s.serve : s.ret
      r.d++; if (won) r.n++
      if (p.bp) { const b = p.sv === T ? s.bpSaved : s.bpWon; b.d++; if (won) b.n++ }
    }
    if (p.gp) { s.golden.d++; if (won) s.golden.n++ }
    if (p.pr) { s.pressure.d++; if (won) s.pressure.n++ }
    if (T === 'US' ? p.gpu : p.gpt) { s.closing.d++; if (won) s.closing.n++ }
    if (p.r) { const m = won ? s.reasonsWon : s.reasonsLost; m[p.r] = (m[p.r] ?? 0) + 1 }
    const third = P.length / 3
    if (P.length >= 18) {
      if (i < third) { s.early.d++; if (won) s.early.n++ }
      if (i >= P.length - third) { s.late.d++; if (won) s.late.n++ }
    }
  })
  let grun = 0, grunT: Team | null = null
  gs.forEach((g, i) => {
    if (!g.winner) return
    if (g.winner === grunT) grun++; else { grunT = g.winner; grun = 1 }
    if (g.winner === T) s.runGames = Math.max(s.runGames, grun)
    if (g.tiebreak) { s.tiebreaks.d++; if (g.winner === T) s.tiebreaks.n++; return }
    const h = g.server === T ? s.holds : s.breaks
    h.d++; if (g.winner === T) h.n++
    if (g.deuce) { s.deuceGames.d++; if (g.winner === T) s.deuceGames.n++ }
    const prev = gs[i - 1]
    if (prev?.winner && prev.winner !== T && prev.set === g.set) { s.bounce.d++; if (g.winner === T) s.bounce.n++ }
  })
  // Quick and long points: split at the match's median time between scores.
  const gp = gaps(tl)
  const known = gp.filter((x): x is number => x != null).sort((a, b) => a - b)
  if (known.length >= 12) {
    const med = known[Math.floor(known.length / 2)]
    gp.forEach((g, i) => {
      if (g == null) return
      const r = g < med ? s.quick : s.long
      r.d++; if (P[i].w === T) r.n++
    })
  }
  return s
}

export type PlayerStats = { team: Team; side: Side; name: string; serveGames: Ratio; servePts: Ratio; returnPts: Ratio; bpSaved: Ratio; pressureServe: Ratio }

/** Each player's own serve and return. The receiver is the player on the side the serve went to. */
export function playerStats(tl: Timeline): PlayerStats[] {
  const L = tl.lineup
  const name = (t: Team, s: Side) => (t === 'US' ? (s === 'LEFT' ? L.usLeft : L.usRight) : (s === 'LEFT' ? L.themLeft : L.themRight)) || ''
  const list: PlayerStats[] = (['US', 'THEM'] as Team[]).flatMap(t => (['RIGHT', 'LEFT'] as Side[]).map(sd => ({
    team: t, side: sd, name: name(t, sd), serveGames: ratio(), servePts: ratio(), returnPts: ratio(), bpSaved: ratio(), pressureServe: ratio(),
  })))
  const of = (t: Team, s: Side) => list.find(p => p.team === t && p.side === s)!
  for (const p of tl.points) {
    if (p.tb) continue
    const srv = of(p.sv, p.ss)
    srv.servePts.d++; if (p.w === p.sv) srv.servePts.n++
    if (p.bp) { srv.bpSaved.d++; if (p.w === p.sv) srv.bpSaved.n++ }
    if (p.pr) { srv.pressureServe.d++; if (p.w === p.sv) srv.pressureServe.n++ }
    const rcv = of(other(p.sv), p.bx)
    rcv.returnPts.d++; if (p.w !== p.sv) rcv.returnPts.n++
  }
  for (const g of games(tl)) {
    if (g.tiebreak || !g.winner) continue
    const srv = of(g.server, g.serverSide)
    srv.serveGames.d++; if (g.winner === g.server) srv.serveGames.n++
  }
  return list
}

/** The point difference (us minus them) after every point. */
export const momentum = (tl: Timeline) => { let d = 0; return tl.points.map(p => (d += p.w === 'US' ? 1 : -1)) }

export type Moment = { i: number; kind: 'break' | 'set' | 'match' | 'savedSet' | 'golden' | 'run' | 'comeback' | 'tiebreak'; team: Team; text?: string; n?: number; score: string }

const scoreAt = (p: Pt) => `${p.gu}–${p.gt}`

/** The moments that decided the match, in order. */
export function moments(tl: Timeline): Moment[] {
  const out: Moment[] = []
  const P = tl.points
  let run = 0, runT: Team | null = null, runStart = 0
  const closeRun = (end: number) => { if (runT && run >= 5) out.push({ i: end, kind: 'run', team: runT, n: run, score: scoreAt(P[runStart]) }) }
  P.forEach((p, i) => {
    if (p.w === runT) run++; else { closeRun(i - 1); runT = p.w; run = 1; runStart = i }
    if (p.mw) out.push({ i, kind: 'match', team: p.mw, score: scoreAt(p) })
    else if (p.sw) out.push({ i, kind: p.tb ? 'tiebreak' : 'set', team: p.sw, score: scoreAt(p) })
    else if (p.gw && !p.tb && p.gw !== p.sv) out.push({ i, kind: 'break', team: p.gw, score: scoreAt(p) })
    if (p.sp && !p.sw && !p.gw) {
      // A set point that was saved (the defending side won it).
      const forUs = p.gpu && (p.gu >= 5 || p.tb), forThem = p.gpt && (p.gt >= 5 || p.tb)
      const defender = forUs && p.w === 'THEM' ? 'THEM' : forThem && p.w === 'US' ? 'US' : null
      if (defender) out.push({ i, kind: 'savedSet', team: defender, score: scoreAt(p) })
    }
    if (p.gp && !p.sw) out.push({ i, kind: 'golden', team: p.w, score: scoreAt(p) })
  })
  closeRun(P.length - 1)
  // Comebacks: a set won after being two or more games down in it.
  const deficit: Record<number, { US: number; THEM: number }> = {}
  P.forEach((p, i) => {
    const d = (deficit[p.s] ??= { US: 0, THEM: 0 })
    d.US = Math.max(d.US, p.gt - p.gu); d.THEM = Math.max(d.THEM, p.gu - p.gt)
    if (p.sw && !p.mtb && d[p.sw] >= 2) out.push({ i, kind: 'comeback', team: p.sw, n: d[p.sw], score: scoreAt(p) })
  })
  return out.sort((a, b) => a.i - b.i)
}

/** The match in one line for the share card: the most striking thing that happened. */
export type Story = { key: string; args: (string | number)[] }
export function story(tl: Timeline, us: TeamStats, them: TeamStats): Story {
  const W = tl.winner
  const ms = moments(tl)
  const name = (t: Team) => t === 'US' ? tl.nameUs : tl.nameThem
  if (!tl.points.length) return { key: 'empty', args: [] }
  if (!W) return { key: 'unfinished', args: [[...tl.sets.map(s => s.label), `${tl.gamesUs}–${tl.gamesThem}`].join(' ')] }
  const ws = W === 'US' ? us : them, ls = W === 'US' ? them : us
  const cb = ms.filter(m => m.kind === 'comeback' && m.team === W).sort((a, b) => (b.n ?? 0) - (a.n ?? 0))[0]
  if (cb) return { key: 'comeback', args: [name(W), cb.n!] }
  if (ws.won < ls.won) return { key: 'fewer', args: [name(W), ws.won, ls.won] }
  if (tl.sets.some(s => (W === 'US' ? s.us === 6 && s.them === 0 : s.them === 6 && s.us === 0))) return { key: 'bagel', args: [name(W)] }
  if (ws.holds.d >= 3 && ws.holds.n === ws.holds.d) return { key: 'unbroken', args: [name(W)] }
  if (ws.golden.d >= 3 && rp(ws.golden) >= 70) return { key: 'golden', args: [name(W), ws.golden.n, ws.golden.d] }
  if (ws.tiebreaks.n > 0) return { key: 'tiebreak', args: [name(W)] }
  if (rp(ws.pressure) >= 60 && ws.pressure.d >= 6) return { key: 'clutch', args: [name(W), rp(ws.pressure)] }
  return { key: 'won', args: [name(W), tl.sets.map(s => s.label).join(' ')] }
}

// ---------- Levels and the coach ----------

/** Three bands on the 0-7 scale most clubs use (Playtomic style). */
export type Band = 'starter' | 'club' | 'advanced'
export const bandOf = (level: string | number | undefined | null): Band | null => {
  const v = typeof level === 'number' ? level : parseFloat(String(level ?? '').replace(',', '.'))
  if (!isFinite(v)) return null
  return v < 2.5 ? 'starter' : v < 4.5 ? 'club' : 'advanced'
}

/**
 * What a team at each band usually gets (rough guides, not published norms): the serving pair wins about 59% of
 * points in pro padel and elite juniors hold 77% of service games; club players hold far less often.
 */
export const BENCH: Record<Band, { serve: number; hold: number; bp: number; save: number; closing: number }> = {
  starter: { serve: 51, hold: 52, bp: 45, save: 45, closing: 55 },
  club: { serve: 54, hold: 62, bp: 42, save: 52, closing: 60 },
  advanced: { serve: 57, hold: 72, bp: 38, save: 60, closing: 65 },
}

export type SignalKey = 'serve' | 'return' | 'pressure' | 'golden' | 'breaks' | 'saves' | 'closing' | 'long' | 'start' | 'finish' | 'bounce' | 'errors' | 'attack' | 'runs'
export type Signal = { key: SignalKey; score: number; args: (string | number)[] }

const ERR = /^(out|net|fault|double|error|unforced|fuera|red|falta|doble|no forzado|xarxa|let cord)/i
const ATTACK = /^(smash|remate|volley|volea|vibora|víbora|winner|ganador|bandeja|bajada|por tres|por cuatro|ace|body)/i

/**
 * Turns the numbers into strengths and things to work on for team [T]. A signal's score is how far it is from what
 * is normal (above zero: a strength). Small samples are damped so one golden point never becomes a verdict.
 */
export function signals(tl: Timeline, T: Team, band: Band): Signal[] {
  const s = teamStats(tl, T), o = teamStats(tl, other(T))
  const b = BENCH[band]
  const share = pct(s.won, s.total)
  const out: Signal[] = []
  const add = (key: SignalKey, diff: number, scale: number, n: number, minN: number, args: (string | number)[]) => {
    if (n < minN) return
    const damp = Math.min(1, n / (minN * 3))
    out.push({ key, score: Math.max(-1, Math.min(1, diff / scale)) * (0.4 + 0.6 * damp), args })
  }
  add('serve', s.holds.d >= 3 ? rp(s.holds) - b.hold : rp(s.serve) - b.serve, s.holds.d >= 3 ? 25 : 12, s.serve.d, 8,
    [s.holds.n, s.holds.d, rp(s.holds), rp(s.serve), b.hold])
  add('return', rp(s.ret) - (100 - b.serve), 12, s.ret.d, 8, [rp(s.ret), s.breaks.n, s.breaks.d])
  add('pressure', rp(s.pressure) - share, 15, s.pressure.d, 6, [rp(s.pressure), s.pressure.n, s.pressure.d, share])
  add('golden', rp(s.golden) - 50, 30, s.golden.d, 2, [s.golden.n, s.golden.d])
  add('breaks', rp(s.bpWon) - b.bp, 25, s.bpWon.d, 3, [s.bpWon.n, s.bpWon.d, rp(s.bpWon)])
  add('saves', rp(s.bpSaved) - b.save, 25, s.bpSaved.d, 3, [s.bpSaved.n, s.bpSaved.d, rp(s.bpSaved)])
  add('closing', rp(s.closing) - b.closing, 20, s.closing.d, 4, [s.closing.n, s.closing.d, rp(s.closing)])
  if (s.long.d >= 6 && s.quick.d >= 6) add('long', rp(s.long) - rp(s.quick), 18, Math.min(s.long.d, s.quick.d), 6, [rp(s.long), rp(s.quick)])
  if (s.early.d) add('start', rp(s.early) - share, 14, s.early.d, 8, [rp(s.early), share])
  if (s.late.d) add('finish', rp(s.late) - share, 14, s.late.d, 8, [rp(s.late), share])
  add('bounce', rp(s.bounce) - 40, 30, s.bounce.d, 3, [s.bounce.n, s.bounce.d])
  const lostTagged = Object.values(s.reasonsLost).reduce((a, x) => a + x, 0)
  const errLost = Object.entries(s.reasonsLost).filter(([k]) => ERR.test(k)).reduce((a, [, x]) => a + x, 0)
  if (lostTagged >= 5) add('errors', 44 - pct(errLost, lostTagged), 25, lostTagged, 5, [pct(errLost, lostTagged), errLost, lostTagged])
  const wonTagged = Object.values(s.reasonsWon).reduce((a, x) => a + x, 0)
  const attackWon = Object.entries(s.reasonsWon).filter(([k]) => ATTACK.test(k)).reduce((a, [, x]) => a + x, 0)
  if (wonTagged >= 5) add('attack', pct(attackWon, wonTagged) - 40, 25, wonTagged, 5, [pct(attackWon, wonTagged), attackWon, wonTagged])
  if (o.runPoints >= 5 || s.runPoints >= 5) add('runs', s.runPoints - o.runPoints, 4, s.total, 20, [s.runPoints, o.runPoints])
  return out.sort((a, b2) => Math.abs(b2.score) - Math.abs(a.score))
}

export function coach(tl: Timeline, T: Team, band: Band) {
  const all = signals(tl, T, band)
  const strengths = all.filter(x => x.score >= 0.12).sort((a, b) => b.score - a.score).slice(0, 3)
  const work = all.filter(x => x.score <= -0.12).sort((a, b) => a.score - b.score).slice(0, 3)
  // With no clear strength, the best thing that was at least about normal still counts as one.
  const best = !strengths.length ? all.filter(x => x.score > -0.06).sort((a, b) => b.score - a.score)[0] ?? null : null
  return { strengths, work, all, best }
}

// ---------- Progress over many matches ----------

export type MatchPoint = { id: string; at: number; won: boolean | null; share: number; hold: number | null; ret: number; pressure: number | null; golden: number | null; label: string }

/** The team a player name played for in this match, if any. */
export function teamOfName(tl: Timeline, name: string): Team | null {
  const n = name.trim().toLowerCase()
  if (!n) return null
  const L = tl.lineup
  if ([L.usLeft, L.usRight].some(x => x.trim().toLowerCase() === n)) return 'US'
  if ([L.themLeft, L.themRight].some(x => x.trim().toLowerCase() === n)) return 'THEM'
  return null
}

export function progressPoint(tl: Timeline, T: Team): MatchPoint {
  const s = teamStats(tl, T)
  return {
    id: tl.id, at: tl.startedAt, won: tl.winner ? tl.winner === T : null, share: pct(s.won, s.total),
    hold: s.holds.d ? rp(s.holds) : null, ret: rp(s.ret), pressure: s.pressure.d >= 3 ? rp(s.pressure) : null,
    golden: s.golden.d ? rp(s.golden) : null, label: tl.sets.map(x => T === 'US' ? x.label : `${x.them}–${x.us}`).join(' '),
  }
}
