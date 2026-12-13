// Clicker buttons that arrive as media keys. A phone sends play/pause, next and previous from a Bluetooth remote to
// whichever page is playing media, not as key presses, so while the scoreboard is open a silent track plays and
// the page registers itself as the media player. Each media action counts as one clicker press.
// Volume buttons can never be caught this way: phones change the volume before any web page hears them.

let el: HTMLAudioElement | null = null
let onPress: ((source: string) => void) | null = null

/** A few seconds of digital silence as a WAV, so the page has real media to play. */
function silence(seconds = 5, rate = 8000): string {
  const n = seconds * rate, b = new ArrayBuffer(44 + n * 2), v = new DataView(b)
  const w = (o: number, s: string) => { for (let i = 0; i < s.length; i++) v.setUint8(o + i, s.charCodeAt(i)) }
  w(0, 'RIFF'); v.setUint32(4, 36 + n * 2, true); w(8, 'WAVE'); w(12, 'fmt ')
  v.setUint32(16, 16, true); v.setUint16(20, 1, true); v.setUint16(22, 1, true); v.setUint32(24, rate, true)
  v.setUint32(28, rate * 2, true); v.setUint16(32, 2, true); v.setUint16(34, 16, true); w(36, 'data'); v.setUint32(40, n * 2, true)
  return URL.createObjectURL(new Blob([b], { type: 'audio/wav' }))
}

const ACTIONS: MediaSessionAction[] = ['play', 'pause', 'nexttrack', 'previoustrack', 'seekforward', 'seekbackward', 'stop']

/** Starts listening for media buttons. Call from inside a tap: browsers only start media after one. */
export function startRemote(press: (source: string) => void) {
  onPress = press
  const ms = navigator.mediaSession
  if (!ms || (el && !el.paused)) return
  if (!el) {
    el = new Audio(silence())
    el.loop = true
    el.setAttribute('playsinline', '')
  }
  void el.play().then(() => {
    ms.metadata = new MediaMetadata({ title: 'PadelPop scoreboard', artist: 'Clicker ready', artwork: [{ src: 'icons/icon-512.png', sizes: '512x512', type: 'image/png' }] })
    ms.playbackState = 'playing'
    for (const a of ACTIONS) {
      try {
        ms.setActionHandler(a, () => {
          onPress?.(`media:${a}`)
          // Stay the active player, so the next press comes here too.
          if (el && el.paused) void el.play().catch(() => {})
          ms.playbackState = 'playing'
        })
      } catch { /* this browser does not offer that action */ }
    }
  }).catch(() => { /* not allowed yet: the next tap tries again */ })
}

export function stopRemote() {
  onPress = null
  el?.pause()
  const ms = navigator.mediaSession
  if (!ms) return
  for (const a of ACTIONS) { try { ms.setActionHandler(a, null) } catch { /* fine */ } }
  ms.playbackState = 'none'
}

export const remoteActive = () => !!el && !el.paused
