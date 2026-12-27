// Share pictures for training, drawn on the phone: one 1080 × 1350 card (fits WhatsApp, Instagram posts and stories).
import type { Lg } from '../i18n'
import { f, W, type Row } from './copy'
import type { Session } from './data'
import { drawFigure } from './figure'
import { PROG } from './plan'

const VOLT = '#E6FF1A', MUTED = '#B9B2DA'
const F = (w: string, s: number) => `${w} ${s}px Rubik, system-ui, sans-serif`

function fit(ctx: CanvasRenderingContext2D, text: string, max: number) {
  let t = text
  while (ctx.measureText(t).width > max && t.length > 3) t = t.slice(0, -2).trimEnd() + '…'
  return t
}

function base(accent: string) {
  const Wd = 1080, H = 1350
  const c = document.createElement('canvas')
  c.width = Wd; c.height = H
  const ctx = c.getContext('2d')!
  const g = ctx.createLinearGradient(0, 0, Wd, H)
  g.addColorStop(0, accent); g.addColorStop(0.35, '#2A1C5C'); g.addColorStop(0.65, '#120D24'); g.addColorStop(1, '#0B0A16')
  ctx.fillStyle = g; ctx.fillRect(0, 0, Wd, H)
  ctx.fillStyle = '#0B0A16D9'
  ctx.beginPath(); ctx.roundRect(48, 48, Wd - 96, H - 96, 40); ctx.fill()
  return { c, ctx, Wd, H }
}

export type WeekBar = { start: number; minutes: number }

function bars(ctx: CanvasRenderingContext2D, weeks: WeekBar[], x: number, y: number, w: number, h: number, color: string) {
  const max = Math.max(30, ...weeks.map(b => b.minutes))
  const bw = w / weeks.length
  weeks.forEach((b, i) => {
    const bh = Math.max(6, (b.minutes / max) * h)
    ctx.fillStyle = i === weeks.length - 1 ? color : '#ffffff30'
    ctx.beginPath(); ctx.roundRect(x + i * bw + bw * 0.15, y + h - bh, bw * 0.7, bh, 10); ctx.fill()
    ctx.fillStyle = MUTED; ctx.font = F('600', 22); ctx.textAlign = 'center'
    ctx.fillText(String(b.minutes), x + i * bw + bw / 2, y + h + 34)
  })
  ctx.textAlign = 'left'
}

const blob = (c: HTMLCanvasElement) => new Promise<Blob>(res => c.toBlob(b => res(b!), 'image/png'))
async function fonts() { try { await Promise.all(['900 italic 40px Rubik', '600 30px Rubik'].map(x => document.fonts.load(x))) } catch {} }

export function sessionTitle(lg: Lg, x: Session) {
  return x.title ? f(lg, x.title) : f(lg, W.kinds[x.kind] as Row)
}

/** One session: what it was, minutes, exercises, effort, the week's bars, and a figure from the session. */
export async function drawSessionCard(lg: Lg, x: Session, weeks: WeekBar[], fig: string, streak: number): Promise<Blob> {
  await fonts()
  const prog = x.program ? PROG[x.program] : null
  const accent = prog?.color ?? '#7BE33D'
  const { c, ctx, Wd, H } = base(accent)
  ctx.fillStyle = VOLT; ctx.font = F('italic 900', 34); ctx.fillText('PADELPOP', 96, 128)
  ctx.fillStyle = MUTED; ctx.font = F('600', 28); ctx.textAlign = 'right'
  ctx.fillText(f(lg, W.title), Wd - 96, 128); ctx.textAlign = 'left'

  // The figure on the right, the title on the left.
  ctx.fillStyle = '#ffffff0D'; ctx.beginPath(); ctx.roundRect(Wd - 96 - 360, 170, 360, 360, 30); ctx.fill()
  drawFigure(ctx, fig, Wd - 96 - 350, 180, 340)
  ctx.fillStyle = accent; ctx.fillRect(96, 186, 12, 120)
  ctx.fillStyle = MUTED; ctx.font = F('600', 30)
  ctx.fillText(fit(ctx, prog ? f(lg, prog.name).toUpperCase() : f(lg, W.kinds[x.kind] as Row).toUpperCase(), 440), 132, 216)
  ctx.fillStyle = '#fff'; ctx.font = F('italic 900', 64)
  const title = sessionTitle(lg, x).toUpperCase()
  const words = title.split(' ')
  let line = '', ly = 290
  const lines: string[] = []
  for (const w of words) { const t = line ? line + ' ' + w : w; if (ctx.measureText(t).width > 440 && line) { lines.push(line); line = w } else line = t }
  lines.push(line)
  lines.slice(0, 3).forEach((l, i) => { ctx.fillText(fit(ctx, l, 440), 132, ly + i * 70) })
  ly += Math.min(3, lines.length) * 70
  ctx.fillStyle = VOLT; ctx.font = F('italic 900', 30)
  if (x.week && x.weeks && prog) ctx.fillText(f(lg, W.weekOf, x.week, x.weeks), 132, ly + 10)

  // Three numbers.
  const tiles: [string, string][] = [[String(x.minutes), f(lg, W.cardMin)], [x.exercises ? String(x.exercises) : '·', f(lg, W.cardEx)], [x.rpe ? `${x.rpe}/10` : '·', f(lg, W.cardEffort)]]
  const tw = (Wd - 192 - 40) / 3
  tiles.forEach(([v, l], i) => {
    const tx = 96 + i * (tw + 20), ty = 600
    ctx.fillStyle = '#ffffff12'; ctx.beginPath(); ctx.roundRect(tx, ty, tw, 190, 24); ctx.fill()
    ctx.fillStyle = '#fff'; ctx.font = F('italic 900', 92); ctx.fillText(v, tx + 28, ty + 110)
    ctx.fillStyle = MUTED; ctx.font = F('600', 26); ctx.fillText(fit(ctx, l, tw - 56), tx + 28, ty + 158)
  })

  // The last weeks.
  ctx.fillStyle = MUTED; ctx.font = F('600', 28)
  ctx.fillText(f(lg, W.chart), 96, 880)
  if (streak > 1) { ctx.textAlign = 'right'; ctx.fillStyle = VOLT; ctx.fillText(`${streak} · ${f(lg, W.stStreak).toUpperCase()}`, Wd - 96, 880); ctx.textAlign = 'left' }
  bars(ctx, weeks, 96, 910, Wd - 192, 220, accent)

  const meta = [new Date(x.at).toLocaleDateString(), x.place ?? '', x.hr ? `♥ ${x.hr} bpm` : ''].filter(Boolean).join(' · ')
  ctx.font = F('600', 26); ctx.fillStyle = MUTED; ctx.fillText(fit(ctx, meta, 600), 96, H - 96)
  ctx.textAlign = 'right'; ctx.fillStyle = VOLT; ctx.fillText('gopadelpop.vercel.app', Wd - 96, H - 96)
  return blob(c)
}

/** The last eight weeks: totals and bars. */
export async function drawProgressCard(lg: Lg, weeks: WeekBar[], sessions: number, minutes: number, streak: number, programName: string, accent: string): Promise<Blob> {
  await fonts()
  const { c, ctx, Wd, H } = base(accent)
  ctx.fillStyle = VOLT; ctx.font = F('italic 900', 34); ctx.fillText('PADELPOP', 96, 128)
  ctx.fillStyle = MUTED; ctx.font = F('600', 28); ctx.textAlign = 'right'; ctx.fillText(f(lg, W.title), Wd - 96, 128); ctx.textAlign = 'left'
  ctx.fillStyle = '#fff'; ctx.font = F('italic 900', 84); ctx.fillText(fit(ctx, f(lg, W.cardMine), Wd - 192), 96, 270)
  if (programName) { ctx.fillStyle = accent; ctx.font = F('italic 900', 36); ctx.fillText(fit(ctx, programName.toUpperCase(), Wd - 192), 96, 330) }
  const tiles: [string, string][] = [[String(sessions), f(lg, W.stSessions)], [String(minutes), f(lg, W.stMinutes)], [String(streak), f(lg, W.stStreak)]]
  const tw = (Wd - 192 - 40) / 3
  tiles.forEach(([v, l], i) => {
    const tx = 96 + i * (tw + 20), ty = 400
    ctx.fillStyle = '#ffffff12'; ctx.beginPath(); ctx.roundRect(tx, ty, tw, 200, 24); ctx.fill()
    ctx.fillStyle = '#fff'; ctx.font = F('italic 900', 96); ctx.fillText(v, tx + 28, ty + 115)
    ctx.fillStyle = MUTED; ctx.font = F('600', 26); ctx.fillText(fit(ctx, l, tw - 56), tx + 28, ty + 165)
  })
  ctx.fillStyle = MUTED; ctx.font = F('600', 28); ctx.fillText(f(lg, W.chart), 96, 700)
  bars(ctx, weeks, 96, 740, Wd - 192, 380, accent)
  ctx.font = F('600', 26); ctx.fillStyle = MUTED; ctx.fillText(new Date().toLocaleDateString(), 96, H - 96)
  ctx.textAlign = 'right'; ctx.fillStyle = VOLT; ctx.fillText('gopadelpop.vercel.app', Wd - 96, H - 96)
  return blob(c)
}
