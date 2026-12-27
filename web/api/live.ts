// The live score relay: the scoring phone sends its score here, other phones read it from a link or QR code, can tap
// to score (the scoring phone applies the taps itself), and can get a push alert (it shows on a paired Apple Watch).
//
// No accounts and nothing personal: a match is a short code that expires a few hours after the last point. Storage is
// the project's free Upstash Redis (Vercel Marketplace), reached over its REST API. The push keys are made once and
// kept there too, so the only setup is connecting the Redis store to the project.

import { createHash, randomBytes } from 'node:crypto'
import { generateVAPIDKeys, sendNotification } from 'web-push'

const TTL = 6 * 3600
/** Codes people can read out loud: no 0/O, 1/I/L. */
const ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'
const CODE = /^[A-HJKMNP-Z2-9]{5}$/
const CMD = /^(point:(us|them)|undo):\d{1,4}$/
const SITE = 'https://gopadelpop.vercel.app'

const url = process.env.KV_REST_API_URL ?? process.env.UPSTASH_REDIS_REST_URL
const token = process.env.KV_REST_API_TOKEN ?? process.env.UPSTASH_REDIS_REST_TOKEN

async function redis(cmd: (string | number)[]): Promise<any> {
  const r = await fetch(url!, { method: 'POST', headers: { Authorization: `Bearer ${token}` }, body: JSON.stringify(cmd) })
  const j = await r.json() as { result?: any; error?: string }
  if (j.error) throw new Error(j.error)
  return j.result
}

const keys = (code: string) => ({ m: `pp:m:${code}`, c: `pp:c:${code}`, s: `pp:s:${code}` })
const sha = (s: string) => createHash('sha256').update(s).digest('hex')

const CORS = { 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Methods': 'GET, POST, OPTIONS', 'Access-Control-Allow-Headers': 'Content-Type' }
function json(body: unknown, status = 200, cdnSeconds = 0) {
  const h: Record<string, string> = { ...CORS, 'Content-Type': 'application/json', 'Cache-Control': 'no-store' }
  // Many people watching one match cost one storage read a second: the CDN answers the rest.
  if (cdnSeconds) h['Vercel-CDN-Cache-Control'] = `max-age=${cdnSeconds}`
  return new Response(JSON.stringify(body), { status, headers: h })
}

// ---------- Push keys ----------

type Vapid = { publicKey: string; privateKey: string }
let vapid: Vapid | null = null
async function vapidKeys(): Promise<Vapid> {
  if (vapid) return vapid
  if (process.env.VAPID_PUBLIC_KEY && process.env.VAPID_PRIVATE_KEY) return (vapid = { publicKey: process.env.VAPID_PUBLIC_KEY, privateKey: process.env.VAPID_PRIVATE_KEY })
  const fresh = generateVAPIDKeys()
  await redis(['SET', 'pp:vapid', JSON.stringify(fresh), 'NX'])
  return (vapid = JSON.parse(await redis(['GET', 'pp:vapid'])) as Vapid)
}

// ---------- Scripts (one storage command each) ----------

/** Host: checks the key, stores the score, hands back the taps waiting, keeps the match alive. */
const HOST = `
if redis.call('HGET', KEYS[1], 'h') ~= ARGV[1] then return {-1} end
local old = ''
if ARGV[2] ~= '' then
  old = redis.call('HGET', KEYS[1], 's') or ''
  redis.call('HSET', KEYS[1], 's', ARGV[2], 'ctl', ARGV[3])
  redis.call('HINCRBY', KEYS[1], 'v', 1)
elseif redis.call('HGET', KEYS[1], 'ctl') ~= ARGV[3] then
  redis.call('HSET', KEYS[1], 'ctl', ARGV[3])
end
local cmds = redis.call('LRANGE', KEYS[2], 0, -1)
if #cmds > 0 then redis.call('DEL', KEYS[2]) end
redis.call('EXPIRE', KEYS[1], ARGV[4])
redis.call('EXPIRE', KEYS[3], ARGV[4])
return {1, old, cmds, redis.call('HLEN', KEYS[3])}`

/** Viewer tap: only while the scoring phone lets others score. */
const TAP = `
if redis.call('HGET', KEYS[1], 'ctl') ~= '1' then return 0 end
redis.call('RPUSH', KEYS[2], ARGV[1])
redis.call('LTRIM', KEYS[2], -20, -1)
redis.call('EXPIRE', KEYS[2], 120)
return 1`

/** Alert sign-up: only for a match that exists, at most 60 phones a match. */
const SUB = `
if redis.call('EXISTS', KEYS[1]) == 0 then return 0 end
if redis.call('HLEN', KEYS[2]) >= 60 and redis.call('HEXISTS', KEYS[2], ARGV[1]) == 0 then return -1 end
redis.call('HSET', KEYS[2], ARGV[1], ARGV[2])
redis.call('EXPIRE', KEYS[2], redis.call('TTL', KEYS[1]))
return 1`

// ---------- Alerts ----------

type Snap = Record<string, any>
type Lang = 'en' | 'es' | 'ca' | 'ko'
type Event = 'point' | 'game' | 'set' | 'match'

/** What just happened, from the score before and after. An undo or a new match sends nothing. */
function eventOf(a: Snap | null, b: Snap): { kind: Event; team: 'A' | 'B' } | null {
  if (!a || a.matchId !== b.matchId || !(b.rallies > a.rallies)) return null
  if (b.winner && !a.winner) return { kind: 'match', team: b.winner === 'us' ? 'A' : 'B' }
  if (b.setsA > a.setsA || b.setsB > a.setsB) return { kind: 'set', team: b.setsA > a.setsA ? 'A' : 'B' }
  if (b.gamesA > a.gamesA || b.gamesB > a.gamesB) return { kind: 'game', team: b.gamesA > a.gamesA ? 'A' : 'B' }
  return { kind: 'point', team: b.pointsA !== a.pointsA ? 'A' : 'B' }
}

const WORDS: Record<Lang, { vs: string; match: string; set: string; game: string; games: string; sets: string }> = {
  en: { vs: 'vs', match: '{} win the match', set: 'Set to {}', game: 'Game to {}', games: 'Games', sets: 'Sets' },
  es: { vs: 'vs', match: '{} ganan el partido', set: 'Set para {}', game: 'Juego para {}', games: 'Juegos', sets: 'Sets' },
  ca: { vs: 'contra', match: '{} guanyen el partit', set: 'Set per a {}', game: 'Joc per a {}', games: 'Jocs', sets: 'Sets' },
  ko: { vs: '대', match: '{} 경기 승리', set: '{} 세트 획득', game: '{} 게임 획득', games: '게임', sets: '세트' },
}

function message(e: { kind: Event; team: 'A' | 'B' }, s: Snap, lang: Lang) {
  const w = WORDS[lang] ?? WORDS.en
  const who = e.team === 'A' ? s.nameA : s.nameB
  const games = `${w.games} ${s.gamesA}-${s.gamesB}`
  const body =
    e.kind === 'match' ? `${w.match.replace('{}', who)} · ${s.sets}`
    : e.kind === 'set' ? `${w.set.replace('{}', who)} · ${w.sets} ${s.setsA}-${s.setsB}`
    : e.kind === 'game' ? `${w.game.replace('{}', who)} · ${games}`
    : `${s.pointsA}-${s.pointsB} · ${games}`
  return { title: `${s.nameA} ${w.vs} ${s.nameB}`, body }
}

const wants = (level: string, kind: Event) => kind === 'match' || kind === 'set' || (kind === 'game' && level !== 'sets') || (kind === 'point' && level === 'points')

async function alert(code: string, before: Snap | null, after: Snap) {
  const e = eventOf(before, after)
  if (!e) return
  const subs = await redis(['HGETALL', keys(code).s]) as string[]
  if (!subs?.length) return
  const v = await vapidKeys()
  const gone: string[] = []
  const sends: Promise<unknown>[] = []
  for (let i = 0; i < subs.length; i += 2) {
    const id = subs[i]
    let row: { sub: any; lang: Lang; level: string }
    try { row = JSON.parse(subs[i + 1]) } catch { gone.push(id); continue }
    if (!wants(row.level, e.kind)) continue
    const m = message(e, after, row.lang)
    const payload = JSON.stringify({ ...m, tag: `pp-${code}`, url: `/live/${code}` })
    sends.push(sendNotification(row.sub, payload, {
      vapidDetails: { subject: SITE, publicKey: v.publicKey, privateKey: v.privateKey },
      TTL: e.kind === 'point' ? 30 : 300,
      urgency: e.kind === 'point' ? 'normal' : 'high',
      timeout: 4000,
    }).catch((err: any) => { if (err?.statusCode === 404 || err?.statusCode === 410) gone.push(id) }))
  }
  await Promise.allSettled(sends)
  if (gone.length) await redis(['HDEL', keys(code).s, ...gone])
}

// ---------- Handler ----------

async function post(b: any): Promise<Response> {
  const op = String(b?.op ?? '')
  const code = String(b?.code ?? '').toUpperCase()
  if (op === 'open') {
    const hostKey = randomBytes(18).toString('base64url')
    for (let i = 0; i < 6; i++) {
      const c = Array.from(randomBytes(5), x => ALPHABET[x % ALPHABET.length]).join('')
      if (await redis(['HSETNX', keys(c).m, 'h', sha(hostKey)])) {
        await redis(['EXPIRE', keys(c).m, TTL])
        return json({ code: c, hostKey })
      }
    }
    return json({ error: 'busy' }, 503)
  }
  if (!CODE.test(code)) return json({ error: 'code' }, 400)
  const k = keys(code)
  switch (op) {
    case 'host': {
      const state = b.s == null ? '' : JSON.stringify(b.s)
      if (state.length > 6000) return json({ error: 'size' }, 413)
      const r = await redis(['EVAL', HOST, 3, k.m, k.c, k.s, sha(String(b.hostKey ?? '')), state, b.ctl ? '1' : '0', TTL]) as any[]
      if (r[0] !== 1) return json({ error: 'gone' }, 410)
      const [, old, cmds, subs] = r
      if (state && subs > 0) {
        let before: Snap | null = null
        try { before = old ? JSON.parse(old) : null } catch { /* first score */ }
        await alert(code, before, b.s).catch(() => {})
      }
      return json({ cmds, watchers: subs })
    }
    case 'tap': {
      const cmd = String(b.cmd ?? '')
      if (!CMD.test(cmd)) return json({ error: 'cmd' }, 400)
      const ok = await redis(['EVAL', TAP, 2, k.m, k.c, cmd])
      return json({ ok: ok === 1 }, ok === 1 ? 200 : 403)
    }
    case 'sub': {
      const sub = b.sub
      const endpoint = String(sub?.endpoint ?? '')
      if (!/^https:\/\//.test(endpoint) || !sub?.keys?.p256dh || !sub?.keys?.auth) return json({ error: 'sub' }, 400)
      const lang: Lang = ['en', 'es', 'ca', 'ko'].includes(b.lang) ? b.lang : 'en'
      const level = ['points', 'games', 'sets'].includes(b.level) ? b.level : 'games'
      const row = JSON.stringify({ sub: { endpoint, keys: { p256dh: String(sub.keys.p256dh), auth: String(sub.keys.auth) } }, lang, level })
      const r = await redis(['EVAL', SUB, 2, k.m, k.s, sha(endpoint), row])
      return json({ ok: r === 1 }, r === 1 ? 200 : r === 0 ? 404 : 429)
    }
    case 'unsub':
      await redis(['HDEL', k.s, sha(String(b.endpoint ?? ''))])
      return json({ ok: true })
    case 'close': {
      if (await redis(['HGET', k.m, 'h']) !== sha(String(b.hostKey ?? ''))) return json({ error: 'gone' }, 410)
      await redis(['DEL', k.m, k.c, k.s])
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
      if (req.method === 'GET') {
        const q = new URL(req.url).searchParams
        if (q.get('op') === 'key') return json({ key: (await vapidKeys()).publicKey }, 200, 3600)
        const code = String(q.get('code') ?? '').toUpperCase()
        if (!CODE.test(code)) return json({ error: 'code' }, 400)
        const [s, ctl, v] = await redis(['HMGET', keys(code).m, 's', 'ctl', 'v']) as (string | null)[]
        if (s == null && v == null) {
          const exists = await redis(['EXISTS', keys(code).m])
          return exists ? json({ s: null, ctl: ctl === '1', v: 0 }, 200, 1) : json({ error: 'gone' }, 404, 1)
        }
        return json({ s: s ? JSON.parse(s) : null, ctl: ctl === '1', v: Number(v ?? 0) }, 200, 1)
      }
      if (req.method === 'POST') {
        const text = await req.text()
        if (text.length > 8000) return json({ error: 'size' }, 413)
        let b: any
        try { b = JSON.parse(text) } catch { return json({ error: 'json' }, 400) }
        return await post(b)
      }
      return json({ error: 'method' }, 405)
    } catch {
      return json({ error: 'relay' }, 502)
    }
  },
}
