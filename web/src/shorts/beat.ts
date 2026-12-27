// An original backing beat, synthesised live on the phone (no audio file, nothing licensed): kick, clap, hats and a
// short bass line at 116 beats a minute. Free to post anywhere.

const BPM = 116
const BASS = [45, 0, 45, 48, 0, 50, 0, 43, 45, 0, 45, 52, 0, 50, 48, 0] // MIDI notes per 16th, 0 = rest

export class Beat {
  private timer = 0
  private next = 0
  private step = 0
  private out: GainNode
  private noise: AudioBuffer

  constructor(private ac: AudioContext, dest: AudioNode, level: number) {
    this.out = ac.createGain()
    this.out.gain.value = level
    this.out.connect(dest)
    const n = ac.createBuffer(1, ac.sampleRate * 0.3, ac.sampleRate)
    const d = n.getChannelData(0)
    for (let i = 0; i < d.length; i++) d[i] = Math.random() * 2 - 1
    this.noise = n
  }

  start() {
    this.next = this.ac.currentTime + 0.05
    this.step = 0
    const sixteenth = 60 / BPM / 4
    this.timer = window.setInterval(() => {
      while (this.next < this.ac.currentTime + 0.2) {
        this.play(this.step % 16, this.next)
        this.next += sixteenth
        this.step++
      }
    }, 50)
  }

  stop() {
    clearInterval(this.timer)
    const t = this.ac.currentTime
    this.out.gain.setTargetAtTime(0, t, 0.15)
    setTimeout(() => this.out.disconnect(), 800)
  }

  private play(s: number, t: number) {
    if (s % 4 === 0) this.kick(t)
    if (s === 4 || s === 12) this.clap(t)
    if (s % 2 === 1) this.hat(t, s % 4 === 3 ? 0.07 : 0.04)
    if (BASS[s]) this.bass(BASS[s], t)
  }

  private kick(t: number) {
    const o = this.ac.createOscillator(), g = this.ac.createGain()
    o.frequency.setValueAtTime(140, t); o.frequency.exponentialRampToValueAtTime(42, t + 0.12)
    g.gain.setValueAtTime(0.9, t); g.gain.exponentialRampToValueAtTime(0.001, t + 0.3)
    o.connect(g).connect(this.out); o.start(t); o.stop(t + 0.32)
  }

  private burst(t: number, len: number, vol: number, type: BiquadFilterType, freq: number) {
    const s = this.ac.createBufferSource(), f = this.ac.createBiquadFilter(), g = this.ac.createGain()
    s.buffer = this.noise; f.type = type; f.frequency.value = freq
    g.gain.setValueAtTime(vol, t); g.gain.exponentialRampToValueAtTime(0.001, t + len)
    s.connect(f).connect(g).connect(this.out); s.start(t); s.stop(t + len + 0.02)
  }

  private clap(t: number) { this.burst(t, 0.18, 0.5, 'bandpass', 1500); this.burst(t + 0.012, 0.12, 0.3, 'bandpass', 2200) }
  private hat(t: number, vol: number) { this.burst(t, 0.05, vol * 4, 'highpass', 7000) }

  private bass(note: number, t: number) {
    const o = this.ac.createOscillator(), f = this.ac.createBiquadFilter(), g = this.ac.createGain()
    o.type = 'sawtooth'; o.frequency.value = 440 * Math.pow(2, (note - 69) / 12)
    f.type = 'lowpass'; f.frequency.setValueAtTime(900, t); f.frequency.exponentialRampToValueAtTime(220, t + 0.18)
    g.gain.setValueAtTime(0.0001, t); g.gain.exponentialRampToValueAtTime(0.32, t + 0.01); g.gain.exponentialRampToValueAtTime(0.001, t + 0.2)
    o.connect(f).connect(g).connect(this.out); o.start(t); o.stop(t + 0.22)
  }
}
