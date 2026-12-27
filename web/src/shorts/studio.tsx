// Video shorts studio: pick the match video, line it up with the score, choose the rallies and a look, and make a
// 9:16 short with a TV-style score bug that is ready for Instagram, TikTok, YouTube Shorts or WhatsApp.
import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { Lg } from '../i18n'
import { Chip, Header, Switch, VoltButton } from '../kit'
import { timelineOf } from '../insights/report'
import { bestOf, clipsOf, guessStart, lagOf, type Clip, type Trim } from './plan'
import { lengthOf, Renderer, type Frame, type Sound, type Words } from './render'
import { TEMPLATES, type CardInfo, type Teams, type TplId } from './templates'
import { clock, mb, vault, videoMime, type VideoMeta } from './vault'
import { f, V, type Row } from './copy'
import './shorts.css'

type Source = { kind: 'cam'; meta: VideoMeta; url: string } | { kind: 'file'; file: File; url: string }
type Mode = 'best' | 'every' | 'one'

const LOCALE: Record<Lg, string> = { EN: 'en-GB', ES: 'es-ES', CA: 'ca-ES', KO: 'ko-KR' }
const local = {
  get<T>(k: string, d: T): T { try { const v = localStorage.getItem(k); return v == null ? d : JSON.parse(v) } catch { return d } },
  set(k: string, v: unknown) { localStorage.setItem(k, JSON.stringify(v)) },
}

/** MediaRecorder WebM files often say their length is Infinity until the player has been to the end once. */
function durationOf(v: HTMLVideoElement): Promise<number> {
  return new Promise(res => {
    const ok = () => isFinite(v.duration) && v.duration > 0
    const go = () => {
      if (ok()) return res(v.duration)
      const fix = () => { if (!ok()) return; v.removeEventListener('durationchange', fix); v.currentTime = 0; res(v.duration) }
      v.addEventListener('durationchange', fix)
      v.currentTime = 1e101
      setTimeout(() => { v.removeEventListener('durationchange', fix); res(ok() ? v.duration : 0) }, 5000)
    }
    if (v.readyState >= 1) go(); else v.addEventListener('loadedmetadata', go, { once: true })
  })
}

export function Studio(p: { lg: Lg; record: any; back: () => void; say: (m: string) => void }) {
  const { lg, record } = p
  const t = (row: Row, ...a: (string | number)[]) => f(lg, row, ...a)
  const tl = useMemo(() => timelineOf(record, lg), [record, lg])
  const first = tl.points[0]?.t ?? record.startedAt, lastT = tl.points[tl.points.length - 1]?.t ?? (record.endedAt ?? record.startedAt)

  // ---- 1. The video ----
  const [cams, setCams] = useState<VideoMeta[]>([])
  const [src, setSrc] = useState<Source | null>(null)
  const [duration, setDuration] = useState(0)
  const [vsize, setVsize] = useState({ w: 16, h: 9 })
  const [bad, setBad] = useState(false)
  const fileIn = useRef<HTMLInputElement>(null)
  const player = useRef<HTMLVideoElement>(null)

  const refresh = () => vault.list().then(list => {
    const near = list.filter(m => m.pieces > 0 && m.startedAt < lastT + 60_000 && (m.endedAt ?? Date.now()) > first - 60_000).sort((a, b) => b.startedAt - a.startedAt)
    setCams(near)
    return near
  })
  useEffect(() => { void refresh().then(near => { if (near[0] && !src) void useCam(near[0]) }) }, [])
  useEffect(() => () => { if (src) URL.revokeObjectURL(src.url) }, [src])

  const useCam = async (m: VideoMeta) => {
    const blob = await vault.blob(m)
    setDuration(0); setBad(false)
    setSrc({ kind: 'cam', meta: m, url: URL.createObjectURL(blob) })
  }
  const useFile = (file: File) => { setDuration(0); setBad(false); setSrc({ kind: 'file', file, url: URL.createObjectURL(file) }) }

  // ---- 2. Lining up ----
  const syncKey = src ? `pp.shorts.sync.${record.id}.${src.kind === 'cam' ? src.meta.id : `${src.file.name}.${src.file.size}`}` : ''
  const [videoStart, setVideoStart] = useState(0)
  const [lag, setLag] = useState(() => local.get('pp.shorts.lag', 1))
  useEffect(() => {
    const v = player.current
    if (!v || !src) return
    void durationOf(v).then(d => {
      if (!d) { setBad(true); return }
      setDuration(d); setVsize({ w: v.videoWidth || 16, h: v.videoHeight || 9 })
      const saved = local.get<number | null>(syncKey, null)
      setVideoStart(saved ?? (src.kind === 'cam' ? src.meta.startedAt : guessStart(src.file, d)))
    })
  }, [src])
  const setStart = (ms: number) => { setVideoStart(ms); if (syncKey) local.set(syncKey, ms) }
  const baseStart = src ? (src.kind === 'cam' ? src.meta.startedAt : (duration ? guessStart(src.file, duration) : 0)) : 0
  const shift = Math.round((videoStart - baseStart) / 100) / 10

  // ---- 3. The rallies ----
  const [trim, setTrimState] = useState<Trim>(() => local.get(`pp.shorts.trim.${record.id}`, {}))
  const setTrim = (x: Trim) => { setTrimState(x); local.set(`pp.shorts.trim.${record.id}`, x) }
  const clips = useMemo(() => src && duration ? clipsOf(tl, record, { videoStart, duration, lag, trim }) : [], [tl, src, duration, videoStart, lag, trim])
  const [mode, setMode] = useState<Mode>('best')
  const [picked, setPicked] = useState<Set<number> | null>(null)
  const [onePt, setOnePt] = useState<number | null>(null)
  const [open, setOpen] = useState<number | null>(null)
  const chosen: Clip[] = useMemo(() => {
    if (mode === 'every') return picked ? clips.filter(c => picked.has(c.i)) : clips
    if (mode === 'one') { const c = clips.find(x => x.i === onePt) ?? clips[clips.length - 1]; return c ? [c] : [] }
    const best = new Set(picked ?? bestOf(clips))
    return clips.filter(c => best.has(c.i))
  }, [clips, mode, picked, onePt])
  const toggle = (i: number) => {
    if (mode === 'one') { setOnePt(i); return }
    const s = new Set(chosen.map(c => c.i))
    if (s.has(i)) s.delete(i); else s.add(i)
    setPicked(s)
  }
  const nudge = (i: number, k: 's' | 'e', d: number) => setTrim({ ...trim, [i]: { ...trim[i], [k]: (trim[i]?.[k] ?? 0) + d } })
  const playClip = (c: Clip) => {
    const v = player.current
    if (!v) return
    v.currentTime = c.start; void v.play()
    const stop = () => { if (v.currentTime >= c.end) { v.pause(); v.removeEventListener('timeupdate', stop) } }
    v.addEventListener('timeupdate', stop)
  }

  // ---- 4. The look ----
  const [tpl, setTpl] = useState<TplId>(() => local.get('pp.shorts.tpl', 'prime'))
  const [frame, setFrame] = useState<Frame>(() => local.get('pp.shorts.frame', 'follow'))
  const hasSound = src?.kind === 'cam' ? src.meta.sound : true
  const [sound, setSound] = useState<Sound>(() => local.get('pp.shorts.sound', 'both'))
  const [cards, setCards] = useState(() => local.get('pp.shorts.cards', true))
  const [slowmo, setSlowmo] = useState(() => local.get('pp.shorts.slowmo', true))
  const [place, setPlace] = useState(() => local.get('pp.shorts.place', ''))
  useEffect(() => { local.set('pp.shorts.tpl', tpl); local.set('pp.shorts.frame', frame); local.set('pp.shorts.sound', sound); local.set('pp.shorts.cards', cards); local.set('pp.shorts.slowmo', slowmo); local.set('pp.shorts.place', place); local.set('pp.shorts.lag', lag) }, [tpl, frame, sound, cards, slowmo, place, lag])
  const effSound: Sound = hasSound ? sound : (sound === 'silent' ? 'silent' : 'beat')

  const L = tl.lineup
  const teams: Teams = {
    us: tl.nameUs, them: tl.nameThem,
    usPlayers: [L.usLeft, L.usRight].filter(x => x?.trim()).join(' · '), themPlayers: [L.themLeft, L.themRight].filter(x => x?.trim()).join(' · '),
  }
  const info: CardInfo = {
    teams, date: new Date(tl.startedAt).toLocaleDateString(LOCALE[lg] ?? 'en-GB', { day: 'numeric', month: 'short', year: 'numeric' }), place: place.trim(),
    winner: tl.winner, finalWord: tl.winner ? t(V.final) : t(V.unfinished), madeWith: t(V.madeWith),
    // An unfinished match also shows the set it stopped in.
    sets: [...tl.sets.map(s => [s.us, s.them] as [number, number]), ...(!tl.winner && tl.sets.length < tl.setsUs + tl.setsThem + 1 && tl.points.length ? [[tl.gamesUs, tl.gamesThem] as [number, number]] : [])],
  }
  const words: Words = {
    rally: (n, of) => of > 1 ? `${t(V.rally, n)} / ${of}` : t(V.rally, n),
    replay: t(V.replay),
    tag: k => t(V.tags[k]),
    won: (k, team) => t(V.won[k], team.toUpperCase()),
  }
  const opts = { tpl, frame, sound: effSound, cards, slowmo, clips: chosen, teams, info, words }
  const len = Math.round(lengthOf(opts))

  // ---- 5. Making it ----
  const canvas = useRef<HTMLCanvasElement>(null)
  const hidden = useRef<HTMLVideoElement>(null)
  const rend = useRef<Renderer | null>(null)
  const [busy, setBusy] = useState<'' | 'preview' | 'make'>('')
  const [prog, setProg] = useState(0)
  const [out, setOut] = useState<{ blob: Blob; url: string } | null>(null)
  const renderer = () => (rend.current ??= new Renderer(hidden.current!, canvas.current!))
  useEffect(() => () => { rend.current?.stop() }, [])
  useEffect(() => { rend.current?.stop(); rend.current = null }, [src])
  // The still under the look picker follows every choice.
  useEffect(() => {
    if (busy || !src || !duration || !hidden.current || !canvas.current) return
    const c = chosen[0] ?? clips[0]
    const h = hidden.current
    const draw = () => void renderer().still(opts, c ? Math.max(0, (c.start + c.at) / 2) : Math.min(5, duration / 2), c ?? null).catch(() => {})
    if (h.readyState >= 2) draw(); else h.addEventListener('loadeddata', draw, { once: true })
  }, [src, duration, tpl, frame, chosen, place, busy])

  const go = async (record: boolean) => {
    if (busy || !chosen.length) return
    if (record && !videoMime()) { p.say(t(V.noRecorder)); return }
    setBusy(record ? 'make' : 'preview'); setProg(0)
    if (record && out) { URL.revokeObjectURL(out.url); setOut(null) }
    let wake: any
    try { wake = await (navigator as any).wakeLock?.request('screen') } catch {}
    try {
      const blob = await renderer().run(opts, record, setProg)
      if (blob) setOut({ blob, url: URL.createObjectURL(blob) })
    } catch (e) { console.warn(e) } finally { wake?.release?.(); setBusy('') }
  }
  const fileName = () => `padelpop-${new Date(tl.startedAt).toISOString().slice(0, 10)}-${tpl}.${out?.blob.type.includes('mp4') ? 'mp4' : 'webm'}`
  const share = async () => {
    if (!out) return
    const file = new File([out.blob], fileName(), { type: out.blob.type })
    const nav: any = navigator
    if (nav.canShare?.({ files: [file] })) {
      try { await nav.share({ files: [file], title: `${tl.nameUs} vs ${tl.nameThem} · PadelPop` }); return } catch (e: any) { if (e?.name === 'AbortError') return }
    }
    save()
  }
  const save = () => {
    if (!out) return
    const a = document.createElement('a')
    a.href = out.url; a.download = fileName()
    document.body.appendChild(a); a.click(); a.remove()
    p.say(t(V.saved))
  }

  const inVideo = clips.length
  const syncPoint = clips.find(c => c.i === (onePt ?? -1)) ?? clips[0]
  const sourceLabel = (m: VideoMeta) => t(V.camVideo, new Date(m.startedAt).toLocaleTimeString(LOCALE[lg], { hour: '2-digit', minute: '2-digit' }), clock(((m.endedAt ?? m.startedAt) - m.startedAt) / 1000))

  return (
    <div class="cards shorts">
      <Header title={t(V.title)} back={() => { rend.current?.stop(); p.back() }} />

      <div class="pcard">
        <h2 class="it">{t(V.source)}</h2>
        {!cams.length && <p>{t(V.noVideo)}</p>}
        {cams.map(m => (
          <div class="row sh-src" key={m.id}>
            <button class={`pchip it grow ${src?.kind === 'cam' && src.meta.id === m.id ? 'on' : ''}`} onClick={() => void useCam(m)}>{sourceLabel(m)} · {mb(m.bytes)} MB</button>
            <button class="x" aria-label="Delete" onClick={async () => { if (!confirm(t(V.delVideo))) return; await vault.remove(m.id); if (src?.kind === 'cam' && src.meta.id === m.id) setSrc(null); void refresh() }}>✕</button>
          </div>
        ))}
        <button class="slant it" onClick={() => fileIn.current?.click()}><span>{t(V.pick)}</span><small>{t(V.pickSub)}</small></button>
        <input ref={fileIn} type="file" accept="video/*" hidden onChange={e => { const fl = (e.target as HTMLInputElement).files?.[0]; if (fl) useFile(fl) }} />
        {src?.kind === 'file' && <p><b>{src.file.name}</b> · {mb(src.file.size)} MB</p>}
        {bad && <p class="sh-warn">{t(V.failed)}</p>}
        {src && duration > 0 && <p>{inVideo ? t(V.covers, inVideo, tl.points.length) : t(V.coversNone)}</p>}
      </div>

      {src && <div class="pcard">
        <h2 class="it">{t(V.sync)}</h2>
        <video ref={player} class="sh-player" src={src.url} controls playsInline preload="metadata" onError={() => setBad(true)} />
        <p>{src.kind === 'cam' && shift === 0 ? t(V.syncAuto) : src.kind === 'file' && shift === 0 ? t(V.syncGuess) : t(V.syncHint)}</p>
        {duration > 0 && <>
          <div class="chips">
            {[-10, -1, 1, 10].map(d => <button class="pchip it" onClick={() => setStart(videoStart + d * 1000)}>{d > 0 ? `+${d}` : d} s</button>)}
            <span class="sh-shift it">{t(V.shift, shift > 0 ? `+${shift}` : shift)}</span>
          </div>
          <div class="row">
            <select class="sh-select" value={syncPoint?.i ?? (onePt ?? 0)} onChange={e => setOnePt(Number((e.target as HTMLSelectElement).value))}>
              {tl.points.map((pt, i) => <option value={i}>{t(V.point, i + 1, `${pt.l}`)}</option>)}
            </select>
            {syncPoint && <button class="pchip it" onClick={() => playClip(syncPoint)}>▶ {t(V.play)}</button>}
          </div>
          <button class="slant it" onClick={() => {
            const i = onePt ?? syncPoint?.i ?? 0
            const pt = tl.points[i]; const v = player.current
            if (!pt || !v) return
            setStart(pt.t - lagOf(record.rallies?.[i]?.source, lag) * 1000 - v.currentTime * 1000)
          }}><span>{t(V.syncHere, (onePt ?? syncPoint?.i ?? 0) + 1)}</span><small>{t(V.syncHereSub)}</small></button>
          <div class="row"><span class="grow"><b class="it">{t(V.lag)} · {lag.toFixed(1)} s</b><br /><small class="hint">{t(V.lagSub)}</small></span>
            <button class="pchip it" onClick={() => setLag(Math.max(0, Math.round((lag - 0.5) * 10) / 10))}>−</button>
            <button class="pchip it" onClick={() => setLag(Math.round((lag + 0.5) * 10) / 10)}>+</button>
          </div>
        </>}
      </div>}

      {src && duration > 0 && <div class="pcard">
        <h2 class="it">{t(V.clips)}</h2>
        <div class="chips">
          {(['best', 'every', 'one'] as Mode[]).map(m => <Chip label={t(V[m])} on={mode === m} onClick={() => { setMode(m); setPicked(null) }} />)}
        </div>
        {!clips.length ? <p>{t(V.noClips)}</p> : <p><b>{t(V.total, chosen.length, len)}</b></p>}
        {len > 180 && <p class="sh-warn">{t(V.tooLong)}</p>}
        <div class="sh-list">
          {clips.map(c => {
            const on = chosen.some(x => x.i === c.i)
            const pt = tl.points[c.i]
            return (
              <div class={`sh-clip ${on ? 'on' : ''}`} key={c.i}>
                <button class="sh-tick" aria-pressed={on} onClick={() => toggle(c.i)}>{on ? '✓' : ''}</button>
                <button class="plain grow" onClick={() => setOpen(open === c.i ? null : c.i)}>
                  <b class="it" style={{ color: c.winner === 'US' ? '#2F8BFF' : '#FF3550' }}>{t(V.point, c.i + 1, pt.l)}</b>
                  <span>{[c.tag && t(V.tags[c.tag]), t(V.won[c.won], (c.winner === 'US' ? tl.nameUs : tl.nameThem).toUpperCase()), `${Math.round(c.end - c.start)} s`].filter(Boolean).join(' · ')}</span>
                </button>
                <button class="pchip it" aria-label={t(V.play)} onClick={() => playClip(c)}>▶</button>
                {open === c.i && <div class="chips sh-trim">
                  <button class="pchip" onClick={() => nudge(c.i, 's', -1)}>{t(V.earlier)}</button>
                  <button class="pchip" onClick={() => nudge(c.i, 's', 1)}>{t(V.later)}</button>
                  <button class="pchip" onClick={() => nudge(c.i, 'e', -1)}>{t(V.shorter)}</button>
                  <button class="pchip" onClick={() => nudge(c.i, 'e', 1)}>{t(V.longer)}</button>
                </div>}
              </div>
            )
          })}
        </div>
      </div>}

      <div class={`pcard ${src && duration > 0 ? '' : 'sh-hide'}`}>
        <h2 class="it">{t(V.look)}</h2>
        <div class="chips">{TEMPLATES.map(x => <Chip label={t(V.tpl[x])} on={tpl === x} onClick={() => setTpl(x)} />)}</div>
        <div class="sh-stage"><canvas ref={canvas} class="sh-canvas" /></div>
        <b class="it">{t(V.frame)}</b>
        <div class="chips">
          <Chip label={t(V.follow)} on={frame === 'follow'} onClick={() => setFrame('follow')} />
          <Chip label={t(V.full)} on={frame === 'full'} onClick={() => setFrame('full')} />
        </div>
        {frame === 'follow' && vsize.w > vsize.h && <p>{t(V.followNote)}</p>}
        <b class="it">{t(V.sound)}</b>
        <div class="chips">
          {(hasSound ? ['court', 'beat', 'both', 'silent'] : ['beat', 'silent'] as Sound[]).map(x => <Chip label={t(V[x as 'court'])} on={effSound === x} onClick={() => setSound(x as Sound)} />)}
        </div>
        {(effSound === 'beat' || effSound === 'both') && <p>{t(V.beatNote)}</p>}
        <div class="row"><span class="grow">{t(V.titles)}</span><Switch on={cards} label={t(V.titles)} set={setCards} /></div>
        <div class="row"><span class="grow">{t(V.slowmo)}</span><Switch on={slowmo} label={t(V.slowmo)} set={setSlowmo} /></div>
        <input class="sh-input" value={place} maxLength={40} placeholder={t(V.place)} onInput={e => setPlace((e.target as HTMLInputElement).value)} />
      </div>

      {src && duration > 0 && <div class="pcard">
        <h2 class="it">{t(V.make)}</h2>
        {busy ? <>
          <div class="sh-bar"><i style={{ width: `${Math.round(prog * 100)}%` }} /></div>
          <div class="row"><span class="grow it">{busy === 'make' ? t(V.making, Math.round(prog * 100)) : t(V.preview)}</span>
            <button class="pchip it" onClick={() => rend.current?.stop()}>{t(V.stop)}</button></div>
        </> : <>
          <button class="slant it" disabled={!chosen.length} onClick={() => void go(false)}><span>{t(V.preview)}</span><small>{clock(len)}</small></button>
          <VoltButton title={t(V.export)} sub={t(V.exportSub)} onClick={() => void go(true)} height={70} size={24} />
        </>}
        {out && !busy && <>
          <p><b>{t(V.ready, clock(len), mb(out.blob.size))}</b></p>
          <video class="sh-result" src={out.url} controls playsInline />
          <button class="slant it" onClick={() => void share()}><span>{t(V.share)}</span><small>{t(V.shareSub)}</small></button>
          <button class="slant it" onClick={save}><span>{t(V.save)}</span></button>
          {!out.blob.type.includes('mp4') && <p class="sh-warn">{t(V.webm)}</p>}
        </>}
        <p class="hint">{t(V.privacy)}</p>
      </div>}

      {src && <video ref={hidden} class="sh-hidden" src={src.url} playsInline preload="auto" />}
    </div>
  )
}
