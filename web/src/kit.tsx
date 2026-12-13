// PadelPop's look on the web: the same pieces as the Android app's PopKit (design/padelpop/*.dc.html).
import type { ComponentChildren, JSX } from 'preact'
import { useEffect, useMemo, useState } from 'preact/hooks'

const BASE = import.meta.env.BASE_URL
export const img = (name: string) => `${BASE}pop/${name}`

export const C = {
  bg: '#0B0A16', blue: '#2F8BFF', red: '#FF3550', violet: '#7B5CFF', volt: '#7BE33D', voltInk: '#0E2A05',
  yellow: '#E6FF1A', muted: '#B9B2DA', dim: '#8E8AA8', blueDeep: '#132A66', redDeep: '#5A0F22',
}

// ---------- Characters (AvatarFlat.dc.html) ----------

export type Look = { skin: string; hair: string; shirt: string; style: 'short' | 'bun' | 'curly' | 'cap' | 'long'; photo?: string }
export const SKINS = ['#F8DCC6', '#F4C7A5', '#CF9670', '#8E5E40']
export const HAIRS = ['#2F2445', '#5A3A2A', '#D98545', '#F2CF6A']
export const KITS = [C.blue, C.red, '#9B5CFF', C.volt]
export const STYLES: Look['style'][] = ['short', 'bun', 'curly', 'cap']

/** A stable look for a player known only by name, in their team's kit (the same hash as the Android app). */
export function lookForName(name: string, kit: string): Look {
  let h = 0
  for (const ch of name.trim().toUpperCase()) h = (h * 31 + ch.charCodeAt(0)) >>> 0
  return { skin: SKINS[h % 4], hair: HAIRS[Math.floor(h / 4) % 4], shirt: kit, style: STYLES[Math.floor(h / 16) % 4] }
}

function shade(hex: string, amt: number) {
  const n = parseInt(hex.replace('#', '').slice(0, 6), 16)
  const f = (c: number) => Math.max(0, Math.min(255, Math.round(amt > 0 ? c + (255 - c) * amt : c * (1 + amt))))
  return '#' + [(n >> 16) & 255, (n >> 8) & 255, n & 255].map(c => ('0' + f(c).toString(16)).slice(-2)).join('')
}

export function Avatar(p: { look: Look; size: number; bg?: string | null; ring?: string; turn?: number; label?: string; style?: JSX.CSSProperties; class?: string; full?: boolean; emote?: 'wave' | 'hop' | 'spin' }) {
  const phase = useMemo(() => (-Math.random() * 3).toFixed(2), [])
  const phase2 = useMemo(() => (-Math.random() * 3).toFixed(2), [])
  const { skin, hair, shirt, style } = p.look
  if (p.look.photo) {
    // A roster player's cartoon portrait, in a round frame in their team's colour.
    const edge = Math.max(2, Math.round(p.size * 0.035))
    return (
      <div role="img" aria-label={p.label ?? 'Player'} class={`ph-av ${p.class ?? ''}`}
        style={{ position: 'relative', width: p.size, height: p.size, flexShrink: 0, '--d': `${phase}s`, ...p.style } as any}>
        <img src={p.look.photo} alt="" draggable={false}
          style={{ width: '100%', height: '100%', display: 'block', borderRadius: '50%', objectFit: 'cover', background: p.bg ?? '#1A1440',
            border: `${edge}px solid ${shirt}`, boxSizing: 'border-box', boxShadow: p.ring ? `0 0 0 2px ${p.ring}` : `0 6px 22px #0009` }} />
      </div>
    )
  }
  const skinDark = shade(skin, -0.16), hairLight = shade(hair, 0.3), shirtDark = shade(shirt, -0.22)
  const turn = Math.max(0, Math.min(1, p.turn ?? 0))
  const framed = p.bg != null
  const b = `${phase}s`, b2 = `${phase2}s`
  const blink = { attributeName: 'ry', values: '2.8;2.8;0.3;2.8;2.8', keyTimes: '0;0.9;0.93;0.96;1', dur: '3.9s', begin: b, repeatCount: 'indefinite' }
  return (
    <div role={p.full ? undefined : 'img'} aria-hidden={p.full || undefined} aria-label={p.full ? undefined : p.label ?? 'Player'} class={p.class}
      style={{ position: 'relative', width: p.size, height: p.size, borderRadius: framed ? '50%' : 0, overflow: framed ? 'hidden' : 'visible', flexShrink: 0, boxShadow: p.ring ? `0 0 0 2px ${p.ring}` : 'none', ...p.style }}>
      <svg aria-hidden="true" width="100%" height="100%" viewBox={p.full ? '0 6 100 134' : '0 0 100 100'} style={{ overflow: 'visible' }}>
        {framed && <>
          <circle cx="50" cy="50" r="50" fill={p.bg!} />
          <circle cx="50" cy="54" r="40" fill={shade(p.bg!, 0.1)} />
          <circle cx="50" cy="58" r="28" fill={shade(p.bg!, 0.2)} />
          <g fill="#FFFFFF">
            <circle cx="16" cy="30" r="1.4"><animate attributeName="opacity" values="0;1;0" dur="2.6s" begin={b} repeatCount="indefinite" /></circle>
            <circle cx="84" cy="24" r="1.8"><animate attributeName="opacity" values="0;1;0" dur="3.2s" begin={b2} repeatCount="indefinite" /></circle>
            <circle cx="82" cy="62" r="1.1"><animate attributeName="opacity" values="0;.9;0" dur="2.2s" begin={b} repeatCount="indefinite" /></circle>
            <circle cx="20" cy="70" r="1.2"><animate attributeName="opacity" values="0;.8;0" dur="3.6s" begin={b2} repeatCount="indefinite" /></circle>
          </g>
        </>}
        <g class={p.full ? `roster-figure ${p.emote ?? 'idle'}` : undefined} style={p.full && !p.emote ? { animationDelay: b } : undefined}>
          {!p.full && <animateTransform attributeName="transform" type="translate" values="0 0;0 -2.4;0 0" dur="2.6s" begin={b} repeatCount="indefinite" />}
          {p.full && <>
            <path d="M32 98H68L65 116H54L50 107L46 116H35Z" fill="#22263F" />
            <path d="M41 113V126M59 113V126" stroke={skinDark} stroke-width="8" stroke-linecap="round" />
            <path d="M40 121V129M60 121V129" stroke="#E8EDFC" stroke-width="8" />
            <path d="M35 128H45V134H29V132Q30 129 35 128ZM55 128H65Q71 130 71 134H55Z" fill={shirt} stroke="#16192C" stroke-width="1.5" />
            <g class="roster-arm">
              <path d="M31 80Q24 82 22 90L19 99" stroke={skin} stroke-width="7" stroke-linecap="round" fill="none" />
              <path d="M33 78L23 80L20 89L28 93L35 86Z" fill={shirtDark} />
              <circle cx="19" cy="99" r="4.3" fill={skin} />
            </g>
          </>}
          <path d={p.full ? 'M31 101L28 83Q33 74 50 72Q67 74 72 83L69 101Z' : 'M20 104 C20 84 32 72 50 72 C68 72 80 84 80 104 Z'} fill={shirt} />
          <path d={p.full ? 'M50 73Q67 74 72 83L69 101H52Z' : 'M50 72 C68 72 80 84 80 104 L50 104 Z'} fill={shirtDark} />
          {p.full && <path d="M34 88H41L37 93H32ZM42 88H45L41 93H38Z" fill="#F6FAFF" opacity=".92" />}
          <path d="M40 74 C44 82 56 82 60 74 C57 72.6 53.5 72 50 72 C46.5 72 43 72.6 40 74 Z" fill={skinDark} />
          <rect x="45" y="60" width="10" height="16" rx="4" fill={skinDark} />
          <g>
            {!p.full && <animateTransform attributeName="transform" type="rotate" values="-5 50 62;6 50 62;-5 50 62" dur="4.4s" begin={b} repeatCount="indefinite" />}
            {style === 'bun' && <><circle cx="50" cy="20" r="8.5" fill={hair} /><circle cx="47.5" cy="17.5" r="3" fill={hairLight} /></>}
            {style === 'curly' && <>
              <g fill={hair}><circle cx="32" cy="40" r="9" /><circle cx="39" cy="28" r="10" /><circle cx="52" cy="24" r="11" /><circle cx="64" cy="30" r="10" /><circle cx="69" cy="42" r="8.5" /></g>
              <circle cx="45" cy="23" r="3.5" fill={hairLight} />
            </>}
            {style === 'long' && <path d="M27.5 46 C26 30 37 22.5 50 22.5 C63 22.5 74 30 72.5 46 L75 67 C70 71.5 64 70 61.5 65 L38.5 65 C36 70 30 71.5 25 67 Z" fill={hair} />}
            {turn > 0.2 && <ellipse cx="30.5" cy="48" rx="4" ry="5.5" fill={skinDark} />}
            <circle cx="50" cy="46" r="21" fill={skinDark} />
            <circle cx="48.4" cy="45.4" r="19.6" fill={skin} />
            {style !== 'cap' && <>
              <path d="M29 45 C28 31 38 24.5 50.5 24.5 C63 24.5 72 31.5 71 45 C68 39 63 35 56 34 C53 38 44 40.5 36 40 C33 41.5 30.5 43 29 45 Z" fill={hair} />
              <path d="M40 28.5 C44 27 49 26.5 53 27" fill="none" stroke={hairLight} stroke-width="2.4" stroke-linecap="round" />
            </>}
            {style === 'cap' && <>
              <path d="M28.5 41 C28.5 29 38 22.5 50 22.5 C62 22.5 71.5 29 71.5 41 Z" fill={shirt} />
              <path d="M50 22.5 C62 22.5 71.5 29 71.5 41 L50 41 Z" fill={shirtDark} />
              <path d="M60 41 L84 41 C84 44.5 81 46 76 46 L60 44 Z" fill={shirtDark} />
              <circle cx="50" cy="23.5" r="2.2" fill={shirtDark} />
            </>}
            <g transform={`translate(${(4.5 * turn).toFixed(2)} 0)`}><g>
              {!p.full && <animateTransform attributeName="transform" type="translate" values="-1.8 0;2 0;-1.8 0" dur="4.4s" begin={b} repeatCount="indefinite" />}
              {p.full && <path d="M39 43Q42 41 45 42M53 42Q57 40 60 43" fill="none" stroke={hair} stroke-width="1.6" stroke-linecap="round" />}
              <ellipse cx="42.5" cy="48" rx={(2.3 - 0.35 * turn).toFixed(2)} ry="2.8" fill="#2A2340">{!p.full && <animate {...blink} />}</ellipse>
              <ellipse cx="55.5" cy="48" rx="2.3" ry="2.8" fill="#2A2340">{!p.full && <animate {...blink} />}</ellipse>
              <circle cx="38" cy="54" r={(3.2 - 0.6 * turn).toFixed(2)} fill="#FF8FA3" opacity="0.45" />
              <circle cx="60" cy="54" r="3.2" fill="#FF8FA3" opacity="0.45" />
              <path d={p.full ? 'M44 55Q50 58 56 54Q53 64 48 61Q45 60 44 55Z' : 'M46 55 Q49 58 52 55'} fill={p.full ? '#692C40' : 'none'} stroke={p.full ? skinDark : '#2A2340'} stroke-width="1.4" stroke-linecap="round" />
            </g></g>
          </g>
          <g>
            {!p.full && <animateTransform attributeName="transform" type="rotate" values="-14 76 92;14 76 92;-14 76 92" dur="2s" begin={b} repeatCount="indefinite" />}
            <rect x="74" y="73" width="4" height="17" rx="2" fill="#3A3355" />
            <ellipse cx="76" cy="62" rx="9.5" ry="11.5" fill="#3A3355" />
            <ellipse cx="76" cy="62" rx="6.8" ry="8.8" fill={shade(shirt, 0.35)} />
            <path d="M76 53.2 A6.8 8.8 0 0 1 76 70.8 Z" fill={shade(shirt, 0.15)} />
            {p.full && <g fill="#28324A" opacity=".75"><circle cx="73" cy="59" r=".9" /><circle cx="78" cy="57" r=".9" /><circle cx="77" cy="62" r=".9" /><circle cx="73" cy="64" r=".9" /><circle cx="78" cy="66" r=".9" /></g>}
            <circle cx="76" cy="90" r="4.6" fill={skin} />
          </g>
        </g>
      </svg>
    </div>
  )
}

// ---------- Layout ----------

export function useViewport() {
  const read = () => ({ w: window.innerWidth, h: window.innerHeight })
  const [v, set] = useState(read)
  useEffect(() => {
    const h = () => set(read())
    window.addEventListener('resize', h)
    window.addEventListener('orientationchange', h)
    return () => { window.removeEventListener('resize', h); window.removeEventListener('orientationchange', h) }
  }, [])
  return { ...v, portrait: v.h > v.w }
}

/** A fixed design canvas (844 x 390 by default) scaled to fit the screen and centred, like the app's DesignFrame. */
export function Frame(p: { w?: number; h?: number; children: ComponentChildren; class?: string }) {
  const v = useViewport()
  const w = p.w ?? 844, h = p.h ?? 390
  const k = Math.min(v.w / w, v.h / h)
  return (
    <div class={`frame ${p.class ?? ''}`} style={{ width: w, height: h, transform: `translate(-50%, -50%) scale(${k})` }}>{p.children}</div>
  )
}

/** The diagonal blue / violet / red background with its pulsing light band. */
export const Bg = (p: { still?: boolean }) => <div class={`pop-bg ${p.still ? 'still' : ''}`} aria-hidden="true"><i /></div>

export const Logo = (p: { width: number }) => (
  <img class="logo" src={img('padelpop-logo.png')} alt="PadelPop" style={{ width: p.width, height: p.width * 274 / 1258 }} />
)

export const Play = (p: { size?: number; color?: string }) => (
  <svg aria-hidden="true" width={p.size ?? 30} height={p.size ?? 30} viewBox="0 0 24 24" fill={p.color ?? C.voltInk}><path d="M7 4.5v15l13-7.5z" /></svg>
)

/** The big volt action: slanted, darker shade under it, play mark. */
export function VoltButton(p: { title: string; sub?: string; onClick: () => void; height?: number; size?: number; class?: string }) {
  return (
    <button class={`volt-btn it ${p.class ?? ''}`} style={{ height: p.height ?? 74 }} onClick={p.onClick}>
      <span class="col"><span style={{ fontSize: p.size ?? 30, lineHeight: 1 }}>{p.title}</span>{p.sub && <span class="sub">{p.sub}</span>}</span>
      <Play size={34} />
    </button>
  )
}

/** A slanted dark tile with a title and a smaller line under it. */
export function Tile(p: { title: string; sub: string; onClick: () => void; subColor?: string; height?: number; class?: string; label?: string }) {
  return (
    <button class={`tile-pop it ${p.class ?? ''}`} style={{ height: p.height ?? 56 }} onClick={p.onClick} aria-label={p.label}>
      <span class="t">{p.title}</span><span class="s" style={{ color: p.subColor ?? C.dim }}>{p.sub}</span>
    </button>
  )
}

export function Chip(p: { label: string; on: boolean; onClick: () => void; class?: string }) {
  return <button class={`pchip it ${p.on ? 'on' : ''} ${p.class ?? ''}`} aria-pressed={p.on} onClick={p.onClick}>{p.label}</button>
}

export function Switch(p: { on: boolean; label: string; set: (v: boolean) => void }) {
  return <button class={`pswitch ${p.on ? 'on' : ''}`} role="switch" aria-checked={p.on} aria-label={p.label} onClick={() => p.set(!p.on)}><i /></button>
}

export function Header(p: { title: string; back: () => void; children?: ComponentChildren; glow?: boolean }) {
  return (
    <div class="pop-head">
      <button class="pback" onClick={p.back} aria-label="Back">
        <svg aria-hidden="true" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="m15 18-6-6 6-6" /></svg>
      </button>
      <h1 class={`it ${p.glow ? 'glow' : ''}`}>{p.title}</h1>
      <span class="grow" />
      {p.children}
    </div>
  )
}

export const reducedMotion = () => matchMedia('(prefers-reduced-motion: reduce)').matches
