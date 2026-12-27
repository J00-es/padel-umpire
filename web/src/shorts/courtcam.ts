// Court cam: films the match with the phone's back camera while the match is scored by voice, clicker or watch.
// The recording keeps going while you move between PadelPop's screens; it lives only in this browser.
import { useEffect, useState } from 'preact/hooks'
import { vault, videoMime, type VideoMeta } from './vault'

type State = { on: boolean; since: number; bytes: number; error: string; stream: MediaStream | null; saved: VideoMeta | null; dropped: boolean }

class CourtCam {
  st: State = { on: false, since: 0, bytes: 0, error: '', stream: null, saved: null, dropped: false }
  private rec: MediaRecorder | null = null
  private meta: VideoMeta | null = null
  private n = 0
  private chain: Promise<void> = Promise.resolve()
  private subs = new Set<() => void>()

  private set(p: Partial<State>) { this.st = { ...this.st, ...p }; this.subs.forEach(f => f()) }
  subscribe(f: () => void) { this.subs.add(f); return () => { this.subs.delete(f) } }

  /** Opens the camera for aiming (no recording yet). */
  async preview(sound: boolean): Promise<MediaStream | null> {
    if (this.st.stream) {
      const has = this.st.stream.getAudioTracks().length > 0
      if (has === sound || this.st.on) return this.st.stream
      this.close()
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: { ideal: 'environment' }, width: { ideal: 1920 }, height: { ideal: 1080 }, frameRate: { ideal: 30 } },
        audio: sound ? { echoCancellation: false, noiseSuppression: false, autoGainControl: true } : false,
      })
      this.set({ stream, error: '' })
      return stream
    } catch (e: any) {
      this.set({ error: e?.name || 'blocked' })
      return null
    }
  }

  async start(sound: boolean): Promise<boolean> {
    const stream = await this.preview(sound)
    const mime = videoMime()
    if (!stream || !mime) { if (!mime) this.set({ error: 'recorder' }); return false }
    const v = stream.getVideoTracks()[0]?.getSettings() ?? {}
    const rec = new MediaRecorder(stream, { mimeType: mime, videoBitsPerSecond: 6_000_000, audioBitsPerSecond: 128_000 })
    const meta: VideoMeta = { id: 'cam-' + Date.now().toString(36), startedAt: Date.now(), mime, width: v.width ?? 0, height: v.height ?? 0, bytes: 0, pieces: 0, sound: stream.getAudioTracks().length > 0 }
    this.rec = rec; this.meta = meta; this.n = 0
    rec.onstart = () => { meta.startedAt = Date.now(); this.set({ since: meta.startedAt }) }
    rec.ondataavailable = e => {
      if (!e.data.size) return
      const n = this.n++
      meta.bytes += e.data.size; meta.pieces = this.n
      const m = { ...meta }
      this.chain = this.chain.then(() => vault.addPiece(m, n, e.data)).catch(() => {})
      this.set({ bytes: meta.bytes })
    }
    rec.onstop = () => {
      meta.endedAt = Date.now()
      const m = { ...meta }
      this.chain = this.chain.then(() => vault.saveMeta(m)).catch(() => {})
      void this.chain.then(() => this.set({ saved: m }))
      this.close()
    }
    // The camera can be taken away (screen off, a call, another app): what was filmed is kept.
    v && stream.getVideoTracks()[0].addEventListener('ended', () => { if (this.st.on) { this.set({ dropped: true }); this.stop() } })
    await vault.saveMeta(meta)
    rec.start(2000)
    this.set({ on: true, since: Date.now(), bytes: 0, saved: null, dropped: false })
    return true
  }

  stop() {
    if (this.rec && this.rec.state !== 'inactive') this.rec.stop()
    this.rec = null
    this.set({ on: false })
  }

  /** Closes the camera when it is only aiming. */
  close() {
    if (this.st.on) return
    this.st.stream?.getTracks().forEach(t => t.stop())
    this.set({ stream: null })
  }

  clearSaved() { this.set({ saved: null, dropped: false }) }
}

export const courtCam = new CourtCam()

export function useCourtCam(): State {
  const [, bump] = useState(0)
  useEffect(() => courtCam.subscribe(() => bump(x => x + 1)), [])
  return courtCam.st
}
