// The PadelPop Android app runs this same web app inside a WebView. These are the few things a WebView lacks,
// filled in by the app's native bridge (window.PadelNative): volume and media buttons for the clicker, the
// phone's speech recognition and text-to-speech, the share sheet (text, pictures and videos), saving files to the
// phone's gallery, and signing in through the browser (passkeys don't work inside a WebView). On the web none of
// this runs.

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
  // PadelPop 4.2 and later:
  /** A file in pieces: begin, then base64 chunks, then end with 'share' (share sheet) or 'save' (gallery). */
  fileBegin?(name: string, mime: string): number
  fileChunk?(id: number, b64: string): void
  fileEnd?(id: number, action: string, title: string): void
  /** Opens a page in the phone's browser. */
  openUrl?(url: string): void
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

type Cb = { tts: Map<number, () => void>; sr: Map<number, (type: string, data: any) => void>; file: Map<number, (ok: boolean) => void> }
const cb: Cb = { tts: new Map(), sr: new Map(), file: new Map() }
let nextId = 1

/** Fills in speechSynthesis, SpeechRecognition and navigator.share from the app. Call once, before the app starts. */
export function installNative() {
  if (!inApp) return
  const b = bridge()!
  ;(window as any).__pp = {
    ttsEnd(id: number) { const f = cb.tts.get(id); cb.tts.delete(id); f?.() },
    sr(id: number, type: string, data: any) { cb.sr.get(id)?.(type, data) },
    watch(cmd: string) {
      watch.heard = Date.now()
      if (cmd === 'hello:beat') watch.beats = true
      watch.cmd?.(cmd)
    },
    watchStats(json: string) { watch.stats?.(json) },
    fileDone(id: number, ok: boolean) { const f = cb.file.get(id); cb.file.delete(id); f?.(ok) },
    signin(state: string, token: string) { handoff.got = { state, token }; handoff.cb?.(state, token) },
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

  // ---- Share: the Android share sheet, for text and for files (match cards, training cards, video shorts) ----
  const files = !!b.fileBegin
  const nav = navigator as any
  nav.share = async (d: { title?: string; text?: string; url?: string; files?: File[] }) => {
    if (d.files?.length) {
      if (!files) throw new DOMException('Files cannot be shared from this app version', 'NotAllowedError')
      if (!await sendFile(d.files[0], d.files[0].name, 'share', d.title ?? '')) throw new DOMException('Share failed', 'AbortError')
      return
    }
    b.share([d.text, d.url].filter(Boolean).join('\n'))
  }
  nav.canShare = (d?: { files?: File[] }) => !d?.files?.length || (files && d.files.length === 1)

  // ---- Saving: a download link (<a download href="blob:...">) saves to the phone's gallery or Downloads ----
  if (files) {
    const click = HTMLAnchorElement.prototype.click
    HTMLAnchorElement.prototype.click = function (this: HTMLAnchorElement) {
      if (this.hasAttribute('download') && /^(blob|data):/.test(this.href)) {
        const name = this.getAttribute('download') || 'padelpop'
        void fetch(this.href).then(r => r.blob()).then(blob => sendFile(blob, name, 'save', name))
        return
      }
      return click.call(this)
    }
  }
}

/** Hands a file to the app in pieces (a WebView bridge only takes strings). True once the app has it. */
async function sendFile(blob: Blob, name: string, action: 'share' | 'save', title: string): Promise<boolean> {
  const b = bridge()!
  const id = b.fileBegin!(name, blob.type || 'application/octet-stream')
  if (id <= 0) return false
  const CHUNK = 3 * 256 * 1024 // a multiple of 3, so the pieces' base64 joins up
  for (let at = 0; at < blob.size; at += CHUNK) {
    const url: string = await new Promise((ok, no) => {
      const r = new FileReader()
      r.onload = () => ok(r.result as string); r.onerror = () => no(r.error)
      r.readAsDataURL(blob.slice(at, at + CHUNK))
    })
    b.fileChunk!(id, url.slice(url.indexOf(',') + 1))
  }
  return new Promise(ok => { cb.file.set(id, ok); b.fileEnd!(id, action, title) })
}

// ---- Signing in through the browser: the app opens the site, the person signs in with a passkey there, and the
// site sends a fresh session back to the app (padelpop://signin). The state stops other pages signing the app in. ----

const handoff: { cb?: (state: string, token: string) => void; got?: { state: string; token: string } } = {}

/** Called with the session the browser sent back (also one that arrived before this was set). */
export function onBrowserSignin(f: (state: string, token: string) => void) {
  handoff.cb = f
  if (handoff.got) f(handoff.got.state, handoff.got.token)
}

/** Opens a page in the phone's browser. */
export function openInBrowser(url: string) {
  const b = bridge()
  if (b?.openUrl) b.openUrl(url); else window.open(url, '_blank')
}

// ---- The PadelPop watch app (Wear OS): the phone owns the match, the watch shows the score and sends taps ----

const watch: { cmd?: (c: string) => void; stats?: (json: string) => void; last: string; heard: number; beats: boolean } = { last: '', heard: 0, beats: false }

/** The watch's link as the phone sees it: none (no watch, or an older watch app that doesn't check in), ok, or lost. */
export type WatchState = 'none' | 'ok' | 'lost'
/** The watch checks in every 10 seconds, every 30 with its screen dimmed: two missed in a row is a lost link. */
export const watchState = (now = Date.now()): WatchState => !watch.beats ? 'none' : now - watch.heard < 65_000 ? 'ok' : 'lost'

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
