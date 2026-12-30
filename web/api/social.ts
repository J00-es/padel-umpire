// PadelPop online: accounts, profiles, following and a feed of match, training and video posts.
//
// Storage is the same free Upstash Redis as the live score relay, reached over its REST API, so there is nothing new
// to set up or pay for. Sign-in is a passkey (Face ID, fingerprint or the phone's screen lock), so there is no password,
// no email and no Google setup. A recovery key shown once at sign-up gets you back in on a new phone.
//
// Privacy: nothing is shared unless the person posts it. Each post says who sees it (everyone, followers, only me).
// Place and heart rate are only stored when the person ticks them for that post, and a location is rounded to about
// 1 km. Sessions and recovery keys are stored only as SHA-256 hashes. Deleting the account deletes everything.

import { competition } from '../lib/competition.mjs'
import { createHash, randomBytes } from 'node:crypto'
import {
  generateAuthenticationOptions, generateRegistrationOptions, verifyAuthenticationResponse, verifyRegistrationResponse,
} from '@simplewebauthn/server'
import { isoBase64URL, isoUint8Array } from '@simplewebauthn/server/helpers'

const url = process.env.KV_REST_API_URL ?? process.env.UPSTASH_REDIS_REST_URL
const token = process.env.KV_REST_API_TOKEN ?? process.env.UPSTASH_REDIS_REST_TOKEN

/** Google sign-in: the OAuth client ID from Google Cloud (free). Without it the Google button is hidden. */
const GOOGLE_ID = process.env.GOOGLE_CLIENT_ID ?? process.env.VITE_GOOGLE_CLIENT_ID ?? ''
const SESSION_DAYS = 180
const FEED_CAP = 500
const PUB_CAP = 1000
const KINDS = ['match', 'training', 'video', 'note'] as const
const VIS = ['public', 'followers', 'private'] as const
const HANDLE = /^[a-z0-9_]{3,20}$/
const ID = /^[a-z0-9]{6,24}$/

type Kind = typeof KINDS[number]
type Vis = typeof VIS[number]

// ---------- Redis over REST ----------

type Cmd = (string | number)[]
async function redis(cmd: Cmd): Promise<any> {
  const r = await fetch(url!, { method: 'POST', headers: { Authorization: `Bearer ${token}` }, body: JSON.stringify(cmd) })
  const j = await r.json() as { result?: any; error?: string }
  if (j.error) throw new Error(j.error)
  return j.result
}
async function pipe(cmds: Cmd[]): Promise<any[]> {
  if (!cmds.length) return []
  const r = await fetch(`${url}/pipeline`, { method: 'POST', headers: { Authorization: `Bearer ${token}` }, body: JSON.stringify(cmds) })
  const j = await r.json() as { result?: any; error?: string }[]
  return j.map(x => { if (x.error) throw new Error(x.error); return x.result })
}

const K = {
  user: (uid: string) => `pp:u:${uid}`,
  handle: (h: string) => `pp:h:${h}`,
  handles: 'pp:handles',
  cred: (id: string) => `pp:cr:${id}`,
  creds: (uid: string) => `pp:ucr:${uid}`,
  session: (hash: string) => `pp:s:${hash}`,
  sessions: (uid: string) => `pp:us:${uid}`,
  challenge: (id: string) => `pp:ch:${id}`,
  google: (subHash: string) => `pp:g:${subHash}`,
  googleTicket: (t: string) => `pp:gt:${t}`,
  post: (id: string) => `pp:p:${id}`,
  posts: (uid: string) => `pp:posts:${uid}`,
  feed: (uid: string) => `pp:feed:${uid}`,
  pub: 'pp:pub',
  following: (uid: string) => `pp:fing:${uid}`,
  followers: (uid: string) => `pp:fers:${uid}`,
  kudos: (id: string) => `pp:k:${id}`,
  comments: (id: string) => `pp:cm:${id}`,
  reports: (id: string) => `pp:rp:${id}`,
  reportLog: 'pp:reports',
  blocks: (uid: string) => `pp:blk:${uid}`,
  notes: (uid: string) => `pp:n:${uid}`,
  seen: (uid: string) => `pp:nseen:${uid}`,
  rate: (who: string, b: string) => `pp:rl:${b}:${who}:${Math.floor(Date.now() / 60000)}`,
}

const sha = (s: string) => createHash('sha256').update(s).digest('hex')
/** Letters and digits people can read out loud (no 0/O, 1/I/L). */
const READABLE = 'abcdefghjkmnpqrstuvwxyz23456789'
const rand = (n: number, abc = READABLE) => [...randomBytes(n)].map(b => abc[b % abc.length]).join('')
const newId = () => Date.now().toString(36) + rand(6)

// ---------- HTTP ----------

const CORS = { 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Methods': 'GET, POST, OPTIONS', 'Access-Control-Allow-Headers': 'Content-Type, Authorization' }
function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...CORS, 'Content-Type': 'application/json', 'Cache-Control': 'no-store' } })
}
class Fail extends Error { constructor(public code: string, public status = 400) { super(code) } }
const fail = (code: string, status = 400): never => { throw new Fail(code, status) }

/** Passkeys belong to one web address: the live site, a Vercel preview of it, or a local test server. */
function originOf(req: Request): { origin: string; rpID: string } {
  const origin = req.headers.get('origin') ?? ''
  let host = ''
  try { host = new URL(origin).hostname } catch { fail('origin', 403) }
  const ok = host === 'gopadelpop.vercel.app' || (host.endsWith('.vercel.app') && /padelpop/.test(host)) || host === 'localhost' || host === '127.0.0.1'
  if (!ok) fail('origin', 403)
  return { origin, rpID: host }
}

async function limit(req: Request, bucket: string, max: number) {
  const who = sha((req.headers.get('x-forwarded-for') ?? '').split(',')[0].trim() || 'anon').slice(0, 16)
  const key = K.rate(who, bucket)
  const [n] = await pipe([['INCR', key], ['EXPIRE', key, 70]])
  if (n > max) fail('slow', 429)
}

// ---------- Users ----------

type User = {
  id: string; handle: string; name: string; bio: string; level: string; club: string; side: '' | 'left' | 'right' | 'both'
  look: { skin: number; hair: number; kit: number; style: number } | null; at: number; recov: string
  /** SHA-256 of the Google account id, when signed in with Google (no email is kept). */
  g?: string
  country?: string
  avatar?: { style: string; skin: number; hair: number; kit: number }
}
type PublicUser = Omit<User, 'recov' | 'g'>
const pub = (u: User): PublicUser => { const { recov: _r, g: _g, ...rest } = u; return rest }

async function getUser(uid: string): Promise<User | null> {
  const s = await redis(['GET', K.user(uid)])
  return s ? JSON.parse(s) : null
}
async function getUsers(uids: string[]): Promise<Record<string, PublicUser>> {
  const ids = [...new Set(uids)]
  if (!ids.length) return {}
  const rows = await redis(['MGET', ...ids.map(K.user)]) as (string | null)[]
  const out: Record<string, PublicUser> = {}
  rows.forEach((r, i) => { if (r) out[ids[i]] = pub(JSON.parse(r)) })
  return out
}

const clean = (v: unknown, max: number) => String(v ?? '').replace(/[\u0000-\u001f\u007f]/g, ' ').trim().slice(0, max)
const cleanText = (v: unknown, max: number) => String(v ?? '').replace(/[\u0000-\u0009\u000b-\u001f\u007f]/g, ' ').trim().slice(0, max)
const int = (v: unknown, lo: number, hi: number) => Math.max(lo, Math.min(hi, Math.round(Number(v) || 0)))

function profileFields(b: any, u: Partial<User>): Partial<User> {
  const out: Partial<User> = {}
  if ('name' in b) out.name = clean(b.name, 40) || u.handle || ''
  if ('bio' in b) out.bio = cleanText(b.bio, 200)
  if ('level' in b) out.level = clean(b.level, 4).replace(/[^0-9.]/g, '')
  if ('club' in b) out.club = clean(b.club, 60)
  if ('side' in b) out.side = (['left', 'right', 'both'].includes(b.side) ? b.side : '') as User['side']
  if ('look' in b) out.look = b.look ? { skin: int(b.look.skin, 0, 3), hair: int(b.look.hair, 0, 3), kit: int(b.look.kit, 0, 3), style: int(b.look.style, 0, 4) } : null
  if ('country' in b) out.country = /^[A-Z]{2}$/.test(String(b.country)) ? String(b.country) : ''
  if ('avatar' in b && b.avatar) {
    const a=b.avatar
    const styles=['Short','Bob','Bun','Curly','Long','Ponytail','Buzz cut','Bald','Cap']
    if (styles.includes(a.style)) out.avatar={style:a.style,skin:int(a.skin,0,5),hair:int(a.hair,0,6),kit:int(a.kit,0,5)}
  }
  return out
}

async function newSession(uid: string): Promise<string> {
  const t = rand(32, 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789')
  const h = sha(t)
  await pipe([['SET', K.session(h), uid, 'EX', SESSION_DAYS * 86400], ['SADD', K.sessions(uid), h]])
  return t
}

async function who(req: Request): Promise<string | null> {
  const m = /^Bearer ([A-Za-z0-9]{20,64})$/.exec(req.headers.get('authorization') ?? '')
  if (!m) return null
  const uid = await redis(['GET', K.session(sha(m[1]))])
  return uid || null
}

// ---------- Passkeys ----------

type Cred = { uid: string; pk: string; counter: number; transports?: string[] }

async function saveCred(uid: string, info: { id: string; publicKey: Uint8Array; counter: number; transports?: string[] }) {
  const c: Cred = { uid, pk: isoBase64URL.fromBuffer(info.publicKey as Uint8Array<ArrayBuffer>), counter: info.counter, transports: info.transports }
  await pipe([['SET', K.cred(info.id), JSON.stringify(c)], ['SADD', K.creds(uid), info.id]])
}

async function regOptions(req: Request, uid: string, handle: string, name: string) {
  const { rpID } = originOf(req)
  const existing = await redis(['SMEMBERS', K.creds(uid)]) as string[]
  const opts = await generateRegistrationOptions({
    rpName: 'PadelPop', rpID, userName: handle, userDisplayName: name || handle, userID: isoUint8Array.fromUTF8String(uid),
    attestationType: 'none', authenticatorSelection: { residentKey: 'required', userVerification: 'preferred' },
    excludeCredentials: existing.map(id => ({ id })),
  })
  const ch = rand(16)
  await redis(['SET', K.challenge(ch), JSON.stringify({ c: opts.challenge, uid, handle }), 'EX', 300])
  return { ch, options: opts }
}

async function takeChallenge(ch: unknown): Promise<{ c: string; uid?: string; handle?: string }> {
  if (typeof ch !== 'string' || !/^[a-z0-9]{16}$/.test(ch)) fail('challenge')
  const [s] = await pipe([['GET', K.challenge(ch as string)], ['DEL', K.challenge(ch as string)]])
  if (!s) fail('expired')
  return JSON.parse(s)
}

// ---------- Google ----------

/** Checks a Google sign-in token with Google and returns the account id (hashed) and first name. */
async function googleAccount(credential: unknown): Promise<{ sub: string; name: string }> {
  if (!GOOGLE_ID) fail('nogoogle', 503)
  if (typeof credential !== 'string' || credential.length > 4096 || !/^[\w-]+\.[\w-]+\.[\w-]+$/.test(credential)) fail('google', 401)
  const r = await fetch(`https://oauth2.googleapis.com/tokeninfo?id_token=${encodeURIComponent(credential as string)}`)
  const t = await r.json().catch(() => ({})) as Record<string, string>
  if (!r.ok || t.aud !== GOOGLE_ID || !['accounts.google.com', 'https://accounts.google.com'].includes(t.iss) || !t.sub || Number(t.exp) * 1000 < Date.now()) fail('google', 401)
  return { sub: sha('google:' + t.sub), name: clean(t.given_name || t.name, 40) }
}

// ---------- Posts ----------

type Post = {
  id: string; uid: string; kind: Kind; at: number; vis: Vis; title: string; text: string; data: unknown
  place?: { name: string; lat?: number; lng?: number }; vitals?: { hrAvg?: number; hrMax?: number; kcal?: number; mins?: number }
  media?: { type: 'image' | 'video'; url: string; poster?: string; w?: number; h?: number }[]; tags?: string[]
}

function postFrom(b: any, uid: string): Post {
  const kind = KINDS.includes(b.kind) ? b.kind as Kind : fail('kind')
  const vis = VIS.includes(b.vis) ? b.vis as Vis : 'followers'
  const data = b.data ?? null
  if (JSON.stringify(data).length > 24_000) fail('size', 413)
  const p: Post = { id: newId(), uid, kind, at: Date.now(), vis, title: clean(b.title, 120), text: cleanText(b.text, 1000), data }
  if (b.place && clean(b.place.name, 80)) {
    p.place = { name: clean(b.place.name, 80) }
    // About 1 km: never a doorstep.
    if (Number.isFinite(b.place.lat) && Number.isFinite(b.place.lng)) { p.place.lat = Math.round(b.place.lat * 100) / 100; p.place.lng = Math.round(b.place.lng * 100) / 100 }
  }
  if (b.vitals && typeof b.vitals === 'object') {
    const v: Post['vitals'] = {}
    if (b.vitals.hrAvg) v.hrAvg = int(b.vitals.hrAvg, 30, 240)
    if (b.vitals.hrMax) v.hrMax = int(b.vitals.hrMax, 30, 240)
    if (b.vitals.kcal) v.kcal = int(b.vitals.kcal, 0, 5000)
    if (b.vitals.mins) v.mins = int(b.vitals.mins, 0, 600)
    if (Object.keys(v).length) p.vitals = v
  }
  if (Array.isArray(b.media)) {
    p.media = b.media.slice(0, 4).filter((m: any) => (m?.type === 'image' || m?.type === 'video') && /^https:\/\/[^\s]{5,500}$/.test(String(m.url)))
      .map((m: any) => ({ type: m.type, url: String(m.url), ...(m.poster && /^https:\/\//.test(m.poster) ? { poster: String(m.poster).slice(0, 500) } : {}), ...(m.w ? { w: int(m.w, 1, 8000), h: int(m.h, 1, 8000) } : {}) }))
    if (!p.media!.length) delete p.media
  }
  if (Array.isArray(b.tags)) p.tags = [...new Set(b.tags.filter((t: any) => typeof t === 'string' && ID.test(t) && t !== uid))].slice(0, 3) as string[]
  if (!p.title) p.title = kind === 'match' ? 'Match' : kind === 'training' ? 'Training' : kind === 'video' ? 'Video' : ''
  return p
}

async function relation(viewer: string | null, author: string) {
  if (!viewer) return { follows: false, blocked: false }
  if (viewer === author) return { follows: true, blocked: false }
  const [f, b1, b2] = await pipe([['ZSCORE', K.following(viewer), author], ['SISMEMBER', K.blocks(author), viewer], ['SISMEMBER', K.blocks(viewer), author]])
  return { follows: f != null, blocked: !!b1 || !!b2 }
}

const canSee = (p: Post, viewer: string | null, follows: boolean, blocked: boolean) =>
  !blocked && (p.uid === viewer || p.vis === 'public' || (p.vis === 'followers' && (follows || (!!viewer && !!p.tags?.includes(viewer)))))

/** Posts with their author, kudos and comment counts, for one viewer. */
async function present(posts: Post[], viewer: string | null) {
  if (!posts.length) return { posts: [], users: {} }
  const cmds: Cmd[] = []
  for (const p of posts) {
    cmds.push(['SCARD', K.kudos(p.id)], ['LLEN', K.comments(p.id)])
    cmds.push(viewer ? ['SISMEMBER', K.kudos(p.id), viewer] : ['ECHO', '0'])
  }
  const r = await pipe(cmds)
  const users = await getUsers(posts.flatMap(p => [p.uid, ...(p.tags ?? [])]))
  return {
    posts: posts.map((p, i) => ({ ...p, kudos: Number(r[i * 3]), comments: Number(r[i * 3 + 1]), mine: Number(r[i * 3 + 2]) === 1 })),
    users,
  }
}

async function loadPosts(ids: string[]): Promise<Post[]> {
  if (!ids.length) return []
  const rows = await redis(['MGET', ...ids.map(K.post)]) as (string | null)[]
  return rows.filter(Boolean).map(r => JSON.parse(r!))
}

async function notify(to: string, from: string, t: 'follow' | 'kudos' | 'comment' | 'tag', post?: string) {
  if (to === from) return
  const n = JSON.stringify({ t, from, post, at: Date.now() })
  await pipe([['LPUSH', K.notes(to), n], ['LTRIM', K.notes(to), 0, 99]])
}

async function deletePost(p: Post) {
  const cmds: Cmd[] = [['DEL', K.post(p.id), K.kudos(p.id), K.comments(p.id), K.reports(p.id)], ['ZREM', K.posts(p.uid), p.id], ['ZREM', K.pub, p.id], ['ZREM', K.feed(p.uid), p.id]]
  const fers = await redis(['ZRANGE', K.followers(p.uid), 0, -1]) as string[]
  for (const f of [...fers, ...(p.tags ?? [])]) cmds.push(['ZREM', K.feed(f), p.id])
  await pipe(cmds)
}

// ---------- Routes ----------

const PAGE = 20

async function get(req: Request, q: URLSearchParams): Promise<Response> {
  const op = q.get('op')
  const me = await who(req)
  if (op?.startsWith('competition:')) {
    if (!['competition:list','competition:get','competition:rank'].includes(op)) return fail('method',405)
    if (!me || !(await getUser(me))) return fail('auth',401)
    await limit(req,'competition-read',120)
    return json(await competition(op,me,Object.fromEntries(q),{redis,getUsers,fail}))
  }
  switch (op) {
    case 'config': return json({ google: GOOGLE_ID || null })
    case 'me': {
      if (!me) return json({ me: null })
      const u = await getUser(me)
      if (!u) return json({ me: null })
      const [fing, fers, unseen] = await pipe([['ZCARD', K.following(me)], ['ZCARD', K.followers(me)], ['GET', K.seen(me)]])
      const notes = await redis(['LRANGE', K.notes(me), 0, 19]) as string[]
      const fresh = notes.map(n => JSON.parse(n)).filter((n: any) => n.at > Number(unseen ?? 0)).length
      return json({ me: pub(u), following: fing, followers: fers, unread: fresh, google: !!u.g })
    }
    case 'feed': case 'explore': {
      const before = Number(q.get('before')) || '+inf'
      const max = before === '+inf' ? '+inf' : `(${before}`
      if (op === 'feed' && !me) fail('auth', 401)
      const key = op === 'feed' ? K.feed(me!) : K.pub
      const res = await redis(['ZRANGE', key, max, '-inf', 'BYSCORE', 'REV', 'LIMIT', 0, PAGE, 'WITHSCORES']) as string[]
      const ids: string[] = [], scores: number[] = []
      for (let i = 0; i < res.length; i += 2) { ids.push(res[i]); scores.push(Number(res[i + 1])) }
      let posts = await loadPosts(ids)
      const following = me ? new Set(await redis(['ZRANGE', K.following(me), 0, -1]) as string[]) : new Set<string>()
      const blocked = me ? new Set(await redis(['SMEMBERS', K.blocks(me)]) as string[]) : new Set<string>()
      posts = posts.filter(p => canSee(p, me, following.has(p.uid), blocked.has(p.uid)) && (op === 'explore' || p.uid === me || following.has(p.uid) || p.tags?.includes(me!)))
      if (op === 'explore') {
        const flags = await pipe(posts.map(p => ['SCARD', K.reports(p.id)]))
        posts = posts.filter((_, i) => Number(flags[i]) < 3)
      }
      return json({ ...(await present(posts, me)), next: ids.length === PAGE ? scores[scores.length - 1] : null })
    }
    case 'user': {
      const h = String(q.get('h') ?? '').toLowerCase()
      const uid = HANDLE.test(h) ? await redis(['GET', K.handle(h)]) : null
      const u = uid ? await getUser(uid) : null
      if (!u) fail('nouser', 404)
      const rel = await relation(me, u!.id)
      if (rel.blocked) fail('nouser', 404)
      const [fing, fers, count, iBlock] = await pipe([['ZCARD', K.following(u!.id)], ['ZCARD', K.followers(u!.id)], ['ZCARD', K.posts(u!.id)], me ? ['SISMEMBER', K.blocks(me), u!.id] : ['ECHO', '0']])
      const before = Number(q.get('before')) || '+inf'
      const ids = await redis(['ZRANGE', K.posts(u!.id), before === '+inf' ? '+inf' : `(${before}`, '-inf', 'BYSCORE', 'REV', 'LIMIT', 0, PAGE]) as string[]
      const posts = (await loadPosts(ids)).filter(p => canSee(p, me, rel.follows, false))
      const list = await present(posts, me)
      return json({ user: pub(u!), following: fing, followers: fers, postCount: count, isFollowing: me !== u!.id && rel.follows, blocked: Number(iBlock) === 1, ...list, next: ids.length === PAGE ? posts[posts.length - 1]?.at ?? null : null })
    }
    case 'post': {
      const id = String(q.get('id') ?? '')
      if (!ID.test(id)) fail('nopost', 404)
      const [p] = await loadPosts([id])
      if (!p) fail('nopost', 404)
      const rel = await relation(me, p.uid)
      if (!canSee(p, me, rel.follows, rel.blocked)) fail('nopost', 404)
      return json(await present([p], me))
    }
    case 'comments': {
      const id = String(q.get('id') ?? '')
      if (!ID.test(id)) fail('nopost', 404)
      const [p] = await loadPosts([id])
      if (!p) fail('nopost', 404)
      const rel = await relation(me, p.uid)
      if (!canSee(p, me, rel.follows, rel.blocked)) fail('nopost', 404)
      const rows = (await redis(['LRANGE', K.comments(id), 0, 199]) as string[]).map(r => JSON.parse(r))
      return json({ comments: rows, users: await getUsers(rows.map((c: any) => c.uid)) })
    }
    case 'search': {
      const s = String(q.get('q') ?? '').toLowerCase().replace(/^@/, '').replace(/[^a-z0-9_]/g, '').slice(0, 20)
      if (!s) return json({ users: [] })
      const hs = await redis(['ZRANGE', K.handles, `[${s}`, `[${s}\xff`, 'BYLEX', 'LIMIT', 0, 10]) as string[]
      const uids = hs.length ? await redis(['MGET', ...hs.map(K.handle)]) as (string | null)[] : []
      const users = await getUsers(uids.filter(Boolean) as string[])
      return json({ users: Object.values(users) })
    }
    case 'people': {
      // Followers or following of a handle.
      const h = String(q.get('h') ?? '').toLowerCase()
      const uid = HANDLE.test(h) ? await redis(['GET', K.handle(h)]) : null
      if (!uid) fail('nouser', 404)
      const list = await redis(['ZRANGE', q.get('which') === 'followers' ? K.followers(uid) : K.following(uid), 0, 199, 'REV']) as string[]
      return json({ users: Object.values(await getUsers(list)) })
    }
    case 'notes': {
      if (!me) fail('auth', 401)
      const rows = (await redis(['LRANGE', K.notes(me!), 0, 49]) as string[]).map(r => JSON.parse(r))
      await redis(['SET', K.seen(me!), Date.now()])
      return json({ notes: rows, users: await getUsers(rows.map((n: any) => n.from)) })
    }
    case 'export': {
      if (!me) fail('auth', 401)
      const u = await getUser(me!)
      const ids = await redis(['ZRANGE', K.posts(me!), 0, -1]) as string[]
      const [fing, fers] = await pipe([['ZRANGE', K.following(me!), 0, -1], ['ZRANGE', K.followers(me!), 0, -1]])
      const eventIds=await redis(['ZRANGE','pp:comp:mine:'+me!,0,-1]) as string[]
      const events=[]
      for(let i=0;i<eventIds.length;i+=100){
        const records=await redis(['MGET',...eventIds.slice(i,i+100).map(id=>'pp:comp:event:'+id)]) as (string|null)[]
        events.push(...records.filter(Boolean).map(r=>JSON.parse(r!)))
      }
      const [elo,played]=await pipe([['ZSCORE','pp:comp:elo',me!],['HGET','pp:comp:played',me!]])
      return json({ app: 'padelpop-online', exportedAt: Date.now(), profile: u && pub(u), following: fing, followers: fers, posts: await loadPosts(ids), competitions:events, elo,rankedMatches:played })
    }
  }
  return json({ error: 'op' }, 400)
}

async function post(req: Request, b: any): Promise<Response> {
  const op = String(b.op ?? '')
  // ----- Signing up and in (no session needed) -----
  switch (op) {
    case 'check': {
      const h = String(b.handle ?? '').toLowerCase()
      if (!HANDLE.test(h)) return json({ ok: false, why: 'handle' })
      return json({ ok: !(await redis(['EXISTS', K.handle(h)])) })
    }
    case 'signup': {
      await limit(req, 'auth', 20)
      const h = String(b.handle ?? '').toLowerCase()
      if (!HANDLE.test(h)) fail('handle')
      if (await redis(['EXISTS', K.handle(h)])) fail('taken', 409)
      return json(await regOptions(req, rand(12), h, clean(b.name, 40)))
    }
    case 'signup2': {
      await limit(req, 'auth', 20)
      const ch = await takeChallenge(b.ch)
      if (!ch.uid || !ch.handle) fail('challenge')
      const { origin, rpID } = originOf(req)
      const v = await verifyRegistrationResponse({ response: b.response, expectedChallenge: ch.c, expectedOrigin: origin, expectedRPID: rpID, requireUserVerification: false }).catch(() => null)
      if (!v?.verified || !v.registrationInfo) fail('passkey', 401)
      // Claim the handle only now, so an abandoned sign-up never holds one.
      if (!(await redis(['SET', K.handle(ch.handle!), ch.uid!, 'NX']))) fail('taken', 409)
      const recovery = `${rand(4)}-${rand(4)}-${rand(4)}-${rand(4)}`
      const u: User = { id: ch.uid!, handle: ch.handle!, name: '', bio: '', level: '', club: '', side: '', look: null, at: Date.now(), recov: sha(recovery.replace(/-/g, '')), ...profileFields(b.profile ?? {}, { handle: ch.handle }) }
      if (!u.name) u.name = ch.handle!
      await pipe([['SET', K.user(u.id), JSON.stringify(u)], ['ZADD', K.handles, 0, u.handle]])
      const c = v!.registrationInfo!.credential
      await saveCred(u.id, { id: c.id, publicKey: c.publicKey, counter: c.counter, transports: c.transports })
      return json({ token: await newSession(u.id), me: pub(u), recovery })
    }
    case 'signin': {
      await limit(req, 'auth', 30)
      const { rpID } = originOf(req)
      const opts = await generateAuthenticationOptions({ rpID, userVerification: 'preferred' })
      const ch = rand(16)
      await redis(['SET', K.challenge(ch), JSON.stringify({ c: opts.challenge }), 'EX', 300])
      return json({ ch, options: opts })
    }
    case 'signin2': {
      await limit(req, 'auth', 30)
      const ch = await takeChallenge(b.ch)
      const id = String(b.response?.id ?? '')
      const raw = id && /^[A-Za-z0-9_-]{8,1400}$/.test(id) ? await redis(['GET', K.cred(id)]) : null
      if (!raw) fail('unknown', 401)
      const cred: Cred = JSON.parse(raw)
      const { origin, rpID } = originOf(req)
      const v = await verifyAuthenticationResponse({
        response: b.response, expectedChallenge: ch.c, expectedOrigin: origin, expectedRPID: rpID, requireUserVerification: false,
        credential: { id, publicKey: isoBase64URL.toBuffer(cred.pk), counter: cred.counter, transports: cred.transports as any },
      }).catch(() => null)
      if (!v?.verified) fail('passkey', 401)
      await redis(['SET', K.cred(id), JSON.stringify({ ...cred, counter: v!.authenticationInfo.newCounter })])
      const u = await getUser(cred.uid)
      if (!u) fail('unknown', 401)
      return json({ token: await newSession(u!.id), me: pub(u!) })
    }
    case 'google': {
      await limit(req, 'auth', 30)
      const g = await googleAccount(b.credential)
      const uid = await redis(['GET', K.google(g.sub)])
      const u = uid ? await getUser(uid) : null
      if (u) return json({ token: await newSession(u.id), me: pub(u) })
      // New here: pick a handle first. The ticket holds the Google account for 10 minutes.
      const ticket = rand(16)
      await redis(['SET', K.googleTicket(ticket), JSON.stringify(g), 'EX', 600])
      return json({ ticket, name: g.name })
    }
    case 'google2': {
      await limit(req, 'auth', 20)
      const tk = typeof b.ticket === 'string' && /^[a-z0-9]{16}$/.test(b.ticket) ? b.ticket : fail('expired')
      const [raw] = await pipe([['GET', K.googleTicket(tk as string)]])
      if (!raw) fail('expired')
      const g = JSON.parse(raw) as { sub: string; name: string }
      const h = String(b.handle ?? '').toLowerCase()
      if (!HANDLE.test(h)) fail('handle')
      const uid = rand(12)
      if (!(await redis(['SET', K.handle(h), uid, 'NX']))) fail('taken', 409)
      if (!(await redis(['SET', K.google(g.sub), uid, 'NX']))) { await redis(['DEL', K.handle(h)]); fail('linked', 409) }
      await redis(['DEL', K.googleTicket(tk as string)])
      const u: User = { id: uid, handle: h, name: '', bio: '', level: '', club: '', side: '', look: null, at: Date.now(), recov: '', g: g.sub, ...profileFields(b.profile ?? {}, { handle: h }) }
      if (!u.name) u.name = g.name || h
      await pipe([['SET', K.user(uid), JSON.stringify(u)], ['ZADD', K.handles, 0, h]])
      return json({ token: await newSession(uid), me: pub(u) })
    }
    case 'recover': {
      await limit(req, 'recover', 5)
      const h = String(b.handle ?? '').toLowerCase().replace(/^@/, '')
      const uid = HANDLE.test(h) ? await redis(['GET', K.handle(h)]) : null
      const u = uid ? await getUser(uid) : null
      const key = String(b.key ?? '').toLowerCase().replace(/[^a-z0-9]/g, '')
      if (!u || !key || !u.recov || sha(key) !== u.recov) fail('recover', 401)
      return json({ token: await newSession(u!.id), me: pub(u!) })
    }
  }

  // ----- Everything else needs a session -----
  const me = await who(req)
  if (!me) fail('auth', 401)
  await limit(req, 'write', 90)
  const u = await getUser(me!)
  if (!u) fail('auth', 401)

  if (op.startsWith('competition:')) {
    await limit(req,'competition-write',45)
    if(op==='competition:create')await limit(req,'competition-create',5)
    return json(await competition(op,me!,b,{redis,getUsers,fail}))
  }
  switch (op) {
    case 'signout': {
      const m = /^Bearer (\S+)$/.exec(req.headers.get('authorization') ?? '')
      if (m) await pipe([['DEL', K.session(sha(m[1]))], ['SREM', K.sessions(me!), sha(m[1])]])
      return json({ ok: true })
    }
    // The Android app signs in through the browser: the signed-in site asks for a separate session to send to it.
    case 'handoff': return json({ token: await newSession(me!) })
    case 'addkey': return json(await regOptions(req, me!, u!.handle, u!.name))
    case 'addkey2': {
      const ch = await takeChallenge(b.ch)
      if (ch.uid !== me) fail('challenge')
      const { origin, rpID } = originOf(req)
      const v = await verifyRegistrationResponse({ response: b.response, expectedChallenge: ch.c, expectedOrigin: origin, expectedRPID: rpID, requireUserVerification: false }).catch(() => null)
      if (!v?.verified || !v.registrationInfo) fail('passkey', 401)
      const c = v!.registrationInfo!.credential
      await saveCred(me!, { id: c.id, publicKey: c.publicKey, counter: c.counter, transports: c.transports })
      return json({ ok: true })
    }
    case 'linkgoogle': {
      const g = await googleAccount(b.credential)
      const owner = await redis(['GET', K.google(g.sub)])
      if (owner && owner !== me) fail('linked', 409)
      const cmds: Cmd[] = [['SET', K.google(g.sub), me!], ['SET', K.user(me!), JSON.stringify({ ...u!, g: g.sub })]]
      if (u!.g && u!.g !== g.sub) cmds.push(['DEL', K.google(u!.g)])
      await pipe(cmds)
      return json({ ok: true })
    }
    case 'newrecovery': {
      const recovery = `${rand(4)}-${rand(4)}-${rand(4)}-${rand(4)}`
      await redis(['SET', K.user(me!), JSON.stringify({ ...u!, recov: sha(recovery.replace(/-/g, '')) })])
      return json({ recovery })
    }
    case 'profile': {
      const next = { ...u!, ...profileFields(b, u!) }
      await redis(['SET', K.user(me!), JSON.stringify(next)])
      return json({ me: pub(next) })
    }
    case 'follow': {
      const them = String(b.uid ?? '')
      if (!ID.test(them) || them === me || !(await redis(['EXISTS', K.user(them)]))) fail('nouser', 404)
      if (b.on === false) {
        await pipe([['ZREM', K.following(me!), them], ['ZREM', K.followers(them), me!]])
        return json({ ok: true })
      }
      if (await redis(['SISMEMBER', K.blocks(them), me!])) fail('nouser', 404)
      const now = Date.now()
      const [added] = await pipe([['ZADD', K.following(me!), 'NX', now, them], ['ZADD', K.followers(them), 'NX', now, me!]])
      // Their recent posts appear in your feed straight away.
      const recent = await redis(['ZRANGE', K.posts(them), '+inf', '-inf', 'BYSCORE', 'REV', 'LIMIT', 0, 20, 'WITHSCORES']) as string[]
      const cmds: Cmd[] = []
      for (let i = 0; i < recent.length; i += 2) cmds.push(['ZADD', K.feed(me!), recent[i + 1], recent[i]])
      await pipe(cmds)
      if (Number(added) === 1) await notify(them, me!, 'follow')
      return json({ ok: true })
    }
    case 'post': {
      const p = postFrom(b.post ?? {}, me!)
      const cmds: Cmd[] = [['SET', K.post(p.id), JSON.stringify(p)], ['ZADD', K.posts(me!), p.at, p.id], ['ZADD', K.feed(me!), p.at, p.id]]
      if (p.vis !== 'private') {
        const fers = await redis(['ZRANGE', K.followers(me!), 0, -1]) as string[]
        for (const f of [...fers, ...(p.tags ?? [])]) cmds.push(['ZADD', K.feed(f), p.at, p.id], ['ZREMRANGEBYRANK', K.feed(f), 0, -(FEED_CAP + 1)])
        if (p.vis === 'public') cmds.push(['ZADD', K.pub, p.at, p.id], ['ZREMRANGEBYRANK', K.pub, 0, -(PUB_CAP + 1)])
        for (const t of p.tags ?? []) await notify(t, me!, 'tag', p.id)
      }
      await pipe(cmds)
      return json(await present([p], me!))
    }
    case 'delete': {
      const [p] = await loadPosts([String(b.id ?? '')].filter(x => ID.test(x)))
      if (!p || p.uid !== me) fail('nopost', 404)
      await deletePost(p)
      return json({ ok: true })
    }
    case 'kudos': case 'comment': case 'report': {
      const id = String(b.id ?? '')
      const [p] = await loadPosts(ID.test(id) ? [id] : [])
      if (!p) fail('nopost', 404)
      const rel = await relation(me!, p.uid)
      if (!canSee(p, me!, rel.follows, rel.blocked)) fail('nopost', 404)
      if (op === 'kudos') {
        const [n] = await pipe([[b.on === false ? 'SREM' : 'SADD', K.kudos(id), me!]])
        if (b.on !== false && Number(n) === 1) await notify(p.uid, me!, 'kudos', id)
        return json({ kudos: Number(await redis(['SCARD', K.kudos(id)])) })
      }
      if (op === 'comment') {
        const text = cleanText(b.text, 500)
        if (!text) fail('empty')
        const c = { id: rand(8), uid: me!, text, at: Date.now() }
        await pipe([['RPUSH', K.comments(id), JSON.stringify(c)], ['LTRIM', K.comments(id), -200, -1]])
        await notify(p.uid, me!, 'comment', id)
        return json({ comment: c, user: pub(u!) })
      }
      await pipe([['SADD', K.reports(id), me!], ['LPUSH', K.reportLog, JSON.stringify({ post: id, by: me, why: clean(b.why, 200), at: Date.now() })], ['LTRIM', K.reportLog, 0, 999]])
      return json({ ok: true })
    }
    case 'uncomment': {
      const id = String(b.id ?? ''), cid = String(b.cid ?? '')
      const [p] = await loadPosts(ID.test(id) ? [id] : [])
      if (!p) fail('nopost', 404)
      const rows = await redis(['LRANGE', K.comments(id), 0, -1]) as string[]
      const row = rows.find(r => { const c = JSON.parse(r); return c.id === cid && (c.uid === me || p.uid === me) })
      if (row) await redis(['LREM', K.comments(id), 1, row])
      return json({ ok: true })
    }
    case 'block': {
      const them = String(b.uid ?? '')
      if (!ID.test(them) || them === me) fail('nouser', 404)
      if (b.on === false) { await redis(['SREM', K.blocks(me!), them]); return json({ ok: true }) }
      await pipe([['SADD', K.blocks(me!), them], ['ZREM', K.following(me!), them], ['ZREM', K.followers(them), me!], ['ZREM', K.following(them), me!], ['ZREM', K.followers(me!), them]])
      return json({ ok: true })
    }
    case 'deleteaccount': {
      if (String(b.handle ?? '').toLowerCase() !== u!.handle) fail('confirm')
      const ids = await redis(['ZRANGE', K.posts(me!), 0, -1]) as string[]
      for (const p of await loadPosts(ids)) await deletePost(p)
      const [fing, fers, creds, sessions] = await pipe([['ZRANGE', K.following(me!), 0, -1], ['ZRANGE', K.followers(me!), 0, -1], ['SMEMBERS', K.creds(me!)], ['SMEMBERS', K.sessions(me!)]])
      const cmds: Cmd[] = []
      for (const f of fing as string[]) cmds.push(['ZREM', K.followers(f), me!])
      for (const f of fers as string[]) cmds.push(['ZREM', K.following(f), me!])
      for (const c of creds as string[]) cmds.push(['DEL', K.cred(c)])
      for (const s of sessions as string[]) cmds.push(['DEL', K.session(s)])
      if (u!.g) cmds.push(['DEL', K.google(u!.g)])
      cmds.push(['DEL', K.user(me!), K.handle(u!.handle), K.creds(me!), K.sessions(me!), K.following(me!), K.followers(me!), K.feed(me!), K.posts(me!), K.blocks(me!), K.notes(me!), K.seen(me!)], ['ZREM', K.handles, u!.handle])
      cmds.push(['ZREM','pp:comp:elo',me!],['HDEL','pp:comp:played',me!],['DEL','pp:comp:mine:'+me!])
      await pipe(cmds)
      return json({ ok: true })
    }
  }
  return json({ error: 'op' }, 400)
}

export default {
  async fetch(req: Request): Promise<Response> {
    if (req.method === 'OPTIONS') return new Response(null, { status: 204, headers: CORS })
    if (!url || !token) return json({ error: 'setup' }, 503)
    try {
      if (req.method === 'GET') return await get(req, new URL(req.url).searchParams)
      if (req.method === 'POST') {
        const text = await req.text()
        if (text.length > 40_000) return json({ error: 'size' }, 413)
        let b: any
        try { b = JSON.parse(text) } catch { return json({ error: 'json' }, 400) }
        return await post(req, b)
      }
      return json({ error: 'method' }, 405)
    } catch (e) {
      if (e instanceof Fail) return json({ error: e.code }, e.status)
      console.error(e)
      return json({ error: 'server' }, 502)
    }
  },
}
