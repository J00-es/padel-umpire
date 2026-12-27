// Court cam videos, kept in this browser (IndexedDB) and nowhere else. A recording is saved in pieces of a couple of
// seconds as it is made, so a crash or a dead battery loses at most the last piece.

export type VideoMeta = {
  id: string
  /** Wall clock (ms) of the video's first frame: this is what lines the video up with the scores. */
  startedAt: number
  endedAt?: number
  mime: string
  width: number
  height: number
  bytes: number
  pieces: number
  sound: boolean
}

let db: Promise<IDBDatabase> | null = null
function open(): Promise<IDBDatabase> {
  db ??= new Promise((res, rej) => {
    const r = indexedDB.open('padelpop-video', 1)
    r.onupgradeneeded = () => {
      r.result.createObjectStore('meta', { keyPath: 'id' })
      r.result.createObjectStore('pieces')
    }
    r.onsuccess = () => res(r.result)
    r.onerror = () => { db = null; rej(r.error) }
  })
  return db
}

function tx<T>(stores: string[], mode: IDBTransactionMode, f: (t: IDBTransaction) => IDBRequest | void): Promise<T> {
  return open().then(d => new Promise<T>((res, rej) => {
    const t = d.transaction(stores, mode)
    const q = f(t)
    t.oncomplete = () => res(q ? q.result as T : (undefined as T))
    t.onerror = () => rej(t.error)
    t.onabort = () => rej(t.error)
  }))
}

const key = (id: string, n: number) => `${id}:${String(n).padStart(6, '0')}`

export const vault = {
  list: () => tx<VideoMeta[]>(['meta'], 'readonly', t => t.objectStore('meta').getAll()).catch(() => [] as VideoMeta[]),
  get: (id: string) => tx<VideoMeta | undefined>(['meta'], 'readonly', t => t.objectStore('meta').get(id)),
  saveMeta: (m: VideoMeta) => tx<void>(['meta'], 'readwrite', t => { t.objectStore('meta').put(m) }),
  addPiece: (m: VideoMeta, n: number, b: Blob) => tx<void>(['meta', 'pieces'], 'readwrite', t => {
    t.objectStore('pieces').put(b, key(m.id, n))
    t.objectStore('meta').put(m)
  }),
  /** The whole video as one file. */
  async blob(m: VideoMeta): Promise<Blob> {
    const parts = await tx<Blob[]>(['pieces'], 'readonly', t => t.objectStore('pieces').getAll(IDBKeyRange.bound(key(m.id, 0), key(m.id, 999999))))
    return new Blob(parts, { type: m.mime.split(';')[0] })
  },
  remove: (id: string) => tx<void>(['meta', 'pieces'], 'readwrite', t => {
    t.objectStore('meta').delete(id)
    t.objectStore('pieces').delete(IDBKeyRange.bound(key(id, 0), key(id, 999999)))
  }),
}

/** The best video format this browser can record: MP4 first, because Instagram and TikTok want it. */
export function videoMime(): string {
  if (typeof MediaRecorder === 'undefined') return ''
  return ['video/mp4;codecs=avc1.4d002a,mp4a.40.2', 'video/mp4;codecs=avc1,mp4a.40.2', 'video/mp4', 'video/webm;codecs=vp9,opus', 'video/webm;codecs=vp8,opus', 'video/webm']
    .find(m => { try { return MediaRecorder.isTypeSupported(m) } catch { return false } }) ?? ''
}

export const mb = (bytes: number) => (bytes / 1048576).toFixed(bytes < 10 * 1048576 ? 1 : 0)
export const clock = (sec: number) => {
  const s = Math.max(0, Math.round(sec))
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), r = s % 60
  return h ? `${h}:${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}` : `${m}:${String(r).padStart(2, '0')}`
}
