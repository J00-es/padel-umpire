// Sharing a report without any server: the match travels inside the link (after the #, so it never even reaches the
// web host), or as a picture drawn on the phone. What people said during the match is never put in either.

export type WatchSet = { set: number; shots: number; byType: Record<string, number>; avgPower: number; topPower: number; hrAvg: number; hrMax: number }
export type WatchSum = { sets: WatchSet[]; total: WatchSet }

const power = (sh: any) => Math.max(0, Math.min(100, Math.floor((sh.swing?.peakGyro ?? 0) / 30 * 100)))

/** The watch's raw match file (shots and heart rate) as totals per set. */
export function watchSummary(m: any): WatchSum | null {
  const shots: any[] = m?.shots ?? [], heart: any[] = m?.heart ?? []
  if (!shots.length && !heart.length) return null
  const sum = (set: number, list: any[], hr: any[]): WatchSet => {
    const byType: Record<string, number> = {}
    for (const s of list) { const k = s.type ?? 'OTHER'; byType[k] = (byType[k] ?? 0) + 1 }
    const pw = list.map(power)
    const hs = hr.reduce((a, h) => a + (h.sum ?? 0), 0), hc = hr.reduce((a, h) => a + (h.count ?? 0), 0)
    return { set, shots: list.length, byType, avgPower: pw.length ? Math.round(pw.reduce((a, b) => a + b, 0) / pw.length) : 0, topPower: pw.length ? Math.max(...pw) : 0,
      hrAvg: hc ? Math.round(hs / hc) : 0, hrMax: hr.reduce((a, h) => Math.max(a, h.max ?? 0), 0) }
  }
  const sets = [...new Set([...shots.map(x => x.set), ...heart.map(h => h.set)])].sort((a, b) => a - b)
  return { sets: sets.map(n => sum(n, shots.filter(x => x.set === n), heart.filter(h => h.set === n))), total: sum(0, shots, heart) }
}

export function localWatch(id: string): WatchSum | null {
  try { return watchSummary(JSON.parse(localStorage.getItem('pp.watch.' + id) ?? 'null')) } catch { return null }
}

// ---------- The link ----------

export type Packed = { v: 1; s: number; e?: number; q?: 1; c: any; n: any; l: any; w: string; d: number[]; r?: Record<number, string>; x?: number[]; lv?: string; wt?: WatchSum; u?: number }

/** The match as the compact object that travels in links and feed posts. */
export function pack(rec: any, level: string, watch: WatchSum | null): Packed {
  const ra: any[] = rec.rallies ?? []
  let last = rec.startedAt
  const d = ra.map(r => { const g = Math.max(0, Math.round((r.atMillis - last) / 1000)); last = r.atMillis; return g })
  const r: Record<number, string> = {}, x: number[] = []
  ra.forEach((p, i) => { if (p.reason) r[i] = p.reason; if (p.source === 'EDIT') x.push(i) })
  const out: Packed = { v: 1, s: rec.startedAt, c: rec.config, n: rec.names, l: rec.lineup, w: ra.map(p => p.winner === 'US' ? 'u' : 't').join(''), d }
  if (rec.endedAt) out.e = rec.endedAt
  if (rec.quit) out.q = 1
  if (rec.undoCount) out.u = rec.undoCount
  if (Object.keys(r).length) out.r = r
  if (x.length) out.x = x
  if (level) out.lv = level
  if (watch) out.wt = watch
  return out
}

export function unpack(p: Packed): { record: any; level: string; watch: WatchSum | null } {
  let t = p.s
  const rallies = [...p.w].map((c, i) => {
    t += (p.d[i] ?? 0) * 1000
    return { winner: c === 'u' ? 'US' : 'THEM', atMillis: t, source: p.x?.includes(i) ? 'EDIT' : 'TAP', ...(p.r?.[i] ? { reason: p.r[i] } : {}) }
  })
  const record = { id: 'shared-' + p.s, startedAt: p.s, config: p.c ?? {}, names: p.n ?? {}, lineup: p.l ?? {}, rallies, transcript: [], undoCount: p.u ?? 0, endedAt: p.e ?? null, quit: !!p.q }
  return { record, level: p.lv ?? '', watch: p.wt ?? null }
}

const b64 = (u: Uint8Array) => { let s = ''; for (const c of u) s += String.fromCharCode(c); return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '') }
const unb64 = (s: string) => Uint8Array.from(atob(s.replace(/-/g, '+').replace(/_/g, '/')), c => c.charCodeAt(0))

async function through(data: Uint8Array, stream: any): Promise<Uint8Array> {
  const out = new Response(new Blob([data as BlobPart]).stream().pipeThrough(stream))
  return new Uint8Array(await out.arrayBuffer())
}

/** The site the link opens (the app itself may run from a local copy inside the Android app). */
export const SITE = 'https://gopadelpop.vercel.app/'

export async function reportLink(rec: any, level: string, watch: WatchSum | null): Promise<string> {
  const json = new TextEncoder().encode(JSON.stringify(pack(rec, level, watch)))
  if (typeof (window as any).CompressionStream === 'function') {
    try { return `${SITE}#r=z${b64(await through(json, new (window as any).CompressionStream('deflate-raw')))}` } catch {}
  }
  return `${SITE}#r=j${b64(json)}`
}

/** Reads a shared report from the address (#r=...). Null when there is none; throws when it is broken. */
export async function readLink(hash: string): Promise<{ record: any; level: string; watch: WatchSum | null } | null> {
  const m = /^#r=([zj])([A-Za-z0-9_-]+)/.exec(hash)
  if (!m) return null
  let bytes: Uint8Array = unb64(m[2])
  if (m[1] === 'z') bytes = await through(bytes, new (window as any).DecompressionStream('deflate-raw'))
  return unpack(JSON.parse(new TextDecoder().decode(bytes)))
}

export async function shareOrCopy(title: string, url: string): Promise<'shared' | 'copied'> {
  if ('share' in navigator) {
    try { await navigator.share({ title, text: title, url }); return 'shared' } catch (e: any) { if (e?.name === 'AbortError') return 'shared' }
  }
  await navigator.clipboard?.writeText(url)
  return 'copied'
}

export async function shareImage(blob: Blob, name: string, title: string): Promise<'shared' | 'saved'> {
  const file = new File([blob], name, { type: 'image/png' })
  const nav: any = navigator
  if (nav.canShare?.({ files: [file] })) {
    try { await nav.share({ files: [file], title }); return 'shared' } catch (e: any) { if (e?.name === 'AbortError') return 'shared' }
  }
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob); a.download = name
  document.body.appendChild(a); a.click(); a.remove()
  setTimeout(() => URL.revokeObjectURL(a.href), 5000)
  return 'saved'
}
