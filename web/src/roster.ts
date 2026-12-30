import {playerKey} from './beta-keys'
// The roster for character select: the players you have added, each with a name and, if you want, a photo turned into
// a cartoon right here on the phone. It lives in this browser only (localStorage): photos are never uploaded and are
// not part of the Google Drive backup.
import { type Look, lookForName } from './kit'

export type Sex = 'm' | 'f'
export type Player = { id: string; name: string; photo?: string; added: number; sex?: Sex; country?: string }

/** The starting roster: placeholders, edited or deleted like any other player. Added once per browser. */
const DEFAULTS: [string, Sex][] = [['KIM', 'm'], ['LILY', 'f'], ['PERE', 'm'], ['IRINA', 'f'], ['PAULA', 'f'], ['VICENTE', 'm']]
const SEEDED = 'pp.rosterSeeded'

const KEY = 'pp.roster'
const listeners = new Set<() => void>()

export const roster = {
  list(): Player[] {
    let all: Player[] = []
    try { all = JSON.parse(localStorage.getItem(playerKey(KEY)) ?? '[]') } catch { /* start again */ }
    if (!localStorage.getItem(playerKey(SEEDED))) {
      localStorage.setItem(playerKey(SEEDED), '1')
      const have = new Set(all.map(p => p.name))
      all = [...DEFAULTS.filter(([n]) => !have.has(n)).map(([name, sex]) => ({ id: 'd-' + name.toLowerCase(), name, sex, added: 0 })), ...all]
      try { localStorage.setItem(playerKey(KEY), JSON.stringify(all)) } catch { /* full: show them anyway */ }
    }
    return all
  },
  /** Saves a player (new or edited). Throws if the phone has no room left. */
  save(p: Player) {
    // An edited player keeps their place; a new one goes at the end.
    const list = roster.list()
    const at = list.findIndex(x => x.id === p.id)
    const all = list.filter(x => x.name !== p.name || x.id === p.id).map(x => x.id === p.id ? p : x)
    if (at < 0) all.push(p)
    localStorage.setItem(playerKey(KEY), JSON.stringify(all))
    listeners.forEach(f => f())
  },
  remove(id: string) {
    localStorage.setItem(playerKey(KEY), JSON.stringify(roster.list().filter(x => x.id !== id)))
    listeners.forEach(f => f())
  },
  byName(name: string): Player | undefined {
    const n = name.trim().toUpperCase()
    return n ? roster.list().find(p => p.name === n) : undefined
  },
  onChange(f: () => void) { listeners.add(f); return () => { listeners.delete(f) } },
}

export const newId = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 7)

/** The look for a player by name: their cartoon photo if the roster has one, else the drawn character for that name. */
export function rosterLook(name: string, kit: string, fallback: string, base?: Look): Look {
  const p = roster.byName(name)
  const look = base ?? withSex(lookForName(name || fallback, kit), p?.sex)
  return p?.photo ? { ...look, photo: p.photo } : look
}

/** The drawn character's hair for a man or a woman: short hair or a cap, or a bun, curls or long hair. */
export function withSex(look: Look, sex?: Sex): Look {
  if (!sex) return look
  const map: Record<Look['style'], Look['style']> = sex === 'm'
    ? { short: 'short', cap: 'cap', bun: 'short', curly: 'cap', long: 'short' }
    : { short: 'long', cap: 'long', bun: 'bun', curly: 'curly', long: 'long' }
  return { ...look, style: map[look.style] }
}

// ---------- Cartoon filter ----------

const SIZE = 320

async function load(file: Blob): Promise<CanvasImageSource & { width: number; height: number }> {
  try { return await createImageBitmap(file, { imageOrientation: 'from-image' } as ImageBitmapOptions) } catch { /* older Safari */ }
  const url = URL.createObjectURL(file)
  try {
    const img = new Image()
    img.src = url
    await img.decode()
    return img
  } finally { URL.revokeObjectURL(url) }
}

function boxBlur(src: Float32Array, w: number, h: number, r: number): Float32Array {
  const tmp = new Float32Array(src.length), out = new Float32Array(src.length)
  const pass = (a: Float32Array, b: Float32Array, horiz: boolean) => {
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) for (let c = 0; c < 3; c++) {
      let sum = 0, n = 0
      for (let k = -r; k <= r; k++) {
        const xx = horiz ? x + k : x, yy = horiz ? y : y + k
        if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue
        sum += a[(yy * w + xx) * 3 + c]; n++
      }
      b[(y * w + x) * 3 + c] = sum / n
    }
  }
  pass(src, tmp, true); pass(tmp, out, false)
  return out
}

/**
 * Turns a photo into a comic-style portrait: a square crop (biased up, where faces usually are), smoothed flat colours,
 * a few bright posterized tones and dark ink outlines. Returns a small JPEG data URL (about 20 to 40 KB).
 */
export async function cartoonify(file: Blob): Promise<string> {
  const img = await load(file)
  const side = Math.min(img.width, img.height)
  const sx = (img.width - side) / 2, sy = (img.height - side) * 0.3
  const cv = document.createElement('canvas')
  cv.width = cv.height = SIZE
  const ctx = cv.getContext('2d', { willReadFrequently: true })!
  ctx.drawImage(img, sx, sy, side, side, 0, 0, SIZE, SIZE)
  const id = ctx.getImageData(0, 0, SIZE, SIZE)
  const px = id.data
  const rgb = new Float32Array(SIZE * SIZE * 3)
  for (let i = 0, j = 0; i < px.length; i += 4, j += 3) { rgb[j] = px[i]; rgb[j + 1] = px[i + 1]; rgb[j + 2] = px[i + 2] }

  // Flat colours: blur twice, then posterize with a little extra colour and contrast.
  const sm = boxBlur(boxBlur(rgb, SIZE, SIZE, 2), SIZE, SIZE, 1)
  const LEVELS = 6, step = 255 / (LEVELS - 1)
  const flat = new Float32Array(sm.length)
  for (let j = 0; j < sm.length; j += 3) {
    const avg = (sm[j] + sm[j + 1] + sm[j + 2]) / 3
    for (let c = 0; c < 3; c++) {
      let v = avg + (sm[j + c] - avg) * 1.35
      v = (v - 128) * 1.1 + 132
      flat[j + c] = Math.round(Math.max(0, Math.min(255, v)) / step) * step
    }
  }

  // Ink: Sobel edges on the smoothed grey image; the strongest 12% become lines.
  const g = new Float32Array(SIZE * SIZE)
  for (let i = 0, j = 0; i < g.length; i++, j += 3) g[i] = 0.3 * sm[j] + 0.59 * sm[j + 1] + 0.11 * sm[j + 2]
  const mag = new Float32Array(SIZE * SIZE)
  for (let y = 1; y < SIZE - 1; y++) for (let x = 1; x < SIZE - 1; x++) {
    const at = (dx: number, dy: number) => g[(y + dy) * SIZE + x + dx]
    const gx = at(1, -1) + 2 * at(1, 0) + at(1, 1) - at(-1, -1) - 2 * at(-1, 0) - at(-1, 1)
    const gy = at(-1, 1) + 2 * at(0, 1) + at(1, 1) - at(-1, -1) - 2 * at(0, -1) - at(1, -1)
    mag[y * SIZE + x] = Math.hypot(gx, gy)
  }
  const sorted = Array.from(mag).sort((a, b) => a - b)
  const t = Math.max(24, sorted[Math.floor(sorted.length * 0.88)])

  for (let i = 0, j = 0; i < px.length; i += 4, j += 3) {
    const m = mag[i / 4]
    const ink = m > t ? Math.min(1, (m - t) / t + 0.55) : 0
    for (let c = 0; c < 3; c++) px[i + c] = flat[j + c] * (1 - ink) + 22 * ink
    px[i + 3] = 255
  }
  ctx.putImageData(id, 0, 0)
  return cv.toDataURL('image/jpeg', 0.82)
}

