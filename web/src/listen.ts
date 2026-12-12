// Listening for voice commands with the browser's speech recognition.
// The microphone is paused whenever the umpire is speaking, so the app never scores from its own announcements.

type Rec = any

export function speechSupported(): boolean {
  return !!((window as any).SpeechRecognition || (window as any).webkitSpeechRecognition)
}

export class Listener {
  private rec: Rec | null = null
  private wanted = false
  private paused = false
  private session = 0
  private restartTimer: number | undefined
  onResult: (alternatives: string[], session: number) => void = () => {}
  onState: (s: 'off' | 'listening' | 'paused' | 'error', detail?: string) => void = () => {}
  lang = 'en-US'

  get on() { return this.wanted }

  start() {
    if (!speechSupported()) { this.onState('error', 'unsupported'); return }
    this.wanted = true
    this.run()
  }

  stop() {
    this.wanted = false
    clearTimeout(this.restartTimer)
    this.rec?.abort()
    this.rec = null
    this.onState('off')
  }

  /** While the umpire speaks. */
  pause(p: boolean) {
    if (this.paused === p) return
    this.paused = p
    if (!this.wanted) return
    if (p) { this.rec?.abort(); this.rec = null; this.onState('paused') } else this.run()
  }

  setLang(tag: string) {
    if (tag === this.lang) return
    this.lang = tag
    if (this.wanted && !this.paused) { this.rec?.abort(); this.rec = null; this.run() }
  }

  private run() {
    if (!this.wanted || this.paused || this.rec) return
    const R = (window as any).SpeechRecognition || (window as any).webkitSpeechRecognition
    const rec: Rec = new R()
    rec.lang = this.lang
    rec.continuous = true
    rec.interimResults = false
    rec.maxAlternatives = 3
    const id = ++this.session
    rec.onstart = () => this.onState('listening')
    rec.onresult = (e: any) => {
      for (let i = e.resultIndex; i < e.results.length; i++) {
        const r = e.results[i]
        if (!r.isFinal) continue
        const alts: string[] = []
        for (let k = 0; k < r.length; k++) alts.push(r[k].transcript)
        // Each final result gets its own id, like one Android recognizer session.
        this.onResult(alts, id * 1000 + i)
      }
    }
    rec.onerror = (e: any) => {
      if (e.error === 'not-allowed' || e.error === 'service-not-allowed') {
        this.wanted = false
        this.onState('error', 'blocked')
      }
    }
    rec.onend = () => {
      if (this.rec === rec) this.rec = null
      // Browsers stop after a pause in speech: start again while the mic is meant to be on.
      if (this.wanted && !this.paused) this.restartTimer = window.setTimeout(() => this.run(), 250)
    }
    this.rec = rec
    try { rec.start() } catch { this.rec = null }
  }
}
