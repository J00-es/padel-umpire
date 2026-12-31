import {Art} from '../beta-scenes'
// The court cam screens: aiming and starting the camera, and the small REC pill that stays on every screen while
// the match is filmed.
import { useEffect, useRef, useState } from 'preact/hooks'
import type { Lg } from '../i18n'
import { Header, Switch, VoltButton } from '../kit'
import { courtCam, useCourtCam } from './courtcam'
import { clock, mb, videoMime } from './vault'
import { f, V, type Row } from './copy'
import './shorts.css'

const local = {
  get: (k: string, d: boolean) => { const v = localStorage.getItem(k); return v == null ? d : v === '1' },
  set: (k: string, v: boolean) => localStorage.setItem(k, v ? '1' : '0'),
}

function Live(p: { stream: MediaStream | null; class: string }) {
  const v = useRef<HTMLVideoElement>(null)
  useEffect(() => { if (v.current && v.current.srcObject !== p.stream) { v.current.srcObject = p.stream; void v.current.play().catch(() => {}) } }, [p.stream])
  return <video ref={v} class={p.class} muted playsInline autoPlay />
}

export function CourtCamScreen(p: { lg: Lg; back: () => void; started: () => void; voiceOn: boolean }) {
  const { lg } = p
  const t = (row: Row, ...a: (string | number)[]) => f(lg, row, ...a)
  const st = useCourtCam()
  const [sound, setSound] = useState(() => local.get('pp.cam.sound', !p.voiceOn))
  useEffect(() => { void courtCam.preview(sound) }, [sound])
  // Leaving without recording turns the camera off again.
  useEffect(() => () => courtCam.close(), [])
  const err = st.error === 'recorder' || !videoMime() ? t(V.noRecorder) : st.error ? t(V.camBlocked) : ''
  return (
    <div class="pop">
      <div class="pop-scroll">
        <div class="cards shorts">
          <Header title={t(V.cam)} back={p.back} />
          {!st.stream&&<Art/>}<div class="sh-aim"><Live stream={st.stream} class="sh-live" />{st.on && <span class="sh-rec it">● {t(V.camOn, clock((Date.now() - st.since) / 1000))}</span>}</div>
          {err && <p class="sh-warn">{err}</p>}
          <p class="hint">{t(V.camTips)}</p>
          {!st.on && <div class="pcard">
            <div class="row"><span class="grow">{t(V.camSound)}</span><Switch on={sound} label={t(V.camSound)} set={v => { setSound(v); local.set('pp.cam.sound', v) }} /></div>
            {sound && p.voiceOn && <p>{t(V.camSoundNote)}</p>}
          </div>}
          {st.on
            ? <button class="slant quit it" onClick={() => courtCam.stop()}><span>{t(V.camStop)}</span><small>{mb(st.bytes)} MB</small></button>
            : <VoltButton title={t(V.camStart)} sub={t(V.camStartSub)} height={70} size={24} onClick={async () => { if (await courtCam.start(sound)) p.started() }} />}
          <p class="hint">{t(V.camKeepOpen)}</p>
          <p class="hint">{t(V.privacy)}</p>
        </div>
      </div>
    </div>
  )
}

/** While filming: a small live picture with REC and the time, on every screen. Tap it to open the court cam. */
export function RecPill(p: { lg: Lg; show: boolean; open: () => void; say: (m: string) => void }) {
  const st = useCourtCam()
  const [, tick] = useState(0)
  useEffect(() => { if (!st.on) return; const id = setInterval(() => tick(x => x + 1), 1000); return () => clearInterval(id) }, [st.on])
  useEffect(() => {
    if (!st.saved) return
    p.say(f(p.lg, st.dropped ? V.camStopped : V.camSaved, mb(st.saved.bytes)))
    courtCam.clearSaved()
  }, [st.saved])
  if (!st.on || !p.show) return null
  return (
    <button class="sh-pill it" onClick={p.open} aria-label={f(p.lg, V.cam)}>
      <Live stream={st.stream} class="sh-pill-v" />
      <span>● {clock((Date.now() - st.since) / 1000)}</span>
    </button>
  )
}
