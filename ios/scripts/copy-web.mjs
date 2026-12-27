// Copies the built web app (../web/dist) into www/ for the iOS app, like the Android build does: without the Android
// downloads (the APKs) and without the service worker, since the files already ship inside the app.
import { cpSync, existsSync, rmSync } from 'node:fs'
import { basename } from 'node:path'

const from = new URL('../../web/dist', import.meta.url).pathname
const to = new URL('../www', import.meta.url).pathname
if (!existsSync(`${from}/index.html`)) throw new Error('Build the web app first: cd web && npm ci && npm run build')
const skip = (f) => /\.apk$|^sw\.js$|^workbox-.*\.js$|^registerSW\.js$|^manifest\.webmanifest$/.test(basename(f))
rmSync(to, { recursive: true, force: true })
cpSync(from, to, { recursive: true, filter: (f) => !skip(f) })
console.log('copied web/dist to ios/www')
