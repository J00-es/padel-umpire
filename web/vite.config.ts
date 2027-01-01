import { defineConfig } from 'vite'
import preact from '@preact/preset-vite'
import { VitePWA } from 'vite-plugin-pwa'
import { fileURLToPath } from 'node:url'
import { copyFileSync, existsSync, statSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'

// Build the exact approved logo and bundled flag images from checked-in assets.
const brandDir = fileURLToPath(new URL('./brand-assets/', import.meta.url))
const publicDir = fileURLToPath(new URL('./public/', import.meta.url))
mkdirSync(publicDir + 'icons', { recursive: true })
mkdirSync(publicDir + 'flags', { recursive: true })
writeFileSync(publicDir + 'icons/brand-a.png', Buffer.from(readFileSync(brandDir + 'logo-a.b64', 'utf8').trim(), 'base64'))
for (const part of readdirSync(brandDir).filter(x => /^flags-\d+\.json$/.test(x))) {
  const flags = JSON.parse(readFileSync(brandDir + part, 'utf8')) as Record<string, string>
  for (const [code, data] of Object.entries(flags)) {
    if (/^[A-Z]{2}$/.test(code)) writeFileSync(publicDir + 'flags/' + code + '.png', Buffer.from(data, 'base64'))
  }
}
copyFileSync(brandDir + 'FLAG-LICENSE.txt', publicDir + 'flags/LICENSE.txt')

// The Android app (PadelPop 4) is offered on the home page: the latest committed APK is served as /PadelPop.apk.
const apk = fileURLToPath(new URL('../dist/PadelPop4-debug.apk', import.meta.url))
const hasApk = existsSync(apk)
const watchApkPath = fileURLToPath(new URL('../dist/PadelPopWatch-debug.apk', import.meta.url))
const androidApk = {
  name: 'android-apk',
  apply: 'build' as const,
  closeBundle() {
    if (!hasApk) { console.log('android-apk: no APK found, the Android button stays hidden'); return }
    copyFileSync(apk, fileURLToPath(new URL('./dist/PadelPop.apk', import.meta.url)))
    console.log(`android-apk: served as PadelPop.apk (${Math.round(statSync(apk).size / 1048576)} MB)`)
    // The watch app, for a computer to install on the watch (a watch can't install from a link itself).
    const watchApk = fileURLToPath(new URL('../dist/PadelPopWatch-debug.apk', import.meta.url))
    if (existsSync(watchApk)) {
      copyFileSync(watchApk, fileURLToPath(new URL('./dist/PadelPopWatch.apk', import.meta.url)))
      console.log(`watch-apk: served as PadelPopWatch.apk (${Math.round(statSync(watchApk).size / 1048576)} MB)`)
    }
  },
}

// Served by Vercel at the site root.
const base = process.env.BASE ?? '/'

export default defineConfig({
  base,
  resolve: {
    alias: { '@engine': fileURLToPath(new URL('./engine/padel-engine.mjs', import.meta.url)) },
  },
  define: {
    __APK_MB__: JSON.stringify(hasApk ? Math.round(statSync(apk).size / 1048576) : 0),
    __WATCH_MB__: JSON.stringify(existsSync(watchApkPath) ? Math.round(statSync(watchApkPath).size / 1048576) : 0),
  },
  build: { target: 'es2020', chunkSizeWarningLimit: 1500 },
  plugins: [
    preact(),
    androidApk,
    VitePWA({
      // The page decides when to switch to a new version (straight away unless a match is being scored).
      registerType: 'prompt',
      includeAssets: ['fonts/*.woff2', 'icons/*.png'],
      manifest: {
        name: 'PadelPop',
        short_name: 'PadelPop',
        description: 'Padel umpire: tap or say the point, the umpire calls the score.',
        lang: 'en',
        display: 'standalone',
        orientation: 'any',
        background_color: '#0B0A16',
        theme_color: '#0B0A16',
        start_url: '.',
        scope: '.',
        icons: [
          { src: 'icons/brand-a.png', sizes: '512x512', type: 'image/png', purpose: 'any' },
        ],
      },
      workbox: {
        globPatterns: ['**/*.{js,css,html,ttf,woff2,m4a,png,svg,webmanifest}'],
        // Country flags (about 250, opt-in) are saved as they are first shown instead of all up front.
        globIgnores: ['voice/**', 'beta.html', 'beta/**', 'flags/**'],
        maximumFileSizeToCacheInBytes: 4 * 1024 * 1024,
        navigateFallback: 'index.html',
        navigateFallbackDenylist: [/\.apk$/, /^\/api\//, /\.html$/],
        // Live score alerts: the push and notification-tap handlers.
        importScripts: ['push-sw.js'],
        runtimeCaching: [{
          // Umpire clips: downloaded once (all of a voice when you pick it), then played offline.
          urlPattern: ({ url }) => url.pathname.includes('/voice/'),
          handler: 'CacheFirst',
          options: { cacheName: 'voice', expiration: { maxEntries: 6000 }, cacheableResponse: { statuses: [0, 200] } },
        }, {
          // Arcade art (website only, opt-in) and flags: kept for offline use once shown.
          urlPattern: ({ url }) => /\/pop\/[\w-]+\.webp$|\/flags\/[A-Z]{2}\.png$/.test(url.pathname),
          handler: 'CacheFirst',
          options: { cacheName: 'art', expiration: { maxEntries: 400 }, cacheableResponse: { statuses: [0, 200] } },
        }],
      },
    }),
  ],
})

