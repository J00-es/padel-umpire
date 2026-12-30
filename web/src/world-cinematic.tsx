import { useEffect, useState } from 'preact/hooks'
import { WorldAvatar } from './world-rig'
import type { Look } from './kit'
import type { Duo } from './vs'
import { NameFlag } from './country'
import './world-cinematic.css'

type Phase = 'red' | 'blue' | 'both'
type Props = {blue:Duo;red:Duo;nameL:string;nameR:string;format:string;rule:string;serves:string;friendly:string;formatWord:string;tapLabel:string;play:()=>void}

// Three seamless layers of independently moving, tapered horizontal beams.
// Their transforms never touch the character artwork.
function makeStreaks(layer:number) {
  let seed=9703+layer*293
  const rand=()=>{seed=(Math.imul(seed,1664525)+1013904223)>>>0;return seed/4294967296}
  return Array.from({length:[24,38,47][layer]},(_,i)=>{
    const x=rand()*100,y=rand()*100,width=[51,27,11][layer]*(.45+rand()*1.7)
    const height=[3.2,.9,.3][layer]*(.35+rand()*1.7)
    return {x,y,width,height,opacity:[.22,.55,.75][layer]*(.45+rand()*.65),color:i%6}
  })
}
const layers=[0,1,2].map(makeStreaks)
function SpeedField({color}:{color:'red'|'blue'}) {
  return <div class={'cinematic-speed '+color} aria-hidden="true">
    {layers.map((layer,n)=><div class={'cinematic-track speed-'+n} key={n}>
      {[0,1].map(tile=><div class="cinematic-tile" key={tile}>
        {layer.flatMap((s,i)=>[s.x,s.x-100].map((x,j)=><i key={i+':'+j} class={'beam-'+s.color} style={{left:x+'%',top:s.y+'%',width:s.width+'%',height:s.height+'%',opacity:s.opacity}}/>))}
      </div>)}
    </div>)}
  </div>
}
export function WorldVersus(p:Props){
  const reduced=()=>matchMedia('(prefers-reduced-motion: reduce)').matches || !!document.querySelector('.presentation-beta.beta-still')
  const [phase,setPhase]=useState<Phase>(()=>reduced()?'both':'red')
  const [ready,setReady]=useState(0),[allow,setAllow]=useState(false),[skipped,setSkipped]=useState(false)
  const es=p.friendly.toUpperCase().includes('PARTIDO')
  useEffect(()=>{
    // Most artwork is already warm from Choose Players. Do not spend the
    // introduction's 1.5 seconds waiting for the four player canvases.
    const timeout=setTimeout(()=>setAllow(true),2500)
    return()=>clearTimeout(timeout)
  },[])
  const started=allow||ready===15
  useEffect(()=>{
    if(!started||skipped||reduced())return
    const a=setTimeout(()=>setPhase('blue'),1500)
    const b=setTimeout(()=>setPhase('both'),3000)
    return()=>{clearTimeout(a);clearTimeout(b)}
  },[started,skipped])
  // Retain every player's original complete illustration. No mesh, separate
  // limbs, warping, or squash-and-stretch is used in this presentation.
  const fighter=(look:Look,name:string,style:'rear'|'front',idx:number)=>
    <div class={'cinematic-fighter '+style} key={idx}>
      <WorldAvatar look={look} size={600} pose="emote" label={name||'Player'} onReady={()=>setReady(v=>v|(1<<idx))}/>
    </div>
  const team=(side:'red'|'blue',duo:Duo,names:string,idx:number)=><div class={'cinematic-side '+side} aria-hidden={phase!==side&&phase!=='both'}>
    <div class="cinematic-ghost" aria-hidden="true"><WorldAvatar look={duo.leadLook} size={900} pose="emote" label={duo.lead||'Player'}/></div>
    <div class="cinematic-pair">
      {fighter(duo.partnerLook,duo.partner,'rear',idx)}
      {fighter(duo.leadLook,duo.lead,'front',idx+1)}
    </div>
    <div class="cinematic-team-intro it" style={{"--name-scale":Math.min(1,7/Math.max(1,(duo.partner||"").length,(duo.lead||"").length))} as any}>
      {(duo.partner||duo.lead) && <small>{names}</small>}
      {(duo.partner||duo.lead)?<><strong><NameFlag name={duo.partner} country={duo.partnerCountry}/></strong><strong><NameFlag name={duo.lead} country={duo.leadCountry}/></strong></>:<strong>{names}</strong>}
      <i aria-hidden="true"/>
    </div>
    <div class="cinematic-team-name it">{(!duo.partnerCountry&&!duo.leadCountry || names !== [duo.partner,duo.lead].filter(Boolean).join(' · ') && names !== [duo.lead,duo.partner].filter(Boolean).join(' · ')) && <span class="country-team-title">{names}</span>}
      {(duo.partnerCountry||duo.leadCountry) && <span class="country-pair">{duo.partner && <NameFlag name={duo.partner} country={duo.partnerCountry}/>}
        {duo.lead && <NameFlag name={duo.lead} country={duo.leadCountry}/>}</span>}
    </div>
  </div>
  return <div class="pop cinematic-stage" data-phase={phase} data-ready={started?'true':'false'}>
    <div class="cinematic-frame">
      <div class="cinematic-backdrop" aria-hidden="true"><SpeedField color="red"/><SpeedField color="blue"/><div class="cinematic-vignette"/></div>
      {team('red',p.red,p.nameR,0)}
      {team('blue',p.blue,p.nameL,2)}
      <div class="cinematic-title it">{p.friendly}</div>
      {phase==='both'&&<div class="cinematic-match it">
        <div class="cinematic-vs" aria-hidden="true">VS</div>
        <div class="cinematic-format"><small>{p.formatWord}</small><strong>{p.format}</strong><span>{p.rule}</span></div>
        <button class="cinematic-play it" onClick={p.play}>{p.tapLabel} <span aria-hidden="true">▶</span></button>
      </div>}
    </div>
    {phase!=='both'&&<button class="cinematic-skip it" onClick={()=>{setSkipped(true);setPhase('both')}}>{es?'SALTAR INTRO':'SKIP INTRO'} <span aria-hidden="true">»</span></button>}
  </div>
}

