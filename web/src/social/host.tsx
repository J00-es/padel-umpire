// The post-to-feed host lives at the root of the app, so any screen can open it with openComposer(draft).
// The sheet itself (in ./screens, with the feed) loads only when someone posts.
import { useEffect, useState } from 'preact/hooks'
import type { Lg } from '../i18n'
import { lazy } from '../lazy'
import { setComposerHost } from './api'
import type { MyCard } from './screens'
import type { Draft } from './types'

const Composer = lazy(() => import('./screens').then(m => m.Composer))

export function ComposerHost(p: { lg: Lg; say: (m: string) => void; card: MyCard }) {
  const [draft, setDraft] = useState<Draft | null>(null)
  useEffect(() => { setComposerHost(setDraft); return () => setComposerHost(null) }, [])
  if (!draft) return null
  return <Composer lg={p.lg} draft={draft} say={p.say} card={p.card} close={() => setDraft(null)} />
}
