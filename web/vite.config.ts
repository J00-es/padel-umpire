import { defineConfig } from 'vite'
import preact from '@preact/preset-vite'
import { VitePWA } from 'vite-plugin-pwa'
import { fileURLToPath } from 'node:url'

// Served from GitHub Pages at /padel-umpire/ (BASE can override, e.g. "/" for a local preview).
const base = process.env.BASE ?? (process.env.NODE_ENV === 'production' ? '/padel-umpire/' : '/')

export default defineConfig({
  base,
  resolve: {
    alias: { '@engine': fileURLToPath(new URL('../engine/build/dist/js/productionLibrary/padel-engine.mjs', import.meta.url)) },
  },
  build: { target: 'es2020', chunkSizeWarningLimit: 1500 },
  plugins: [
    preact(),
    VitePWA({
      // The page decides when to switch to a new version (straight away unless a match is being scored).
      registerType: 'prompt',
      includeAssets: ['fonts/*.ttf', 'icons/*.png'],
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
          { src: 'icons/icon-192.png', sizes: '192x192', type: 'image/png' },
          { src: 'icons/icon-512.png', sizes: '512x512', type: 'image/png' },
          { src: 'icons/icon-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
        ],
      },
      workbox: {
        globPatterns: ['**/*.{js,css,html,ttf,png,svg,webmanifest}'],
        globIgnores: ['voice/**'],
        maximumFileSizeToCacheInBytes: 4 * 1024 * 1024,
        navigateFallback: 'index.html',
        runtimeCaching: [{
          // Umpire clips: downloaded once (all of a voice when you pick it), then played offline.
          urlPattern: ({ url }) => url.pathname.includes('/voice/'),
          handler: 'CacheFirst',
          options: { cacheName: 'voice', expiration: { maxEntries: 6000 }, cacheableResponse: { statuses: [0, 200] } },
        }],
      },
    }),
  ],
})
