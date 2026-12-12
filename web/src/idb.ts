// A tiny key/value store in IndexedDB for sound files the person makes or picks: their own voice clips and their
// own music. It stays on this phone only: it is never uploaded and never part of the Google Drive backup.

let db: Promise<IDBDatabase> | null = null
function open(): Promise<IDBDatabase> {
  db ??= new Promise((res, rej) => {
    const r = indexedDB.open('padelpop-sounds', 1)
    r.onupgradeneeded = () => r.result.createObjectStore('files')
    r.onsuccess = () => res(r.result)
    r.onerror = () => { db = null; rej(r.error) }
  })
  return db
}
function run<T>(mode: IDBTransactionMode, f: (s: IDBObjectStore) => IDBRequest): Promise<T> {
  return open().then(d => new Promise<T>((res, rej) => {
    const q = f(d.transaction('files', mode).objectStore('files'))
    q.onsuccess = () => res(q.result as T)
    q.onerror = () => rej(q.error)
  }))
}

export const files = {
  get: (key: string) => run<Blob | undefined>('readonly', s => s.get(key)).catch(() => undefined),
  put: (key: string, b: Blob) => run<void>('readwrite', s => s.put(b, key)),
  del: (key: string) => run<void>('readwrite', s => s.delete(key)),
  keys: (prefix: string) => run<IDBValidKey[]>('readonly', s => s.getAllKeys()).then(k => k.map(String).filter(x => x.startsWith(prefix))).catch(() => [] as string[]),
}
