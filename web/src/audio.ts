// The umpire's voice: pre-rendered studio clips played gap-free through Web Audio, with the phone's own voice
// for anything that has no clip (custom team names, rare lines).

export type Seg = { clip: string | null; text: string }

import { files } from './idb'
import { playbackSession } from './music'

const BASE = import.meta.env.BASE_URL

/** Where one of the person's own recorded clips is kept. */
export const myClipKey = (lang: 'EN' | 'ES', id: string) => `myvoice/${lang}/${id}`

/** Which clip folder a voice uses in each language. */
export function voiceFolder(voice: string, lang: 'EN' | 'ES'): string | null {
  const es = lang === 'ES'
  switch (voice) {
    case 'george': return es ? 'alex' : 'george'
    case 'emma': return es ? 'dora' : 'emma'
    case 'arena': return es ? 'arena_es' : 'arena_en'
    // My voice: lines that were not recorded use George / Álex.
    case 'mine': return es ? 'alex' : 'george'
    default: return null
  }
}

class Announcer {
  private ctx: AudioContext | null = null
  private gain: GainNode | null = null
  private limiter: DynamicsCompressorNode | null = null
  private buffers = new Map<string, Promise<AudioBuffer | null>>()
  private generation = 0
  private sources: AudioBufferSourceNode[] = []
  private endTimer: number | undefined
  speaking = false
  onSpeaking: (on: boolean) => void = () => {}
  loudness = 150

  /** Must run inside a tap the first time (browsers only allow sound after the user touches the page). */
  unlock() {
    playbackSession()
    if (!this.ctx) {
      this.ctx = new AudioContext({ latencyHint: 'interactive' })
      this.gain = this.ctx.createGain()
      // A gentle limiter: loudness above 100% boosts the voice without clipping.
      this.limiter = this.ctx.createDynamicsCompressor()
      this.limiter.threshold.value = -2
      this.limiter.knee.value = 0
      this.limiter.ratio.value = 20
      this.limiter.attack.value = 0.002
      this.limiter.release.value = 0.08
      this.gain.connect(this.limiter).connect(this.ctx.destination)
    }
    if (this.ctx.state !== 'running' && this.ctx.state !== 'closed') void this.ctx.resume().catch(() => {})
    // iOS needs one utterance from a tap before speechSynthesis works later.
    if (!this.ttsPrimed && 'speechSynthesis' in window) {
      this.ttsPrimed = true
      const u = new SpeechSynthesisUtterance(' ')
      u.volume = 0
      speechSynthesis.speak(u)
    }
  }
  private ttsPrimed = false

  /** Forget a cached own clip after it is re-recorded or deleted. */
  forget(key: string) { this.buffers.delete(key) }

  private loadMine(lang: 'EN' | 'ES', folder: string, id: string): Promise<AudioBuffer | null> {
    const key = myClipKey(lang, id)
    let p = this.buffers.get(key)
    if (!p) {
      p = files.get(key).then(b => (b ? b.arrayBuffer().then(a => this.ctx!.decodeAudioData(a)).then(trim) : null)).catch(() => null)
        .then(buf => buf ?? (this.buffers.delete(key), this.load(folder, id)))
      this.buffers.set(key, p)
    }
    return p
  }

  /** Plays one of the person's own clips (or anything else) as it is. */
  async playBlob(b: Blob) {
    this.unlock(); this.stop()
    const buf = await this.ctx!.decodeAudioData(await b.arrayBuffer()).catch(() => null)
    if (buf) { this.setSpeaking(true); await this.playRun([buf], this.generation); this.setSpeaking(false) }
  }

  private load(folder: string, id: string): Promise<AudioBuffer | null> {
    const key = `${folder}/${id}`
    let p = this.buffers.get(key)
    if (!p) {
      p = fetch(`${BASE}voice/${folder}/${id}.m4a`)
        .then(r => (r.ok ? r.arrayBuffer() : Promise.reject(new Error(String(r.status)))))
        .then(b => this.ctx!.decodeAudioData(b))
        .catch(() => { this.buffers.delete(key); return null })
      this.buffers.set(key, p)
    }
    return p
  }

  /** Downloads every clip of a voice so it works offline. Reports progress 0..1. */
  async saveOffline(folder: string, progress: (f: number) => void): Promise<number> {
    const ids: string[] = await fetch(`${BASE}voice/${folder}/index.json`).then(r => r.json())
    let done = 0
    const queue = [...ids]
    await Promise.all(Array.from({ length: 6 }, async () => {
      while (queue.length) {
        const id = queue.shift()!
        await fetch(`${BASE}voice/${folder}/${id}.m4a`).catch(() => null)
        progress(++done / ids.length)
      }
    }))
    return ids.length
  }

  stop() {
    this.generation++
    this.sources.forEach(s => { try { s.stop() } catch { /* already ended */ } })
    this.sources = []
    if ('speechSynthesis' in window) speechSynthesis.cancel()
    this.setSpeaking(false)
  }

  private setSpeaking(on: boolean) {
    clearTimeout(this.endTimer)
    if (on) {
      if (!this.speaking) { this.speaking = true; this.onSpeaking(true) }
    } else if (this.speaking) {
      // A short tail so the microphone never hears the end of the umpire's own voice.
      this.endTimer = window.setTimeout(() => { this.speaking = false; this.onSpeaking(false) }, 350)
    }
  }

  async say(segs: Seg[], voice: string, lang: 'EN' | 'ES') {
    this.stop()
    const gen = this.generation
    if (!segs.length) return
    this.setSpeaking(true)
    const folder = voiceFolder(voice, lang)
    const ctx = this.ctx
    // Fetch every clip first, then play: consecutive clips are scheduled back to back with no gaps.
    const bufs = await Promise.all(segs.map(s => (folder && s.clip && ctx ? (voice === 'mine' ? this.loadMine(lang, folder, s.clip) : this.load(folder, s.clip)) : Promise.resolve(null))))
    if (gen !== this.generation) return
    let i = 0
    while (i < segs.length) {
      if (gen !== this.generation) return
      if (bufs[i] && ctx) {
        const run: AudioBuffer[] = []
        while (i < segs.length && bufs[i]) run.push(bufs[i++]!)
        await this.playRun(run, gen)
      } else {
        await this.speakText(segs[i++].text, lang)
      }
    }
    if (gen === this.generation) this.setSpeaking(false)
  }

  private playRun(run: AudioBuffer[], gen: number): Promise<void> {
    const ctx = this.ctx!
    const pct = Math.min(400, Math.max(25, this.loudness))
    this.gain!.gain.value = pct / 100
    let t = ctx.currentTime + 0.03
    return new Promise<void>(res => {
      run.forEach((b, k) => {
        const s = ctx.createBufferSource()
        s.buffer = b
        s.connect(this.gain!)
        s.start(t)
        t += b.duration
        this.sources.push(s)
        if (k === run.length - 1) s.onended = () => res()
      })
      // Safety net if onended never fires (tab hidden, context interrupted).
      window.setTimeout(res, (t - ctx.currentTime) * 1000 + 800)
    }).then(() => { if (gen === this.generation) this.sources = [] })
  }

  private speakText(text: string, lang: 'EN' | 'ES'): Promise<void> {
    if (!('speechSynthesis' in window) || !text.trim()) return Promise.resolve()
    return new Promise<void>(res => {
      const u = new SpeechSynthesisUtterance(text)
      u.lang = lang === 'ES' ? 'es-ES' : 'en-GB'
      const v = speechSynthesis.getVoices().find(v => v.lang.replace('_', '-') === u.lang && v.localService)
        ?? speechSynthesis.getVoices().find(v => v.lang.replace('_', '-').startsWith(u.lang.slice(0, 2)))
      if (v) u.voice = v
      u.rate = 0.95
      u.volume = Math.min(1, this.loudness / 100)
      u.onend = () => res()
      u.onerror = () => res()
      speechSynthesis.speak(u)
      window.setTimeout(res, 8000 + text.length * 80)
    })
  }
}

/** Cuts the silence before and after a recorded line, so own clips join up like the studio ones. */
function trim(b: AudioBuffer): AudioBuffer {
  const d = b.getChannelData(0), n = d.length, th = 0.02, pad = Math.floor(b.sampleRate * 0.04)
  let a = 0, z = n - 1
  while (a < n && Math.abs(d[a]) < th) a++
  while (z > a && Math.abs(d[z]) < th) z--
  if (z <= a) return b
  a = Math.max(0, a - pad); z = Math.min(n, z + pad * 3)
  const out = new AudioBuffer({ length: z - a, numberOfChannels: b.numberOfChannels, sampleRate: b.sampleRate })
  for (let c = 0; c < b.numberOfChannels; c++) out.copyToChannel(b.getChannelData(c).subarray(a, z), c)
  return out
}

export const announcer = new Announcer()
