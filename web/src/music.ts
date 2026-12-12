// Menu music: two original soundtracks played live with Web Audio (nothing to download), or the person's own
// files from this phone.
//   90s   : arcade fighter. A heroic title loop (home and menus), a bouncy player-select loop (players and rules),
//           and a versus fanfare.
//   2010s : dark and heavy. One loop from the home screen until the teams are set, and a versus drop.
// Music never plays on the scoreboard or while the microphone is listening, and it ducks under the umpire.

import { files } from './idb'

export type MusicTheme = '90s' | '2010s' | 'off'
/** The parts of the app that have their own music. Each can play a song the person picks instead of the built-in one. */
export type Section = 'intro' | 'title' | 'select' | 'vs'
export const SECTIONS: Section[] = ['intro', 'title', 'select', 'vs']
export type Cue = Section | null
type Slot = 'title' | 'select' | 'vs' | 'lobby'
const ownKey = (sec: Section) => `music/own/${sec}`
/** Which built-in track plays in a part. */
const builtIn = (theme: '90s' | '2010s', sec: Section): Slot =>
  sec === 'vs' ? 'vs' : theme === '2010s' ? 'lobby' : sec === 'select' ? 'select' : 'title'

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
}

// ---------- The tracks ----------

type Track = { bpm: number; bars: number; loop: boolean; play: (k: Kit, bar: number, t: number, st: number) => void }
const at = (t: number, st: number, s: number) => t + s * st

const T90_CHORDS = ['D4 F4 A4', 'D4 F4 Bb4', 'E4 G4 C5', 'E4 A4 C#5'].map(chord)
const T90_ROOTS = ['D2', 'Bb1', 'C2', 'A1'].map(n => hz(midi(n)))
const T90_LEAD = [
  'D5 - - A4 - - D5 - F5 - E5 - D5 - C5 -',
  'D5 - - - - - Bb4 - C5 - D5 - F5 - - -',
  'E5 - - C5 - - E5 - G5 - F5 - E5 - D5 -',
  'C#5 - - - A4 - - - E5 - - - A5 - - -',
  'D6 - - A5 - - F5 - D5 - - - F5 - A5 -',
  'Bb5 - - - A5 - G5 - F5 - G5 - A5 - - -',
  'G5 - - E5 - - C5 - E5 - G5 - C6 - - -',
  'A5 - - - - - - - C#6 - - - E6 - - -',
].map(line)

/** 90s title: a driving heroic loop. */
const title90: Track = {
  bpm: 150, bars: 8, loop: true,
  play(k, bar, t, st) {
    const c = bar % 4
    if (bar === 0) k.crash(t, 0.22)
    for (const s of [0, 6, 8, bar % 2 ? 11 : 14]) k.kick(at(t, st, s), 0.8)
    for (const s of [4, 12]) k.snare(at(t, st, s), 0.45)
    if (bar === 7) for (const s of [13, 14, 15]) k.snare(at(t, st, s), 0.3)
    for (let s = 0; s < 16; s += 2) k.hat(at(t, st, s), s % 4 ? 0.12 : 0.07, s === 14)
    for (let s = 0; s < 16; s += 2) k.bass(T90_ROOTS[c] * (s % 4 ? 2 : 1), at(t, st, s), st * 1.8, 0.3)
    k.stab(T90_CHORDS[c], at(t, st, 0), st * 2, 0.07)
    k.stab(T90_CHORDS[c], at(t, st, 6), st * 2, 0.06)
    k.pad(T90_CHORDS[c].map(f => f / 2), t, st * 16, 0.025)
    for (const [s, f, len] of T90_LEAD[bar]) k.lead(f, at(t, st, s), st * len * 0.92, 0.075)
  },
}

const SEL_CHORDS = ['A3 C4 E4', 'F3 A3 C4', 'G3 B3 D4', 'E3 G#3 B3'].map(chord)
const SEL_ROOTS = ['A1', 'F1', 'G1', 'E1'].map(n => hz(midi(n)))
const SEL_HOOK = [
  'E5 . E5 . G5 . E5 . D5 . C5 . D5 - - .',
  'C5 . . . A4 . C5 . D5 - - . E5 - - .',
  'G5 . G5 . A5 . G5 . F5 . E5 . D5 - - .',
  'B4 - - . D5 - - . E5 - - - - - - .',
].map(line)

/** 90s player select: bouncy, syncopated, with an arpeggio. */
const select90: Track = {
  bpm: 132, bars: 8, loop: true,
  play(k, bar, t, st) {
    const c = bar % 4
    for (const s of [0, 7, 10]) k.kick(at(t, st, s), 0.75)
    for (const s of [4, 12]) k.clap(at(t, st, s), 0.4)
    for (let s = 0; s < 16; s++) k.hat(at(t, st, s), s % 2 ? 0.05 : 0.1)
    const bassPat = [0, 3, 6, 8, 11, 14]
    bassPat.forEach((s, i) => k.bass(SEL_ROOTS[c] * (i % 2 ? 2 : 1), at(t, st, s), st * 1.5, 0.3, 900))
    const tones = [...SEL_CHORDS[c], ...SEL_CHORDS[c].map(f => f * 2)]
    const order = [0, 1, 2, 3, 4, 5, 4, 3]
    for (let s = 0; s < 16; s++) k.arp(tones[order[s % 8]] * 2, at(t, st, s), st * 0.9, 0.03)
    if (bar >= 4) for (const [s, f, len] of SEL_HOOK[bar - 4]) k.lead(f, at(t, st, s), st * len * 0.9, 0.07)
    if (bar === 3 || bar === 7) k.stab(SEL_CHORDS[c].map(f => f * 2), at(t, st, 14), st * 2, 0.06)
  },
}

/** 90s versus: a snare roll, then two brass hits and a big major chord. */
const vs90: Track = {
  bpm: 120, bars: 3, loop: false,
  play(k, bar, t, st) {
    if (bar === 0) {
      for (let s = 0; s < 16; s++) k.snare(at(t, st, s), 0.08 + 0.3 * s / 16)
      k.riser(t, st * 16, 0.16)
    } else if (bar === 1) {
      k.impact(t, 0.8); k.crash(t, 0.35)
      k.stab(chord('D4 F4 A4 D5'), t, st * 5, 0.13)
      k.stab(chord('Bb3 D4 F4 Bb4'), at(t, st, 6), st * 2, 0.1)
      k.stab(chord('C4 E4 G4 C5'), at(t, st, 9), st * 2, 0.11)
      k.snare(at(t, st, 12), 0.4); k.snare(at(t, st, 14), 0.5)
    } else {
      k.impact(t, 0.9); k.crash(t, 0.4)
      k.stab(chord('D4 F#4 A4 D5 F#5'), t, st * 12, 0.14)
      k.bass(hz(midi('D2')), t, st * 12, 0.35)
    }
  },
}

const LOBBY_CHORDS = ['E3 G3 B3', 'C3 E3 G3', 'A2 C3 E3', 'B2 D#3 F#3'].map(chord)
const LOBBY_ROOTS = ['E1', 'C1', 'A0', 'B0'].map(n => hz(midi(n)))
const LOBBY_PLUCK = [['E4', 'G4', 'B4', 'E5'], ['C4', 'E4', 'G4', 'C5'], ['A3', 'C4', 'E4', 'A4'], ['B3', 'D#4', 'F#4', 'B4']].map(r => r.map(n => hz(midi(n))))

/** 2010s lobby: a dark build, then a half-time drop with a wobble bass. */
const lobby2010: Track = {
  bpm: 140, bars: 8, loop: true,
  play(k, bar, t, st) {
    const c = bar % 4, drop = bar >= 4
    k.pad(LOBBY_CHORDS[c], t, st * 16, drop ? 0.03 : 0.07, drop ? 1200 : 2200)
    const p = LOBBY_PLUCK[c]
    for (let s = 0; s < 16; s += 2) k.pluck(p[[0, 2, 1, 3, 2, 1, 3, 2][s / 2]], at(t, st, s), drop ? 0.04 : 0.11)
    if (!drop) {
      if (bar >= 2) for (let s = 0; s < 16; s += 2) k.hat(at(t, st, s), 0.06)
      if (bar === 3) { k.riser(t, st * 16, 0.18); for (let s = 8; s < 16; s++) k.snare(at(t, st, s), 0.1 + 0.35 * (s - 8) / 8) }
      if (bar === 0) k.kick(t, 0.6, true)
      return
    }
    if (bar === 4) { k.impact(t, 0.7); k.crash(t, 0.3) }
    for (const s of [0, 3, 10]) k.kick(at(t, st, s), 0.95)
    k.snare(at(t, st, 8), 0.6); k.clap(at(t, st, 8), 0.35)
    if (bar === 7) for (const s of [12, 13, 14, 15]) k.snare(at(t, st, s), 0.3)
    for (let s = 0; s < 16; s += 2) k.hat(at(t, st, s), s % 4 ? 0.1 : 0.05, s === 6)
    const beat = 60 / 140
    const r = LOBBY_ROOTS[c] * 2
    k.wobble(r, at(t, st, 0), st * 6, 2 / beat, 0.22)
    k.wobble(r, at(t, st, 6), st * 2, 4 / beat, 0.22)
    k.wobble(r * (bar % 2 ? 1.5 : 1), at(t, st, 8), st * 8, (bar % 2 ? 3 : 1) / beat, 0.22)
  },
}

/** 2010s versus: a two-bar riser with a speeding snare, then the drop. */
const vs2010: Track = {
  bpm: 140, bars: 3, loop: false,
  play(k, bar, t, st) {
    if (bar === 0) { k.riser(t, st * 32, 0.2); for (let s = 0; s < 16; s += 2) k.snare(at(t, st, s), 0.1 + 0.1 * s / 16) }
    else if (bar === 1) for (let s = 0; s < 16; s++) k.snare(at(t, st, s), 0.2 + 0.3 * s / 16)
    else {
      k.impact(t, 0.95); k.crash(t, 0.4)
      k.stab(chord('E3 B3 E4 G4'), t, st * 6, 0.12, k.grit)
      const beat = 60 / 140
      k.wobble(hz(midi('E1')) * 2, t, st * 8, 1 / beat, 0.25)
      k.pad(chord('E3 G3 B3'), t, st * 16, 0.04, 1200)
    }
  },
}

const TRACKS: Record<Slot, Record<'90s' | '2010s', Track | null>> = {
  title: { '90s': title90, '2010s': lobby2010 },
  select: { '90s': select90, '2010s': lobby2010 },
  lobby: { '90s': null, '2010s': lobby2010 },
  vs: { '90s': vs90, '2010s': vs2010 },
}

// ---------- The player ----------

/** A brick-wall limiter so drums and drops never clip. */
function limiter(c: AudioContext) {
  const l = c.createDynamicsCompressor()
  l.threshold.value = -4; l.knee.value = 0; l.ratio.value = 20; l.attack.value = 0.001; l.release.value = 0.1
  return l
}

type Playing = { key: string; gain: GainNode; stop: () => void }

class Music {
  private c: AudioContext | null = null
  private master: GainNode | null = null
  private duckGain: GainNode | null = null
  private now: Playing | null = null
  private wanted: Cue = null
  private hidden = false
  private token = 0
  /** File names of the person's own songs, by part. */
  private own = new Map<Section, string>()
  /** Called when the own songs change, so settings screens refresh. */
  onChange: () => void = () => {}
  theme: MusicTheme = '90s'
  muted = false
  volume = 0.6

  constructor() {
    try {
      const saved = JSON.parse(localStorage.getItem('pp.music') ?? '{}')
      if (saved.theme) this.theme = saved.theme
      if (typeof saved.volume === 'number') this.volume = saved.volume
      this.muted = !!saved.muted
    } catch { /* first run */ }
    void Promise.all(SECTIONS.map(async sec => {
      const f = await files.get(ownKey(sec))
      if (f) this.own.set(sec, (f as File).name || 'song')
    })).then(() => { this.onChange(); if (!this.now) this.cue(this.wanted, true) })
    document.addEventListener('visibilitychange', () => {
      this.hidden = document.visibilityState === 'hidden'
      if (this.hidden) void this.c?.suspend().catch(() => {})
      else if (this.c) void this.c.resume().catch(() => {})
    })
  }

  /** The audio context, made on first use. Sound only starts after a tap (see unlock). */
  ctx(): AudioContext {
    if (!this.c) {
      this.c = new AudioContext({ latencyHint: 'playback' })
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
    if (c.state === 'suspended' && !this.hidden) void c.resume().then(() => { if (!this.now) this.cue(this.wanted, true) }).catch(() => {})
  }
  /** Where one-off sounds (the studio jingle) go, so they follow the music volume and mute. */
  out(): AudioNode { this.ctx(); return this.master! }

  private save() { localStorage.setItem('pp.music', JSON.stringify({ theme: this.theme, volume: this.volume, muted: this.muted })) }
  setTheme(t: MusicTheme) { this.theme = t; this.save(); this.halt(); this.cue(this.wanted, true) }
  /** The sound on/off button: music and the intro jingle. The umpire is not affected. */
  setMuted(m: boolean) { this.muted = m; this.save(); if (this.master) this.master.gain.value = m ? 0 : this.volume * 0.7; if (m) this.halt(); else this.cue(this.wanted, true) }
  setVolume(v: number) { this.volume = v; this.save(); if (this.master) if (!this.muted) this.master.gain.value = v * 0.7 }

  /** Quieter while the umpire speaks. */
  duck(on: boolean) {
    if (!this.duckGain || !this.c) return
    const g = this.duckGain.gain, t = this.c.currentTime
    g.cancelScheduledValues(t); g.setValueAtTime(g.value, t); g.linearRampToValueAtTime(on ? 0.18 : 1, t + (on ? 0.08 : 0.6))
  }

  /** The name of the song picked for a part, if any. */
  ownName(sec: Section) { return this.own.get(sec) ?? null }
  hasOwn() { return this.own.size > 0 }
  async setOwn(sec: Section, f: File) {
    await files.put(ownKey(sec), f)
    this.own.set(sec, f.name || 'song'); this.onChange()
    if (this.wanted === sec) this.cue(sec, true)
  }
  async clearOwn(sec: Section) {
    await files.del(ownKey(sec))
    this.own.delete(sec); this.onChange()
    if (this.wanted === sec) this.cue(sec, true)
  }
  /** Plays what a part would play, for trying it out in settings. */
  preview(sec: Section) { this.unlock(); this.cue(sec, true) }

  /** Which music the current screen wants. The same song carries on without restarting. */
  cue(c: Cue, force = false) {
    this.wanted = c
    if (this.muted || !c) { this.halt(); return }
    const key = this.own.has(c) ? 'own:' + c : this.theme === 'off' ? null : `${this.theme}:${builtIn(this.theme, c)}`
    if (!key) { this.halt(); return }
    if (!force && this.now?.key === key) return
    this.halt()
    if (this.locked()) return
    void this.start(key, c)
  }

  /** A short start blip for the studio gate. */
  blip() { const c = this.ctx(); new Kit(c, this.out()).blip(c.currentTime + 0.02, ['E6', 'B6', 'E7'], 0.06, 0.08) }

  halt() {
    this.token++
    const p = this.now
    this.now = null
    if (!p || !this.c) return
    const t = this.c.currentTime
    p.gain.gain.cancelScheduledValues(t); p.gain.gain.setValueAtTime(p.gain.gain.value, t); p.gain.gain.linearRampToValueAtTime(0, t + 0.45)
    window.setTimeout(p.stop, 500)
  }

  private async start(key: string, sec: Section) {
    const c = this.ctx()
    const tok = this.token
    const gain = c.createGain()
    gain.connect(this.master!)
    const own = key.startsWith('own:') ? await files.get(ownKey(sec)) : undefined
    if (tok !== this.token) { gain.disconnect(); return }
    let playing: Playing
    if (own) {
      const el = new Audio(URL.createObjectURL(own))
      el.loop = sec !== 'vs'
      const src = c.createMediaElementSource(el)
      src.connect(gain)
      void el.play().catch(() => {})
      playing = { key, gain, stop: () => { el.pause(); URL.revokeObjectURL(el.src); src.disconnect(); gain.disconnect() } }
    } else {
      const [theme, slot] = key.split(':') as ['90s' | '2010s', Slot]
      const track = TRACKS[slot][theme]
      if (!track) { gain.disconnect(); return }
      const kit = new Kit(c, gain)
      const st = 60 / track.bpm / 4, barDur = st * 16
      let bar = 0, next = c.currentTime + 0.08, alive = true
      const tick = () => {
        if (!alive) return
        while (next < c.currentTime + 0.35) {
          if (!track.loop && bar >= track.bars) return
          track.play(kit, bar % track.bars, next, st)
          bar++; next += barDur
        }
      }
      tick()
      const timer = window.setInterval(tick, 60)
      playing = { key, gain, stop: () => { alive = false; clearInterval(timer); gain.disconnect() } }
    }
    this.now = playing
  }
}

export const music = new Music()
// For automated checks of the running app.
;(window as any).__music = music

/** Renders a built-in track to a buffer without playing it (for checks and previews). */
export async function renderTrack(theme: '90s' | '2010s', slot: Slot, loops = 1): Promise<AudioBuffer> {
  const track = TRACKS[slot][theme]!
  const st = 60 / track.bpm / 4, barDur = st * 16, bars = track.bars * (track.loop ? loops : 1)
  const c = new OfflineAudioContext(2, Math.ceil((bars * barDur + 2.5) * 44100), 44100)
  const comp = c.createDynamicsCompressor(); comp.threshold.value = -10; comp.ratio.value = 4
  const g = c.createGain(); g.gain.value = 0.6 * 0.7
  g.connect(comp).connect(limiter(c as unknown as AudioContext)).connect(c.destination)
  const kit = new Kit(c as unknown as AudioContext, g)
  for (let b = 0; b < bars; b++) track.play(kit, b % track.bars, 0.05 + b * barDur, st)
  return c.startRendering()
}
