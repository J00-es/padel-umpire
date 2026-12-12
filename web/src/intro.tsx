// The intro (IntroPop.dc.html): the 8-bit Los Dos Patatas Studios card with two pixel frenchies and a chiptune,
// then the PadelPop logo slams in and the ball bounces in from the right onto the P. Tap during the studio card to
// skip it; tap the logo to go on.
import { useEffect, useRef, useState } from 'preact/hooks'
import { Bg, Frame, img, reducedMotion, useViewport } from './kit'
import { music } from './music'

const W = 422, H = 195, TY = 100, S = 2
// The canvas is drawn at R times its logical size so the 8-bit text stays sharp when the card is scaled up.
const R = 4
const T_TXT = 0.5, T_D1 = 1.1, T_D2 = 1.4, T_PRES = 1.9, T_BLINK = 3.2, T_FADE = 4.0, T_POP = 4.5, L0 = 0.4
const FONT = "'Press Start 2P', monospace"

const BASE = ['.OO..............OO.', 'OPPO............OPPO', 'OPPFO..........OFPPO', 'OPPFFO........OFFPPO', '.OPFFFOOOOOOOOFFFPO.', '.OFFFFFFFFFFFFFFFFO.', 'OFFFFFFFFFFFFFFFFFFO', 'OFFFSSFFFFFFFFSSFFFO', 'OFFFEWFFFFFFFFEWFFFO', 'OFFFEEFFFFFFFFEEFFFO', 'OFFFFFFSNNNNSFFFFFFO', 'OFFFFFFFNNNNFFFFFFFO']
const SMILE = ['OFFMFFFFFSSFFFFFMFFO', '.OFFMMMMTTTTMMMMFFO.', '.OFFFMMMTTTTMMMFFFO.', '..OFFFFFTTTTFFFFFO..']
const FLAT = ['OFFFFFFFFSSFFFFFFFFO', 'OFFFFFMMMMMMMMFFFFFO', '.OFFFFFFFFFFFFFFFFO.', '..OFFFFFFFFFFFFFFO..']
const HARNESS = ['..OHHHHHHHHHHHHHHO..', '.OHhHHHhHHHHhHHHhHO.', '.OHHHHLLLLLLLLHHHHO.', '.OHHhHLYYYYYYLHhHHO.', '.OHHHHLLLLLLLLHHHHO.', '.OFHHhHHHHHHHHhHHFO.', '.OFFOO........OOFFO.']
type Dog = { grid: string[]; pal: Record<string, string> }
const RUBIA: Dog = { grid: [...BASE, ...SMILE, ...HARNESS], pal: { O: '#3a2410', F: '#e3ab5c', S: '#b9813a', P: '#f29a9a', E: '#3b2210', W: '#fff', N: '#4a3a35', M: '#5a1f1f', T: '#ef6f8a', H: '#2f8a3c', h: '#8a5a2b', L: '#111', Y: '#d9b23a' } }
const NEGRA: Dog = { grid: [...BASE, ...FLAT, ...HARNESS], pal: { O: '#000', F: '#2e2e38', S: '#1a1a20', P: '#d9737a', E: '#b8641c', W: '#fff', N: '#0d0d10', M: '#0d0d10', T: '#0d0d10', H: '#f4a6b4', h: '#2fa36b', L: '#111', Y: '#d9b23a' } }
const DW = 20 * S, DH = RUBIA.grid.length * S
const STEP = ['#000', '#555', '#aaa', '#fff']
const clamp = (v: number) => Math.max(0, Math.min(1, v))
const outBack = (p: number) => { const c = 1.9; return 1 + (c + 1) * Math.pow(p - 1, 3) + c * Math.pow(p - 1, 2) }
const stepFade = (t: number, t0: number, d = 0.3) => STEP[Math.min(3, Math.max(0, Math.floor((t - t0) / d * 4)))]

function draw(x: CanvasRenderingContext2D, t: number) {
  x.setTransform(R, 0, 0, R, 0, 0)
  x.fillStyle = '#000'; x.fillRect(0, 0, W, H)
  ;([[RUBIA, W / 2 - DW - 3, T_D1, 0], [NEGRA, W / 2 + 3, T_D2, 1]] as [Dog, number, number, number][]).forEach(([d, px, t0, k]) => {
    if (t < t0) return
    let py = TY - 6 - DH * outBack(clamp((t - t0) / 0.35))
    if (t > T_BLINK && t < T_BLINK + 0.4) py -= Math.max(0, Math.sin((t - T_BLINK - k * 0.15) * Math.PI / 0.25)) * 6
    const blink = t > T_BLINK + 0.05 + k * 0.15 && t < T_BLINK + 0.17 + k * 0.15
    x.save(); x.beginPath(); x.rect(0, 0, W, TY - 6); x.clip()
    d.grid.forEach((row, r) => {
      for (let c = 0; c < row.length; c++) {
        let ch = row[c]; if (ch === '.') continue
        if (blink && (ch === 'E' || ch === 'W')) ch = 'F'
        x.fillStyle = d.pal[ch]; x.fillRect(Math.round(px + c * S), Math.round(py) + r * S, S, S)
      }
    })
    x.restore()
  })
  const txt = (s: string, py: number, fill: string) => {
    x.font = `8px ${FONT}`; x.textAlign = 'center'; x.textBaseline = 'top'
    x.fillStyle = '#5A5A5A'; x.fillText(s, W / 2 + 1, py + 1)
    x.fillStyle = fill; x.fillText(s, W / 2, py)
  }
  if (t > T_TXT) {
    txt('- Los Dos Patatas Studios -', TY, stepFade(t, T_TXT))
  }
  if (t > T_PRES) txt('Presents', TY + 14, stepFade(t, T_PRES, 0.25))
  if (t > T_FADE) { x.fillStyle = `rgba(0,0,0,${clamp((t - T_FADE) / (T_POP - T_FADE - 0.1))})`; x.fillRect(0, 0, W, H) }
  if (t < L0) { x.fillStyle = `rgba(0,0,0,${1 - t / L0})`; x.fillRect(0, 0, W, H) }
}

// ---- The jingle: square and triangle waves, scheduled like the design ----
let jingle: GainNode | null = null
function chiptune() {
  const a = music.ctx()
  jingle = a.createGain()
  jingle.gain.value = 1.4
  jingle.connect(music.out())
  const out = jingle
  const N = (n: number) => 440 * Math.pow(2, (n - 69) / 12)
  const tone = (f: number, at: number, dur: number, type: OscillatorType, vol: number, f2?: number) => {
    const o = a.createOscillator(), g = a.createGain(), t0 = a.currentTime + at
    o.type = type; o.frequency.setValueAtTime(f, t0); if (f2) o.frequency.exponentialRampToValueAtTime(f2, t0 + dur)
    g.gain.setValueAtTime(vol * 3, t0); g.gain.exponentialRampToValueAtTime(0.0001, t0 + dur)
    o.connect(g); g.connect(out); o.start(t0); o.stop(t0 + dur + 0.02)
  }
  const noise = (at: number, dur: number, vol: number) => {
    const n = Math.floor(a.sampleRate * dur), b = a.createBuffer(1, n, a.sampleRate), d = b.getChannelData(0)
    for (let i = 0; i < n; i++) d[i] = (Math.random() * 2 - 1) * (1 - i / n)
    const s = a.createBufferSource(), g = a.createGain(); s.buffer = b; g.gain.value = vol * 3; s.connect(g); g.connect(out); s.start(a.currentTime + at)
  }
  tone(N(76), T_D1, 0.12, 'square', 0.05, N(88)); tone(N(79), T_D2, 0.12, 'square', 0.05, N(91))
  ;[[72, 0], [76, 0.12], [79, 0.24], [84, 0.36]].forEach(([n, d]) => { tone(N(n), T_PRES + d, 0.2, 'square', 0.04); tone(N(n - 12), T_PRES + d, 0.2, 'triangle', 0.06) })
  tone(N(88), T_PRES + 0.5, 0.6, 'square', 0.035); tone(N(76), T_PRES + 0.5, 0.6, 'triangle', 0.05)
  tone(N(84), T_BLINK, 0.06, 'square', 0.03); tone(N(84), T_BLINK + 0.25, 0.06, 'square', 0.03)
  noise(T_POP + 0.05, 0.3, 0.18); tone(N(43), T_POP + 0.05, 0.35, 'square', 0.07, N(31))
  ;[[0.45, 0.36], [0.82, 0.23], [1.05, 0.13], [1.18, 0.05]].forEach(([d, k]) => tone(N(84), T_POP + d, 0.06, 'square', 0.05 * k / 0.36 + 0.01))
  ;[[988, 1.75], [1319, 1.84], [1976, 1.93]].forEach(([f, d]) => tone(f, T_POP + d, 0.12, 'square', 0.05))
}
const hush = () => { if (jingle) { jingle.disconnect(); jingle = null } }

/** Browsers keep a page silent until the first tap, so when sound is still locked the intro waits on a blinking
 * PRESS START, like an old console. The tap turns the sound on and the studio card plays with its jingle. */
export function Intro(p: { done: () => void }) {
  const [locked, setLocked] = useState(() => music.locked())
  if (!locked) return <IntroRun done={p.done} />
  const go = () => { music.unlock(); music.blip(); setLocked(false) }
  return (
    <button class="press-start" onClick={go} onKeyDown={e => (e.key === 'Enter' || e.key === ' ') && go()} aria-label="Press start" autoFocus>
      <span>PRESS START</span>
    </button>
  )
}

function IntroRun(p: { done: () => void }) {
  const v = useViewport()
  const calm = reducedMotion()
  const [skipped, setSkipped] = useState(calm)
  const start = useRef(performance.now())
  const canvas = useRef<HTMLCanvasElement>(null)
  const tall = v.portrait

  useEffect(() => {
    if (skipped) return
    chiptune()
    let raf = 0, alive = true
    const loop = (now: number) => {
      if (!alive) return
      const t = (now - start.current) / 1000
      const cv = canvas.current
      if (cv && t < T_POP + 0.2) { const x = cv.getContext('2d')!; x.imageSmoothingEnabled = false; draw(x, Math.max(0, t)) }
      raf = requestAnimationFrame(loop)
    }
    const go = () => { start.current = performance.now(); raf = requestAnimationFrame(loop) }
    document.fonts?.load(`8px ${FONT}`).then(go, go) ?? go()
    return () => { alive = false; cancelAnimationFrame(raf) }
  }, [skipped])
  useEffect(() => () => hush(), [])
  useEffect(() => {
    const id = window.setTimeout(() => music.cue('intro'), skipped ? 300 : (T_POP + 2.1) * 1000)
    return () => clearTimeout(id)
  }, [skipped])

  const tap = () => {
    const t = (performance.now() - start.current) / 1000
    if (!skipped && t < T_POP) { setSkipped(true); hush() } else { hush(); p.done() }
  }

  const fw = tall ? 720 : 844, fh = tall ? 1480 : 390
  return (
    <div class={`intro ${skipped ? 'still' : ''}`} onClick={tap} role="button" aria-label="Start">
      <Bg still />
      <Frame w={fw} h={fh}>
        <div role="img" aria-label="PadelPop" class="logo-box" style={tall ? { left: (fw - 678) / 2, top: (fh - 127) / 2 - 60 } : { left: 83, top: 120 }}>
          <img class="tile" src={img('padelpop-icon-noball.png')} alt="" style={{ left: 0, top: 0, width: 128, height: 127 }} />
          <img class="slam" src={img('padelpop-wordmark.png')} alt="" style={{ left: 134, top: 15, width: 544, height: 91 }} />
          <span class="ring" aria-hidden="true" />
          <div class="bx" aria-hidden="true"><div class="by"><img class="bs" src={img('padelpop-ball.png')} alt="" /></div></div>
        </div>
        <div class="tap-row" style={{ bottom: tall ? 260 : 30 }}>
          <span class="tap it" style={tall ? { fontSize: 34, padding: '20px 52px' } : undefined}>TAP TO START</span>
        </div>
      </Frame>
      <div aria-hidden="true" class="flash" />
      {!skipped && (
        <div class="studio">
          {/* Same small card on every screen, like the Android app: one line of text, dogs at their own size. */}
          <Frame w={844} h={390}>
            <canvas ref={canvas} width={W * R} height={H * R} role="img" aria-label="Los Dos Patatas Studios presents"
              style={{ position: 'absolute', left: 0, top: 0, width: 844, height: 390, imageRendering: 'pixelated' }} />
          </Frame>
        </div>
      )}
    </div>
  )
}
