// The share picture: one 1080 × 1350 card (fits WhatsApp, Instagram posts and stories) drawn on the phone.
import type { Lg } from '../i18n'
import { momentum, rp, type Timeline, type TeamStats } from './analyze'
import { f, W, STORY, type Row } from './copy'
import type { Story } from './analyze'

const BLUE = '#2F8BFF', RED = '#FF3550', VOLT = '#E6FF1A', MUTED = '#B9B2DA'

function wrap(ctx: CanvasRenderingContext2D, text: string, x: number, y: number, max: number, lh: number, lines = 2) {
  const words = text.split(' ')
  let line = '', n = 0
  for (const w of words) {
    const t = line ? line + ' ' + w : w
    if (ctx.measureText(t).width > max && line) {
      ctx.fillText(line, x, y + n * lh); n++; line = w
      if (n === lines - 1) { line = words.slice(words.indexOf(w)).join(' '); break }
    } else line = t
  }
  while (ctx.measureText(line).width > max && line.length > 3) line = line.slice(0, -2).trimEnd() + '…'
  ctx.fillText(line, x, y + n * lh)
}

const players = (a: string, b: string) => [a, b].filter(x => x.trim()).join(' · ')

export async function drawCard(lg: Lg, tl: Timeline, us: TeamStats, them: TeamStats, st: Story): Promise<Blob> {
  try { await Promise.all(['900 italic 40px Rubik', '600 30px Rubik'].map(x => document.fonts.load(x))) } catch {}
  const Wd = 1080, H = 1350
  const c = document.createElement('canvas')
  c.width = Wd; c.height = H
  const ctx = c.getContext('2d')!
  const g = ctx.createLinearGradient(0, 0, Wd, H)
  g.addColorStop(0, '#1F6BFF'); g.addColorStop(0.32, '#4B35F0'); g.addColorStop(0.5, '#1A0E2E'); g.addColorStop(0.7, '#5A0F1E'); g.addColorStop(1, '#C3142C')
  ctx.fillStyle = g; ctx.fillRect(0, 0, Wd, H)
  ctx.fillStyle = '#0B0A16E6'
  ctx.beginPath(); ctx.roundRect(48, 48, Wd - 96, H - 96, 40); ctx.fill()

  const F = (w: string, s: number) => `${w} ${s}px Rubik, system-ui, sans-serif`
  ctx.textBaseline = 'alphabetic'
  ctx.fillStyle = VOLT; ctx.font = F('italic 900', 34)
  ctx.fillText('PADELPOP', 96, 128)
  ctx.fillStyle = MUTED; ctx.font = F('600', 28); ctx.textAlign = 'right'
  ctx.fillText(f(lg, W.title as Row), Wd - 96, 128); ctx.textAlign = 'left'

  // Teams and the result.
  const win = tl.winner
  const team = (name: string, who: string, color: string, y: number, won: boolean) => {
    ctx.fillStyle = color; ctx.fillRect(96, y - 58, 12, 74)
    ctx.fillStyle = '#fff'; ctx.font = F('italic 900', 58)
    wrap(ctx, name.toUpperCase(), 132, y, 560, 60, 1)
    ctx.fillStyle = MUTED; ctx.font = F('600', 28)
    if (who) wrap(ctx, who, 132, y + 40, 560, 30, 1)
    if (won) { ctx.fillStyle = VOLT; ctx.font = F('italic 900', 26); ctx.fillText('✓ ' + f(lg, W.won as Row), 132, y - 70) }
  }
  const L = tl.lineup
  team(tl.nameUs, players(L.usLeft, L.usRight), BLUE, 290, win === 'US')
  team(tl.nameThem, players(L.themLeft, L.themRight), RED, 470, win === 'THEM')
  // Set scores, right aligned.
  const sets = tl.sets.length ? tl.sets : [{ us: tl.gamesUs, them: tl.gamesThem, label: '', mtb: false } as any]
  sets.forEach((s, i) => {
    const x = Wd - 120 - (sets.length - 1 - i) * 104
    ctx.textAlign = 'center'; ctx.font = F('italic 900', 84)
    ctx.fillStyle = s.us > s.them ? '#fff' : '#8E8AA8'; ctx.fillText(String(s.mtb ? s.tbUs : s.us), x, 300)
    ctx.fillStyle = s.them > s.us ? '#fff' : '#8E8AA8'; ctx.fillText(String(s.mtb ? s.tbThem : s.them), x, 480)
  })
  ctx.textAlign = 'left'

  // The story of the match.
  ctx.fillStyle = VOLT; ctx.font = F('italic 900', 50)
  wrap(ctx, f(lg, STORY[st.key] ?? STORY.won, ...st.args), 96, 640, Wd - 192, 58, 2)

  // Momentum: the point difference after every point.
  const m = [0, ...momentum(tl)]
  const top = 760, h = 220, x0 = 96, w = Wd - 192
  const max = Math.max(3, ...m.map(Math.abs))
  const X = (i: number) => x0 + (i / Math.max(1, m.length - 1)) * w
  const Y = (v: number) => top + h / 2 - (v / max) * (h / 2)
  ctx.fillStyle = '#ffffff10'; ctx.beginPath(); ctx.roundRect(x0 - 16, top - 16, w + 32, h + 32, 20); ctx.fill()
  const area = (sign: 1 | -1, color: string) => {
    ctx.save(); ctx.beginPath(); ctx.rect(x0, sign > 0 ? top : Y(0), w, h / 2); ctx.clip()
    ctx.beginPath(); ctx.moveTo(X(0), Y(0)); m.forEach((v, i) => ctx.lineTo(X(i), Y(v))); ctx.lineTo(X(m.length - 1), Y(0)); ctx.closePath()
    ctx.fillStyle = color + '55'; ctx.fill()
    ctx.beginPath(); m.forEach((v, i) => i ? ctx.lineTo(X(i), Y(v)) : ctx.moveTo(X(i), Y(v)))
    ctx.strokeStyle = color; ctx.lineWidth = 5; ctx.lineJoin = 'round'; ctx.stroke(); ctx.restore()
  }
  area(1, BLUE); area(-1, RED)
  ctx.strokeStyle = '#ffffff40'; ctx.lineWidth = 2; ctx.beginPath(); ctx.moveTo(x0, Y(0)); ctx.lineTo(x0 + w, Y(0)); ctx.stroke()
  // Set boundaries.
  ctx.font = F('600', 22); ctx.fillStyle = MUTED
  tl.points.forEach((p, i) => { if (p.sw && i < tl.points.length - 1) { ctx.fillStyle = '#ffffff30'; ctx.fillRect(X(i + 1) - 1, top, 2, h) } })
  ctx.fillStyle = MUTED; ctx.fillText(f(lg, W.momentum as Row), x0, top + h + 50)

  // Three numbers.
  const tiles: [Row, string, string][] = [
    [W.st.points as Row, `${us.won}`, `${them.won}`],
    [W.st.holds as Row, `${us.holds.n}/${us.holds.d}`, `${them.holds.n}/${them.holds.d}`],
    [W.st.pressure as Row, `${rp(us.pressure)}%`, `${rp(them.pressure)}%`],
  ]
  const tw = (w - 40) / 3
  tiles.forEach(([label, a, b], i) => {
    const x = x0 + i * (tw + 20), y = 1060
    ctx.fillStyle = '#ffffff10'; ctx.beginPath(); ctx.roundRect(x, y, tw, 150, 20); ctx.fill()
    ctx.font = F('italic 900', 48); ctx.fillStyle = BLUE; ctx.fillText(a, x + 22, y + 70)
    ctx.fillStyle = '#8E8AA8'; ctx.fillText('·', x + 22 + ctx.measureText(a).width + 10, y + 70)
    ctx.fillStyle = RED; ctx.fillText(b, x + 22 + ctx.measureText(a + ' ·').width + 20, y + 70)
    ctx.font = F('600', 24); ctx.fillStyle = MUTED; wrap(ctx, f(lg, label), x + 22, y + 112, tw - 40, 26, 1)
  })

  const mins = tl.endedAt && tl.points.length ? Math.round((tl.endedAt - tl.startedAt) / 60000) : null
  ctx.font = F('600', 26); ctx.fillStyle = MUTED
  ctx.fillText([new Date(tl.startedAt).toLocaleDateString(), mins ? f(lg, W.minutes as Row, mins) : '', f(lg, W.points as Row, tl.points.length)].filter(Boolean).join(' · '), 96, H - 96)
  ctx.textAlign = 'right'; ctx.fillStyle = VOLT; ctx.fillText('gopadelpop.vercel.app', Wd - 96, H - 96)
  return new Promise(res => c.toBlob(b => res(b!), 'image/png'))
}
