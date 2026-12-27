// Draws an exercise figure (poses.ts) as an SVG that moves between its two poses, or holds still.
import { FIGS, type Fig, type Pose } from './poses'

const VOLT = '#E6FF1A', FAR = '#8F86C8'
const J = (p: Pose, i: number) => `${p[i * 2]},${p[i * 2 + 1]}`
const limbs = {
  body: (p: Pose) => `${J(p, 0)} ${J(p, 1)} ${J(p, 2)}`,
  farArm: (p: Pose) => `${J(p, 1)} ${J(p, 3)} ${J(p, 4)}`,
  nearArm: (p: Pose) => `${J(p, 1)} ${J(p, 5)} ${J(p, 6)}`,
  farLeg: (p: Pose) => `${J(p, 2)} ${J(p, 7)} ${J(p, 8)}`,
  nearLeg: (p: Pose) => `${J(p, 2)} ${J(p, 9)} ${J(p, 10)}`,
}
/** Racket head: a little past the near hand, along the forearm. */
const racket = (p: Pose) => {
  const ex = p[10], ey = p[11], hx = p[12], hy = p[13]
  const dx = hx - ex, dy = hy - ey, l = Math.hypot(dx, dy) || 1
  return [hx + dx / l * 9, hy + dy / l * 9]
}

export function Figure(p: { id: string; size?: number; still?: boolean; speed?: number; class?: string }) {
  const fig: Fig | undefined = FIGS[p.id]
  if (!fig) return null
  const { a, b } = fig
  const dur = `${(fig.tempo ?? 2) * (p.speed ?? 1) * 2}s`
  const move = !p.still && !matchMedia('(prefers-reduced-motion: reduce)').matches
  // Ease in and out of each pose, with a short hold at both ends.
  const anim = (attr: string, va: string, vb: string) => move &&
    <animate attributeName={attr} values={`${va};${va};${vb};${vb};${va}`} keyTimes="0;0.1;0.5;0.6;1" dur={dur} repeatCount="indefinite"
      calcMode="spline" keySplines="0 0 1 1;.45 0 .55 1;0 0 1 1;.45 0 .55 1" />
  const line = (k: keyof typeof limbs, color: string, w: number) => (
    <polyline points={limbs[k](a)} fill="none" stroke={color} stroke-width={w} stroke-linecap="round" stroke-linejoin="round">
      {anim('points', limbs[k](a), limbs[k](b))}
    </polyline>
  )
  const props = fig.props ?? []
  const [ra, rb] = [racket(a), racket(b)]
  return (
    <svg class={`tr-fig ${p.class ?? ''}`} viewBox="0 0 100 100" width={p.size} height={p.size} aria-hidden="true">
      <line x1="4" y1="92.5" x2="96" y2="92.5" stroke="#3A2F66" stroke-width="1.5" stroke-linecap="round" />
      {props.includes('mat') && <rect x="6" y="89.5" width="88" height="3" rx="1.5" fill="#2C2750" />}
      {props.includes('wall') && <rect x="82" y="8" width="5" height="84" rx="1" fill="#2C2750" />}
      {line('farArm', FAR, 4.2)}
      {line('farLeg', FAR, 4.6)}
      {line('body', VOLT, 5.2)}
      {line('nearLeg', VOLT, 4.8)}
      {line('nearArm', VOLT, 4.4)}
      {props.includes('band') && (
        <line x1={a[8]} y1={a[9]} x2={a[12]} y2={a[13]} stroke="#FF3550" stroke-width="2" stroke-linecap="round">
          {anim('x1', String(a[8]), String(b[8]))}{anim('y1', String(a[9]), String(b[9]))}
          {anim('x2', String(a[12]), String(b[12]))}{anim('y2', String(a[13]), String(b[13]))}
        </line>
      )}
      {props.includes('weight') && (
        <rect x={a[12] - 2.5} y={a[13] - 5} width="5" height="10" rx="1.5" fill="#2F8BFF">
          {anim('x', String(a[12] - 2.5), String(b[12] - 2.5))}{anim('y', String(a[13] - 5), String(b[13] - 5))}
        </rect>
      )}
      {props.includes('racket') && (
        <ellipse cx={ra[0]} cy={ra[1]} rx="5" ry="6.5" fill="none" stroke="#2F8BFF" stroke-width="2.4">
          {anim('cx', String(ra[0]), String(rb[0]))}{anim('cy', String(ra[1]), String(rb[1]))}
        </ellipse>
      )}
      <circle cx={a[0]} cy={a[1]} r="6.4" fill={VOLT}>
        {anim('cx', String(a[0]), String(b[0]))}{anim('cy', String(a[1]), String(b[1]))}
      </circle>
    </svg>
  )
}

/** The same figure (first pose) on a canvas, for the share card. */
export function drawFigure(ctx: CanvasRenderingContext2D, id: string, x: number, y: number, size: number) {
  const fig = FIGS[id]
  if (!fig) return
  const p = fig.b
  const s = size / 100
  const X = (i: number) => x + p[i * 2] * s, Y = (i: number) => y + p[i * 2 + 1] * s
  ctx.save()
  ctx.lineCap = 'round'; ctx.lineJoin = 'round'
  const poly = (ids: number[], color: string, w: number) => {
    ctx.beginPath(); ids.forEach((j, k) => k ? ctx.lineTo(X(j), Y(j)) : ctx.moveTo(X(j), Y(j)))
    ctx.strokeStyle = color; ctx.lineWidth = w * s; ctx.stroke()
  }
  ctx.strokeStyle = '#3A2F66'; ctx.lineWidth = 1.5 * s
  ctx.beginPath(); ctx.moveTo(x + 4 * s, y + 92.5 * s); ctx.lineTo(x + 96 * s, y + 92.5 * s); ctx.stroke()
  poly([1, 3, 4], FAR, 4.2); poly([2, 7, 8], FAR, 4.6); poly([0, 1, 2], VOLT, 5.2); poly([2, 9, 10], VOLT, 4.8); poly([1, 5, 6], VOLT, 4.4)
  ctx.fillStyle = VOLT; ctx.beginPath(); ctx.arc(X(0), Y(0), 6.4 * s, 0, Math.PI * 2); ctx.fill()
  ctx.restore()
}
