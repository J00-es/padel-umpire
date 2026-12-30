import {useId,useState,useEffect,useRef} from 'preact/hooks'
import type { RigAppearance } from './world-rig'
import './beta-athlete.css'

function mix(hex:string,other:string,f:number){
 return '#'+[1,3,5].map(i=>Math.round(parseInt(hex.slice(i,i+2),16)*(1-f)+parseInt(other.slice(i,i+2),16)*f).toString(16).padStart(2,'0')).join('')
}
function FlatFallback({value:v,portrait,action,interactive,es,ready}:{value:RigAppearance;portrait?:boolean;action?:boolean;interactive?:boolean;es?:boolean;ready?:()=>void}){
 const uid='a'+useId().replace(/\W/g,'')
 const [beat,set]=useState(0),last=useRef(0)
 useEffect(()=>{ready?.()},[])
 const react=()=>{if(performance.now()-last.current<850&&last.current)return;last.current=performance.now();set(n=>n+1)}
 const id=(s:string)=>uid+s,u=(s:string)=>'url(#'+id(s)+')'
 const {hair:h,skin:s,kit:k,hairstyle:t}=v
 const lit=(color:string,n:number)=>mix(color,'#ffefe9',n),shade=(color:string,n:number)=>mix(color,'#100420',n)
 const skin=u('skin'),hair=u('hair'),kit=u('kit'),rim=u('rim'),dark='#181024',lime='#deff14'
 const locks=['Bun','Long','Ponytail','Bob'].includes(t)
 const stops=(colors:string[])=>colors.map((c,i)=><stop offset={i/(colors.length-1)} stop-color={c}/>)
 const grad=(name:string,colors:string[],rad=false)=>rad?<radialGradient id={id(name)} cx=".42" cy=".35" r=".67">{stops(colors)}</radialGradient>:<linearGradient id={id(name)}>{stops(colors)}</linearGradient>
 const graphic=<svg class={'pp-doll '+(beat?beat%2?'salute':'joy':'')+(action?' duel':'')} viewBox={portrait?'92 12 278 278':action?'0 25 440 465':'0 0 440 650'} preserveAspectRatio="xMidYMax meet" aria-hidden="true">
 <defs>
 {grad('skin',[lit(s,.32),lit(s,.14),s,shade(s,.14),shade(s,.43)],true)}
 {grad('limb',[shade(s,.33),s,lit(s,.22),s,shade(s,.38)])}
 {grad('hair',[lit(h,.26),h,shade(h,.38),shade(h,.8)],true)}
 {grad('lock',[shade(h,.58),h,lit(h,.18),h,shade(h,.73)])}
 {grad('kit',[lit(k,.3),k,shade(k,.19),shade(k,.62)],true)}
 {grad('sock',['#a59dc6','#fff','#eeeffd','#a9a4cd'])}
 {grad('navy',['#535083','#272552','#10102a'],true)}
 {grad('rim',['#ffbdff','#8765ce','#35263e','#75e4ff'])}
 {grad('bat',['#52496e','#29253f','#100e22'],true)}
 <radialGradient id={id('rose')}><stop stop-color="#ff4968" stop-opacity=".48"/><stop offset="1" stop-color="#ff4968" stop-opacity="0"/></radialGradient>
 <pattern id={id('holes')} width="15" height="15" patternUnits="userSpaceOnUse"><circle cx="7" cy="8" r="4" fill="#6a6086"/><circle cx="7" cy="7" r="4" fill="#0b081b"/></pattern>
 </defs>
 <g key={beat} class="pp-hop" stroke-linecap="round" stroke-linejoin="round">
 {[false,true].map(right=><g transform={right?'translate(455 0) scale(-1 1)':''}>
 <path d="M170 413 Q205 411 221 446 L174 523 Q169 550 141 595 L98 584 Q105 541 126 503Z" fill={u('limb')} stroke={rim} stroke-width="1.5"/>
 <path d="M109 542 L162 559 141 608 91 595Z" fill={u('sock')}/>
 <path d="M109 551L156 566M105 562L151 577" stroke={k} stroke-width="6"/>
 <path d="M54 622Q50 595 92 589 Q100 570 119 579L134 593 Q155 583 154 621Z" fill={u('sock')} stroke="#afaed9" stroke-width="3"/>
 <path d="M52 616 Q98 621 154 612L155 628Q113 639 53 630Z" fill={u('sock')} stroke="#afacd3" stroke-width="2"/>
 <path d="M87 594Q107 590 114 598M79 603Q96 599 104 604" fill="none" stroke="#fff" stroke-width="6"/>
 <path d="M148 595Q125 601 120 615L132 614Q134 604 149 602" fill={k}/>
 </g>)}
 <path d="M171 396 Q152 415 140 444 Q181 450 215 475 L228 449 239 475 Q273 455 316 449L286 397Z" fill={u('navy')} stroke={rim} stroke-width="2"/>
 <g class="pp-breathe">
 <g class="pp-arm">
 <path d="M195 313 Q188 371 162 382 Q138 385 97 364L101 336 150 345 172 303" fill={skin} stroke={rim} stroke-width="1.4"/>
 <g class="pp-racket">
 <path d="M92 375C48 456 115 452 92 375" fill="none" stroke="#151125" stroke-width="7"/>
 <path d="M40 264 L90 330 137 266" stroke="#14132b" fill="none" stroke-width="16"/>
 <path d="M56 282 L90 326 121 283" fill="none" stroke={lime} stroke-width="6"/>
 <ellipse cx="88" cy="234" rx="63" ry="70" fill={u('bat')} stroke={rim} stroke-width="3"/>
 <ellipse cx="88" cy="234" rx="53" ry="58" fill={u('holes')}/>
 <rect x="79" y="319" width="25" height="65" rx="8" fill={u('sock')} stroke={dark} stroke-width="3"/>
 <path d="M100 329Q118 321 122 355L103 365" fill={skin}/>
 {[334,345,356,366].map((y,i)=><rect x={70+i} y={y} width={30-i} height="15" rx="8" fill={skin}/>)}
 </g></g>
 <path d="M286 316L340 351 290 394 307 411Q379 369 374 344Q372 325 313 287Z" fill={skin} stroke={rim} stroke-width="1.6"/>
 <path d="M215 249L212 305H260L251 245" fill={u('limb')}/>
 <path d="M211 284Q226 302 256 279 Q297 269 330 302Q310 309 299 335L285 331Q261 357 294 407Q221 428 158 403Q185 363 180 334L148 320Q158 280 211 284Z" fill={kit} stroke={rim} stroke-width="2"/>
 <path d="M202 285Q216 303 257 281C332 341 218 344 269 411" fill="none" stroke={lime} stroke-width="5"/>
 <path d="M165 397Q219 413 285 402M295 330Q301 311 323 299" fill="none" stroke="#131039" stroke-opacity=".3" stroke-width="3"/>
 <g transform="translate(222 303) rotate(-6) scale(.43)" stroke="#0a0728">
 <g class="pp-badge"><path d="M4 88L18 23Q22 6 43 6H69Q89 6 85 29L82 42Q78 62 57 62H36L28 89Q26 94 18 94H10Q3 94 4 88" fill="white" stroke-width="5"/>
 {Array.from({length:9},(_,i)=><circle cx={38+i%3*11-Math.floor(i/3)*3} cy={23+Math.floor(i/3)*11} r="3.6" fill="#0a0728"/>)}
 <circle cx="79" cy="16" r="17" fill={lime} stroke-width="4"/><path d="M69 30Q79 26 80 15T91 3" fill="none" stroke-width="3"/>
 </g></g>
 <path d="M310 377 Q270 358 273 379Q257 384 269 395Q261 404 283 409Q309 423 323 398" fill={skin}/>
 <path d="M273 379L289 384M269 395L285 396" stroke={shade(s,.28)} stroke-width="2" fill="none"/>
 <g class="pp-head"><g transform="rotate(-12 230 195)">
 {t==='Bun'&&<g class="pp-bun">{[0,1,2,3].map(i=><ellipse cx={255+i*16} cy={78+i*5} rx="41" ry="55" transform={'rotate('+(i*19-10)+' '+(261+i*15)+' 84)'} fill={u('lock')} stroke={rim} stroke-width="1.3"/>)}</g>}
 {t==='Ponytail'&&<path class="pp-tail" d="M284 97C411 10 349 236 419 221Q340 281 311 147Z" fill={hair} stroke={rim} stroke-width="2"/>}
 {(t==='Long'||t==='Bob')&&<g class="pp-tail"><path d={t==='Long'?'M129 166C101 210 143 301 88 318Q219 365 227 250 Q328 361 397 311Q350 304 345 170Z':'M123 166Q125 208 106 241Q135 285 231 255Q317 294 362 242L337 144Z'} fill={u('lock')} stroke={rim} stroke-width="2"/></g>}
 {t!=='Bald'&&<ellipse cx="231" cy="170" rx="111" ry="99" fill={hair} stroke={rim} stroke-width="2"/>}
 {[137,326].map(x=><ellipse cx={x} cy="212" rx="22" ry="26" fill={skin} stroke={rim}/>)}
 <path d="M130 178C124 49 341 48 330 185Q329 278 226 279Q130 276 130 178" fill={skin} stroke={rim} stroke-width="1.5"/>
 {[169,275].map((x,i)=><g>
 <ellipse cx={x} cy="219" rx="31" ry="23" fill={u('rose')}/>
 <g class={'pp-eye eye'+i} style={{transformOrigin:x+'px 191px'}}>
 <ellipse cx={x} cy="191" rx="9" ry="16" fill={dark}/><ellipse cx={x-2} cy="183" rx="3" ry="4" fill="#fff" opacity=".58"/>
 {locks&&<path d={i?'M282 184l6 -6':'M161 184l-6 -6'} stroke={dark} stroke-width="4"/>}
 </g></g>)}
 <path d="M150 161 Q158 154 181 166M256 166 Q276 149 289 160" fill="none" stroke={shade(h,.6)} stroke-width="7"/>
 <ellipse cx="214" cy="211" rx="8" ry="6" fill={skin}/>
 <path d="M205 234Q227 243 247 224" stroke={mix(s,'#5e0c23',.78)} stroke-width="4" fill="none"/>
 {locks&&<>
 <path d="M229 118C184 86 166 232 109 197C64 165 186 7 229 94C258 53 347 83 344 187C278 160 273 99 229 118" fill={hair} stroke={rim} stroke-width="2"/>
 <path d="M227 110C172 49 153 212 102 186Q154 204 196 132Q209 115 227 110M235 109Q260 61 332 163Q261 98 235 109" fill={u('lock')}/>
 <path class="pp-lock" d="M146 169C174 223 97 223 130 271Q141 280 125 294C137 276 94 264 122 224Q149 190 135 176" fill={u('lock')}/>
 <path class="pp-lock right" d="M309 152C282 209 357 221 324 254Q306 275 334 282C295 251 379 246 329 184L318 151" fill={u('lock')}/>
 </>}
 {t==='Short'&&<path d="M126 194 Q92 143 147 97C171 42 264 96 304 49Q310 69 297 82L332 73Q338 124 302 135Q255 162 180 123Q168 162 141 162L135 196Z" fill={hair} stroke={rim} stroke-width="2"/>}
 {t==='Buzz cut'&&<path d="M128 184Q105 67 229 69Q344 70 333 184L307 137Q238 115 154 137Z" fill={hair}/>}
 {t==='Curly'&&Array.from({length:21},(_,i)=>{const a=i*.314;return <circle cx={231+Math.cos(a)*(i>10?73:104)} cy={169-Math.abs(Math.sin(a))*(i>10?68:98)-(i>10?22:0)} r={25+i%4*2} fill={hair}/>})}
 {t==='Cap'&&<g><path d="M113 145Q108 47 230 50Q341 52 345 158Z" fill={kit} stroke={rim} stroke-width="2"/><path d="M340 156Q183 142 84 159Q47 152 89 137Q179 99 340 156" fill={kit} stroke={shade(k,.48)} stroke-width="3"/></g>}
 </g></g></g>
 </g>
 {beat>0&&<g key={'fx'+beat} class="pp-fx" fill={lime}>{[[75,130],[370,130],[335,59],[125,89]].map(([x,y],i)=><path transform={'translate('+x+' '+y+') scale('+(i%2?.75:1)+')'} d="M0 -25Q3 -3 19 0Q3 3 0 25Q-3 3 -19 0Q-3 -3 0 -25"/>)}</g>}
 </svg>
 return interactive?<button type="button" class="pp-perform" onClick={react} aria-label={es?'Toca para celebrar':'Tap to celebrate'}>{graphic}</button>:graphic
}

function ModelAthlete(props:Parameters<typeof FlatFallback>[0]){
 const cv=useRef<HTMLCanvasElement>(null)
 const [fallback,fail]=useState(false)
 const {value:v,portrait,action,interactive,es}=props
 useEffect(()=>{
  let stopped=false,dispose:(()=>void)|undefined
  const el=cv.current
  if(!el)return
  import('./beta-model').then(({attach})=>{
   if(!stopped)dispose=attach(el,v,!!portrait,!!action,!!interactive,()=>props.ready?.())
  }).catch(e=>{if(!stopped){console.warn('3D unavailable',e);fail(true)}})
  return ()=>{stopped=true;dispose?.()}
 },[v.skin,v.kit,v.hair,v.hairstyle,action,portrait,interactive])
 if(fallback)return <FlatFallback {...props}/>
 const stage=<canvas class={'pp-doll pp-model'+(action?' duel':'')} aria-hidden="true" ref={cv}/>
 return interactive?<button type="button" class="pp-perform" aria-label={es?'Toca para celebrar':'Tap to celebrate'}>{stage}</button>:stage
}

function Illustrated({value,portrait,action,interactive,es,ready}:Parameters<typeof FlatFallback>[0]){
 const cv=useRef<HTMLCanvasElement>(null)
 const [failed,fail]=useState(false)
 const tap=useRef(()=>{})
 useEffect(()=>{
  let stopped=false,frame=0,last=-100,hit=-10000
  const el=cv.current!
  const img=new Image()
  img.src='/beta/home.webp'
  const reduce=matchMedia('(prefers-reduced-motion: reduce)')
  const button=el.parentElement
  const quiet=()=>reduce.matches||!!button?.closest('.beta-still')
  const abort=()=>{if(!stopped)fail(true)}
  let draw:((t:number,age:number,still:boolean)=>void)|undefined
  let visible=true
  function loop(now:number){
   frame=0
   if(!visible||!draw||stopped)return
   if(now-last>40||quiet()){draw(now/1000,(now-hit)/1000,quiet());last=now}
   if(!quiet())frame=requestAnimationFrame(loop)
  }
  function wake(){if(!frame&&interactive&&!stopped&&draw)frame=requestAnimationFrame(loop)}
  const observer=new IntersectionObserver(([entry])=>{visible=entry.isIntersecting;if(visible)wake()})
  const mutation=new MutationObserver(wake)
  if(interactive){
   observer.observe(el)
   const host=el.closest('.presentation-beta')
   if(host)mutation.observe(host,{attributes:true,attributeFilter:['class']})
   reduce.addEventListener('change',wake)
  }
  tap.current=()=>{if(performance.now()-hit>720){hit=performance.now();wake()}}
  Promise.all([img.decode(),import('./page-three')]).then(([,module])=>{
   if(stopped)return
   draw=module.studio(el,img,value,!!interactive,portrait,action)
   draw(0,-10,true);el.dataset.rendered='true';ready?.();wake()
  }).catch(abort)
  return ()=>{stopped=true;cancelAnimationFrame(frame);observer.disconnect();mutation.disconnect();reduce.removeEventListener('change',wake)}
 },[value.skin,value.hair,value.kit,portrait,action,interactive])
 if(failed)return <ModelAthlete {...{value,portrait,action,interactive,es,ready}}/>
 const graphic=<canvas class={'pp-doll pp-illustration'+(action?' duel':'')} aria-hidden="true" ref={cv}/>
 return interactive?<button type="button" class="pp-perform pp-original" aria-label={es?'Toca para guiñar un ojo':'Tap to wink'} onClick={()=>tap.current()}>{graphic}</button>:graphic
}

export function Athlete(props:Parameters<typeof FlatFallback>[0]){
 return props.value.hairstyle==='Bun'?<Illustrated {...props}/>:<ModelAthlete {...props}/>
}
