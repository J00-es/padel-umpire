// Where each rally is in the video, worked out from when each point was scored. The app knows the moment a point
// was called; the rally is the stretch of video just before it. Nothing here looks at the pictures.
import type { Pt, Team, Timeline } from '../insights/analyze'

export type Score = { pu: string; pt: string; gu: number; gt: number; sets: [number, number][]; server: Team | null; tb: boolean }
export type TagKey = 'mp' | 'sp' | 'bp' | 'gp' | 'tb' | 'du'
export type WonKey = 'point' | 'game' | 'brk' | 'set' | 'match'

export type Clip = {
  /** Index of the point in the match. */
  i: number
  /** Seconds in the video. */
  start: number
  end: number
  /** When the scoreboard changes to the new score (about when the rally ended). */
  at: number
  before: Score
  after: Score
  winner: Team
  tag: TagKey | null
  won: WonKey
  /** How much the point mattered, for picking the best moments. */
  weight: number
}

export type Trim = Record<number, { s?: number; e?: number }>

/** Seconds between the end of a rally and the score being called, by how it was scored. */
export function lagOf(source: string | undefined, base: number): number {
  if (source === 'VOICE') return base + 1.5
  return base
}

const split = (l: string): [string, string] => {
  const parts = l.replace(/^TB\s*/, '').split(/\s*[–—-]\s*/)
  return [parts[0] ?? '0', parts[1] ?? '0']
}

/** The completed sets before each point (games won in each). */
function setsBefore(points: Pt[]): [number, number][][] {
  const out: [number, number][][] = []
  let done: [number, number][] = []
  for (const p of points) {
    out.push(done)
    if (p.sw) done = [...done, [p.gu + (p.w === 'US' ? 1 : 0), p.gt + (p.w === 'THEM' ? 1 : 0)]]
  }
  out.push(done)
  return out
}

export function scoreBefore(tl: Timeline, i: number, sets = setsBefore(tl.points)): Score {
  const p = tl.points[i]
  if (!p) return scoreAfterLast(tl, sets)
  const [pu, pt] = split(p.l)
  return { pu, pt, gu: p.gu, gt: p.gt, sets: sets[i], server: p.sv, tb: !!p.tb }
}

function scoreAfterLast(tl: Timeline, sets: [number, number][][]): Score {
  const p = tl.points[tl.points.length - 1]
  const done = sets[tl.points.length]
  if (!p) return { pu: '0', pt: '0', gu: 0, gt: 0, sets: [], server: null, tb: false }
  if (p.sw) return { pu: '0', pt: '0', gu: 0, gt: 0, sets: done, server: null, tb: false }
  if (p.gw) return { pu: '0', pt: '0', gu: p.gu + (p.gw === 'US' ? 1 : 0), gt: p.gt + (p.gw === 'THEM' ? 1 : 0), sets: done, server: null, tb: false }
  // Mid-game: one more point to the winner, shown as a plain count in a tiebreak.
  const [pu, pt] = split(p.l)
  const step: Record<string, string> = { '0': '15', '15': '30', '30': '40', '40': 'AD' }
  const up = (x: string) => p.tb ? String(Number(x) + 1) : (step[x] ?? x)
  return { pu: p.w === 'US' ? up(pu) : pu, pt: p.w === 'THEM' ? up(pt) : pt, gu: p.gu, gt: p.gt, sets: done, server: p.sv, tb: !!p.tb }
}

function tagOf(p: Pt): TagKey | null {
  if (p.mp) return 'mp'
  if (p.sp) return 'sp'
  if (p.bp) return 'bp'
  if (p.gp) return 'gp'
  if (p.tb && p.pr) return 'tb'
  if (p.du) return 'du'
  return null
}

function wonOf(p: Pt): WonKey {
  if (p.mw) return 'match'
  if (p.sw) return 'set'
  if (p.gw) return p.gw !== p.sv && !p.tb ? 'brk' : 'game'
  return 'point'
}

export type PlanOpts = {
  /** Wall clock (ms) of the video's first frame. */
  videoStart: number
  duration: number
  /** Seconds between the rally ending and the score being called (taps, clicker, watch). */
  lag: number
  trim: Trim
}

/** Every point that falls inside the video, as a clip. */
export function clipsOf(tl: Timeline, record: any, o: PlanOpts): Clip[] {
  const sets = setsBefore(tl.points)
  const rallies: any[] = record?.rallies ?? []
  const out: Clip[] = []
  tl.points.forEach((p, i) => {
    if (p.e) return
    const called = (p.t - o.videoStart) / 1000
    const end0 = called - lagOf(rallies[i]?.source, o.lag)
    const prev = tl.points[i - 1]
    const gap = prev ? (p.t - prev.t) / 1000 : 40
    // A rally plus the serve: about the time since the last point less the walk back, between 5 and 16 s.
    const len = Math.max(5, Math.min(16, gap - 14))
    const prevCalled = prev ? (prev.t - o.videoStart) / 1000 : -1e9
    const tr = o.trim[i] ?? {}
    let start = Math.max(end0 - len - 1, prevCalled + 0.5) + (tr.s ?? 0)
    let end = end0 + 1.2 + (tr.e ?? 0)
    start = Math.max(0, start)
    end = Math.min(o.duration || end, end)
    if (end - start < 2 || end <= 0 || start >= (o.duration || Infinity)) return
    const at = Math.min(end - 0.3, Math.max(start + 0.5, end0 + 0.4))
    let weight = 1
    if (p.mp) weight += 6; else if (p.sp) weight += 4; else if (p.bp) weight += 3; else if (p.gp) weight += 3
    if (p.mw) weight += 8; else if (p.sw) weight += 5; else if (p.gw && p.gw !== p.sv && !p.tb) weight += 3; else if (p.gw) weight += 1
    if (p.tb && p.pr) weight += 2
    weight += Math.min(3, Math.max(0, (len - 8) / 2))
    out.push({ i, start, end, at, before: scoreBefore(tl, i, sets), after: scoreBefore(tl, i + 1, sets), winner: p.w, tag: tagOf(p), won: wonOf(p), weight })
  })
  return out
}

/** The best moments: the points that mattered most, about 45 s in all, in match order, always ending on the last. */
export function bestOf(clips: Clip[], seconds = 45): number[] {
  if (!clips.length) return []
  const last = clips[clips.length - 1]
  const ranked = [...clips].sort((a, b) => b.weight - a.weight || (b.end - b.start) - (a.end - a.start))
  const pick = new Set<number>([last.i])
  let total = last.end - last.start
  for (const c of ranked) {
    if (pick.has(c.i)) continue
    if (total + (c.end - c.start) > seconds && pick.size >= 3) continue
    pick.add(c.i); total += c.end - c.start
    if (total >= seconds) break
  }
  return clips.filter(c => pick.has(c.i)).map(c => c.i)
}

/** Where the video sits against the match clock, for an imported file: its save time less its length. */
export function guessStart(file: File, duration: number): number {
  return file.lastModified - duration * 1000
}
