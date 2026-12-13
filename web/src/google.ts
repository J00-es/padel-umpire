// Optional Google sign-in, only to back up and restore your matches in your own Google Drive.
// Uses the hidden app-data folder (drive.appdata): the app can see only its own backup file, nothing else in Drive.
// There is no server: the browser talks to Google directly, and nothing is sent anywhere else.

import { store } from './store'
import { inApp } from './native'

const SCOPE = 'https://www.googleapis.com/auth/drive.appdata openid email profile'
const FILE = 'padelpop-backup.json'

/** Set at build time (VITE_GOOGLE_CLIENT_ID) or pasted in Settings. */
export function clientId(): string {
  return store.meta().googleClientId?.trim() || (import.meta.env.VITE_GOOGLE_CLIENT_ID as string | undefined) || ''
}

let gisLoading: Promise<void> | null = null
function loadGis(): Promise<void> {
  if ((window as any).google?.accounts?.oauth2) return Promise.resolve()
  gisLoading ??= new Promise((res, rej) => {
    const s = document.createElement('script')
    s.src = 'https://accounts.google.com/gsi/client'
    s.async = true
    s.onload = () => res()
    s.onerror = () => { gisLoading = null; rej(new Error('Could not reach Google. Are you online?')) }
    document.head.appendChild(s)
  })
  return gisLoading
}

let token: { value: string; until: number } | null = null

/** Asks Google for a short-lived access token (a popup the first time, silent afterwards). */
async function getToken(interactive: boolean): Promise<string> {
  if (token && Date.now() < token.until - 60_000) return token.value
  // Google does not allow its sign-in inside an app's web view.
  if (inApp) throw new Error('Google Drive backup works on the web version (gopadelpop.vercel.app) for now, not in the Android app.')
  const id = clientId()
  if (!id) throw new Error('No Google client ID set yet. Add one in Settings → Google Drive backup.')
  await loadGis()
  return new Promise((res, rej) => {
    const client = (window as any).google.accounts.oauth2.initTokenClient({
      client_id: id,
      scope: SCOPE,
      prompt: interactive ? '' : 'none',
      callback: (r: any) => {
        if (r.error || !r.access_token) { rej(new Error(r.error_description || r.error || 'Sign-in was cancelled')); return }
        token = { value: r.access_token, until: Date.now() + Number(r.expires_in ?? 3600) * 1000 }
        res(r.access_token)
      },
      error_callback: (e: any) => rej(new Error(e?.message || e?.type || 'Sign-in was cancelled')),
    })
    client.requestAccessToken()
  })
}

async function api(path: string, init: RequestInit = {}, interactive = false): Promise<Response> {
  const t = await getToken(interactive)
  const r = await fetch(path, { ...init, headers: { ...(init.headers ?? {}), Authorization: `Bearer ${t}` } })
  if (r.status === 401) { token = null; throw new Error('Google sign-in expired. Sign in again.') }
  if (!r.ok) throw new Error(`Google Drive said ${r.status}`)
  return r
}

export async function signIn(): Promise<{ name?: string; email?: string; picture?: string }> {
  await getToken(true)
  const me = await (await api('https://openidconnect.googleapis.com/v1/userinfo')).json()
  const m = store.meta()
  store.saveMeta({ ...m, googleEmail: me.email, googleName: me.name, googlePicture: me.picture, autoBackup: m.autoBackup ?? true })
  return me
}

export function signOut() {
  if (token && (window as any).google?.accounts?.oauth2) (window as any).google.accounts.oauth2.revoke(token.value, () => {})
  token = null
  const m = store.meta()
  delete m.googleEmail; delete m.googleName; delete m.googlePicture
  store.saveMeta(m)
}

export const signedIn = () => !!store.meta().googleEmail

async function findFile(interactive: boolean): Promise<string | null> {
  const q = encodeURIComponent(`name='${FILE}'`)
  const r = await api(`https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=${q}&fields=files(id,modifiedTime)`, {}, interactive)
  const j = await r.json()
  return j.files?.[0]?.id ?? null
}

/** Uploads settings and every match. */
export async function backup(interactive = false): Promise<void> {
  const body = JSON.stringify(store.snapshot())
  const id = await findFile(interactive)
  const boundary = 'pp' + Math.random().toString(36).slice(2)
  const meta = id ? {} : { name: FILE, parents: ['appDataFolder'] }
  const multipart =
    `--${boundary}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${JSON.stringify(meta)}\r\n` +
    `--${boundary}\r\nContent-Type: application/json\r\n\r\n${body}\r\n--${boundary}--`
  const url = id
    ? `https://www.googleapis.com/upload/drive/v3/files/${id}?uploadType=multipart`
    : 'https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart'
  await api(url, { method: id ? 'PATCH' : 'POST', headers: { 'Content-Type': `multipart/related; boundary=${boundary}` }, body: multipart }, interactive)
  store.saveMeta({ ...store.meta(), lastBackupAt: Date.now() })
}

/** Downloads the backup and merges it in. Returns how many matches were new on this device. */
export async function restore(interactive = true): Promise<number> {
  const id = await findFile(interactive)
  if (!id) throw new Error('No backup in your Drive yet.')
  const b = await (await api(`https://www.googleapis.com/drive/v3/files/${id}?alt=media`, {}, interactive)).json()
  return store.restore(b)
}

/** After a match ends: back up quietly if signed in with auto backup on. Errors are ignored (retried next time). */
export async function autoBackup() {
  const m = store.meta()
  if (!m.googleEmail || m.autoBackup === false || !clientId()) return
  try { await backup(false) } catch { /* offline or token needs a tap: next time */ }
}
