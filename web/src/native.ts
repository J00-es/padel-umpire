// The PadelPop Android app runs this same web app inside a WebView. These are the few things a WebView lacks,
// filled in by the app's native bridge (window.PadelNative): volume and media buttons for the clicker, the
// phone's speech recognition and text-to-speech, and the share sheet. On the web none of this runs.

type Bridge = {
  clicker(on: boolean): void
  speak(id: number, text: string, lang: string, rate: number, volume: number): void
  stopSpeaking(): void
  srStart(id: number, lang: string, maxAlternatives: number): void
  srStop(): void
  srAbort(): void
  share(text: string): void
  /** Sends the score to the PadelPop watch app (Wear OS), if a watch is paired. Older app builds lack it. */
  watchScore?(json: string): void
}

const bridge = (): Bridge | undefined => (window as any).PadelNative
/** True inside the Android app. */
export const inApp = /PadelPopApp/.test(navigator.userAgent) && !!bridge()

let clickers = 0
/** While the scoreboard or the clicker test is open, the app sends volume and media buttons here as key presses. */
export function nativeClicker(on: boolean) {
  if (!inApp) return
  clickers = Math.max(0, clickers + (on ? 1 : -1))
  bridge()!.clicker(clickers > 0)
}

type Cb = { tts: Map<number, () => void>; sr: Map<number, (type: string, data: any) => void> }
const cb: Cb = { tts: new Map(), sr: new Map() }
let nextId = 1

/** Fills in speechSynthesis, SpeechRecognition and navigator.share from the app. Call once, before the app starts. */
export function installNative() {
  if (!inApp) return
  const b = bridge()!
  ;(window as any).__pp = {
    ttsEnd(id: number) { const f = cb.tts.get(id); cb.tts.delete(id); f?.() },
    sr(id: number, type: string, data: any) { cb.sr.get(id)?.(type, data) },
    watch(cmd: string) { watch.cmd?.(cmd) },
    watchStats(json: string) { watch.stats?.(json) },
  }

  // ---- Text to speech: the phone's own voices ----
  class Utterance {
    lang = 'en-GB'; rate = 1; pitch = 1; volume = 1; voice: any = null
    onend: (() => void) | null = null; onerror: (() => void) | null = null; onstart: (() => void) | null = null
    constructor(public text = '') {}
  }
  const synth = {
    speaking: false, pending: false, paused: false,
    getVoices: () => [],
    speak(u: Utterance) {
      if (!u.text.trim()) { setTimeout(() => u.onend?.(), 0); return }
      const id = nextId++
      cb.tts.set(id, () => u.onend?.())
      b.speak(id, u.text, u.lang, u.rate, u.volume)
    },
    cancel() { b.stopSpeaking(); const fs = [...cb.tts.values()]; cb.tts.clear(); fs.forEach(f => f()) },
    pause() {}, resume() {},
    addEventListener() {}, removeEventListener() {},
  }
  Object.defineProperty(window, 'speechSynthesis', { value: synth, configurable: true })
  ;(window as any).SpeechSynthesisUtterance = Utterance

  // ---- Speech recognition: one Android recognizer session per start, like the browser's ----
  class Recognition {
    lang = 'en-US'; continuous = false; interimResults = false; maxAlternatives = 1
    onstart: ((e: any) => void) | null = null; onresult: ((e: any) => void) | null = null
    onerror: ((e: any) => void) | null = null; onend: ((e: any) => void) | null = null
    private id = 0
    start() {
      const id = this.id = nextId++
      cb.sr.set(id, (type, data) => {
        if (type === 'start') this.onstart?.({})
        else if (type === 'result') {
          const alts = (data as string[]).map(t => ({ transcript: t, confidence: 1 }))
          const r: any = Object.assign(alts, { isFinal: true, item: (i: number) => alts[i] })
          this.onresult?.({ resultIndex: 0, results: Object.assign([r], { item: (i: number) => r }) })
        } else if (type === 'error') this.onerror?.({ error: data })
        else if (type === 'end') { cb.sr.delete(id); this.onend?.({}) }
      })
      b.srStart(id, this.lang, this.maxAlternatives)
    }
    stop() { if (cb.sr.has(this.id)) b.srStop() }
    abort() {
      if (!cb.sr.has(this.id)) return
      b.srAbort()
      const f = cb.sr.get(this.id); cb.sr.delete(this.id); f && setTimeout(() => this.onend?.({}), 0)
    }
  }
  ;(window as any).SpeechRecognition = Recognition
  ;(window as any).webkitSpeechRecognition = Recognition

  // ---- Share: the Android share sheet ----
  ;(navigator as any).share = (d: { title?: string; text?: string; url?: string }) => {
    b.share([d.text, d.url].filter(Boolean).join('\n'))
    return Promise.resolve()
  }
}

// ---- The PadelPop watch app (Wear OS): the phone owns the match, the watch shows the score and sends taps ----

const watch: { cmd?: (c: string) => void; stats?: (json: string) => void; last: string } = { last: '' }

/** Handles the watch's taps ("point:us", "point:them", "undo", "serve:us", "serve:them", "hello") and its shot stats. */
export function onWatch(cmd: (c: string) => void, stats: (json: string) => void) { watch.cmd = cmd; watch.stats = stats }

/** Publishes the score to the watch when it changed (or always, when the watch asks for it). */
export function publishWatch(score: object, force = false) {
  const b = bridge()
  if (!inApp || !b?.watchScore) return
  const json = JSON.stringify(score)
  if (!force && json === watch.last) return
  watch.last = json
  b.watchScore(json)
}
