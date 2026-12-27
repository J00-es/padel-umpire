// Live score alerts (web/api/live.ts sends them). Loaded into the app's service worker. On an iPhone the
// notification also shows on the paired Apple Watch.
self.addEventListener('push', event => {
  let m = {}
  try { m = event.data ? event.data.json() : {} } catch { m = { title: 'PadelPop', body: event.data ? event.data.text() : '' } }
  event.waitUntil(self.registration.showNotification(m.title || 'PadelPop', {
    body: m.body || '',
    tag: m.tag || 'padelpop-live',
    renotify: true,
    icon: 'icons/icon-192.png',
    badge: 'icons/icon-192.png',
    data: { url: m.url || '/' },
  }))
})

self.addEventListener('notificationclick', event => {
  event.notification.close()
  const url = new URL(event.notification.data?.url || '/', self.location.origin).href
  event.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(list => {
    for (const c of list) if (c.url === url && 'focus' in c) return c.focus()
    return self.clients.openWindow(url)
  }))
})
