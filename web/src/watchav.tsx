import { render } from 'preact'
import { Avatar } from './kit'
import type { Look } from './kit'

/** The players' avatars as small PNGs for the watch (base64, no prefix). Made once per look and kept. */
const made = new Map<string, Promise<string>>()

export function avatarPng(look: Look, px = 72): Promise<string> {
  const key = JSON.stringify(look) + px
  let p = made.get(key)
  if (!p) { p = draw(look, px).catch(() => ''); made.set(key, p) }
  return p
}

function load(src: string): Promise<HTMLImageElement> {
  return new Promise((ok, fail) => { const i = new Image(); i.onload = () => ok(i); i.onerror = fail; i.src = src })
}

async function draw(look: Look, px: number): Promise<string> {
  const c = document.createElement('canvas'); c.width = c.height = px
  const g = c.getContext('2d')!
  g.beginPath(); g.arc(px / 2, px / 2, px / 2, 0, Math.PI * 2); g.closePath()
  g.fillStyle = '#1A1440'; g.fill(); g.save(); g.clip()
  if (look.photo) {
    g.drawImage(await load(look.photo), 0, 0, px, px)
  } else {
    // Draw the cartoon still: render it off screen and take its SVG.
    const box = document.createElement('div')
    box.style.cssText = 'position:fixed;left:-9999px;top:0'
    document.body.appendChild(box)
    render(<Avatar look={look} size={px} bg={null} />, box)
    const svg = box.querySelector('svg')!
    svg.querySelectorAll('animate,animateTransform').forEach(a => a.remove())
    svg.setAttribute('xmlns', 'http://www.w3.org/2000/svg')
    svg.setAttribute('width', String(px)); svg.setAttribute('height', String(px))
    const url = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svg.outerHTML)
    render(null, box); box.remove()
    g.drawImage(await load(url), 0, 0, px, px)
  }
  g.restore()
  g.lineWidth = Math.max(2, px * 0.05); g.strokeStyle = look.shirt
  g.beginPath(); g.arc(px / 2, px / 2, px / 2 - g.lineWidth / 2, 0, Math.PI * 2); g.stroke()
  return c.toDataURL('image/png').split(',')[1] ?? ''
}
