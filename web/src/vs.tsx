// VS clash (VsClash.dc.html): the team slabs smash together, VS stamps, the four players pop up; then the camera cuts
// to a 2 vs 2 head-to-head close-up with the format in the middle. Tap to play starts the match.
import { Avatar, Frame, type Look, useViewport } from './kit'
import { NameFlag } from './country'

export type Duo = { lead: string; partner: string; leadLook: Look; partnerLook: Look; leadCountry?: string; partnerCountry?: string }

export function DuoFlags(p: { duo: Duo; title: string }) {
  if (!p.duo.leadCountry && !p.duo.partnerCountry) return <>{p.title}</>
  const names = [p.duo.lead,p.duo.partner].filter(Boolean).join(" · ").toUpperCase()
  const reverse = [p.duo.partner,p.duo.lead].filter(Boolean).join(" · ").toUpperCase()
  const named = p.title.toUpperCase() !== names && p.title.toUpperCase() !== reverse
  return <>{named && <span class="country-team-title">{p.title}</span>}<span class="country-pair">{p.duo.lead && <NameFlag name={p.duo.lead} country={p.duo.leadCountry}/>}
    {p.duo.partner && <NameFlag name={p.duo.partner} country={p.duo.partnerCountry}/>}</span></>
}

export function Versus(p: { blue: Duo; red: Duo; nameL: string; nameR: string; format: string; rule: string; serves: string; friendly: string; formatWord: string; tapLabel: string; play: () => void }) {
  const v = useViewport()
  const { blue, red } = p
  const sparks = [20, 70, 140, 200, 250, 320]
  if (v.portrait) {
    return (
      <div class="vs tall" onClick={p.play} role="button" aria-label={`${p.nameL} VS ${p.nameR}. ${p.format} · ${p.rule}. ${p.tapLabel}`}>
        <div class="close-bg" />
        <Frame w={390} h={844}>
          <div class="wide">
            <div class="shake">
              <div class="slabT" /><div class="slabB" />
              <div class="spark-hub" aria-hidden="true">{sparks.map(a => <span class="spark" style={{ '--a': `${a}deg` } as any} />)}</div>
              <div class="ring" aria-hidden="true" style={{ left: 135, top: 362, width: 120, height: 120, margin: 0, borderWidth: 7 }} />
              <Team duo={blue} red={false} class="popT" style={{ left: 25, top: 108 }} />
              <Team duo={red} red class="popB" style={{ left: 25, top: 520 }} />
              <div class="stamp-row" style={{ top: 360 }}><span class="stamp it" style={{ fontSize: 110 }}>VS</span></div>
              <div class="rise top-line" style={{ top: 34 }}>
                <span class="it fm">{p.friendly}</span>
                <span class="it fl" style={{ fontSize: 20 }}>{p.format} · {p.rule}</span>
              </div>
            </div>
          </div>
          <div class="close">
            <div class="tint tall" />
            <div class="beam1 tall" /><div class="beam2 tall" />
            <Head look={blue.partnerLook} size={250} x={150} y={-30} red={false} dim later label={blue.partner} />
            <Head look={blue.leadLook} size={330} x={-70} y={20} red={false} label={blue.lead} />
            <Head look={red.partnerLook} size={250} x={-10} y={600} red dim later label={red.partner} />
            <Head look={red.leadLook} size={330} x={130} y={500} red label={red.lead} />
            <span class="nameL it nm blue" style={{ left: 22, top: 300, fontSize: 30 }}><DuoFlags duo={blue} title={p.nameL}/></span>
            <div class="mode" style={{ top: 360 }}>
              <span class="it" style={{ fontSize: 16, letterSpacing: 2, color: '#B9B2DA' }}>{p.formatWord}</span>
              <span class="it big" style={{ fontSize: 50 }}>{p.format}</span>
              <span class="it" style={{ marginTop: 6, fontSize: 14, color: '#E6FF1A' }}>{p.serves}</span>
            </div>
            <span class="nameR it nm red" style={{ right: 22, top: 500, fontSize: 30 }}><DuoFlags duo={red} title={p.nameR}/></span>
            <div class="tap-row" style={{ bottom: 36 }}><span class="tap2 it" style={{ fontSize: 16, padding: '10px 22px' }}>{p.tapLabel}</span></div>
          </div>
          <div aria-hidden="true" class="flash" />
        </Frame>
      </div>
    )
  }
  return (
    <div class="vs" onClick={p.play} role="button" aria-label={`${p.nameL} VS ${p.nameR}. ${p.format} · ${p.rule}. ${p.tapLabel}`}>
      <div class="close-bg" />
      <Frame>
        <div class="wide">
          <div class="shake">
            <div class="slabL" /><div class="slabR" />
            <div class="spark-hub" aria-hidden="true">{sparks.map(a => <span class="spark" style={{ '--a': `${a}deg` } as any} />)}</div>
            <div class="ring" aria-hidden="true" />
            <Team duo={blue} red={false} class="popL" style={{ left: 10, top: 96 }} />
            <Team duo={red} red class="popR" style={{ left: 494, top: 96 }} />
            <div class="stamp-row" style={{ top: 140 }}><span class="stamp it">VS</span></div>
            <div class="rise top-line" style={{ top: 18 }}>
              <span class="it fm">{p.friendly}</span>
              <span class="it fl">{p.format} · {p.rule}</span>
            </div>
          </div>
        </div>
        <div class="close">
          <div class="tint" />
          <div class="beam1" /><div class="beam2" />
          <Head look={blue.partnerLook} size={320} x={20} y={-64} red={false} dim later label={blue.partner} />
          <Head look={red.partnerLook} size={320} x={844 - 20 - 320} y={-64} red dim later label={red.partner} />
          <Head look={blue.leadLook} size={400} x={-140} y={20} red={false} label={blue.lead} />
          <Head look={red.leadLook} size={400} x={844 + 140 - 400} y={20} red label={red.lead} />
          <div class="mode" style={{ top: 118 }}>
            <span class="it" style={{ fontSize: 18, letterSpacing: 2, color: '#B9B2DA' }}>{p.formatWord}</span>
            <span class="it big">{p.format}</span>
            <span class="it" style={{ marginTop: 6, fontSize: 15, color: '#E6FF1A' }}>{p.serves}</span>
          </div>
          <span class="nameL it nm blue" style={{ left: 22, bottom: 16 }}><DuoFlags duo={blue} title={p.nameL}/></span>
          <span class="nameR it nm red" style={{ right: 22, bottom: 16 }}><DuoFlags duo={red} title={p.nameR}/></span>
          <div class="tap-row" style={{ bottom: 70 }}><span class="tap2 it">{p.tapLabel}</span></div>
        </div>
        <div aria-hidden="true" class="flash" />
      </Frame>
    </div>
  )
}

/** Lead 230 in front, partner 150 behind it, popping up from below. Red is mirrored to face the middle. */
function Team(p: { duo: Duo; red: boolean; class: string; style: Record<string, number> }) {
  const [partnerX, leadX] = p.red ? [40, 110] : [150, 0]
  return (
    <div class={`team ${p.class}`} style={{ ...p.style, width: 340, height: 240 }}>
      <Avatar look={p.duo.partnerLook} size={150} bg={null} label={p.duo.partner} style={{ position: 'absolute', left: partnerX, top: 90, transform: p.red ? 'scaleX(-1)' : undefined }} />
      <Avatar look={p.duo.leadLook} size={230} bg={null} label={p.duo.lead} style={{ position: 'absolute', left: leadX, top: 10, transform: p.red ? 'scaleX(-1)' : undefined }} />
    </div>
  )
}

function Head(p: { look: Look; size: number; x: number; y: number; red: boolean; dim?: boolean; later?: boolean; label: string }) {
  return (
    <div class={`head ${p.red ? 'r' : 'l'} ${p.later ? 'later' : ''}`} style={{ left: p.x, top: p.y, filter: p.dim ? 'brightness(.82)' : undefined }}>
      <div class={p.red ? 'driftR' : 'driftL'}>
        <div style={{ transform: p.red ? 'scaleX(-1)' : undefined }}>
          <Avatar look={p.look} size={p.size} bg={null} turn={1} label={p.label} />
        </div>
      </div>
    </div>
  )
}

