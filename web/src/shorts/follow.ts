// "Follow the play": a 9:16 window that pans to where the action is. It works on a tiny copy of each frame
// (128 × 72): what moved since the last frame, and among that, small yellow-green spots that look like a padel ball.
// It is a smart pan from motion, not a trained ball detector.

export const FW = 128, FH = 72

export type Focus = { x: number; y: number; ball: { x: number; y: number } | null }

const isBall = (r: number, g: number, b: number) => g > 120 && r > 90 && b < g * 0.62 && r < g * 1.15 && g - b > 60

export class Follow {
  private prev: Uint8ClampedArray | null = null
  private lastBall: { x: number; y: number; at: number } | null = null
  x = 0.5
  y = 0.5
  private vx = 0

  reset(x = 0.5) { this.prev = null; this.lastBall = null; this.x = x; this.y = 0.5; this.vx = 0 }

  /** Reads one small frame and moves the window. dt in seconds; now in seconds (video time). */
  update(d: Uint8ClampedArray, dt: number, now: number): Focus {
    const prev = this.prev
    this.prev = new Uint8ClampedArray(d)
    if (!prev) return { x: this.x, y: this.y, ball: null }
    let mw = 0, mx = 0, my = 0
    let bw = 0, bx = 0, by = 0
    // The top tenth is usually sky, lights or the back fence: it moves (people walking past) but is not the play.
    for (let y = Math.floor(FH * 0.1); y < FH; y++) {
      for (let x = 0; x < FW; x++) {
        const k = (y * FW + x) * 4
        const diff = Math.abs(d[k] - prev[k]) + Math.abs(d[k + 1] - prev[k + 1]) + Math.abs(d[k + 2] - prev[k + 2])
        if (diff < 60) continue
        // Lower in the frame is nearer the camera: weigh it a bit less so the far side still counts.
        const w = 1 + (1 - y / FH) * 0.6
        mw += w; mx += x * w; my += y * w
        if (isBall(d[k], d[k + 1], d[k + 2])) { bw++; bx += x; by += y }
      }
    }
    let ball: Focus['ball'] = null
    // A ball is a few pixels at this size; a big yellow patch is a shirt or a sign.
    if (bw >= 1 && bw <= 14) {
      const b = { x: bx / bw / FW, y: by / bw / FH }
      const near = !this.lastBall || now - this.lastBall.at > 0.6 || Math.hypot(b.x - this.lastBall.x, b.y - this.lastBall.y) < 0.35
      if (near) { ball = b; this.lastBall = { ...b, at: now } }
    }
    let tx = this.x
    if (mw > 6) {
      const action = mx / mw / FW
      tx = ball ? ball.x * 0.55 + action * 0.45 : action
      this.y = this.y + ((my / mw / FH) - this.y) * Math.min(1, dt * 2)
    }
    // A camera operator: ignore small moves, then ease towards the target without overshooting.
    const gap = tx - this.x
    const want = Math.abs(gap) < 0.04 ? 0 : gap * 2.4
    this.vx += (want - this.vx) * Math.min(1, dt * 5)
    this.x = Math.max(0, Math.min(1, this.x + this.vx * dt))
    return { x: this.x, y: this.y, ball }
  }
}

/** The part of the video to draw for a 9:16 picture, centred on focus x (0 to 1). */
export function cropFor(vw: number, vh: number, fx: number, aspect = 9 / 16): { sx: number; sy: number; sw: number; sh: number } {
  if (vw / vh > aspect) {
    const sw = vh * aspect
    const sx = Math.max(0, Math.min(vw - sw, fx * vw - sw / 2))
    return { sx, sy: 0, sw, sh: vh }
  }
  const sh = vw / aspect
  return { sx: 0, sy: Math.max(0, (vh - sh) / 2), sw: vw, sh }
}
