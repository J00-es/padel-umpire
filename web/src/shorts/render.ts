// Makes the short: plays each rally of the video into a 1080 × 1920 canvas with the look drawn over it, and records
// the canvas (and the sound) into a video file, all on the phone. It runs in real time, like a TV gallery.
import type { Team } from '../insights/analyze'
import type { Clip, TagKey, WonKey } from './plan'
import { cropFor, Follow, FH, FW } from './follow'
import { drawBanner, drawBug, drawHeader, drawIntro, drawOutro, drawWipe, H, loadFonts, teamColor, W, type CardInfo, type Teams, type TplId } from './templates'
import { videoMime } from './vault'
import { Beat } from './beat'

export type Frame = 'follow' | 'full'
export type Sound = 'court' | 'beat' | 'both' | 'silent'

export type Words = {
  rally: (n: number, of: number) => string
  replay: string
  tag: (k: TagKey) => string
  won: (k: WonKey, team: string) => string
}

export type RenderOpts = {
  tpl: TplId; frame: Frame; sound: Sound; cards: boolean; slowmo: boolean
  clips: Clip[]; teams: Teams; info: CardInfo; words: Words
}

const INTRO = 2.2, OUTRO = 3, WIPE = 0.45, REPLAY = 3.2

/** Planned length of the short in seconds. */
export function lengthOf(o: Pick<RenderOpts, 'clips' | 'cards' | 'slowmo'>): number {
  const clips = o.clips.reduce((a, c) => a + (c.end - c.start), 0)
  return clips + o.clips.length * WIPE + (o.cards ? INTRO + OUTRO : 0) + (o.slowmo && o.clips.length ? REPLAY + WIPE : 0)
}

const sources = new WeakMap<HTMLMediaElement, MediaElementAudioSourceNode>()

export class Renderer {
  private ctx: CanvasRenderingContext2D
  private small = document.createElement('canvas')
  private sctx: CanvasRenderingContext2D
  private bg = document.createElement('canvas')
  private bgctx: CanvasRenderingContext2D
  private snap = document.createElement('canvas')
  private follow = new Follow()
  private stopped = false
  private ac: AudioContext | null = null
  private court: GainNode | null = null
  private master: GainNode | null = null
  private dest: MediaStreamAudioDestinationNode | null = null
  private beat: Beat | null = null
  private last = 0

  constructor(private video: HTMLVideoElement, private canvas: HTMLCanvasElement) {
    canvas.width = W; canvas.height = H
    this.ctx = canvas.getContext('2d')!
    this.small.width = FW; this.small.height = FH
    this.sctx = this.small.getContext('2d', { willReadFrequently: true })!
    this.bg.width = 27; this.bg.height = 48
    this.bgctx = this.bg.getContext('2d')!
  }

  stop() { this.stopped = true; this.video.pause() }

  private audio(o: RenderOpts) {
    if (this.ac && this.master) {
      if (o.sound === 'beat' || o.sound === 'both') { this.beat = new Beat(this.ac, this.master, o.sound === 'both' ? 0.45 : 0.8); this.beat.start() }
      return
    }
    try {
      const ac = new AudioContext()
      this.ac = ac
      this.master = ac.createGain()
      this.dest = ac.createMediaStreamDestination()
      this.master.connect(this.dest)
      this.master.connect(ac.destination)
      this.court = ac.createGain(); this.court.gain.value = 0
      let src = sources.get(this.video)
      if (!src) { src = ac.createMediaElementSource(this.video); sources.set(this.video, src) }
      src.connect(this.court); this.court.connect(this.master)
      if (o.sound === 'beat' || o.sound === 'both') { this.beat = new Beat(ac, this.master, o.sound === 'both' ? 0.45 : 0.8); this.beat.start() }
    } catch {
      this.ac = null
      this.video.muted = true
    }
  }

  private courtOn(o: RenderOpts, on: boolean) {
    if (!this.court || !this.ac) return
    const want = on && (o.sound === 'court' || o.sound === 'both') ? 1 : 0
    this.court.gain.setTargetAtTime(want, this.ac.currentTime, 0.05)
  }

  /** Draws the video frame with the chosen framing. */
  private drawVideo(o: RenderOpts) {
    const v = this.video, c = this.ctx
    const vw = v.videoWidth, vh = v.videoHeight
    if (!vw || !vh) return
    const src = v
    const now = performance.now() / 1000
    const dt = Math.min(0.1, Math.max(0.001, now - this.last)); this.last = now
    this.sctx.drawImage(src, 0, 0, FW, FH)
    const focus = this.follow.update(this.sctx.getImageData(0, 0, FW, FH).data, dt, v.currentTime)
    // The blurred backdrop: the frame squeezed to a few pixels and stretched back over the whole picture.
    const cover = cropFor(vw, vh, o.frame === 'follow' ? focus.x : 0.5, 9 / 16)
    this.bgctx.drawImage(src, cover.sx, cover.sy, cover.sw, cover.sh, 0, 0, this.bg.width, this.bg.height)
    c.imageSmoothingEnabled = true
    c.drawImage(this.bg, 0, 0, W, H)
    c.fillStyle = '#0B0A16A0'; c.fillRect(0, 0, W, H)
    if (o.frame === 'follow') {
      const r = cropFor(vw, vh, focus.x, 4 / 5)
      c.drawImage(src, r.sx, r.sy, r.sw, r.sh, 0, 285, W, 1350)
    } else {
      const h = Math.min(1350, W * vh / vw), w = h * vw / vh
      c.drawImage(src, (W - w) / 2, (H - h) / 2 - 60, w, h)
    }
  }

  private bugY(o: RenderOpts) {
    if (o.frame === 'follow') return 1560
    const h = Math.min(1350, W * this.video.videoHeight / Math.max(1, this.video.videoWidth))
    return Math.min(1600, (H - h) / 2 - 60 + h + 30)
  }

  private frames(sec: number, draw: (k: number) => void): Promise<void> {
    return new Promise(res => {
      const t0 = performance.now()
      const step = () => {
        if (this.stopped) return res()
        const k = Math.min(1, (performance.now() - t0) / 1000 / sec)
        draw(k)
        if (k >= 1) res(); else requestAnimationFrame(step)
      }
      step()
    })
  }

  private seek(t: number): Promise<void> {
    const v = this.video
    return new Promise(res => {
      if (Math.abs(v.currentTime - t) < 0.05) return res()
      const done = () => { v.removeEventListener('seeked', done); clearTimeout(to); res() }
      const to = setTimeout(done, 4000)
      v.addEventListener('seeked', done)
      v.currentTime = t
    })
  }

  /** Plays the video from a to b at a rate, drawing each frame. */
  private play(a: number, b: number, rate: number, draw: (t: number) => void): Promise<void> {
    const v = this.video
    return new Promise(res => {
      v.playbackRate = rate
      let done = false
      const end = () => { if (done) return; done = true; v.pause(); res() }
      v.play().catch(() => {})
      const step = () => {
        if (this.stopped || done) return end()
        draw(v.currentTime)
        if (v.currentTime >= b || v.ended) end(); else requestAnimationFrame(step)
      }
      requestAnimationFrame(step)
      // A stalled video must not hang the short.
      setTimeout(end, ((b - a) / rate + 6) * 1000)
    })
  }

  /** Plays the short. With record, returns the finished video file. */
  async run(o: RenderOpts, record: boolean, progress: (k: number) => void): Promise<Blob | null> {
    this.stopped = false
    await loadFonts()
    this.audio(o)
    await this.ac?.resume().catch(() => {})
    const total = lengthOf(o)
    let doneSec = 0
    const tick = (extra: number) => progress(Math.min(1, (doneSec + extra) / total))
    let rec: MediaRecorder | null = null
    const parts: Blob[] = []
    const mime = videoMime()
    if (record) {
      if (!mime) return null
      const stream = (this.canvas as any).captureStream(30) as MediaStream
      this.dest?.stream.getAudioTracks().forEach(t => stream.addTrack(t))
      rec = new MediaRecorder(stream, { mimeType: mime, videoBitsPerSecond: 8_000_000, audioBitsPerSecond: 160_000 })
      rec.ondataavailable = e => { if (e.data.size) parts.push(e.data) }
      rec.start(1000)
    }
    const c = this.ctx
    const name = (t: Team) => t === 'US' ? o.teams.us : o.teams.them
    try {
      if (o.cards) { await this.frames(INTRO, k => { drawIntro(c, o.tpl, o.info, k); tick(k * INTRO) }); doneSec += INTRO }
      for (let n = 0; n < o.clips.length && !this.stopped; n++) {
        const clip = o.clips[n]
        this.courtOn(o, false)
        const label = o.words.rally(n + 1, o.clips.length)
        // The wipe runs over the last picture. Copied with drawImage, never read back: reading pixels from the
        // big canvas moves it off the graphics chip and slows every frame after.
        this.snap.width = W; this.snap.height = H
        this.snap.getContext('2d')!.drawImage(this.canvas, 0, 0)
        await Promise.all([this.seek(clip.start), this.frames(WIPE, k => { c.drawImage(this.snap, 0, 0); drawWipe(c, o.tpl, label, k) })])
        doneSec += WIPE
        this.follow.reset()
        this.courtOn(o, true)
        await this.play(clip.start, clip.end, 1, t => {
          this.drawVideo(o)
          const after = t >= clip.at
          drawHeader(c, o.tpl, label, [o.info.place, o.info.date].filter(Boolean).join(' · '))
          const fk = after ? 1 - Math.min(1, (t - clip.at) / 0.9) : 0
          drawBug(c, o.tpl, after ? clip.after : clip.before, o.teams, 60, this.bugY(o), after ? { team: clip.winner, k: fk } : null)
          if (!after && clip.tag) drawBanner(c, o.tpl, o.words.tag(clip.tag), o.frame === 'follow' ? 320 : 300, (t - clip.start) / 0.5)
          if (after) drawBanner(c, o.tpl, o.words.won(clip.won, name(clip.winner)), 860, (t - clip.at) / 0.35, teamColor(clip.winner), true)
          tick(t - clip.start)
        })
        doneSec += clip.end - clip.start
      }
      // Slow-motion replay of the last rally's finish.
      const lastClip = o.clips[o.clips.length - 1]
      if (o.slowmo && lastClip && !this.stopped) {
        this.courtOn(o, false)
        const from = Math.max(lastClip.start, lastClip.at - REPLAY / 2 - 0.4)
        await Promise.all([this.seek(from), this.frames(WIPE, k => drawWipe(c, o.tpl, o.words.replay, k))])
        doneSec += WIPE
        this.follow.reset(this.follow.x)
        await this.play(from, from + REPLAY / 2, 0.5, t => {
          this.drawVideo(o)
          drawHeader(c, o.tpl, o.words.replay, '')
          drawBanner(c, o.tpl, o.words.replay, o.frame === 'follow' ? 320 : 300, 1)
          drawBug(c, o.tpl, lastClip.before, o.teams, 60, this.bugY(o), null)
          tick((t - from) * 2)
        })
        doneSec += REPLAY
      }
      this.courtOn(o, false)
      if (o.cards && !this.stopped) { await this.frames(OUTRO, k => { drawOutro(c, o.tpl, o.info, k); tick(k * OUTRO) }); doneSec += OUTRO }
    } finally {
      this.video.pause()
      this.beat?.stop(); this.beat = null
    }
    progress(1)
    if (!rec) return null
    const r = rec
    await new Promise<void>(res => { r.onstop = () => res(); r.stop() })
    if (this.stopped) return null
    return new Blob(parts, { type: mime.split(';')[0] })
  }

  /** One still for the look picker: a frame of the video at t with the bug over it. */
  async still(o: RenderOpts, t: number, clip: Clip | null) {
    await loadFonts()
    await this.seek(t)
    const c = this.ctx
    c.fillStyle = '#0B0A16'; c.fillRect(0, 0, W, H)
    this.follow.reset()
    this.drawVideo(o)
    drawHeader(c, o.tpl, o.words.rally(1, Math.max(1, o.clips.length)), [o.info.place, o.info.date].filter(Boolean).join(' · '))
    if (clip) {
      drawBug(c, o.tpl, clip.before, o.teams, 60, this.bugY(o), null)
      if (clip.tag) drawBanner(c, o.tpl, o.words.tag(clip.tag), o.frame === 'follow' ? 320 : 300, 1)
    }
  }
}
