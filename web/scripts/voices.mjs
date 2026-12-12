// Copies the Android app's umpire clips into public/voice/<folder>/ as AAC (.m4a), which every phone browser plays,
// and writes public/voice/<folder>/index.json (the clip ids) so a voice can be saved for offline use in one go.
// Needs ffmpeg. Unchanged clips are skipped.
import { execFileSync } from 'node:child_process'
import { existsSync, mkdirSync, readdirSync, statSync, writeFileSync } from 'node:fs'
import { join, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { cpus } from 'node:os'

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..')
const out = join(root, 'web', 'public', 'voice')
const sources = ['main', 'v3'].map(f => join(root, 'app', 'src', f, 'assets', 'voice'))
const jobs = []
const ids = {}
for (const src of sources) {
  if (!existsSync(src)) continue
  for (const folder of readdirSync(src)) {
    const dir = join(src, folder)
    if (!statSync(dir).isDirectory()) continue
    mkdirSync(join(out, folder), { recursive: true })
    for (const f of readdirSync(dir)) {
      if (!f.endsWith('.ogg')) continue
      const id = f.slice(0, -4)
      // PadelPop's own copy of a clip (v3) wins over the shared one (main), as it does in the app.
      if (src === sources[0] && existsSync(join(sources[1], folder, f))) { (ids[folder] ??= new Set()).add(id); continue }
      ;(ids[folder] ??= new Set()).add(id)
      const from = join(dir, f), to = join(out, folder, id + '.m4a')
      if (existsSync(to) && statSync(to).mtimeMs >= statSync(from).mtimeMs) continue
      jobs.push([from, to])
    }
  }
}
for (const [folder, set] of Object.entries(ids)) writeFileSync(join(out, folder, 'index.json'), JSON.stringify([...set].sort()))
let next = 0
const run = () => {
  while (next < jobs.length) {
    const [from, to] = jobs[next++]
    execFileSync('ffmpeg', ['-v', 'error', '-y', '-i', from, '-c:a', 'aac', '-b:a', '96k', '-ac', '1', '-ar', '48000', '-movflags', '+faststart', to])
  }
}
// Simple parallelism: split the list across worker processes.
const n = Math.max(1, Math.min(cpus().length, 8))
if (jobs.length > 200 && !process.env.VOICES_CHILD) {
  const { spawn } = await import('node:child_process')
  await Promise.all(Array.from({ length: n }, (_, k) => new Promise((res, rej) => {
    const p = spawn(process.execPath, [fileURLToPath(import.meta.url)], { env: { ...process.env, VOICES_CHILD: `${k}/${n}` }, stdio: 'inherit' })
    p.on('exit', c => (c === 0 ? res() : rej(new Error('ffmpeg worker failed'))))
  })))
} else if (process.env.VOICES_CHILD) {
  const [k, m] = process.env.VOICES_CHILD.split('/').map(Number)
  const mine = jobs.filter((_, i) => i % m === k)
  for (const [from, to] of mine) execFileSync('ffmpeg', ['-v', 'error', '-y', '-i', from, '-c:a', 'aac', '-b:a', '96k', '-ac', '1', '-ar', '48000', '-movflags', '+faststart', to])
} else run()
if (!process.env.VOICES_CHILD) console.log(`voices: ${Object.keys(ids).length} folders, ${jobs.length} clips converted`)
