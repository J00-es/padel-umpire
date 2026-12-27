// What the training part keeps, on this phone only (localStorage), and in the Google Drive backup with the matches.
// A logged session is shaped to become a post in a shared feed later (see toPost), without changing what is stored.
import type { Row } from './copy'
import type { Plan } from './plan'

export type Kind = 'program' | 'warmup' | 'cooldown' | 'match' | 'class' | 'tennis' | 'gym' | 'run' | 'other'
export type Session = {
  id: string
  /** When it started. */
  at: number
  minutes: number
  kind: Kind
  /** The title in all four languages (for program and quick sessions). */
  title?: Row
  program?: string; template?: number; week?: number; weeks?: number
  exercises?: number; rounds?: number
  /** Effort, 1 (very easy) to 10 (all out). */
  rpe?: number
  place?: string
  /** Average heart rate, typed in from a watch. */
  hr?: number
  notes?: string
  /** True when ended early. */
  partial?: boolean
}
export type Past = { plan: Plan; endedAt: number; done: number }
export type State = { v: 1; plan: Plan | null; log: Session[]; safetyOk?: boolean; past?: Past[] }

const KEY = 'pp.training'
const empty = (): State => ({ v: 1, plan: null, log: [] })

export const training = {
  get(): State {
    try { return { ...empty(), ...JSON.parse(localStorage.getItem(KEY) ?? 'null') } } catch { return empty() }
  },
  save(s: State) { localStorage.setItem(KEY, JSON.stringify(s)) },
  update(f: (s: State) => void): State { const s = training.get(); f(s); training.save(s); return s },
  add(x: Session) { return training.update(s => { s.log = [x, ...s.log.filter(y => y.id !== x.id)].sort((a, b) => b.at - a.at) }) },
  remove(id: string) { return training.update(s => { s.log = s.log.filter(y => y.id !== id) }) },
  /** Sessions logged for the current plan. */
  done(s: State) { return s.plan ? s.log.filter(x => x.kind === 'program' && x.program === s.plan!.program && x.at >= s.plan!.startedAt).length : 0 },
  /** Merges a backup's training into this phone's: plans keep the newer, sessions are joined by id. */
  merge(b: State | undefined) {
    if (!b || b.v !== 1) return
    training.update(s => {
      const ids = new Set(s.log.map(x => x.id))
      s.log = [...s.log, ...(b.log ?? []).filter(x => !ids.has(x.id))].sort((a, c) => c.at - a.at)
      if (b.plan && (!s.plan || b.plan.startedAt > s.plan.startedAt)) s.plan = b.plan
      s.safetyOk = s.safetyOk || b.safetyOk
      const pk = new Set((s.past ?? []).map(p => p.plan.id))
      s.past = [...(s.past ?? []), ...(b.past ?? []).filter(p => !pk.has(p.plan.id))]
    })
  },
}

/** A session as a feed post: only what the player chose to log, no notes unless they wrote them. */
export function toPost(x: Session) {
  return { type: 'training' as const, id: x.id, at: x.at, kind: x.kind, title: x.title?.[0] ?? x.kind, minutes: x.minutes, program: x.program, week: x.week, exercises: x.exercises, rpe: x.rpe, place: x.place, hr: x.hr }
}
