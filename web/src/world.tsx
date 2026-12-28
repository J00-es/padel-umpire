// Browser-only PadelPop world experience. The native and installed PWA shells keep their existing screens.
import { useEffect, useRef } from 'preact/hooks'
import { Avatar, Bg, img, type Look } from './kit'
import type { Duo } from './vs'

export const worldEnabled = () => !((window as any).PadelNative)
  && !(window as any).Capacitor?.isNativePlatform?.()
  && !/PadelPopApp/i.test(navigator.userAgent)
  && !matchMedia('(display-mode: standalone)').matches
  && !(navigator as any).standalone

// Keep the original PadelPop wordmark, with a tighter web-only P racket mark.
export function WorldLogo() {
  return <div class="world-logo">
    <svg viewBox="0 0 120 120" aria-hidden="true">
      <rect x="1" y="1" width="118" height="118" rx="26" fill="#4538f2"/>
      <path d="M37 15H74Q101 15 96 40Q92 65 66 66H56L46 104Q45 109 40 109H20Q14 109 15 104L28 25Q30 15 37 15Z" fill="#fff" stroke="#13112c" stroke-width="5.5" stroke-linejoin="round"/>
      {[0,1,2].map(r => [0,1,2].map(c => <circle cx={43+c*11-r*2} cy={33+r*11} r="3" fill="#13112c"/>))}
      <circle cx="92" cy="27" r="17" fill="#E6FF1A" stroke="#13112c" stroke-width="4"/>
      <path d="M80 39Q84 22 104 15" fill="none" stroke="#13112c" stroke-width="3"/>
    </svg>
    <img src={img('padelpop-wordmark.png')} alt="PadelPop"/>
  </div>
}

const vert = 'attribute vec2 a; varying vec2 uv; void main(){uv=a;gl_Position=vec4(a,0.,1.);}'
const frag = 'precision mediump float; varying vec2 uv; uniform sampler2D tex; uniform float angle; void main(){float rr=dot(uv,uv);if(rr>1.){gl_FragColor=vec4(0.);return;}float z=sqrt(max(0.,1.-rr));vec3 n=vec3(uv,z);float u=fract(0.5+atan(n.x,n.z)/6.2831853+angle);float v=0.5-asin(n.y)/3.14159265;vec3 col=texture2D(tex,vec2(u,v)).rgb;float lit=max(0.,dot(n,normalize(vec3(-.5,.9,1.))));float rim=pow(1.-z,3.);col=col*(.45+.70*lit)+vec3(.055,.105,.28)*rim;col=mix(col,vec3(.30,.58,1.),rim*.74);gl_FragColor=vec4(col,1.);}'

// A genuine rotating spherical Earth; CSS supplies a useful fallback if WebGL is not available.
export function WorldGlobe() {
  const ref = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    const cv = ref.current
    if (!cv) return
    const gl = cv.getContext('webgl', { alpha: true, antialias: true, powerPreference: 'low-power' })
    if (!gl) return
    const build = (type: number, src: string) => {
      const sh = gl.createShader(type)
      if (!sh) return null
      gl.shaderSource(sh,src); gl.compileShader(sh)
      if (!gl.getShaderParameter(sh,gl.COMPILE_STATUS)) {gl.deleteShader(sh);return null}
      return sh
    }
    const a=build(gl.VERTEX_SHADER,vert), b=build(gl.FRAGMENT_SHADER,frag)
    if (!a || !b) return
    const prog=gl.createProgram(), buf=gl.createBuffer(), tex=gl.createTexture()
    if (!prog || !buf || !tex) return
    gl.attachShader(prog,a);gl.attachShader(prog,b);gl.linkProgram(prog)
    if (!gl.getProgramParameter(prog,gl.LINK_STATUS)) return
    gl.useProgram(prog)
    gl.bindBuffer(gl.ARRAY_BUFFER,buf)
    gl.bufferData(gl.ARRAY_BUFFER,new Float32Array([-1,-1,1,-1,-1,1,1,1]),gl.STATIC_DRAW)
    const loc=gl.getAttribLocation(prog,'a')
    gl.enableVertexAttribArray(loc);gl.vertexAttribPointer(loc,2,gl.FLOAT,false,0,0)
    gl.bindTexture(gl.TEXTURE_2D,tex)
    gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_WRAP_S,gl.CLAMP_TO_EDGE)
    gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_WRAP_T,gl.CLAMP_TO_EDGE)
    gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_MIN_FILTER,gl.LINEAR)
    gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_MAG_FILTER,gl.LINEAR)
    const angle=gl.getUniformLocation(prog,'angle')
    const motion=matchMedia('(prefers-reduced-motion: reduce)')
    let raf=0, stopped=false, last=0
    const texture=new Image()
    const draw=(now:number) => {
      if(stopped)return
      if(!document.hidden && (now-last>34 || last===0)){
        const size=Math.max(256,Math.min(880,Math.round(cv.clientWidth*Math.min(devicePixelRatio,1.5))))
        if(cv.width!==size || cv.height!==size){cv.width=size;cv.height=size}
        gl.viewport(0,0,size,size)
        gl.clearColor(0,0,0,0);gl.clear(gl.COLOR_BUFFER_BIT)
        gl.uniform1f(angle,motion.matches ? .02 : .02+((now/1000)/100)%1)
        gl.drawArrays(gl.TRIANGLE_STRIP,0,4)
        last=now
      }
      raf=requestAnimationFrame(draw)
    }
    texture.onload=()=>{
      if(stopped)return
      gl.bindTexture(gl.TEXTURE_2D,tex)
      gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA,gl.RGBA,gl.UNSIGNED_BYTE,texture)
      cv.classList.add('ready')
      raf=requestAnimationFrame(draw)
    }
    texture.src=img('world-map.webp')
    return ()=>{stopped=true;cancelAnimationFrame(raf);texture.onload=null;gl.deleteTexture(tex);gl.deleteBuffer(buf);gl.deleteProgram(prog);gl.deleteShader(a);gl.deleteShader(b)}
  },[])
  return <div class="world-globe" aria-hidden="true"><canvas ref={ref} /></div>
}

export function WorldCourt() {
  return <img class="world-court-art" src={img('cosmic-court.webp')} alt="" draggable={false} aria-hidden="true"/>
}

export function WorldVersus(p: {blue:Duo;red:Duo;nameL:string;nameR:string;format:string;rule:string;serves:string;friendly:string;formatWord:string;tapLabel:string;play:()=>void}) {
  const fighter = (look:Look,name:string,i:number) => <div class={'world-vs-fighter f'+i} key={i}>
    <div class="world-vs-pose"><Avatar look={look} size={180} fullBody turn={i<2?1:0} label={name || 'Player'}/></div>
    <span class="it">{name || (i<2?'BLUE':'RED')}</span>
  </div>
  return <div class="pop world-versus">
    <Bg/>
    <div class="world-vs-stage">
      <div class="world-vs-horizon" aria-hidden="true"/>
      <div class="world-vs-title it">{p.friendly}</div>
      <div class="world-vs-court">
        <WorldCourt/>
        {fighter(p.blue.leadLook,p.blue.lead,0)}
        {fighter(p.blue.partnerLook,p.blue.partner,1)}
        {fighter(p.red.partnerLook,p.red.partner,2)}
        {fighter(p.red.leadLook,p.red.lead,3)}
        <span class="world-vs-stamp it">VS</span>
      </div>
      <div class="world-vs-names it"><span>{p.nameL}</span><span>{p.nameR}</span></div>
      <div class="world-vs-detail">
        <small>{p.formatWord}</small><strong class="it">{p.format}</strong><span class="it">{p.rule}</span>
        <button class="world-play world-action it" onClick={p.play}>{p.tapLabel} <span aria-hidden="true">▶</span></button>
      </div>
    </div>
  </div>
}
