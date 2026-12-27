// The looks for a short: an original TV-style score bug, moment banners, title and final cards, drawn on a
// 1080 × 1920 canvas. Four looks share one layout; each has its own shapes, type and colours.
import type { Team } from '../insights/analyze'
import type { Score } from './plan'

export type TplId = 'prime' | 'pop' | 'clean' | 'arcade'
export const TEMPLATES: TplId[] = ['prime', 'pop', 'clean', 'arcade']

export const W = 1080, H = 1920
const BLUE = '#2F8BFF', RED = '#FF3550', VOLT = '#E6FF1A', GREEN = '#7BE33D'

type Look = {
  name: (s: number) => string
  num: (s: number) => string
  label: (s: number) => string
  panel: string
  panelEdge: string
  ink: string
  dim: string
  pts: string
  ptsInk: string
  accent: string
  accentInk: string
  slant: number
  radius: number
  upper: boolean
  bg: [string, string, string]
}

const LOOKS: Record<TplId, Look> = {
  prime: {
    name: s => `800 ${s}px Barlow, 'Arial Narrow', sans-serif`, num: s => `900 ${s}px Barlow, 'Arial Narrow', sans-serif`, label: s => `800 ${s}px Barlow, 'Arial Narrow', sans-serif`,
    panel: '#0E1430EE', panelEdge: '#2A355F', ink: '#FFFFFF', dim: '#9AA6CC', pts: VOLT, ptsInk: '#0B0A16', accent: VOLT, accentInk: '#0B0A16',
    slant: 0, radius: 6, upper: true, bg: ['#0E1430', '#17235A', '#05070F'],
  },
  pop: {
    name: s => `italic 900 ${s}px Rubik, system-ui, sans-serif`, num: s => `italic 900 ${s}px Rubik, system-ui, sans-serif`, label: s => `italic 900 ${s}px Rubik, system-ui, sans-serif`,
    panel: '#0B0A16E8', panelEdge: '#7B5CFF', ink: '#FFFFFF', dim: '#B9B2DA', pts: GREEN, ptsInk: '#0E2A05', accent: '#7B5CFF', accentInk: '#FFFFFF',
    slant: 18, radius: 0, upper: true, bg: ['#1F6BFF', '#1A0E2E', '#C3142C'],
  },
  clean: {
    name: s => `700 ${s}px Rubik, system-ui, sans-serif`, num: s => `700 ${s}px Rubik, system-ui, sans-serif`, label: s => `700 ${s}px Rubik, system-ui, sans-serif`,
    panel: '#FFFFFFF0', panelEdge: '#FFFFFF', ink: '#0B0A16', dim: '#6B6880', pts: '#0B0A16', ptsInk: '#FFFFFF', accent: '#0B0A16', accentInk: '#FFFFFF',
    slant: 0, radius: 22, upper: false, bg: ['#F4F1FF', '#DCE7FF', '#FFFFFF'],
  },
  arcade: {
    name: s => `${Math.round(s * 0.62)}px 'Press Start 2P', monospace`, num: s => `${Math.round(s * 0.7)}px 'Press Start 2P', monospace`, label: s => `${Math.round(s * 0.6)}px 'Press Start 2P', monospace`,
    panel: '#000000F0', panelEdge: VOLT, ink: '#FFFFFF', dim: '#8E8AA8', pts: VOLT, ptsInk: '#000000', accent: '#FF3550', accentInk: '#FFFFFF',
    slant: 0, radius: 0, upper: true, bg: ['#120A2E', '#2B0F54', '#000000'],
  },
}

export async function loadFonts() {
  try {
    await Promise.all(['900 40px Barlow', '800 40px Barlow', 'italic 900 40px Rubik', '700 40px Rubik', "20px 'Press Start 2P'"].map(x => document.fonts.load(x)))
  } catch { /* system fonts then */ }
}

export type Teams = { us: string; them: string; usPlayers: string; themPlayers: string }

const tcol = (t: Team) => t === 'US' ? BLUE : RED

function panel(ctx: CanvasRenderingContext2D, L: Look, x: number, y: number, w: number, h: number, fill: string, edge?: string) {
  ctx.beginPath()
  if (L.slant) {
    const s = L.slant * h / 100
    ctx.moveTo(x + s, y); ctx.lineTo(x + w + s, y); ctx.lineTo(x + w - s, y + h); ctx.lineTo(x - s, y + h); ctx.closePath()
  } else ctx.roundRect(x, y, w, h, L.radius)
  ctx.fillStyle = fill; ctx.fill()
  if (edge) { ctx.lineWidth = L.radius === 0 && !L.slant ? 4 : 2; ctx.strokeStyle = edge; ctx.stroke() }
}

const up = (L: Look, s: string) => L.upper ? s.toUpperCase() : s

function fit(ctx: CanvasRenderingContext2D, text: string, max: number): string {
  if (ctx.measureText(text).width <= max) return text
  let t = text
  while (t.length > 2 && ctx.measureText(t + '…').width > max) t = t.slice(0, -1)
  return t + '…'
}

/** The score bug: two team rows with finished sets, games and points; the server marked; a flash on the new score. */
export function drawBug(ctx: CanvasRenderingContext2D, id: TplId, s: Score, teams: Teams, x: number, y: number, flash: { team: Team; k: number } | null) {
  const L = LOOKS[id]
  const rowH = 86, gap = 6
  const nameW = 430, cell = 78, ptsW = 118
  const cols = s.sets.length + 1
  const w = nameW + cols * cell + ptsW
  ctx.save()
  ctx.shadowColor = '#0008'; ctx.shadowBlur = 24; ctx.shadowOffsetY = 6
  panel(ctx, L, x, y, w, rowH * 2 + gap, L.panel, L.panelEdge)
  ctx.restore()
  const rows: [Team, string, string, number, string][] = [
    ['US', teams.us, teams.usPlayers, s.gu, s.pu],
    ['THEM', teams.them, teams.themPlayers, s.gt, s.pt],
  ]
  rows.forEach(([t, name, players, games, pts], r) => {
    const ry = y + r * (rowH + gap)
    // Team colour edge.
    ctx.fillStyle = tcol(t)
    if (L.slant) { const sl = L.slant * rowH / 100; ctx.beginPath(); ctx.moveTo(x + sl * 0.2, ry + 6); ctx.lineTo(x + 14 + sl * 0.2, ry + 6); ctx.lineTo(x + 14 - sl * 0.6, ry + rowH - 6); ctx.lineTo(x - sl * 0.6, ry + rowH - 6); ctx.fill() }
    else ctx.fillRect(x + 8, ry + 10, 10, rowH - 20)
    ctx.textBaseline = 'middle'
    ctx.fillStyle = L.ink; ctx.font = L.name(44); ctx.textAlign = 'left'
    const hasPlayers = !!players
    ctx.fillText(fit(ctx, up(L, name), nameW - 90), x + 34, ry + (hasPlayers ? rowH * 0.38 : rowH / 2))
    if (hasPlayers) { ctx.fillStyle = L.dim; ctx.font = L.label(24); ctx.fillText(fit(ctx, up(L, players), nameW - 90), x + 34, ry + rowH * 0.74) }
    // Serving ball.
    if (s.server === t) {
      ctx.fillStyle = VOLT; ctx.beginPath(); ctx.arc(x + nameW - 34, ry + rowH / 2, 13, 0, Math.PI * 2); ctx.fill()
      ctx.strokeStyle = '#0B0A1666'; ctx.lineWidth = 2; ctx.beginPath(); ctx.arc(x + nameW - 40, ry + rowH / 2, 9, -0.9, 0.9); ctx.stroke()
    }
    ctx.textAlign = 'center'
    s.sets.forEach(([a, b], k) => {
      const mine = t === 'US' ? a : b, theirs = t === 'US' ? b : a
      ctx.fillStyle = mine > theirs ? L.ink : L.dim; ctx.font = L.num(46)
      ctx.fillText(String(mine), x + nameW + k * cell + cell / 2, ry + rowH / 2 + 2)
    })
    ctx.fillStyle = L.ink; ctx.font = L.num(52)
    ctx.fillText(String(games), x + nameW + s.sets.length * cell + cell / 2, ry + rowH / 2 + 2)
    // Points box.
    const px = x + nameW + cols * cell
    const lit = flash && flash.team === t ? flash.k : 0
    ctx.save()
    panel(ctx, { ...L, slant: L.slant ? L.slant * 0.6 : 0, radius: Math.max(0, L.radius - 8) }, px + 6, ry + 8, ptsW - 16, rowH - 16, lit ? mix(L.pts, '#FFFFFF', lit * 0.7) : L.pts)
    ctx.restore()
    ctx.fillStyle = L.ptsInk; ctx.font = L.num(pts.length > 2 ? 44 : 54)
    ctx.fillText(pts, px + ptsW / 2 - 2, ry + rowH / 2 + 2)
  })
  if (s.tb) {
    ctx.font = L.label(26); ctx.textAlign = 'left'; ctx.fillStyle = L.accent
    ctx.fillText(up(L, 'TB'), x + nameW + cols * cell + ptsW + 14, y + rowH + gap / 2)
  }
  ctx.textAlign = 'left'
}

function mix(a: string, b: string, k: number): string {
  const p = (h: string) => [1, 3, 5].map(i => parseInt(h.slice(i, i + 2), 16))
  const A = p(a), B = p(b)
  return '#' + A.map((v, i) => Math.round(v + (B[i] - v) * k).toString(16).padStart(2, '0')).join('')
}

const ease = (k: number) => 1 - Math.pow(1 - Math.max(0, Math.min(1, k)), 3)

/** A banner across the picture: a moment before the point ("BREAK POINT") or who won it ("BREAK BLUE"). */
export function drawBanner(ctx: CanvasRenderingContext2D, id: TplId, text: string, y: number, k: number, color?: string, big = false) {
  const L = LOOKS[id]
  const a = ease(k)
  ctx.save()
  ctx.font = L.label(big ? 76 : 44)
  const tw = ctx.measureText(text).width
  const w = tw + (big ? 110 : 70), h = big ? 128 : 78
  const x = (W - w) / 2 + (1 - a) * -W * 0.6
  ctx.globalAlpha = Math.min(1, k * 3)
  ctx.shadowColor = '#0009'; ctx.shadowBlur = 30
  panel(ctx, L, x, y, w, h, color ?? L.accent)
  ctx.shadowBlur = 0
  ctx.fillStyle = color ? (id === 'clean' ? '#FFFFFF' : '#FFFFFF') : L.accentInk
  ctx.textAlign = 'center'; ctx.textBaseline = 'middle'
  ctx.fillText(text, x + w / 2, y + h / 2 + 3)
  ctx.restore()
}

/** The top band: a small PadelPop mark, the rally number, and the place and date. */
export function drawHeader(ctx: CanvasRenderingContext2D, id: TplId, left: string, right: string) {
  const L = LOOKS[id]
  ctx.save()
  ctx.textBaseline = 'middle'
  ctx.font = `italic 900 40px Rubik, system-ui, sans-serif`
  ctx.fillStyle = id === 'clean' ? '#0B0A16' : VOLT
  ctx.shadowColor = '#0008'; ctx.shadowBlur = 12
  ctx.textAlign = 'left'; ctx.fillText('PADELPOP', 60, 150)
  ctx.font = L.label(34); ctx.fillStyle = id === 'clean' ? '#0B0A16' : '#FFFFFF'
  ctx.textAlign = 'right'; ctx.fillText(up(L, left), W - 60, 132)
  if (right) { ctx.font = L.label(26); ctx.fillStyle = id === 'clean' ? '#4A4760' : '#D8D4F0'; ctx.fillText(up(L, right), W - 60, 176) }
  ctx.restore()
}

/** Full-screen background for the title and final cards. */
function cardBg(ctx: CanvasRenderingContext2D, L: Look) {
  const g = ctx.createLinearGradient(0, 0, W, H)
  g.addColorStop(0, L.bg[0]); g.addColorStop(0.5, L.bg[1]); g.addColorStop(1, L.bg[2])
  ctx.fillStyle = g; ctx.fillRect(0, 0, W, H)
}

export type CardInfo = { teams: Teams; date: string; place: string; final?: Score; winner?: Team | null; finalWord: string; madeWith: string; sets?: [number, number][] }

/** The title card: two teams clash in, the date and place under them. k goes 0 to 1. */
export function drawIntro(ctx: CanvasRenderingContext2D, id: TplId, c: CardInfo, k: number) {
  const L = LOOKS[id]
  cardBg(ctx, L)
  const a = ease(k * 1.6)
  ctx.save()
  ctx.textAlign = 'center'; ctx.textBaseline = 'middle'
  const slab = (t: Team, y: number, from: number) => {
    const x = (1 - a) * from
    panel(ctx, { ...L, slant: L.slant || 0 }, 80 + x, y, W - 160, 230, tcol(t))
    ctx.fillStyle = '#FFFFFF'; ctx.font = L.name(84)
    ctx.fillText(fit(ctx, up(L, t === 'US' ? c.teams.us : c.teams.them), W - 260), W / 2 + x, y + ((t === 'US' ? c.teams.usPlayers : c.teams.themPlayers) ? 92 : 117))
    const pl = t === 'US' ? c.teams.usPlayers : c.teams.themPlayers
    if (pl) { ctx.font = L.label(38); ctx.fillStyle = '#FFFFFFD0'; ctx.fillText(fit(ctx, up(L, pl), W - 260), W / 2 + x, y + 170) }
  }
  slab('US', 560, -W)
  slab('THEM', 1130, W)
  const v = ease((k - 0.35) * 3)
  ctx.globalAlpha = v
  ctx.font = L.num(150); ctx.fillStyle = id === 'clean' ? '#0B0A16' : VOLT
  ctx.save(); ctx.translate(W / 2, 960); ctx.scale(0.6 + v * 0.4, 0.6 + v * 0.4); ctx.fillText('VS', 0, 0); ctx.restore()
  ctx.font = L.label(40); ctx.fillStyle = id === 'clean' ? '#0B0A16' : '#FFFFFF'
  ctx.fillText(up(L, [c.place, c.date].filter(Boolean).join(' · ')), W / 2, 1480)
  ctx.font = `italic 900 52px Rubik, system-ui, sans-serif`; ctx.fillStyle = id === 'clean' ? '#0B0A16' : VOLT
  ctx.fillText('PADELPOP', W / 2, 300)
  ctx.restore()
}

/** The final card: the result set by set, the winner lit up. */
export function drawOutro(ctx: CanvasRenderingContext2D, id: TplId, c: CardInfo, k: number) {
  const L = LOOKS[id]
  cardBg(ctx, L)
  const a = ease(k * 2)
  ctx.save()
  ctx.globalAlpha = a
  ctx.textAlign = 'center'; ctx.textBaseline = 'middle'
  const ink = id === 'clean' ? '#0B0A16' : '#FFFFFF'
  ctx.font = L.label(56); ctx.fillStyle = id === 'clean' ? '#0B0A16' : VOLT
  ctx.fillText(up(L, c.finalWord), W / 2, 470)
  const sets = c.sets ?? []
  const row = (t: Team, y: number) => {
    const win = c.winner === t
    panel(ctx, L, 80, y, W - 160, 200, win ? tcol(t) : (id === 'clean' ? '#FFFFFF' : '#FFFFFF14'), win ? undefined : tcol(t))
    ctx.textAlign = 'left'; ctx.fillStyle = win ? '#FFFFFF' : ink; ctx.font = L.name(64)
    ctx.fillText(fit(ctx, up(L, t === 'US' ? c.teams.us : c.teams.them), 470), 130, y + 100)
    ctx.textAlign = 'center'; ctx.font = L.num(84)
    sets.forEach(([u, th], i) => {
      const mine = t === 'US' ? u : th, other = t === 'US' ? th : u
      ctx.fillStyle = win ? '#FFFFFF' : (mine > other ? ink : (id === 'clean' ? '#8A879C' : '#FFFFFF80'))
      ctx.fillText(String(mine), 660 + i * 110, y + 104)
    })
  }
  row('US', 700)
  row('THEM', 940)
  ctx.textAlign = 'center'; ctx.font = L.label(36); ctx.fillStyle = ink
  if (c.place || c.date) ctx.fillText(up(L, [c.place, c.date].filter(Boolean).join(' · ')), W / 2, 1260)
  ctx.font = `italic 900 64px Rubik, system-ui, sans-serif`; ctx.fillStyle = id === 'clean' ? '#0B0A16' : VOLT
  ctx.fillText('PADELPOP', W / 2, 1520)
  ctx.font = L.label(30); ctx.fillStyle = id === 'clean' ? '#4A4760' : '#D8D4F0'
  ctx.fillText(up(L, c.madeWith), W / 2, 1590)
  ctx.restore()
}

/** Between rallies: a quick wipe in the look's colour with the next rally's number. k goes 0 to 1. */
export function drawWipe(ctx: CanvasRenderingContext2D, id: TplId, text: string, k: number) {
  const L = LOOKS[id]
  const x = -W * 1.3 + k * W * 2.6
  ctx.save()
  ctx.beginPath()
  ctx.moveTo(x, 0); ctx.lineTo(x + W, 0); ctx.lineTo(x + W - 400, H); ctx.lineTo(x - 400, H); ctx.closePath()
  ctx.fillStyle = L.accent; ctx.fill()
  ctx.beginPath()
  ctx.moveTo(x - 90, 0); ctx.lineTo(x - 30, 0); ctx.lineTo(x - 430, H); ctx.lineTo(x - 490, H); ctx.closePath()
  ctx.fillStyle = id === 'clean' ? '#2F8BFF' : VOLT; ctx.fill()
  ctx.fillStyle = L.accentInk; ctx.font = L.label(72); ctx.textAlign = 'center'; ctx.textBaseline = 'middle'
  ctx.fillText(up(L, text), x + W / 2 - 200, H / 2)
  ctx.restore()
}

export const teamColor = tcol
