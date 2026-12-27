// PadelPop online, the client side. Every feature talks to accounts and the feed through this file:
//   openComposer(draft)  lets the person post something (they choose who sees it, and whether place and heart rate go)
//   useMe()              the signed-in person, or null
//   call(op, body?)      the API itself (web/api/social.ts)
import { useEffect, useState } from 'preact/hooks'
import { startAuthentication, startRegistration, browserSupportsWebAuthn } from '@simplewebauthn/browser'
import { inApp, onBrowserSignin, openInBrowser } from '../native'
import type { Draft, User } from './types'

/** Inside the Android app the files are local, so the API is the live site's. */
const API = (inApp ? 'https://gopadelpop.vercel.app' : '') + '/api/social'
const TOKEN = 'pp.session'
const ME = 'pp.me'

export class ApiError extends Error { constructor(public code: string, public status: number) { super(code) } }

const token = () => localStorage.getItem(TOKEN)

export async function call<T = any>(op: string, body?: Record<string, unknown>, query?: Record<string, string | number | null | undefined>): Promise<T> {
  const headers: Record<string, string> = {}
  const t = token()
  if (t) headers.Authorization = `Bearer ${t}`
  let res: Response
  try {
    if (body) {
      headers['Content-Type'] = 'application/json'
      res = await fetch(API, { method: 'POST', headers, body: JSON.stringify({ op, ...body }) })
    } else {
      const q = new URLSearchParams({ op })
      for (const [k, v] of Object.entries(query ?? {})) if (v != null && v !== '') q.set(k, String(v))
      res = await fetch(`${API}?${q}`, { headers })
    }
  } catch { throw new ApiError('offline', 0) }
  const j = await res.json().catch(() => ({ error: 'server' }))
  if (!res.ok || j.error) {
    if (res.status === 401 && j.error === 'auth') setSession(null, null)
    throw new ApiError(j.error ?? 'server', res.status)
  }
  return j as T
}

// ---------- Who is signed in ----------

let me: User | null = (() => { try { return token() ? JSON.parse(localStorage.getItem(ME) ?? 'null') : null } catch { return null } })()
const watchers = new Set<(u: User | null) => void>()
export const currentUser = () => me

export function setSession(t: string | null | undefined, u: User | null) {
  if (t) localStorage.setItem(TOKEN, t)
  else if (t === null && !u) localStorage.removeItem(TOKEN)
  if (u) localStorage.setItem(ME, JSON.stringify(u)); else localStorage.removeItem(ME)
  me = u
  for (const w of watchers) w(u)
}

export function useMe(): User | null {
  const [u, setU] = useState(me)
  useEffect(() => { watchers.add(setU); return () => { watchers.delete(setU) } }, [])
  return u
}

/** Checks the session with the server (it may have been signed out elsewhere). */
export async function refreshMe(): Promise<{ unread: number; following: number; followers: number } | null> {
  if (!token()) return null
  const r = await call<{ me: User | null; unread: number; following: number; followers: number }>('me')
  if (!r.me) { setSession(null, null); return null }
  setSession(undefined, r.me)
  return r
}

export const passkeysWork = () => !inApp && browserSupportsWebAuthn()

export async function signUp(handle: string, profile: Partial<User>): Promise<string> {
  const { ch, options } = await call('signup', { handle, name: profile.name })
  const response = await startRegistration({ optionsJSON: options })
  const r = await call<{ token: string; me: User; recovery: string }>('signup2', { ch, response, profile })
  setSession(r.token, r.me)
  return r.recovery
}

export async function signIn(): Promise<User> {
  const { ch, options } = await call('signin', {})
  const response = await startAuthentication({ optionsJSON: options })
  const r = await call<{ token: string; me: User }>('signin2', { ch, response })
  setSession(r.token, r.me)
  return r.me
}

export async function recover(handle: string, key: string): Promise<User> {
  const r = await call<{ token: string; me: User }>('recover', { handle, key })
  setSession(r.token, r.me)
  return r.me
}

export async function addPasskey() {
  const { ch, options } = await call('addkey', {})
  const response = await startRegistration({ optionsJSON: options })
  await call('addkey2', { ch, response })
}

// ---------- Signing in the Android app through the browser (passkeys don't work in its WebView) ----------

const HANDOFF = 'pp.handoff'

/** In the app: opens the site in the browser to sign in there. The session comes back through onBrowserSignin. */
export function signInWithBrowser() {
  const state = rand()
  localStorage.setItem(HANDOFF, state)
  openInBrowser(`${SITE}/app-signin?s=${state}`)
}

/** In the browser, signed in: makes a separate session for the app and opens the app with it. */
export async function sendToApp(state: string) {
  const r = await call<{ token: string }>('handoff', {})
  location.href = `padelpop://signin?s=${encodeURIComponent(state)}&t=${encodeURIComponent(r.token)}`
}

const rand = () => Array.from(crypto.getRandomValues(new Uint8Array(16)), x => x.toString(16).padStart(2, '0')).join('')
const signinWaiters = new Set<(u: User) => void>()
/** Runs f when the app gets signed in from the browser. */
export const onAppSignin = (f: (u: User) => void) => { signinWaiters.add(f); return () => { signinWaiters.delete(f) } }

if (inApp) onBrowserSignin(async (state, t) => {
  const want = localStorage.getItem(HANDOFF)
  if (!want || state !== want || !/^[A-Za-z0-9]{20,64}$/.test(t)) return
  localStorage.removeItem(HANDOFF)
  localStorage.setItem(TOKEN, t)
  try {
    const r = await refreshMe()
    if (r && me) for (const f of signinWaiters) f(me)
  } catch { localStorage.removeItem(TOKEN) }
})

export async function signOut() {
  try { await call('signout', {}) } catch {}
  setSession(null, null)
}

// ---------- The composer ----------

let composerHost: ((d: Draft | null) => void) | null = null
export const setComposerHost = (f: typeof composerHost) => { composerHost = f }

/** Opens the "post to feed" sheet over whatever is on screen. */
export function openComposer(draft: Draft) { composerHost?.(draft) }

// ---------- Links ----------

export const SITE = 'https://gopadelpop.vercel.app'
export const profileLink = (handle: string) => `${SITE}/u/${handle}`
export const postLink = (id: string) => `${SITE}/p/${id}`

/** /u/handle or /p/id in the address bar, or /app-signin?s=... when the Android app sent someone to sign in. */
export function routeFromPath(path = location.pathname, search = location.search): { user?: string; post?: string; app?: string } | null {
  if (/^\/app-signin\/?$/.test(path)) {
    const s = new URLSearchParams(search).get('s') ?? ''
    if (/^[a-f0-9]{32}$/.test(s)) return { app: s }
  }
  const u = /^\/u\/([a-z0-9_]{3,20})\/?$/i.exec(path)
  if (u) return { user: u[1].toLowerCase() }
  const p = /^\/p\/([a-z0-9]{6,24})\/?$/.exec(path)
  if (p) return { post: p[1] }
  return null
}
