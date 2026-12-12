// Music: one original battle track for the VS screen, played live with Web Audio (nothing to download). The menus
// and the scoreboard are quiet: no music while the microphone listens, and it ducks under the umpire.
// The VS track follows the VS animation: a riser into the slabs' clash (0.7 s), then an orchestral battle loop from
// the close-up cut (2.55 s) until the match starts.

export type Cue = 'vs' | null

// ---------- Notes ----------

const NOTE: Record<string, number> = { C: 0, D: 2, E: 4, F: 5, G: 7, A: 9, B: 11 }
const midi = (n: string) => {
  const m = /^([A-G])([#b]?)(\d)$/.exec(n)
  if (!m) throw new Error('note ' + n)
  return 12 * (+m[3] + 1) + NOTE[m[1]] + (m[2] === '#' ? 1 : m[2] === 'b' ? -1 : 0)
}
const hz = (m: number) => 440 * Math.pow(2, (m - 69) / 12)
const chord = (s: string) => s.split(' ').map(n => hz(midi(n)))

/** "D5 - - A4 . ." : one token per 16th step; "-" holds the note before, "." is a rest. Gives [step, hz, steps]. */
function line(s: string): [number, number, number][] {
  const tok = s.trim().split(/\s+/)
  const out: [number, number, number][] = []
  tok.forEach((t, i) => {
    if (t === '-' || t === '.') return
    let len = 1
    while (tok[i + len] === '-') len++
    out.push([i, hz(midi(t)), len])
  })
  return out
}

// ---------- Instruments ----------

class Kit {
  private noiseBuf: AudioBuffer
  delay: GainNode
  grit: GainNode
  constructor(readonly c: AudioContext, readonly out: AudioNode) {
    const n = c.sampleRate
    this.noiseBuf = c.createBuffer(1, n, n)
    const d = this.noiseBuf.getChannelData(0)
    for (let i = 0; i < n; i++) d[i] = Math.random() * 2 - 1
    // A dotted-eighth echo for plucks.
    this.delay = c.createGain()
    const dl = c.createDelay(1), fb = c.createGain(), wet = c.createGain(), lp = c.createBiquadFilter()
    dl.delayTime.value = 0.32; fb.gain.value = 0.38; wet.gain.value = 0.5; lp.type = 'lowpass'; lp.frequency.value = 3000
    this.delay.connect(out); this.delay.connect(dl); dl.connect(lp); lp.connect(fb); fb.connect(dl); lp.connect(wet); wet.connect(out)
    // Soft clipping for the 2010s bass and stabs.
    this.grit = c.createGain()
    const ws = c.createWaveShaper(), curve = new Float32Array(1024)
    for (let i = 0; i < 1024; i++) { const x = i / 512 - 1; curve[i] = Math.tanh(x * 3.2) / Math.tanh(3.2) }
    ws.curve = curve
    const post = c.createGain(); post.gain.value = 0.7
    this.grit.connect(ws); ws.connect(post); post.connect(out)
  }

  private gain(t: number, peak: number, attack: number, hold: number, release: number, to: AudioNode = this.out) {
    const g = this.c.createGain()
    g.gain.setValueAtTime(0.0001, t)
    g.gain.linearRampToValueAtTime(peak, t + attack)
    g.gain.setValueAtTime(peak, t + attack + hold)
    g.gain.exponentialRampToValueAtTime(0.0001, t + attack + hold + release)
    g.connect(to)
    return g
  }
  private osc(type: OscillatorType, f: number, t: number, end: number, to: AudioNode, detune = 0) {
    const o = this.c.createOscillator()
    o.type = type; o.frequency.setValueAtTime(f, t); o.detune.value = detune
    o.connect(to); o.start(t); o.stop(end + 0.05)
    return o
  }
  private noise(t: number, dur: number, to: AudioNode) {
    const s = this.c.createBufferSource()
    s.buffer = this.noiseBuf; s.loop = true
    s.connect(to); s.start(t, Math.random() * 0.5); s.stop(t + dur + 0.05)
    return s
  }
  private filter(type: BiquadFilterType, f: number, q: number, to: AudioNode) {
    const b = this.c.createBiquadFilter()
    b.type = type; b.frequency.value = f; b.Q.value = q; b.connect(to)
    return b
  }

  kick(t: number, vol = 0.9, long = false) {
    const g = this.gain(t, vol, 0.002, 0.02, long ? 0.7 : 0.28)
    const o = this.osc('sine', 160, t, t + (long ? 0.8 : 0.35), g)
    o.frequency.exponentialRampToValueAtTime(long ? 32 : 45, t + (long ? 0.5 : 0.18))
    const click = this.gain(t, vol * 0.25, 0.001, 0, 0.02)
    this.noise(t, 0.03, this.filter('highpass', 2500, 0.7, click))
  }
  snare(t: number, vol = 0.5) {
    this.noise(t, 0.2, this.filter('bandpass', 1900, 0.8, this.gain(t, vol, 0.001, 0.01, 0.17)))
    this.osc('triangle', 190, t, t + 0.12, this.gain(t, vol * 0.6, 0.001, 0, 0.09))
  }
  clap(t: number, vol = 0.5) {
    for (const d of [0, 0.012, 0.024]) this.noise(t + d, 0.15, this.filter('bandpass', 1300, 1.2, this.gain(t + d, vol, 0.001, 0.005, d === 0.024 ? 0.18 : 0.03)))
  }
  hat(t: number, vol = 0.18, open = false) {
    this.noise(t, 0.4, this.filter('highpass', 7500, 0.6, this.gain(t, vol, 0.001, 0, open ? 0.3 : 0.045)))
  }
  crash(t: number, vol = 0.3) {
    this.noise(t, 1.8, this.filter('highpass', 4500, 0.4, this.gain(t, vol, 0.002, 0.05, 1.6)))
  }
  bass(f: number, t: number, dur: number, vol = 0.35, cutoff = 700) {
    const g = this.gain(t, vol, 0.005, dur * 0.6, dur * 0.5)
    const lp = this.filter('lowpass', cutoff, 4, g)
    lp.frequency.setValueAtTime(cutoff * 2.4, t); lp.frequency.exponentialRampToValueAtTime(cutoff, t + 0.12)
    this.osc('sawtooth', f, t, t + dur, lp); this.osc('square', f / 2, t, t + dur, lp)
  }
  lead(f: number, t: number, dur: number, vol = 0.1) {
    const g = this.gain(t, vol, 0.01, Math.max(0, dur - 0.06), 0.12)
    const lp = this.filter('lowpass', 3400, 1, g)
    const a = this.osc('square', f, t, t + dur + 0.1, lp), b = this.osc('sawtooth', f, t, t + dur + 0.1, lp, 8)
    if (dur > 0.35) {
      // A little vibrato on long notes.
      const lfo = this.c.createOscillator(), d = this.c.createGain()
      lfo.frequency.value = 5.5; d.gain.setValueAtTime(0, t); d.gain.linearRampToValueAtTime(f * 0.012, t + dur)
      lfo.connect(d); d.connect(a.frequency); d.connect(b.frequency); lfo.start(t); lfo.stop(t + dur + 0.15)
    }
  }
  /** A brass section hit: detuned saws with the filter opening fast. */
  stab(freqs: number[], t: number, dur: number, vol = 0.12, to?: AudioNode) {
    const g = this.gain(t, vol, 0.008, dur * 0.5, dur * 0.6 + 0.1, to ?? this.out)
    const lp = this.filter('lowpass', 500, 2, g)
    lp.frequency.setValueAtTime(500, t); lp.frequency.exponentialRampToValueAtTime(4200, t + 0.04); lp.frequency.exponentialRampToValueAtTime(1300, t + 0.4)
    for (const f of freqs) for (const det of [-9, 9]) this.osc('sawtooth', f, t, t + dur + 0.2, lp, det)
  }
  pad(freqs: number[], t: number, dur: number, vol = 0.05, dark = 1600) {
    const g = this.gain(t, vol, dur * 0.25, dur * 0.5, dur * 0.35)
    const lp = this.filter('lowpass', dark, 0.5, g)
    for (const f of freqs) for (const det of [-12, 0, 12]) this.osc('sawtooth', f, t, t + dur, lp, det)
  }
  pluck(f: number, t: number, vol = 0.1) {
    const g = this.gain(t, vol, 0.002, 0.01, 0.28, this.delay)
    const lp = this.filter('lowpass', 4000, 3, g)
    lp.frequency.setValueAtTime(4000, t); lp.frequency.exponentialRampToValueAtTime(600, t + 0.25)
    this.osc('sawtooth', f, t, t + 0.35, lp); this.osc('square', f * 2, t, t + 0.35, lp, 4)
  }
  arp(f: number, t: number, dur: number, vol = 0.06) {
    this.osc('square', f, t, t + dur, this.filter('lowpass', 2600, 0.5, this.gain(t, vol, 0.002, dur * 0.4, dur * 0.5)))
  }
  /** The 2010s bass: a saw through a filter that opens and closes [rate] times a second, with a clean sub under it. */
  wobble(f: number, t: number, dur: number, rate: number, vol = 0.3) {
    const g = this.gain(t, vol, 0.005, dur - 0.04, 0.05, this.grit)
    const lp = this.filter('lowpass', 300, 9, g)
    const lfo = this.c.createOscillator(), depth = this.c.createGain()
    lfo.type = 'sine'; lfo.frequency.value = rate; depth.gain.value = 1100
    lfo.connect(depth); depth.connect(lp.frequency); lfo.start(t); lfo.stop(t + dur + 0.1)
    lp.frequency.setValueAtTime(700, t)
    this.osc('sawtooth', f, t, t + dur, lp, -7); this.osc('sawtooth', f, t, t + dur, lp, 7)
    this.osc('sine', f / 2, t, t + dur, this.gain(t, vol * 1.3, 0.005, dur - 0.04, 0.05))
  }
  riser(t: number, dur: number, vol = 0.2) {
    const g = this.gain(t, vol, dur * 0.9, 0, dur * 0.1 + 0.05)
    const bp = this.filter('bandpass', 400, 2, g)
    bp.frequency.setValueAtTime(400, t); bp.frequency.exponentialRampToValueAtTime(9000, t + dur)
    this.noise(t, dur, bp)
    const o = this.osc('sawtooth', 110, t, t + dur, this.filter('lowpass', 2500, 1, this.gain(t, vol * 0.3, dur * 0.9, 0, 0.05)))
    o.frequency.exponentialRampToValueAtTime(880, t + dur)
  }
  impact(t: number, vol = 0.8) {
    vol *= 0.75
    this.kick(t, vol, true)
    this.noise(t, 1.2, this.filter('lowpass', 1200, 0.5, this.gain(t, vol * 0.4, 0.002, 0.05, 1)))
    const o = this.osc('sine', 90, t, t + 1.6, this.gain(t, vol * 0.7, 0.005, 0.2, 1.3))
    o.frequency.exponentialRampToValueAtTime(28, t + 1.4)
  }
  blip(t: number, notes: string[], step = 0.07, vol = 0.12) {
    notes.forEach((n, i) => this.osc('square', hz(midi(n)), t + i * step, t + i * step + step * 1.6, this.gain(t + i * step, vol, 0.002, step * 0.8, step * 0.8)))
  }
  /** A taiko-like drum: a deep pitch drop with a skin slap. */
  taiko(t: number, vol = 0.8, pan = 0) {
    const p = this.c.createStereoPanner(); p.pan.value = pan; p.connect(this.out)
    const g = this.gain(t, vol, 0.002, 0.03, 0.55, p)
    const o = this.osc('sine', 120, t, t + 0.7, g); o.frequency.exponentialRampToValueAtTime(48, t + 0.25)
    this.noise(t, 0.08, this.filter('bandpass', 700, 1.2, this.gain(t, vol * 0.35, 0.001, 0, 0.07, p)))
  }
  /** Staccato strings: three detuned saws, short, with a bright attack. */
  strings(f: number, t: number, dur: number, vol = 0.05, pan = 0) {
    const p = this.c.createStereoPanner(); p.pan.value = pan; p.connect(this.out)
    const g = this.gain(t, vol, 0.006, dur * 0.4, dur * 0.5, p)
    const lp = this.filter('lowpass', 2600, 1.5, g)
    lp.frequency.setValueAtTime(4200, t); lp.frequency.exponentialRampToValueAtTime(1500, t + dur)
    for (const det of [-10, 0, 10]) this.osc('sawtooth', f, t, t + dur + 0.1, lp, det)
  }
  /** An "aah" choir: saws through two vowel formants, slow attack. */
  choir(freqs: number[], t: number, dur: number, vol = 0.04) {
    const g = this.gain(t, vol, dur * 0.3, dur * 0.45, dur * 0.3)
    const f1 = this.filter('bandpass', 760, 5, g), f2 = this.filter('bandpass', 1220, 6, g)
    for (const f of freqs) for (const det of [-14, -4, 6, 15]) { this.osc('sawtooth', f, t, t + dur, f1, det); this.osc('sawtooth', f, t, t + dur, f2, det + 3) }
  }
  /** A reverse cymbal swell into a hit. */
  swell(t: number, dur: number, vol = 0.25) {
    const g = this.gain(t, vol, dur * 0.95, 0, 0.04)
    const hp = this.filter('highpass', 3000, 0.5, g)
    hp.frequency.setValueAtTime(1500, t); hp.frequency.exponentialRampToValueAtTime(7000, t + dur)
    this.noise(t, dur, hp)
  }
}

// ---------- The VS battle track ----------

const BPM = 150
const ST = 60 / BPM / 4, BAR = ST * 16
/** Seconds from the start of the VS screen: the slabs clash, and the camera cuts to the close-up. */
export const VS_CLASH = 0.7, VS_CUT = 2.55
const B_CHORDS = ['D3 F3 A3', 'Bb2 D3 F3', 'C3 E3 G3', 'A2 C#3 E3'].map(chord)
const B_ROOTS = ['D2', 'Bb1', 'C2', 'A1'].map(n => hz(midi(n)))
const B_HORN = [
  'D4 - - - A4 - - - F4 - E4 - D4 - - -',
  'Bb4 - - - A4 - - - G4 - F4 - G4 - - -',
  'C5 - - - G4 - - - E5 - D5 - C5 - - -',
  'C#5 - - - - - - - E5 - - - A4 - - -',
].map(line)

/** The intro under the slabs and the VS stamp, until the close-up cut. */
function battleIntro(k: Kit, t: number) {
  k.swell(t, VS_CLASH, 0.22)
  k.riser(t, VS_CLASH, 0.14)
  for (let i = 0; i < 7; i++) k.snare(t + i * 0.1, 0.06 + i * 0.05)
  const hit = t + VS_CLASH
  k.impact(hit, 0.95); k.crash(hit, 0.38); k.taiko(hit, 0.9)
  k.stab(chord('D3 A3 D4 F4'), hit, 0.9, 0.13)
  k.choir(chord('D4 F4 A4'), hit, 1.6, 0.05)
  // Pulse under the players popping up, then a build to the cut.
  for (let i = 0; i < 12; i++) k.taiko(hit + 0.2 + i * 0.137, 0.3 + i * 0.03, i % 2 ? 0.3 : -0.3)
  k.swell(t + VS_CUT - 0.5, 0.5, 0.2)
}

/** One bar of the loop: taikos, staccato strings, brass, choir and a horn line every other phrase. */
function battleBar(k: Kit, bar: number, t: number) {
  const c = bar % 4, at = (s: number) => t + s * ST
  if (bar % 8 === 0) { k.crash(t, 0.26); k.impact(t, 0.55) }
  for (const s of [0, 3, 6, 10, 12]) k.taiko(at(s), s === 0 ? 0.85 : 0.55, s % 2 ? 0.35 : -0.35)
  for (const s of [0, 8]) k.kick(at(s), 0.7)
  for (const s of [4, 12]) { k.snare(at(s), 0.42); k.clap(at(s), 0.18) }
  if (bar % 4 === 3) for (const s of [13, 14, 15]) k.snare(at(s), 0.28)
  for (let s = 0; s < 16; s += 2) k.hat(at(s), s % 4 ? 0.06 : 0.1)
  const r = B_ROOTS[c], tones = [r * 2, r * 3, r * 4, r * 3]
  for (let s = 0; s < 16; s++) k.strings(tones[s % 4] * (s >= 8 && bar % 2 ? 1.5 : 1), at(s), ST * 0.8, 0.032, s % 2 ? 0.4 : -0.4)
  for (let s = 0; s < 16; s += 2) k.bass(r, at(s), ST * 1.8, 0.26, 600)
  k.stab(B_CHORDS[c].map(f => f * 2), at(0), ST * 3, 0.085)
  k.stab(B_CHORDS[c].map(f => f * 2), at(6), ST * 2, 0.07)
  k.stab(B_CHORDS[c].map(f => f * 2), at(10), ST * 2, 0.07)
  k.choir(B_CHORDS[c].map(f => f * 2), t, BAR, 0.03)
  if (Math.floor(bar / 4) % 2 === 1) for (const [s, f, len] of B_HORN[c]) k.lead(f, at(s), ST * len * 0.95, 0.06)
}

// ---------- The player ----------

/** A brick-wall limiter so drums and drops never clip. */
function limiter(c: BaseAudioContext) {
  const l = c.createDynamicsCompressor()
  l.threshold.value = -4; l.knee.value = 0; l.ratio.value = 20; l.attack.value = 0.001; l.release.value = 0.1
  return l
}
/** A generated hall: a stereo noise tail, for the big sound. */
function hall(c: BaseAudioContext, dur = 2.4, decay = 0.6) {
  const n = Math.floor(c.sampleRate * dur), b = c.createBuffer(2, n, c.sampleRate)
  for (let ch = 0; ch < 2; ch++) { const d = b.getChannelData(ch); for (let i = 0; i < n; i++) d[i] = (Math.random() * 2 - 1) * Math.exp(-i / c.sampleRate / decay) }
  const cv = c.createConvolver(); cv.buffer = b
  return cv
}
/** A dry and a reverb path into [to]; returns the input. */
function withHall(c: BaseAudioContext, to: AudioNode, wet = 0.22) {
  const inp = c.createGain(), w = c.createGain(), rv = hall(c)
  w.gain.value = wet
  inp.connect(to); inp.connect(rv); rv.connect(w); w.connect(to)
  return inp
}

type Playing = { gain: GainNode; stop: () => void }

class Music {
  private c: AudioContext | null = null
  private master: GainNode | null = null
  private duckGain: GainNode | null = null
  private now: Playing | null = null
  private wanted: Cue = null
  private hidden = false
  muted = false
  volume = 0.6

  constructor() {
    try {
      const saved = JSON.parse(localStorage.getItem('pp.music') ?? '{}')
      if (typeof saved.volume === 'number') this.volume = saved.volume
      this.muted = !!saved.muted
    } catch { /* first run */ }
    document.addEventListener('visibilitychange', () => {
      this.hidden = document.visibilityState === 'hidden'
      if (this.hidden) void this.c?.suspend().catch(() => {})
      else if (this.c) void this.c.resume().catch(() => {})
    })
  }

  /** The audio context, made on first use. Sound only starts after a tap (see unlock). */
  ctx(): AudioContext {
    if (!this.c) {
      this.c = new AudioContext({ latencyHint: 'interactive' })
      const comp = this.c.createDynamicsCompressor()
      comp.threshold.value = -10; comp.ratio.value = 4
      this.duckGain = this.c.createGain()
      this.master = this.c.createGain()
      this.master.gain.value = this.muted ? 0 : this.volume * 0.7
      const lim = limiter(this.c)
      this.master.connect(this.duckGain).connect(comp).connect(lim).connect(this.c.destination)
    }
    return this.c
  }
  /** True when the browser still needs a tap before any sound can play. */
  locked() { return this.ctx().state !== 'running' }
  /** Call from inside a tap. */
  unlock() {
    const c = this.ctx()
    if (c.state === 'suspended' && !this.hidden) void c.resume().catch(() => {})
  }
  /** Where one-off sounds go, so they follow the volume and the mute. */
  out(): AudioNode { this.ctx(); return this.master! }

  private save() { localStorage.setItem('pp.music', JSON.stringify({ volume: this.volume, muted: this.muted })) }
  /** The sound on/off button: music and sound effects. The umpire is not affected. */
  setMuted(m: boolean) { this.muted = m; this.save(); if (this.master) this.master.gain.value = m ? 0 : this.volume * 0.7; if (m) this.halt() }

  /** Quieter while the umpire speaks. */
  duck(on: boolean) {
    if (!this.duckGain || !this.c) return
    const g = this.duckGain.gain, t = this.c.currentTime
    g.cancelScheduledValues(t); g.setValueAtTime(g.value, t); g.linearRampToValueAtTime(on ? 0.18 : 1, t + (on ? 0.08 : 0.6))
  }

  /** Which music the current screen wants: the battle track starts from the top each time VS opens. */
  cue(c: Cue) {
    if (c === this.wanted && this.now) return
    this.wanted = c
    this.halt()
    if (this.muted || !c || this.locked()) return
    this.start()
  }

  /** A short start blip for the studio gate. */
  blip() { const c = this.ctx(); new Kit(c, this.out()).blip(c.currentTime + 0.02, ['E6', 'B6', 'E7'], 0.06, 0.08) }

  halt() {
    const p = this.now
    this.now = null
    if (!p || !this.c) return
    const t = this.c.currentTime
    p.gain.gain.cancelScheduledValues(t); p.gain.gain.setValueAtTime(p.gain.gain.value, t); p.gain.gain.linearRampToValueAtTime(0, t + 0.45)
    window.setTimeout(p.stop, 500)
  }

  private start() {
    const c = this.ctx()
    const gain = c.createGain()
    gain.connect(this.master!)
    const kit = new Kit(c, withHall(c, gain))
    const t0 = c.currentTime + 0.05
    battleIntro(kit, t0)
    let bar = 0, next = t0 + VS_CUT, alive = true
    const tick = () => {
      if (!alive) return
      while (next < c.currentTime + 0.4) { battleBar(kit, bar, next); bar++; next += BAR }
    }
    const timer = window.setInterval(tick, 80)
    this.now = { gain, stop: () => { alive = false; clearInterval(timer); gain.disconnect() } }
  }
}

export const music = new Music()
// For automated checks of the running app.
;(window as any).__music = music
;(window as any).__renderBattle = (bars: number) => renderBattle(bars)

/** Renders the VS track (intro and [bars] of the loop) to a buffer without playing it, for checks. */
export async function renderBattle(bars = 8): Promise<AudioBuffer> {
  const c = new OfflineAudioContext(2, Math.ceil((VS_CUT + bars * BAR + 2.5) * 44100), 44100)
  const comp = c.createDynamicsCompressor(); comp.threshold.value = -10; comp.ratio.value = 4
  const g = c.createGain(); g.gain.value = 0.6 * 0.7
  g.connect(comp).connect(limiter(c)).connect(c.destination)
  const kit = new Kit(c as unknown as AudioContext, withHall(c, g))
  battleIntro(kit, 0.05)
  for (let b = 0; b < bars; b++) battleBar(kit, b, 0.05 + VS_CUT + b * BAR)
  return c.startRendering()
}
