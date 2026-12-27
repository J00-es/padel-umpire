// The PadelPop iOS app (ios/, Capacitor) runs this same web app in a WKWebView. Instead of its own native code it
// fills in the same window.PadelNative bridge the Android app has, from Capacitor plugins, so native.ts and the rest
// of the app work unchanged: the phone's speech recognition and voices, the share sheet (text and files), saving to
// Photos or Files, the screen kept on, and signing in through the browser (padelpop://signin comes back here).
// It must run before native.ts is evaluated: main.tsx imports it first. On the web and on Android it does nothing.

type Plugin = Record<string, (...a: any[]) => Promise<any>> & { addListener(ev: string, f: (d: any) => void): Promise<unknown> }
const cap = (window as any).Capacitor as undefined | { getPlatform(): string; registerPlugin(name: string): Plugin }

if (cap?.getPlatform?.() === 'ios' && !(window as any).PadelNative) {
  const plug = (n: string) => cap.registerPlugin(n)
  const SR = plug('SpeechRecognition'), TTS = plug('TextToSpeech'), Share = plug('Share'), FS = plug('Filesystem')
  const Awake = plug('KeepAwake'), Browser = plug('Browser'), App = plug('App')
  const pp = () => (window as any).__pp

  // Speech: one recognizer session per start, results come back as one final list of alternatives.
  let srId = 0, heard: string[] = [], timer: ReturnType<typeof setTimeout> | undefined
  const srEnd = (id: number) => { if (srId === id) srId = 0; pp()?.sr(id, 'end', null) }
  /** Ends the phrase: stops the recognizer and reports what it heard (or that it heard nothing). */
  const finish = (id: number) => {
    if (srId !== id) return
    clearTimeout(timer); srId = 0
    void SR.stop().catch(() => {})
    if (heard.length) pp()?.sr(id, 'result', heard); else pp()?.sr(id, 'error', 'no-speech')
    pp()?.sr(id, 'end', null)
  }
  const quiet = (id: number, ms: number) => { clearTimeout(timer); timer = setTimeout(() => finish(id), ms) }

  // Files arrive in base64 pieces (as on Android) and are written to the app's cache before sharing or saving.
  const files = new Map<number, { name: string; mime: string; parts: string[] }>()
  let fileId = 0

  ;(window as any).PadelNative = {
    clicker() {}, // iOS gives apps no access to the volume buttons
    // Voices: speak() resolves when the line has been said (or was cut off by stop).
    speak(id: number, text: string, lang: string, rate: number, volume: number) {
      TTS.speak({ text, lang, rate: Math.max(0.1, Math.min(2, rate)), volume, category: 'playback' })
        .catch(() => {}).finally(() => pp()?.ttsEnd(id))
    },
    stopSpeaking() { void TTS.stop().catch(() => {}) },
    srStart(id: number, lang: string, maxAlternatives: number) {
      srId = id; heard = []
      void (async () => {
        try {
          const perm = await SR.checkPermissions()
          if (perm.speechRecognition !== 'granted') {
            const r = await SR.requestPermissions()
            if (r.speechRecognition !== 'granted') { pp()?.sr(id, 'error', 'not-allowed'); return srEnd(id) }
          }
          if (srId !== id) return
          pp()?.sr(id, 'start', null)
          // iOS keeps listening until told to stop, so a pause after the words ends the phrase, like the browser.
          quiet(id, 6000)
          await SR.start({ language: lang, maxResults: Math.max(1, maxAlternatives), partialResults: true, popup: false })
        } catch { finish(id) }
      })()
    },
    srStop() { if (srId) finish(srId) },
    srAbort() { const id = srId; srId = 0; clearTimeout(timer); void SR.stop().catch(() => {}); if (id) pp()?.sr(id, 'end', null) },
    share(text: string) { void Share.share({ text }).catch(() => {}) },
    fileBegin(name: string, mime: string) { const id = ++fileId; files.set(id, { name, mime, parts: [] }); return id },
    fileChunk(id: number, b64: string) { files.get(id)?.parts.push(b64) },
    fileEnd(id: number, action: string, title: string) {
      const f = files.get(id); files.delete(id)
      if (!f) return pp()?.fileDone(id, false)
      void (async () => {
        try {
          const path = `share/${Date.now()}-${f.name.replace(/[^\w.-]+/g, '_')}`
          // Pieces are multiples of 3 bytes, so their base64 joins up as one string.
          const { uri } = await FS.writeFile({ path, data: f.parts.join(''), directory: 'CACHE', recursive: true })
          // iOS has one sheet for both: it offers Save Video / Save Image / Save to Files next to the apps.
          await Share.share({ title: title || f.name, files: [uri] })
          pp()?.fileDone(id, true)
        } catch { pp()?.fileDone(id, false) }
      })()
    },
    openUrl(url: string) { void Browser.open({ url, presentationStyle: 'popover' }).catch(() => window.open(url, '_blank')) },
  }

  void SR.addListener('partialResults', (d: { matches?: string[] }) => {
    if (!srId || !d.matches?.length) return
    heard = d.matches
    quiet(srId, 1200)
  })

  // padelpop://signin?s=STATE&t=TOKEN from the site, after signing in there with a passkey.
  void App.addListener('appUrlOpen', (e: { url: string }) => {
    try {
      const u = new URL(e.url)
      if (u.protocol !== 'padelpop:' || (u.hostname || u.pathname.replace(/^\/+/, '')) !== 'signin') return
      const s = u.searchParams.get('s'), t = u.searchParams.get('t')
      void Browser.close().catch(() => {})
      if (s && t) pp()?.signin(s, t)
    } catch {}
  })

  // The screen stays on while the app is open, as on Android.
  void Awake.keepAwake().catch(() => {})
}

export {}
