// How each kind of post looks in the feed. Training programs and video shorts register their own:
//   registerCard('training', TrainingCard)
// A card gets the post and the viewer's language, and draws only the body (the author, kudos and comments are shared).
import type { ComponentType } from 'preact'
import { useMemo } from 'preact/hooks'
import type { Lg } from '../i18n'
import { momentum, story, teamStats, type Timeline } from '../insights/analyze'
import { f as fi, STORY, W, type Row } from '../insights/copy'
import { timelineOf } from '../insights/report'
import { unpack, type Packed } from '../insights/share'
import type { Kind, Post } from './types'

export type CardProps = { post: Post; lg: Lg; open?: () => void }
const registry: Partial<Record<Kind, ComponentType<CardProps>>> = {}

export function registerCard(kind: Kind, card: ComponentType<CardProps>) { registry[kind] = card }
export const cardFor = (kind: Kind): ComponentType<CardProps> => registry[kind] ?? NoteCard

const BLUE = '#2F8BFF', RED = '#FF3550'

/** The match inside a post, ready for the insights report. Null when the data is not a match. */
export function matchOf(post: Post): { record: any; level: string; watch: any } | null {
  if (post.kind !== 'match' || !post.data?.w) return null
  try { return unpack(post.data as Packed) } catch { return null }
}

function Spark(p: { tl: Timeline }) {
  const m = momentum(p.tl)
  if (m.length < 2) return null
  const max = Math.max(3, ...m.map(Math.abs))
  const w = 300, h = 56
  const pts = m.map((v, i) => `${(i / (m.length - 1) * w).toFixed(1)},${(h / 2 - v / max * (h / 2 - 3)).toFixed(1)}`)
  return (
    <svg class="sc-spark" viewBox={`0 0 ${w} ${h}`} preserveAspectRatio="none" aria-hidden="true">
      <defs>
        <clipPath id="sc-top"><rect x="0" y="0" width={w} height={h / 2} /></clipPath>
        <clipPath id="sc-bot"><rect x="0" y={h / 2} width={w} height={h / 2} /></clipPath>
      </defs>
      <line x1="0" x2={w} y1={h / 2} y2={h / 2} stroke="#3A2F66" stroke-width="1" />
      <polyline points={pts.join(' ')} fill="none" stroke={BLUE} stroke-width="2.5" clip-path="url(#sc-top)" vector-effect="non-scaling-stroke" />
      <polyline points={pts.join(' ')} fill="none" stroke={RED} stroke-width="2.5" clip-path="url(#sc-bot)" vector-effect="non-scaling-stroke" />
    </svg>
  )
}

export function MatchCard(p: CardProps) {
  const m = useMemo(() => matchOf(p.post), [p.post.id])
  const tl = useMemo(() => { try { return m ? timelineOf(m.record, p.lg) : null } catch { return null } }, [m, p.lg])
  if (!tl) return <NoteCard {...p} />
  const st = story(tl, teamStats(tl, 'US'), teamStats(tl, 'THEM'))
  const L = tl.lineup
  const row = (us: boolean) => {
    const names = (us ? [L.usLeft, L.usRight] : [L.themLeft, L.themRight]).filter(n => n?.trim()).join(' · ')
    const won = tl.winner === (us ? 'US' : 'THEM')
    return (
      <div class={`sc-row ${won ? 'won' : ''}`}>
        <i style={{ background: us ? BLUE : RED }} />
        <span class="sc-team"><b class="it">{(us ? tl.nameUs : tl.nameThem).toUpperCase()}</b>{names && <small>{names}</small>}</span>
        {tl.sets.map(s => <span class="sc-set it">{us ? s.us : s.them}{(us ? s.tbUs : s.tbThem) != null && <sup>{us ? s.tbUs : s.tbThem}</sup>}</span>)}
        {!tl.winner && <span class="sc-set it now">{us ? tl.gamesUs : tl.gamesThem}</span>}
      </div>
    )
  }
  return (
    <button class="sc-match plain" onClick={p.open}>
      {row(true)}
      {row(false)}
      <Spark tl={tl} />
      <p class="sc-story">{fi(p.lg, (STORY[st.key] ?? STORY.won) as Row, ...st.args)}</p>
      {!tl.winner && <span class="ptag it">{fi(p.lg, W.unfinished as Row)}</span>}
    </button>
  )
}

/** Words only, and the fallback for a kind this version of the app does not know yet. */
export function NoteCard(p: CardProps) {
  const media = p.post.media?.[0]
  return (
    <div class="sc-note">
      {media?.type === 'image' && <img class="sc-media" src={media.url} alt="" loading="lazy" />}
      {media?.type === 'video' && <video class="sc-media" src={media.url} poster={media.poster} controls playsInline preload="none" />}
    </div>
  )
}

registerCard('match', MatchCard)
registerCard('note', NoteCard)
