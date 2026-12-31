import {Art} from '../beta-scenes'
import {presentationMode} from '../world'
// PadelPop online: the feed, profiles, comments, alerts, joining, and the "post to feed" sheet.
import type { ComponentChildren } from 'preact'
import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { Lg } from '../i18n'
import { Avatar, Bg, Chip, Header, HAIRS, KITS, Logo, SKINS, STYLES, VoltButton, lookForName, type Look as KitLook } from '../kit'
import { inApp } from '../native'
import { Insights } from '../insights/report'
import { shareOrCopy } from '../insights/share'
import {
  ApiError, addPasskey, call, finishGoogle, googleButton, openComposer, signInGoogle, passkeysWork, postLink, profileLink, recover, refreshMe, setComposerHost, setSession,
  onAppSignin, sendToApp, signIn, signInWithBrowser, signOut, signUp, useMe,
} from './api'
import { cardFor, matchOf } from './cards'
import { f, O, type Row } from './copy'
import type { Comment, Draft, Look, Note, Post, User, Vis } from './types'
import './social.css'

type Users = Record<string, User>
type Say = (m: string) => void
const t = (lg: Lg, row: Row | readonly string[], ...a: (string | number)[]) => f(lg, row as Row, ...a)

export function errText(lg: Lg, e: unknown): string {
  const c = e instanceof ApiError ? e.code : (e as any)?.name === 'NotAllowedError' ? 'cancelled' : ''
  const map: Record<string, Row> = {
    offline: O.offline, auth: O.again, slow: O.slow, recover: O.badKey, unknown: O.unknownKey, setup: O.setup, taken: O.handleTaken,
    handle: O.handleHint, cancelled: O.cancelled, nouser: O.noUser, nopost: O.noPost, linked: O.linked, google: O.googleFail, expired: O.expired, nogoogle: O.setup,
  }
  return t(lg, map[c] ?? O.failed)
}

export const lookOf = (u: Pick<User, 'look' | 'handle'>): KitLook => u.look
  ? { skin: SKINS[u.look.skin] ?? SKINS[1], hair: HAIRS[u.look.hair] ?? HAIRS[1], shirt: KITS[u.look.kit] ?? KITS[0], style: STYLES[u.look.style] ?? 'short' }
  : lookForName(u.handle, KITS[2])

function Face(p: { u?: User; size: number; onClick?: () => void }) {
  if (!p.u) return <span class="sc-face" style={{ width: p.size, height: p.size }} />
  const el = <Avatar look={lookOf(p.u)} size={p.size} bg="#241C45" label={p.u.name} />
  return p.onClick ? <button class="plain sc-face" onClick={p.onClick}>{el}</button> : el
}

function ago(lg: Lg, at: number) {
  const s = (Date.now() - at) / 1000
  if (s < 60) return t(lg, O.now)
  if (s < 3600) return t(lg, O.minAgo, Math.floor(s / 60))
  if (s < 86400) return t(lg, O.hAgo, Math.floor(s / 3600))
  if (s < 7 * 86400) return t(lg, O.dAgo, Math.floor(s / 86400))
  return new Date(at).toLocaleDateString()
}

// ---------- Navigation inside the online part ----------

type Tab = 'following' | 'everyone' | 'you' | 'alerts'
type Route =
  | { v: 'tabs' } | { v: 'user'; handle: string } | { v: 'post'; id: string } | { v: 'report'; post: Post }
  | { v: 'edit' } | { v: 'people'; handle: string; which: 'followers' | 'following' } | { v: 'search' } | { v: 'key'; key: string }

export type MyCard = { name: string; level: string; look: Look }

export function Social(p: { avatarLogin?: boolean; onAvatarReady?: () => void; lg: Lg; back: () => void; start?: { user?: string; post?: string; app?: string } | null; say: Say; card: MyCard }) {
  const { lg } = p
  const me = useMe()
  const [tab, setTab] = useState<Tab>(me || p.avatarLogin ? 'following' : 'everyone')
  const [stack, setStack] = useState<Route[]>(() => [{ v: 'tabs' }, ...(p.avatarLogin ? [] : p.start?.user ? [{ v: 'user', handle: p.start.user } as Route] : p.start?.post ? [{ v: 'post', id: p.start.post } as Route] : [])])
  const [unread, setUnread] = useState(0)
  const route = stack[stack.length - 1]
  useEffect(()=>{
    if (p.avatarLogin && me && route.v==='tabs') p.onAvatarReady?.()
  },[p.avatarLogin,me?.id,route.v])
  const push = (r: Route) => setStack([...stack, r])
  const pop = () => { if (stack.length > 1) setStack(stack.slice(0, -1)); else p.back() }
  const nav = { user: (h: string) => push({ v: 'user', handle: h }), post: (id: string) => push({ v: 'post', id }), report: (post: Post) => push({ v: 'report', post }) }

  useEffect(() => { refreshMe().then(r => setUnread(r?.unread ?? 0)).catch(() => {}) }, [me?.id])
  // Back from a /u/ or /p/ link goes to the app's own address.
  useEffect(() => () => { if (/^\/(u|p|app-signin)\b/.test(location.pathname)) history.replaceState(null, '', import.meta.env.BASE_URL) }, [])
  // In the app: signed in from the browser.
  useEffect(() => onAppSignin(u => { setTab('following'); p.say(t(lg, O.signedInApp, u.handle)) }), [lg])

  let body: ComponentChildren
  switch (route.v) {
    case 'user': body = <UserPage lg={lg} handle={route.handle} nav={nav} back={pop} say={p.say} edit={() => push({ v: 'edit' })} people={(which) => push({ v: 'people', handle: route.handle, which })} />; break
    case 'post': body = <PostPage lg={lg} id={route.id} nav={nav} back={pop} say={p.say} />; break
    case 'report': {
      const m = matchOf(route.post)
      body = m && <Insights lg={lg} record={m.record} level={m.level} watch={m.watch} shared say={p.say} header={<Header title={route.post.title.toUpperCase()} back={pop} />} />
      break
    }
    case 'edit': body = <EditProfile lg={lg} back={pop} say={p.say} card={p.card} newKey={k => setStack([...stack.slice(0, -1), { v: 'key', key: k }])} />; break
    case 'people': body = <People lg={lg} handle={route.handle} which={route.which} nav={nav} back={pop} />; break
    case 'search': body = <Search lg={lg} nav={nav} back={pop} />; break
    case 'key': body = <RecoveryKey lg={lg} k={route.key} done={pop} say={p.say} />; break
    default: body = (
      <div class="cards">
        <Header title={p.avatarLogin ? (lg==='ES'?'CREAR AVATAR':'CREATE AVATAR') : t(lg, O.feed)} back={p.back}>
          {!p.avatarLogin && me && <button class="pchip it" aria-label={lg==='ES'?'Crear publicación':'Create post'} onClick={()=>openComposer({kind:'note',title:''})}>+</button>}
          {!p.avatarLogin && <button class="pchip it" onClick={() => push({ v: 'search' })} aria-label={t(lg, O.findPlayers)}>⌕</button>}
        </Header>
        {p.avatarLogin&&!me&&<Art scene="profile"/>}{p.avatarLogin&&!me&&presentationMode()==='arcade'&&<button class="slant it" onClick={()=>p.onAvatarReady?.()}><span>{lg==='ES'?'CREAR COMO INVITADO':'CREATE AS GUEST'}</span><small>{lg==='ES'?'Solo en este navegador':'Saved in this browser'}</small></button>}
        {!p.avatarLogin && <div class="sc-tabs" role="tablist">
          {(['following', 'everyone', 'you', 'alerts'] as Tab[]).map(x =>
            <button role="tab" aria-selected={tab === x} class={`it ${tab === x ? 'on' : ''}`} onClick={() => { setTab(x); if (x === 'alerts') setUnread(0) }}>
              {t(lg, O.tabs[x])}{x === 'alerts' && unread > 0 && <i class="sc-dot">{unread}</i>}
            </button>)}
        </div>}
        {!p.avatarLogin && p.start?.app && <ToApp lg={lg} state={p.start.app} say={p.say} />}
        {tab === 'everyone' ? <>
          {!me && <Join lg={lg} card={p.card} say={p.say} compact onKey={k => push({ v: 'key', key: k })} />}
          <FeedList lg={lg} op="explore" nav={nav} say={p.say} />
        </> : !me ? <Join lg={lg} card={p.card} say={p.say} onKey={k => push({ v: 'key', key: k })} />
          : p.avatarLogin ? null : tab === 'following' ? <FeedList lg={lg} op="feed" nav={nav} say={p.say} empty={<VoltButton title={t(lg, O.findPlayers)} onClick={() => push({ v: 'search' })} height={60} size={22} />} />
          : tab === 'you' ? <UserPage lg={lg} handle={me.handle} nav={nav} embedded say={p.say} edit={() => push({ v: 'edit' })} people={(which) => push({ v: 'people', handle: me.handle, which })} />
          : <Alerts lg={lg} nav={nav} />}
      </div>
    )
  }
  return (
    <div class="pop">
      <Bg still />
      <div class="pop-scroll">{body}</div>
    </div>
  )
}

type Nav = { user: (h: string) => void; post: (id: string) => void; report: (p: Post) => void }

// ---------- Joining ----------

function Join(p: { lg: Lg; card: MyCard; say: Say; compact?: boolean; onKey: (k: string) => void }) {
  const { lg } = p
  const [mode, setMode] = useState<'start' | 'new' | 'recover' | 'gnew'>('start')
  const [ticket, setTicket] = useState('')
  const [hasGoogle, setHasGoogle] = useState(false)
  const gBox = useRef<HTMLDivElement>(null)
  const [handle, setHandle] = useState(() => p.card.name.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 20))
  const [name, setName] = useState(p.card.name)
  const [key, setKey] = useState('')
  const [free, setFree] = useState<boolean | null>(null)
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState('')
  const [waiting, setWaiting] = useState(false)
  const valid = /^[a-z0-9_]{3,20}$/.test(handle)

  useEffect(() => {
    if (mode !== 'start' || !gBox.current) return
    googleButton(gBox.current, lg.toLowerCase(), credential => run(async () => {
      const r = await signInGoogle(credential)
      if ('me' in r) { p.say('@' + r.me.handle); return }
      setTicket(r.ticket)
      if (r.name && !name) setName(r.name)
      setMode('gnew')
    })).then(setHasGoogle).catch(() => setHasGoogle(false))
  }, [mode])

  useEffect(() => {
    if ((mode !== 'new' && mode !== 'gnew') || !valid) { setFree(null); return }
    const id = setTimeout(() => call<{ ok: boolean }>('check', { handle }).then(r => setFree(r.ok)).catch(() => setFree(null)), 350)
    return () => clearTimeout(id)
  }, [handle, mode])

  const run = async (fn: () => Promise<void>) => {
    if (busy) return
    setBusy(true); setErr('')
    try { await fn() } catch (e) { setErr(errText(lg, e)) } finally { setBusy(false) }
  }

  // In the Android app passkeys need the browser: sign in there and it sends the session back. The recovery key
  // works right here.
  if (inApp && mode !== 'recover') return (
    <div class="pcard sc-join">
      <h2 class="it">{t(lg, O.join)}</h2>
      <p>{presentationMode()==='arcade'?(lg==='ES'?'Solo tú necesitas una cuenta. Los jugadores de prueba y los torneos se guardan en este navegador.':'Only you need an account. Test players and cups are saved in this browser.'):t(lg, O.joinIntro)}</p>
      <p>{t(lg, waiting ? O.waitWeb : O.inApp)}</p>
      <VoltButton title={t(lg, O.openWeb)} sub={t(lg, O.openWebSub)} height={64} size={22} onClick={() => { signInWithBrowser(); setWaiting(true) }} />
      <button class="plain sc-link" onClick={() => setMode('recover')}>{t(lg, O.lost)}</button>
    </div>
  )

  return (
    <div class="pcard sc-join">
      <h2 class="it">{t(lg, O.join)}</h2>
      {mode === 'start' && <>
        <p>{presentationMode()==='arcade'?(lg==='ES'?'Solo tú necesitas una cuenta. Los jugadores de prueba y los torneos se guardan en este navegador.':'Only you need an account. Test players and cups are saved in this browser.'):t(lg, O.joinIntro)}</p>
        <div ref={gBox} class="sc-google" />
        {hasGoogle && <p class="hint sc-or">{t(lg, O.orPasskey)}</p>}
        <VoltButton title={t(lg, O.create)} sub={t(lg, O.createSub)} height={64} size={22} onClick={() => setMode('new')} />
        <button class="slant it" disabled={busy} onClick={() => run(async () => {
          if (!passkeysWork()) throw new Error('nopk')
          const u = await signIn()
          p.say('@' + u.handle)
        })}><span>{busy ? '…' : t(lg, O.haveAccount)}</span><small>{t(lg, O.haveAccountSub)}</small></button>
        <button class="plain sc-link" onClick={() => setMode('recover')}>{t(lg, O.lost)}</button>
        <a class="sc-link" href="/privacy.html">{t(lg, O.privacy)}</a>
      </>}
      {mode === 'new' && <>
        <label class="sc-label it">{t(lg, O.handle)}
          <span class="sc-at"><b>@</b><input class="sc-in" value={handle} maxLength={20} autocapitalize="off" autocomplete="username" spellcheck={false}
            onInput={e => setHandle((e.target as HTMLInputElement).value.toLowerCase().replace(/[^a-z0-9_]/g, ''))} /></span>
        </label>
        <p class={`sc-check ${free === false ? 'bad' : free ? 'ok' : ''}`}>{!valid ? t(lg, O.handleHint) : free === false ? t(lg, O.handleTaken) : free ? t(lg, O.handleFree) : ' '}</p>
        <label class="sc-label it">{t(lg, O.yourName)}
          <input class="sc-in" value={name} maxLength={40} autocomplete="name" onInput={e => setName((e.target as HTMLInputElement).value)} />
        </label>
        <p>{t(lg, O.joinPrivacy)}</p>
        <VoltButton title={busy ? '…' : t(lg, O.create)} sub={t(lg, O.createSub)} height={64} size={22} onClick={() => run(async () => {
          if (!valid || free === false) throw new ApiError(!valid ? 'handle' : 'taken', 400)
          if (!passkeysWork()) throw new Error('nopk')
          const key = await signUp(handle, { name: name.trim() || handle, level: p.card.level, look: p.card.look })
          p.onKey(key)
        })} />
        <button class="plain sc-link" onClick={() => setMode('start')}>{t(lg, O.cancel)}</button>
      </>}
      {mode === 'gnew' && <>
        <p>{t(lg, O.pickHandle)}</p>
        <label class="sc-label it">{t(lg, O.handle)}
          <span class="sc-at"><b>@</b><input class="sc-in" value={handle} maxLength={20} autocapitalize="off" autocomplete="username" spellcheck={false}
            onInput={e => setHandle((e.target as HTMLInputElement).value.toLowerCase().replace(/[^a-z0-9_]/g, ''))} /></span>
        </label>
        <p class={`sc-check ${free === false ? 'bad' : free ? 'ok' : ''}`}>{!valid ? t(lg, O.handleHint) : free === false ? t(lg, O.handleTaken) : free ? t(lg, O.handleFree) : ' '}</p>
        <label class="sc-label it">{t(lg, O.yourName)}
          <input class="sc-in" value={name} maxLength={40} autocomplete="name" onInput={e => setName((e.target as HTMLInputElement).value)} />
        </label>
        <p>{t(lg, O.joinPrivacy)}</p>
        <VoltButton title={busy ? '…' : t(lg, O.create)} height={60} size={22} onClick={() => run(async () => {
          if (!valid || free === false) throw new ApiError(!valid ? 'handle' : 'taken', 400)
          const u = await finishGoogle(ticket, handle, { name: name.trim() || handle, level: p.card.level, look: p.card.look })
          p.say('@' + u.handle)
        })} />
        <button class="plain sc-link" onClick={() => setMode('start')}>{t(lg, O.cancel)}</button>
      </>}
      {mode === 'recover' && <>
        <label class="sc-label it">{t(lg, O.handle)}
          <span class="sc-at"><b>@</b><input class="sc-in" value={handle} maxLength={20} autocapitalize="off" spellcheck={false} onInput={e => setHandle((e.target as HTMLInputElement).value.toLowerCase())} /></span>
        </label>
        <label class="sc-label it">{t(lg, O.recoveryKey)}
          <input class="sc-in mono" value={key} maxLength={24} autocapitalize="off" autocomplete="off" spellcheck={false} placeholder="abcd-efgh-jkmn-pqrs" onInput={e => setKey((e.target as HTMLInputElement).value)} />
        </label>
        <VoltButton title={busy ? '…' : t(lg, O.signIn)} height={56} size={20} onClick={() => run(async () => { const u = await recover(handle, key); p.say('@' + u.handle) })} />
        <button class="plain sc-link" onClick={() => setMode('start')}>{t(lg, O.cancel)}</button>
      </>}
      {err && <p class="sc-err">{err === t(lg, O.failed) && !passkeysWork() ? t(lg, O.noPasskeys) : err}</p>}
    </div>
  )
}

/** On the website, opened from the Android app's "sign in with the browser": sends a session back to the app. */
function ToApp(p: { lg: Lg; state: string; say: Say }) {
  const { lg } = p
  const me = useMe()
  const [busy, setBusy] = useState(false)
  const [sent, setSent] = useState(false)
  if (inApp) return null
  return (
    <div class="pcard sc-join">
      <h2 class="it">PADELPOP APP</h2>
      <p>{t(lg, sent ? O.toAppDone : O.toAppIntro)}</p>
      {me && <VoltButton title={busy ? '…' : t(lg, O.toApp)} sub={t(lg, O.toAppSub, me.handle)} height={64} size={22} onClick={async () => {
        if (busy) return
        setBusy(true)
        try { await sendToApp(p.state); setSent(true) } catch (e) { p.say(errText(lg, e)) } finally { setBusy(false) }
      }} />}
    </div>
  )
}

function RecoveryKey(p: { lg: Lg; k: string; done: () => void; say: Say }) {
  const { lg } = p
  return (
    <div class="cards">
      <div class="pcard sc-key">
        <h2 class="it">{t(lg, O.saveKey)}</h2>
        <p>{t(lg, O.saveKeyHint)}</p>
        <code class="sc-keytext">{p.k}</code>
        <button class="slant it" onClick={async () => { await navigator.clipboard?.writeText(p.k); p.say(t(lg, O.copied)) }}><span>{t(lg, O.copy)}</span></button>
        <VoltButton title={t(lg, O.savedIt)} height={56} size={20} onClick={p.done} />
      </div>
    </div>
  )
}

// ---------- Feed ----------

function FeedList(p: { lg: Lg; op: 'feed' | 'explore'; nav: Nav; say: Say; empty?: ComponentChildren }) {
  const { lg } = p
  const [posts, setPosts] = useState<Post[] | null>(null)
  const [users, setUsers] = useState<Users>({})
  const [next, setNext] = useState<number | null>(null)
  const [err, setErr] = useState('')
  const load = async (before?: number) => {
    try {
      const r = await call<{ posts: Post[]; users: Users; next: number | null }>(p.op, undefined, { before })
      setUsers(u => ({ ...u, ...r.users }))
      setPosts(old => before ? [...(old ?? []), ...r.posts] : r.posts)
      setNext(r.next); setErr('')
    } catch (e) { setErr(errText(lg, e)); if (!before) setPosts([]) }
  }
  useEffect(() => { setPosts(null); void load() }, [p.op])
  if (!posts) return <p class="hint">{t(lg, O.loading)}</p>
  return <>
    {err && <p class="sc-err">{err}</p>}
    {!posts.length && !err && <><p class="hint">{t(lg, p.op === 'feed' ? O.emptyFeed : O.emptyPublic)}</p>{p.empty}</>}
    {posts.map(x => <PostCard key={x.id} lg={lg} post={x} users={users} nav={p.nav} say={p.say} gone={() => setPosts(posts.filter(y => y.id !== x.id))} />)}
    {next && <button class="slant it" onClick={() => load(next)}><span>{t(lg, O.more)}</span></button>}
  </>
}

function PostCard(p: { lg: Lg; post: Post; users: Users; nav: Nav; say: Say; gone: () => void; full?: boolean; onComment?: () => void }) {
  const { lg } = p
  const me = useMe()
  const [post, setPost] = useState(p.post)
  const [menu, setMenu] = useState(false)
  const u = p.users[post.uid]
  const Card = cardFor(post.kind)
  const open = () => post.kind === 'match' && matchOf(post) ? p.nav.report(post) : p.nav.post(post.id)
  const kudos = async () => {
    if (!me) return
    const on = !post.mine
    setPost({ ...post, mine: on, kudos: post.kudos + (on ? 1 : -1) })
    try { const r = await call<{ kudos: number }>('kudos', { id: post.id, on }); setPost(x => ({ ...x, kudos: r.kudos })) } catch (e) { p.say(errText(lg, e)) }
  }
  const tagged = (post.tags ?? []).map(id => p.users[id]).filter(Boolean)
  return (
    <article class="pcard sc-post">
      <div class="sc-head">
        <Face u={u} size={40} onClick={() => u && p.nav.user(u.handle)} />
        <button class="plain sc-who" onClick={() => u && p.nav.user(u.handle)}>
          <b>{u?.name ?? '…'}</b>
          <small>@{u?.handle} · {ago(lg, post.at)}{post.place ? ` · ${post.place.name}` : ''} · {t(lg, O.vis[post.vis])}</small>
        </button>
        <button class="plain sc-more" aria-label="More" onClick={() => setMenu(!menu)}>⋯</button>
      </div>
      {menu && <div class="sc-menu">
        <button class="plain" onClick={async () => { setMenu(false); const r = await shareOrCopy(post.title, postLink(post.id)); if (r === 'copied') p.say(t(lg, O.linkCopied)) }}>{t(lg, O.sharePost)}</button>
        {me?.id === post.uid ? <button class="plain bad" onClick={async () => {
          if (!confirm(t(lg, O.deleteAsk))) return
          try { await call('delete', { id: post.id }); p.gone() } catch (e) { p.say(errText(lg, e)) }
        }}>{t(lg, O.deletePost)}</button>
          : me && <button class="plain bad" onClick={async () => {
            const why = prompt(t(lg, O.reportWhy)); if (why == null) return
            setMenu(false)
            try { await call('report', { id: post.id, why }); p.say(t(lg, O.reported)) } catch (e) { p.say(errText(lg, e)) }
          }}>{t(lg, O.reportPost)}</button>}
      </div>}
      {post.title && <h3 class="it sc-title">{post.title}</h3>}
      {post.text && <p class="sc-text">{post.text}</p>}
      <Card post={post} lg={lg} open={open} />
      {(post.vitals || tagged.length > 0) && <p class="sc-meta">
        {post.vitals?.hrAvg ? <span class="hr">{t(lg, O.hr, post.vitals.hrAvg, post.vitals.hrMax ?? '-')}</span> : null}
        {post.vitals?.mins ? <span>{t(lg, O.mins, post.vitals.mins)}</span> : null}
        {post.vitals?.kcal ? <span>{t(lg, O.kcal, post.vitals.kcal)}</span> : null}
        {tagged.length > 0 && <span>{t(lg, O.with, '')}{tagged.map(x => <button class="plain sc-tag" onClick={() => p.nav.user(x.handle)}>@{x.handle}</button>)}</span>}
      </p>}
      <div class="sc-actions">
        <button class={`pchip it ${post.mine ? 'on' : ''}`} disabled={!me} aria-pressed={post.mine} onClick={kudos}>👏 {post.kudos || ''}</button>
        <button class="pchip it" onClick={() => p.onComment ? p.onComment() : p.nav.post(post.id)}>💬 {post.comments || ''}</button>
        <span class="grow" />
        {post.kind === 'match' && !p.full && matchOf(post) && <button class="pchip it" onClick={open}>{t(lg, O.openReport)}</button>}
      </div>
    </article>
  )
}

function PostPage(p: { lg: Lg; id: string; nav: Nav; back: () => void; say: Say }) {
  const { lg } = p
  const me = useMe()
  const [post, setPost] = useState<Post | null | 'gone'>(null)
  const [users, setUsers] = useState<Users>({})
  const [comments, setComments] = useState<Comment[]>([])
  const [text, setText] = useState('')
  const input = useRef<HTMLTextAreaElement>(null)
  useEffect(() => {
    call<{ posts: Post[]; users: Users }>('post', undefined, { id: p.id }).then(r => { setPost(r.posts[0] ?? 'gone'); setUsers(u => ({ ...u, ...r.users })) }).catch(() => setPost('gone'))
    call<{ comments: Comment[]; users: Users }>('comments', undefined, { id: p.id }).then(r => { setComments(r.comments); setUsers(u => ({ ...u, ...r.users })) }).catch(() => {})
  }, [p.id])
  const send = async () => {
    const s = text.trim(); if (!s) return
    try {
      const r = await call<{ comment: Comment; user: User }>('comment', { id: p.id, text: s })
      setComments([...comments, r.comment]); setUsers({ ...users, [r.user.id]: r.user }); setText('')
    } catch (e) { p.say(errText(lg, e)) }
  }
  return (
    <div class="cards">
      <Header title={t(lg, O.comment)} back={p.back} />
      {post === null ? <p class="hint">{t(lg, O.loading)}</p> : post === 'gone' ? <p class="hint">{t(lg, O.noPost)}</p> : <>
        <PostCard lg={lg} post={post} users={users} nav={p.nav} say={p.say} gone={p.back} onComment={() => input.current?.focus()} />
        <div class="pcard sc-comments">
          {!comments.length && <p>{t(lg, O.noComments)}</p>}
          {comments.map(c => {
            const u = users[c.uid]
            return (
              <div class="sc-comment">
                <Face u={u} size={30} onClick={() => u && p.nav.user(u.handle)} />
                <div><b>{u?.name ?? '…'}</b> <small>{ago(lg, c.at)}</small><p>{c.text}</p></div>
                {(me?.id === c.uid || me?.id === post.uid) && <button class="plain sc-x" aria-label="Delete" onClick={async () => {
                  await call('uncomment', { id: post.id, cid: c.id }).catch(() => {}); setComments(comments.filter(x => x.id !== c.id))
                }}>✕</button>}
              </div>
            )
          })}
          {me && <div class="sc-write">
            <textarea ref={input} class="sc-in" rows={2} maxLength={500} placeholder={t(lg, O.writeComment)} value={text} onInput={e => setText((e.target as HTMLTextAreaElement).value)} />
            <button class="pchip on it" onClick={send}>{t(lg, O.send)}</button>
          </div>}
        </div>
      </>}
    </div>
  )
}

// ---------- Profiles ----------

type UserRes = { user: User; following: number; followers: number; postCount: number; isFollowing: boolean; blocked: boolean; posts: Post[]; users: Users; next: number | null }

function UserPage(p: { lg: Lg; handle: string; nav: Nav; back?: () => void; embedded?: boolean; say: Say; edit: () => void; people: (w: 'followers' | 'following') => void }) {
  const { lg } = p
  const me = useMe()
  const [r, setR] = useState<UserRes | null | 'gone'>(null)
  const load = () => call<UserRes>('user', undefined, { h: p.handle }).then(setR).catch(() => setR('gone'))
  useEffect(() => { setR(null); void load() }, [p.handle])
  const mine = me?.handle === p.handle
  const head = p.embedded ? null : <Header title={'@' + p.handle} back={p.back!} />
  if (r === null) return <div class="cards">{head}<p class="hint">{t(lg, O.loading)}</p></div>
  if (r === 'gone') return <div class="cards">{head}<p class="hint">{t(lg, O.noUser)}</p></div>
  const u = r.user
  const follow = async () => {
    const on = !r.isFollowing
    setR({ ...r, isFollowing: on, followers: r.followers + (on ? 1 : -1) })
    try { await call('follow', { uid: u.id, on }) } catch (e) { p.say(errText(lg, e)); void load() }
  }
  const body = (
    <>
      <div class="pcard sc-profile">
        <div class="row">
          <Avatar look={lookOf(u)} size={84} bg="#241C45" label={u.name} />
          <div class="sc-pname">
            <h2 class="it">{u.name}</h2>
            <small>@{u.handle}</small>
            <span class="sc-badges">
              {u.level && <span class="ptag it">{t(lg, O.level, u.level)}</span>}
              {u.side && <span class="ptag it">{t(lg, O.side[u.side])}</span>}
            </span>
          </div>
        </div>
        {u.club && <p>📍 {u.club}</p>}
        {u.bio && <p class="sc-text">{u.bio}</p>}
        <div class="sc-counts">
          <span><b>{r.postCount}</b> {t(lg, O.posts)}</span>
          <button class="plain" onClick={() => p.people('followers')}><b>{r.followers}</b> {t(lg, O.followers)}</button>
          <button class="plain" onClick={() => p.people('following')}><b>{r.following}</b> {t(lg, O.followingN)}</button>
        </div>
        <div class="sc-actions">
          {mine ? <button class="pchip it" onClick={p.edit}>{t(lg, O.editProfile)}</button>
            : me && !r.blocked && <button class={`pchip it ${r.isFollowing ? '' : 'on'}`} onClick={follow}>{t(lg, r.isFollowing ? O.followingBtn : O.follow)}</button>}
          <button class="pchip it" onClick={async () => { const x = await shareOrCopy(u.name, profileLink(u.handle)); if (x === 'copied') p.say(t(lg, O.linkCopied)) }}>{t(lg, O.shareProfile)}</button>
          <span class="grow" />
          {me && !mine && <button class="pchip it" onClick={async () => {
            if (!r.blocked && !confirm(t(lg, O.blockAsk, u.handle))) return
            try { await call('block', { uid: u.id, on: !r.blocked }); void load() } catch (e) { p.say(errText(lg, e)) }
          }}>{t(lg, r.blocked ? O.unblock : O.block)}</button>}
        </div>
      </div>
      {r.posts.map(x => <PostCard key={x.id} lg={lg} post={x} users={r.users} nav={p.nav} say={p.say} gone={() => setR({ ...r, posts: r.posts.filter(y => y.id !== x.id), postCount: r.postCount - 1 })} />)}
      {!r.posts.length && <p class="hint">{t(lg, mine ? O.emptyFeed : O.emptyPublic)}</p>}
    </>
  )
  return p.embedded ? body : <div class="cards">{head}{body}</div>
}

function People(p: { lg: Lg; handle: string; which: 'followers' | 'following'; nav: Nav; back: () => void }) {
  const [list, setList] = useState<User[] | null>(null)
  useEffect(() => { call<{ users: User[] }>('people', undefined, { h: p.handle, which: p.which }).then(r => setList(r.users)).catch(() => setList([])) }, [p.handle, p.which])
  return (
    <div class="cards">
      <Header title={t(p.lg, p.which === 'followers' ? O.followers : O.followingN).toUpperCase()} back={p.back} />
      {list === null ? <p class="hint">{t(p.lg, O.loading)}</p> : list.map(u => <UserRow u={u} lg={p.lg} open={() => p.nav.user(u.handle)} />)}
    </div>
  )
}

function UserRow(p: { u: User; lg: Lg; open: () => void; right?: ComponentChildren }) {
  return (
    <div class="pcard sc-userrow">
      <button class="plain row" onClick={p.open}>
        <Face u={p.u} size={40} />
        <span class="sc-who"><b>{p.u.name}</b><small>@{p.u.handle}{p.u.level ? ' · ' + t(p.lg, O.level, p.u.level) : ''}{p.u.club ? ' · ' + p.u.club : ''}</small></span>
      </button>
      {p.right}
    </div>
  )
}

function Search(p: { lg: Lg; nav: Nav; back: () => void }) {
  const [q, setQ] = useState('')
  const [list, setList] = useState<User[]>([])
  useEffect(() => {
    if (!q.trim()) { setList([]); return }
    const id = setTimeout(() => call<{ users: User[] }>('search', undefined, { q }).then(r => setList(r.users)).catch(() => {}), 250)
    return () => clearTimeout(id)
  }, [q])
  return (
    <div class="cards">
      <Header title={t(p.lg, O.findPlayers)} back={p.back} />
      <input class="sc-in" autoFocus value={q} placeholder={t(p.lg, O.search)} autocapitalize="off" spellcheck={false} onInput={e => setQ((e.target as HTMLInputElement).value)} />
      {list.map(u => <UserRow u={u} lg={p.lg} open={() => p.nav.user(u.handle)} />)}
    </div>
  )
}

function Alerts(p: { lg: Lg; nav: Nav }) {
  const { lg } = p
  const [r, setR] = useState<{ notes: Note[]; users: Users } | null>(null)
  useEffect(() => { call<{ notes: Note[]; users: Users }>('notes').then(setR).catch(() => setR({ notes: [], users: {} })) }, [])
  if (!r) return <p class="hint">{t(lg, O.loading)}</p>
  if (!r.notes.length) return <p class="hint">{t(lg, O.noAlerts)}</p>
  const words = { follow: O.nFollow, kudos: O.nKudos, comment: O.nComment, tag: O.nTag }
  return <>{r.notes.map(n => {
    const u = r.users[n.from]
    if (!u) return null
    return (
      <div class="pcard sc-userrow">
        <button class="plain row" onClick={() => n.post ? p.nav.post(n.post) : p.nav.user(u.handle)}>
          <Face u={u} size={36} />
          <span class="sc-who"><b>{t(lg, words[n.t], u.handle)}</b><small>{ago(lg, n.at)}</small></span>
        </button>
      </div>
    )
  })}</>
}

function EditProfile(p: { lg: Lg; back: () => void; say: Say; card: MyCard; newKey: (k: string) => void }) {
  const { lg } = p
  const me = useMe() ?? ({} as User)
  const [v, setV] = useState({ name: me.name, bio: me.bio, level: me.level, club: me.club, side: me.side, look: me.look })
  const [del, setDel] = useState('')
  const [busy, setBusy] = useState(false)
  const set = (k: keyof typeof v) => (e: Event) => setV({ ...v, [k]: (e.target as HTMLInputElement).value })
  const run = async (fn: () => Promise<void>) => { if (busy) return; setBusy(true); try { await fn() } catch (e) { p.say(errText(lg, e)) } finally { setBusy(false) } }
  if (!me.id) return null
  return (
    <div class="cards">
      <Header title={t(lg, O.editProfile)} back={p.back} />
      <div class="pcard sc-edit">
        <div class="row">
          <Avatar look={lookOf({ ...me, look: v.look })} size={64} bg="#241C45" />
          <button class="plain sc-link" onClick={() => setV({ ...v, look: p.card.look, level: p.card.level || v.level, name: v.name || p.card.name })}>{t(lg, O.useCard)}</button>
        </div>
        <label class="sc-label it">{t(lg, O.name)}<input class="sc-in" value={v.name} maxLength={40} onInput={set('name')} /></label>
        <label class="sc-label it">{t(lg, O.bio)}<textarea class="sc-in" rows={2} value={v.bio} maxLength={200} onInput={set('bio')} /></label>
        <label class="sc-label it">{t(lg, O.levelField)}<input class="sc-in" inputMode="decimal" value={v.level} maxLength={4} onInput={set('level')} /></label>
        <label class="sc-label it">{t(lg, O.club)}<input class="sc-in" value={v.club} maxLength={60} onInput={set('club')} /></label>
        <span class="sc-label it">{t(lg, O.sideField)}</span>
        <div class="chips">{(['left', 'right', 'both'] as const).map(s => <Chip label={t(lg, O[s])} on={v.side === s} onClick={() => setV({ ...v, side: v.side === s ? '' : s })} />)}</div>
        <VoltButton title={busy ? '…' : t(lg, O.save)} height={56} size={20} onClick={() => run(async () => {
          const r = await call<{ me: User }>('profile', v); setSession(undefined, r.me); p.say(t(lg, O.saved)); p.back()
        })} />
      </div>
      <div class="pcard sc-edit">
        <h2 class="it">{t(lg, O.account)}</h2>
        <LinkGoogle lg={lg} say={p.say} />
        {passkeysWork() && <button class="slant it" onClick={() => run(async () => { await addPasskey(); p.say(t(lg, O.keyAdded)) })}><span>{t(lg, O.addKey)}</span></button>}
        <button class="slant it" onClick={() => run(async () => { const r = await call<{ recovery: string }>('newrecovery', {}); p.newKey(r.recovery) })}><span>{t(lg, O.newKey)}</span></button>
        <button class="slant it" onClick={() => run(async () => {
          const data = await call('export')
          const a = document.createElement('a')
          a.href = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' }))
          a.download = `padelpop-${me.handle}.json`; document.body.appendChild(a); a.click(); a.remove()
        })}><span>{t(lg, O.download)}</span></button>
        <button class="slant it" onClick={() => run(async () => { await signOut(); p.back() })}><span>{t(lg, O.signOut)}</span></button>
        <details class="sc-danger">
          <summary class="it">{t(lg, O.deleteAccount)}</summary>
          <p>{t(lg, O.deleteHint)}</p>
          <input class="sc-in" value={del} placeholder={me.handle} autocapitalize="off" onInput={e => setDel((e.target as HTMLInputElement).value.toLowerCase())} />
          <button class="slant quit it" disabled={del !== me.handle} onClick={() => run(async () => { await call('deleteaccount', { handle: del }); setSession(null, null); p.back() })}><span>{t(lg, O.deleteForever)}</span></button>
        </details>
      </div>
    </div>
  )
}

/** Lets a passkey account also sign in with Google. Hidden when Google sign-in is not set up or already linked. */
function LinkGoogle(p: { lg: Lg; say: Say }) {
  const box = useRef<HTMLDivElement>(null)
  const [show, setShow] = useState(false)
  useEffect(() => {
    call<{ google?: boolean }>('me').then(r => {
      if (r.google || !box.current) return
      return googleButton(box.current, p.lg.toLowerCase(), async credential => {
        try { await call('linkgoogle', { credential }); p.say(t(p.lg, O.googleLinked)); setShow(false) } catch (e) { p.say(errText(p.lg, e)) }
      }).then(setShow)
    }).catch(() => {})
  }, [])
  return <div style={{ display: show ? 'flex' : 'none' }} class="sc-linkg"><span class="sc-label it">{t(p.lg, O.linkGoogle)}</span><div ref={box} class="sc-google" /></div>
}

// ---------- Post to feed ----------

/** Lives at the root of the app, so any screen can open it with openComposer(draft). */
export function ComposerHost(p: { lg: Lg; say: Say; card: MyCard }) {
  const [draft, setDraft] = useState<Draft | null>(null)
  useEffect(() => { setComposerHost(setDraft); return () => setComposerHost(null) }, [])
  if (!draft) return null
  return <Composer lg={p.lg} draft={draft} say={p.say} card={p.card} close={() => setDraft(null)} />
}

function Composer(p: { lg: Lg; draft: Draft; say: Say; card: MyCard; close: () => void }) {
  const { lg, draft } = p
  const me = useMe()
  const [title, setTitle] = useState(draft.title)
  const [text, setText] = useState(draft.text ?? '')
  const [vis, setVis] = useState<Vis>(() => (localStorage.getItem('pp.vis') as Vis) || 'followers')
  const [withPlace, setWithPlace] = useState(false)
  const [place, setPlace] = useState(draft.place?.name ?? (me?.club || ''))
  const [area, setArea] = useState<{ lat: number; lng: number } | null>(null)
  const [withHr, setWithHr] = useState(false)
  const [tagQ, setTagQ] = useState('')
  const [tagHits, setTagHits] = useState<User[]>([])
  const [tags, setTags] = useState<User[]>([])
  const [busy, setBusy] = useState(false)
  const hasHr = !!(draft.vitals && (draft.vitals.hrAvg || draft.vitals.hrMax))
  const otherVitals = useMemo(() => { const v = { ...(draft.vitals ?? {}) }; delete v.hrAvg; delete v.hrMax; return Object.keys(v).length ? v : null }, [draft])

  useEffect(() => {
    if (!tagQ.trim()) { setTagHits([]); return }
    const id = setTimeout(() => call<{ users: User[] }>('search', undefined, { q: tagQ }).then(r => setTagHits(r.users.filter(u => u.id !== me?.id))).catch(() => {}), 250)
    return () => clearTimeout(id)
  }, [tagQ])

  const submit = async () => {
    if (busy) return
    setBusy(true)
    try {
      const vitals = { ...(otherVitals ?? {}), ...(withHr && hasHr ? { hrAvg: draft.vitals!.hrAvg, hrMax: draft.vitals!.hrMax } : {}) }
      const data = withHr || !draft.stripVitals ? draft.data : draft.stripVitals(draft.data)
      await call('post', { post: {
        kind: draft.kind, title, text, vis, data, media: draft.media, tags: tags.map(u => u.id),
        ...(Object.keys(vitals).length ? { vitals } : {}),
        ...(withPlace && place.trim() ? { place: { name: place.trim(), ...(area ?? {}) } } : {}),
      } })
      localStorage.setItem('pp.vis', vis)
      p.say(t(lg, O.posted)); p.close()
    } catch (e) { p.say(errText(lg, e)) } finally { setBusy(false) }
  }

  return (
    <div class="sc-sheet" role="dialog" aria-modal="true" onClick={e => { if (e.target === e.currentTarget) p.close() }}>
      <div class="sc-sheet-in cards">
        <div class="pop-head"><h1 class="it">{t(lg, O.postToFeed)}</h1><span class="grow" /><button class="pchip it" onClick={p.close}>{t(lg, O.cancel)}</button></div>
        {!me ? <Join lg={lg} card={p.card} say={p.say} onKey={k => p.say(k)} /> : <>
          {draft.preview?.()}
          <div class="pcard sc-edit">
            <label class="sc-label it">{t(lg, O.title)}<input class="sc-in" value={title} maxLength={120} onInput={e => setTitle((e.target as HTMLInputElement).value)} /></label>
            <textarea class="sc-in" rows={2} maxLength={1000} placeholder={t(lg, O.say)} value={text} onInput={e => setText((e.target as HTMLTextAreaElement).value)} />
            <span class="sc-label it">{t(lg, O.whoSees)}</span>
            <div class="chips">{(['public', 'followers', 'private'] as Vis[]).map(x => <Chip label={t(lg, O.vis[x])} on={vis === x} onClick={() => setVis(x)} />)}</div>
            <label class="sc-tick"><input type="checkbox" checked={withPlace} onChange={e => setWithPlace((e.target as HTMLInputElement).checked)} /> {t(lg, O.addPlace)}</label>
            {withPlace && <>
              <input class="sc-in" value={place} maxLength={80} placeholder={t(lg, O.placeName)} onInput={e => setPlace((e.target as HTMLInputElement).value)} />
              <label class="sc-tick"><input type="checkbox" checked={!!area} onChange={e => {
                if (!(e.target as HTMLInputElement).checked) { setArea(null); return }
                navigator.geolocation?.getCurrentPosition(
                  pos => setArea({ lat: Math.round(pos.coords.latitude * 100) / 100, lng: Math.round(pos.coords.longitude * 100) / 100 }),
                  () => { setArea(null); p.say(t(lg, O.noArea)) }, { maximumAge: 600000, timeout: 10000 })
              }} /> {t(lg, O.addArea)}</label>
            </>}
            {hasHr && <>
              <label class="sc-tick"><input type="checkbox" checked={withHr} onChange={e => setWithHr((e.target as HTMLInputElement).checked)} /> {t(lg, O.addHr)} <small>({t(lg, O.hr, draft.vitals!.hrAvg ?? '-', draft.vitals!.hrMax ?? '-')})</small></label>
              <p class="hint">{t(lg, O.hrPrivate)}</p>
            </>}
            <span class="sc-label it">{t(lg, O.tag)}</span>
            {tags.length > 0 && <div class="chips">{tags.map(u => <Chip label={'@' + u.handle + ' ✕'} on onClick={() => setTags(tags.filter(x => x.id !== u.id))} />)}</div>}
            {tags.length < 3 && <input class="sc-in" value={tagQ} placeholder={t(lg, O.search)} autocapitalize="off" spellcheck={false} onInput={e => setTagQ((e.target as HTMLInputElement).value)} />}
            {tagHits.slice(0, 5).map(u => <button class="plain sc-hit" onClick={() => { if (!tags.some(x => x.id === u.id)) setTags([...tags, u]); setTagQ('') }}>@{u.handle} <small>{u.name}</small></button>)}
            <VoltButton title={busy ? '…' : t(lg, O.post)} height={60} size={22} onClick={submit} />
          </div>
        </>}
      </div>
    </div>
  )
}

export { openComposer, Logo }
