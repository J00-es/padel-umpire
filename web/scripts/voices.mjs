// Copies the Android app's umpire clips into public/voice/<folder>/ as AAC (.m4a), which every phone browser plays,
// and writes public/voice/<folder>/index.json (the clip ids) so a voice can be saved for offline use in one go.
// Needs ffmpeg. Unchanged clips are skipped: public/voice/<folder>/sources.json keeps a hash of each source clip.
// (File times can't tell, since a fresh checkout gives every file the same time.)
import { execFileSync } from 'node:child_process'
import { existsSync, mkdirSync, readdirSync, readFileSync, statSync, unlinkSync, writeFileSync } from 'node:fs'
import { createHash } from 'node:crypto'
import { join, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { cpus } from 'node:os'

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..')
const out = join(root, 'web', 'public', 'voice')
const sources = ['main', 'v3'].map(f => join(root, 'app', 'src', f, 'assets', 'voice'))
const jobs = []
const ids = {}
const hashes = {}
const known = folder => { try { return JSON.parse(readFileSync(join(out, folder, 'sources.json'), 'utf8')) } catch { return {} } }
const seen = {}
// PadelPop speaks the short script only: its own s_ lines plus the lines it shares with the full script
// (same list as ShortCalls.voiceCatalog). The full-only sentences and Arena's hype shouts are left out.
const spoken = id => /^s_/.test(id) || /^(pts_|deuce|tb_|tiebreak|change_ends|sets_first|set_no_|rules_|mic_off|louder|softer|one_more_set)/.test(id)
for (const src of sources) {
  if (!existsSync(src)) continue
  for (const folder of readdirSync(src)) {
    const dir = join(src, folder)
    if (!statSync(dir).isDirectory()) continue
    // The web and Android apps speak English, Spanish and Català only: the classic apps' Korean clips stay out.
    if (folder.endsWith('_ko')) continue
    mkdirSync(join(out, folder), { recursive: true })
    for (const f of readdirSync(dir)) {
      if (!f.endsWith('.ogg')) continue
      const id = f.slice(0, -4)
      if (!spoken(id)) continue
      // PadelPop's own copy of a clip (v3) wins over the shared one (main), as it does in the app.
      if (src === sources[0] && existsSync(join(sources[1], folder, f))) { (ids[folder] ??= new Set()).add(id); continue }
      ;(ids[folder] ??= new Set()).add(id)
      const from = join(dir, f), to = join(out, folder, id + '.m4a')
      const h = createHash('sha1').update(readFileSync(from)).digest('hex')
      ;(hashes[folder] ??= {})[id] = h
      if (existsSync(to) && (seen[folder] ??= known(folder))[id] === h) continue
      jobs.push([from, to])
    }
  }
}
for (const [folder, set] of Object.entries(ids)) writeFileSync(join(out, folder, 'index.json'), JSON.stringify([...set].sort()))
// Clips PadelPop no longer says are removed, also from folders rendered elsewhere (the Català voices).
if (!process.env.VOICES_CHILD) for (const folder of readdirSync(out)) {
  const dir = join(out, folder)
  if (!statSync(dir).isDirectory()) continue
  const keep = ids[folder] ?? new Set(JSON.parse(readFileSync(join(dir, 'index.json'), 'utf8')).filter(spoken))
  if (!ids[folder]) writeFileSync(join(dir, 'index.json'), JSON.stringify([...keep].sort()))
  for (const f of readdirSync(dir)) if (f.endsWith('.m4a') && !keep.has(f.slice(0, -4))) unlinkSync(join(dir, f))
}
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
if (!process.env.VOICES_CHILD) for (const [folder, m] of Object.entries(hashes)) writeFileSync(join(out, folder, 'sources.json'), JSON.stringify(m, Object.keys(m).sort()))
if (!process.env.VOICES_CHILD) console.log(`voices: ${Object.keys(ids).length} folders, ${jobs.length} clips converted`)
