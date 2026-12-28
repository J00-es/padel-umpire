// Everything the app keeps lives in this browser (localStorage), and optionally in the player's own Google Drive.
// Text only: no audio is ever stored.

import { training } from './training/data'

// pp.history holds every saved match. The match being played is kept apart in pp.live while it runs, so a point
// writes only that one match and not the whole history: with many matches saved, rewriting all of them on every
// point made the clicker, taps and watch feel slow. The live match joins pp.history when it ends, or at the next start.
const K = { settings: 'pp.settings', active: 'pp.active', history: 'pp.history', live: 'pp.live', meta: 'pp.meta' }

export type Meta = {
  /** Google client ID pasted in Settings (overrides the one built into the app). */
  googleClientId?: string
  /** Back up to Drive automatically after each match when signed in. */
  autoBackup?: boolean
  lastBackupAt?: number
  googleEmail?: string
  googleName?: string
  googlePicture?: string
}

function read<T>(key: string, fallback: T): T {
  try {
    const v = localStorage.getItem(key)
    return v == null ? fallback : (JSON.parse(v) as T)
  } catch {
    return fallback
  }
}

/** The history, read once and then kept in memory. */
let cache: Record<string, any> | null = null
let live: Record<string, any> = {}
const done = (r: any) => !!(r.quit || r.endedAt)

function loaded(): Record<string, any> {
  if (cache) return cache
  cache = read<Record<string, any>>(K.history, {})
  // A match that was still being played when the app last closed joins the rest now, away from any scoring.
  const left = read<Record<string, any>>(K.live, {})
  if (Object.keys(left).length) {
    Object.assign(cache, left)
    writeAll()
  }
  return cache
}

function writeAll() {
  localStorage.setItem(K.history, JSON.stringify(cache ?? {}))
  live = {}
  localStorage.removeItem(K.live)
}

export const store = {
  settings(): string | null { return localStorage.getItem(K.settings) },
  saveSettings(json: string) { localStorage.setItem(K.settings, json) },
  active(): string | null { return localStorage.getItem(K.active) },
  saveActive(json: string) { localStorage.setItem(K.active, json) },

  /** Finished and unfinished matches, by id. */
  history(): Record<string, any> { return loaded() },
  saveHistory(h: Record<string, any>) { cache = h; writeAll() },
  /** Saves matches. A match still being played only rewrites itself; a finished one is saved with the rest. */
  archive(records: any[]) {
    if (!records.length) return
    const h = loaded()
    let all = false
    for (const r of records) {
      h[r.id] = r
      if (done(r)) { all = true; delete live[r.id] } else live[r.id] = r
    }
    if (all) writeAll()
    else localStorage.setItem(K.live, JSON.stringify(live))
  },
  remove(id: string) {
    const h = loaded()
    delete h[id]
    delete live[id]
    writeAll()
  },

  meta(): Meta { return read(K.meta, {}) },
  saveMeta(m: Meta) { localStorage.setItem(K.meta, JSON.stringify(m)) },

  /** The backup file: settings and every match. */
  snapshot() {
    return { app: 'padelpop', version: 1, savedAt: Date.now(), settings: JSON.parse(store.settings() ?? 'null'), history: store.history(), training: training.get() }
  },

  /** Restores a backup. Matches are merged (the newer copy of each wins), never deleted. */
  restore(b: any): number {
    if (!b || b.app !== 'padelpop') throw new Error('Not a PadelPop backup')
    const h = store.history()
    let added = 0
    for (const [id, r] of Object.entries<any>(b.history ?? {})) {
      const mine = h[id]
      if (!mine) added++
      if (!mine || (r.rallies?.length ?? 0) > (mine.rallies?.length ?? 0) || (r.transcript?.length ?? 0) > (mine.transcript?.length ?? 0)) h[id] = r
    }
    store.saveHistory(h)
    if (b.settings) store.saveSettings(JSON.stringify(b.settings))
    training.merge(b.training)
    return added
  },
}
