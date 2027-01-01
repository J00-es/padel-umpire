import {useState,useEffect,useRef} from 'preact/hooks'
import type { RigAppearance } from './world-rig'
import './beta-athlete.css'

type AthleteProps={value:RigAppearance;portrait?:boolean;action?:boolean;interactive?:boolean;es?:boolean;ready?:()=>void}

function Illustrated({value,portrait,action,interactive,es,ready}:AthleteProps){
 const cv=useRef<HTMLCanvasElement>(null)
 const [failed,fail]=useState(false)
 const tap=useRef(()=>{})
 useEffect(()=>{
  let stopped=false,frame=0,last=-100,hit=-10000
  const el=cv.current!
  delete el.dataset.rendered
  const reduce=matchMedia('(prefers-reduced-motion: reduce)')
  const button=el.parentElement
  const quiet=()=>reduce.matches||!!button?.closest('.beta-still')
  const abort=()=>{if(!stopped){fail(true);ready?.()}}
  let draw:((t:number,age:number,still:boolean)=>void)|undefined
  const host=el.closest('.presentation-beta')
  let visible=true
  function loop(now:number){
   frame=0
   if(!visible||!draw||stopped||host?.classList.contains("pp-resizing"))return
   const still=quiet(),age=(now-hit)/1000
   if(now-last>(age<1.1?40:76)||still){
    draw(now/1000,age,still);last=now
   }
   if(!still)frame=requestAnimationFrame(loop)
  }
  function wake(){if(!frame&&interactive&&!stopped&&draw)frame=requestAnimationFrame(loop)}
  const observer=new IntersectionObserver(([entry])=>{visible=entry.isIntersecting;if(visible)wake()})
  const mutation=new MutationObserver(wake)
  if(interactive){
   observer.observe(el)
   if(host)mutation.observe(host,{attributes:true,attributeFilter:['class']})
   reduce.addEventListener('change',wake)
  }
  tap.current=()=>{if(performance.now()-hit>720){hit=performance.now();wake()}}
  import('./illustrations').then(async module=>{
   const img=await module.source(value)
   if(stopped)return
   draw=module.illustration(el,img,value,!!interactive,portrait,action)
   draw(0,-10,true);el.dataset.rendered='true';ready?.();wake()
  }).catch(abort)
  return ()=>{stopped=true;cancelAnimationFrame(frame);observer.disconnect();mutation.disconnect();reduce.removeEventListener('change',wake)}
 },[value.body,value.hairstyle,value.skin,value.hair,value.kit,portrait,action,interactive])
 if(failed)return <img src="/icons/brand-a.png" alt="PadelPop" style={{maxWidth:'100%',maxHeight:'100%'}}/>
 const graphic=<canvas class={'pp-doll pp-illustration'+(action?' duel':'')} aria-hidden="true" ref={cv}/>
 return interactive?<button type="button" class={'pp-perform pp-original'+(value.hairstyle==='Bun'?'':' pp-custom')} aria-label={es?'Toca para guiñar un ojo':'Tap to wink'} onClick={()=>tap.current()}>{graphic}</button>:graphic
}

export function Athlete(props:AthleteProps){
 return <Illustrated {...props}/>
}
