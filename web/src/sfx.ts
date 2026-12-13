// Sound effects, made live with Web Audio (nothing to download) except the logo's smash and crowd, which is one
// small file rendered once from original sounds. They all go through the music output, so the sound button mutes them.
import { music, VS_CLASH, VS_CUT } from './music'

let noiseBuf: AudioBuffer | null = null
function noise(c: AudioContext) {
  if (!noiseBuf) {
    noiseBuf = c.createBuffer(1, c.sampleRate, c.sampleRate)
    const d = noiseBuf.getChannelData(0)
    for (let i = 0; i < d.length; i++) d[i] = Math.random() * 2 - 1
  }
  return noiseBuf
}

/** Runs [f] with the context and output only when sound can play. */
function play(f: (c: AudioContext, out: AudioNode, t: number) => void) {
  if (music.muted) return
  const c = music.ctx()
  if (c.state !== 'running') return
  f(c, music.out(), c.currentTime + 0.005)
}

function env(c: AudioContext, to: AudioNode, t: number, peak: number, attack: number, decay: number, pan = 0) {
  const g = c.createGain()
  g.gain.setValueAtTime(0.0001, t)
  g.gain.linearRampToValueAtTime(peak, t + attack)
  g.gain.exponentialRampToValueAtTime(0.0001, t + attack + decay)
  if (pan) { const p = c.createStereoPanner(); p.pan.value = pan; g.connect(p); p.connect(to) } else g.connect(to)
  return g
}
function tone(c: AudioContext, to: AudioNode, type: OscillatorType, f: number, t: number, dur: number, f2?: number) {
  const o = c.createOscillator()
  o.type = type; o.frequency.setValueAtTime(f, t)
  if (f2) o.frequency.exponentialRampToValueAtTime(f2, t + dur)
  o.connect(to); o.start(t); o.stop(t + dur + 0.05)
}
function hiss(c: AudioContext, to: AudioNode, t: number, dur: number, type: BiquadFilterType, f: number, q = 0.8, f2?: number) {
  const s = c.createBufferSource(), b = c.createBiquadFilter()
  s.buffer = noise(c); s.loop = true
  b.type = type; b.frequency.setValueAtTime(f, t); b.Q.value = q
  if (f2) b.frequency.exponentialRampToValueAtTime(f2, t + dur)
  s.connect(b); b.connect(to); s.start(t, Math.random() * 0.5); s.stop(t + dur + 0.05)
}

// ---------- One-off sounds ----------

/** A button press: a short, soft pop. */
function click() {
  play((c, out, t) => {
    tone(c, env(c, out, t, 0.32, 0.002, 0.06), 'sine', 880, t, 0.07, 420)
    hiss(c, env(c, out, t, 0.12, 0.001, 0.02), t, 0.03, 'highpass', 3500)
  })
}
/** A short shoe squeak and ball tap for changing a focused choice. */
function move() {
  play((c, out, t) => {
    hiss(c, env(c, out, t, 0.13, 0.003, 0.055), t, 0.06, 'bandpass', 2600, 3.2, 1300)
    tone(c, env(c, out, t + 0.014, 0.17, 0.002, 0.065), 'sine', 530, t + 0.014, 0.07, 270)
  })
}

/** Avatar emotes get a lighter two-note response; starting a match gets a wider accent. */
function select(confirm = false) {
  play((c, out, t) => {
    const notes = confirm ? [392, 523.25, 784] : [659.25, 987.77]
    notes.forEach((f, index) => {
      const start = t + index * (confirm ? 0.049 : 0.028)
      const pan = confirm ? (index - 1) * 0.35 : (index - 0.5) * 0.35
      tone(c, env(c, out, start, 0.17, 0.003, 0.15, pan), 'sine', f, start, 0.16)
      tone(c, env(c, out, start, 0.035, 0.001, 0.045, pan), 'triangle', f * 3, start, 0.05)
    })
    hiss(c, env(c, out, t, 0.075, 0.001, 0.028), t, 0.03, 'highpass', 3900)
  })
}

/** Racket contact, with a bright attack, a low body and short resonance. */
function point(pan: number) {
  play((c, out, t) => {
    hiss(c, env(c, out, t, 0.25, 0.001, 0.035, pan), t, 0.045, 'bandpass', 2400, 1.2, 950)
    tone(c, env(c, out, t, 0.29, 0.001, 0.075, pan), 'sine', 220, t, 0.08, 92)
    tone(c, env(c, out, t + 0.009, 0.06, 0.002, 0.12, pan), 'triangle', 760, t + 0.009, 0.13, 590)
  })
}

/** A score number rolls: a slot-machine click, higher going up. */
function tick(dir: number) {
  play((c, out, t) => {
    const f = dir > 0 ? 1320 : 760
    tone(c, env(c, out, t, 0.3, 0.001, 0.05), 'triangle', f, t, 0.06, dir > 0 ? f * 1.25 : f * 0.8)
    hiss(c, env(c, out, t, 0.18, 0.001, 0.012), t, 0.02, 'bandpass', 4200, 2)
  })
}
/** A change that the rules do not allow. */
function nope() {
  play((c, out, t) => {
    tone(c, env(c, out, t, 0.18, 0.004, 0.12), 'square', 150, t, 0.14, 110)
    tone(c, env(c, out, t + 0.12, 0.16, 0.004, 0.14), 'square', 120, t + 0.12, 0.16, 90)
  })
}

// ---------- The logo: a smash, the ball bouncing onto the P, then the crowd ----------

let logoBuf: AudioBuffer | null = null
let logoLoading: Promise<void> | null = null
/** Seconds into the logo file where the smash lands. */
export const LOGO_HIT = 0.2
function loadLogo() {
  if (!logoLoading) {
    logoLoading = fetch(`${import.meta.env.BASE_URL}sfx/logo.m4a`).then(r => r.arrayBuffer())
      .then(b => music.ctx().decodeAudioData(b)).then(b => { logoBuf = b }).catch(() => { logoLoading = null })
  }
  return logoLoading
}
let logoSrc: { s: AudioBufferSourceNode; g: GainNode } | null = null
/** Bumped by stopLogo, so a sound still loading never starts after it was cancelled. */
let logoGen = 0
/**
 * Plays the logo sound so that the smash lands [inSec] from now: the smash, the ball bouncing onto the P,
 * then the crowd once the ball has landed. If the file arrives more than a second late it stays silent, so the
 * chant can never turn up on a later screen.
 */
function logo(inSec: number) {
  const gen = ++logoGen
  const due = performance.now() / 1000 + inSec
  void loadLogo().then(() => play((c, out) => {
    if (!logoBuf || gen !== logoGen) return
    const late = performance.now() / 1000 - due
    if (late > 1) return
    const s = c.createBufferSource(), g = c.createGain()
    g.gain.value = 1.1
    s.buffer = logoBuf; s.connect(g); g.connect(out)
    if (late <= -LOGO_HIT) s.start(c.currentTime - late - LOGO_HIT)
    else s.start(c.currentTime, late + LOGO_HIT)
    logoSrc = { s, g }
  }))
}
/** Stops the logo sound, with a short fade when [fade] is given, and cancels one still loading. */
function stopLogo(fade = 0) {
  logoGen++
  const p = logoSrc; logoSrc = null
  if (!p) return
  try {
    const t = p.g.context.currentTime
    p.g.gain.cancelScheduledValues(t); p.g.gain.setValueAtTime(p.g.gain.value, t); p.g.gain.linearRampToValueAtTime(0, t + fade + 0.02)
    p.s.stop(t + fade + 0.05)
  } catch { /* already stopped */ }
}

// ---------- The VS screen: one sound for each move of the animation (see pop.css .vs) ----------

let vsNodes: GainNode | null = null
function vs() {
  play((c, out, t0) => {
    const bus = c.createGain(); bus.connect(out); vsNodes = bus
    const at = (s: number) => t0 + s
    // The two slabs fly in from the sides and clash.
    for (const pan of [-0.8, 0.8]) hiss(c, env(c, bus, at(0.15), 0.3, 0.45, 0.12, pan), at(0.15), 0.6, 'bandpass', 400, 1.5, 3500)
    hiss(c, env(c, bus, at(VS_CLASH), 0.5, 0.002, 0.35), at(VS_CLASH), 0.4, 'lowpass', 2500)
    tone(c, env(c, bus, at(VS_CLASH), 0.6, 0.002, 0.5), 'sine', 140, at(VS_CLASH), 0.6, 40)
    // Sparks.
    for (let i = 0; i < 6; i++) tone(c, env(c, bus, at(VS_CLASH + 0.04 + i * 0.03), 0.06, 0.001, 0.08, (i % 2 ? 1 : -1) * 0.6), 'square', 2400 + i * 350, at(VS_CLASH + 0.04 + i * 0.03), 0.08, 5200)
    // VS stamps down: a metal slam.
    const st = at(0.95)
    tone(c, env(c, bus, st, 0.45, 0.002, 0.3), 'sine', 95, st, 0.35, 45)
    for (const f of [523, 811, 1187, 1690]) tone(c, env(c, bus, st, 0.07, 0.001, 0.5), 'triangle', f, st, 0.55)
    hiss(c, env(c, bus, st, 0.25, 0.001, 0.08), st, 0.1, 'highpass', 2500)
    // The teams pop up from below, then bounce.
    ;([[1.15, -0.6], [1.3, 0.6]] as [number, number][]).forEach(([s, pan]) => {
      tone(c, env(c, bus, at(s), 0.3, 0.004, 0.16, pan), 'sine', 220, at(s), 0.18, 660)
      tone(c, env(c, bus, at(s + 0.28), 0.18, 0.002, 0.08, pan), 'sine', 520, at(s + 0.28), 0.1, 300)
    })
    // The title line rises in.
    for (let i = 0; i < 4; i++) tone(c, env(c, bus, at(1.55 + i * 0.05), 0.05, 0.002, 0.12), 'triangle', 1568 * Math.pow(1.26, i), at(1.55 + i * 0.05), 0.14)
    // The camera pulls out, then cuts to the close-up with a bass drop.
    hiss(c, env(c, bus, at(2.3), 0.3, 0.22, 0.06), at(2.3), 0.3, 'bandpass', 3000, 1.2, 600)
    tone(c, env(c, bus, at(VS_CUT), 0.55, 0.004, 0.7), 'sine', 90, at(VS_CUT), 0.8, 32)
    hiss(c, env(c, bus, at(VS_CUT), 0.22, 0.002, 0.25), at(VS_CUT), 0.3, 'lowpass', 1200)
    // Each player swoops in for the close-up: leads first, partners after.
    ;([[VS_CUT, -0.7], [VS_CUT + 0.02, 0.7], [2.7, -0.4], [2.72, 0.4]] as [number, number][]).forEach(([s, pan]) =>
      hiss(c, env(c, bus, at(s), 0.22, 0.12, 0.22, pan), at(s), 0.4, 'bandpass', 2400, 1.4, 500))
    // The match format stamps in, the names rise, and TAP TO PLAY chimes.
    tone(c, env(c, bus, at(3.0), 0.35, 0.002, 0.25), 'sine', 110, at(3.0), 0.3, 55)
    hiss(c, env(c, bus, at(3.0), 0.16, 0.001, 0.07), at(3.0), 0.1, 'highpass', 3000)
    ;([[3.2, -0.5], [3.26, 0.5]] as [number, number][]).forEach(([s, pan]) => tone(c, env(c, bus, at(s), 0.08, 0.004, 0.12, pan), 'triangle', 988, at(s), 0.14, 1480))
    for (const [f, d] of [[1319, 0], [1760, 0.08], [2637, 0.16]]) tone(c, env(c, bus, at(3.6 + d), 0.07, 0.002, 0.3), 'sine', f, at(3.6 + d), 0.32)
  })
}
function stopVs() {
  const b = vsNodes; vsNodes = null
  if (!b) return
  const c = music.ctx(), t = c.currentTime
  b.gain.setValueAtTime(b.gain.value, t); b.gain.linearRampToValueAtTime(0, t + 0.15)
  window.setTimeout(() => b.disconnect(), 250)
}

export const sfx = { click, tick, nope, point, logo, loadLogo, stopLogo, vs, stopVs }

/** Every button press makes a click, except on the scoreboard's scoring areas, which have their own sounds. */
export function buttonClicks() {
  const on = (e: MouseEvent) => {
    const el = (e.target as Element | null)?.closest?.('button, [role=button], a, .chip, .seg > *')
    if (!el || el.closest('[data-team], [data-num], .intro, .vs, .press-start')) return
    music.unlock()
    switch (el.getAttribute('data-sfx')) {
      case 'move': move(); break
      case 'select': select(); break
      case 'confirm': select(true); break
      default: click()
    }
  }
  document.addEventListener('click', on)
  return () => document.removeEventListener('click', on)
}
