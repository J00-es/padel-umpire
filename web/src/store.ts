// Everything the app keeps lives in this browser (localStorage), and optionally in the player's own Google Drive.
// Text only: no audio is ever stored.

import { training } from './training/data'

const K = { settings: 'pp.settings', active: 'pp.active', history: 'pp.history', meta: 'pp.meta' }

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

export const store = {
  settings(): string | null { return localStorage.getItem(K.settings) },
  saveSettings(json: string) { localStorage.setItem(K.settings, json) },
  active(): string | null { return localStorage.getItem(K.active) },
  saveActive(json: string) { localStorage.setItem(K.active, json) },

  /** Finished and unfinished matches, by id. */
  history(): Record<string, any> { return read(K.history, {}) },
  saveHistory(h: Record<string, any>) { localStorage.setItem(K.history, JSON.stringify(h)) },
  archive(records: any[]) {
    if (!records.length) return
    const h = store.history()
    for (const r of records) h[r.id] = r
    store.saveHistory(h)
  },
  remove(id: string) {
    const h = store.history()
    delete h[id]
    store.saveHistory(h)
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
