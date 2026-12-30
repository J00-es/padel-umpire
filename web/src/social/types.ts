// The shared shapes of PadelPop online. Training programs and video shorts post through these too (see api.ts).

export type Kind = 'match' | 'training' | 'video' | 'note'
export type Vis = 'public' | 'followers' | 'private'

export type Look = { skin: number; hair: number; kit: number; style: number }

export type User = {
  id: string; handle: string; name: string; bio: string
  /** Playtomic-style level, 0 to 7, as text ('' when not set). */
  level: string; club: string; side: '' | 'left' | 'right' | 'both'
  look: Look | null; at: number
  country?: string; avatar?: {style:string;skin:number;hair:number;kit:number}
}

export type Place = { name: string; lat?: number; lng?: number }
export type Vitals = { hrAvg?: number; hrMax?: number; kcal?: number; mins?: number }
export type Media = { type: 'image' | 'video'; url: string; poster?: string; w?: number; h?: number }

export type Post = {
  id: string; uid: string; kind: Kind; at: number; vis: Vis; title: string; text: string
  /** The kind's own payload: a packed match report, a training session, a video edit. At most 24 KB of JSON. */
  data: any
  place?: Place; vitals?: Vitals; media?: Media[]; tags?: string[]
  kudos: number; comments: number; mine: boolean
}

export type Comment = { id: string; uid: string; text: string; at: number }
export type Note = { t: 'follow' | 'kudos' | 'comment' | 'tag'; from: string; post?: string; at: number }

/** What a feature hands to the composer. The person picks who sees it, and whether place and heart rate go with it. */
export type Draft = {
  kind: Kind
  title: string
  text?: string
  data?: any
  /** Offered in the composer, unticked. Never sent unless the person ticks it. */
  vitals?: Vitals
  place?: Place
  media?: Media[]
  /** Takes heart rate (or anything else personal) out of `data` when the person leaves vitals unticked. */
  stripVitals?: (data: any) => any
  /** Shown above the composer: a preview of the card. */
  preview?: () => any
}
