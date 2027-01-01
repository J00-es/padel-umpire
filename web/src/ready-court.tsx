import {useEffect,useRef} from 'preact/hooks'
import type {RigAppearance} from './world-rig'
import {badge} from './jersey'

// Bounds on the 1000 x 357 reference court. Both front players stand
// outside the service lines. Their partners are one step back.
const spots=[
 [180,164,88,122,78,251,260,209,168,12],
 [308,149,67,243,79,360,219,314,162,9],
 [682,162,84,633,76,798,260,699,173,11],
 [818,152,77,781,72,914,228,837,159,10]
]
let court:Promise<HTMLImageElement>|undefined
function background(){
 if(!court){
  const img=new Image();img.src='/beta/arena.webp'
  court=img.decode().then(()=>img).catch(e=>{court=undefined;throw e})
 }
 return court
}
export function ReadyCourt({players,choose}:{players:(RigAppearance|null)[],choose:(i:number)=>void}){
 const ref=useRef<HTMLCanvasElement>(null)
 useEffect(()=>{
  let stale=false
  async function render(){
   const [base,mod]=await Promise.all([background(),import('./illustrations')])
   const portraits=await Promise.all(players.map(async v=>{
    if(!v)return null
    const img=await mod.source(v)
    const head=document.createElement('canvas')
    mod.illustration(head,img,v,false,true)(0,-1,true)
    return head
   }))
   if(stale||!ref.current)return
   const c=ref.current.getContext('2d',{willReadFrequently:true})!
   c.setTransform(1.536,0,0,1.536,0,0)
   c.drawImage(base,0,0,1000,1000*base.height/base.width)
   portraits.forEach((head,i)=>{
    const v=players[i]
    if(!head||!v)return
    const [x,y,w,l,t,r,b,bx,by,bw]=spots[i]
    const ox=Math.round(l*1.536),oy=Math.round(y*1.536)
    const block=c.getImageData(ox,oy,Math.round((r-l)*1.536),Math.round((b-y)*1.536))
    const d=block.data,skin=[1,3,5].map(k=>parseInt(v.skin.slice(k,k+2),16))
    for(let k=0;k<d.length;k+=4){
     const R=d[k],G=d[k+1],B=d[k+2]
     if(R<58||G<R*.32||G>R*.88||B>G*1.16||R<B*1.25)continue
     const f=(R*.56+G*.44)/[171,198,195,104][i]
     for(let j=0;j<3;j++)d[k+j]=skin[j]*Math.min(1,f)+Math.max(f-1,0)*90
    }
    c.putImageData(block,ox,oy)
    // Restore the glass behind the old silhouette with an adjacent empty bay.
    c.save()
    c.clip(new Path2D([
     'M113 140L114 73H233V148L217 151L210 163L154 154L133 161Z',
     'M263 124L275 80H350V141L313 151L287 143Z',
     'M636 130V75H729V155L702 153L676 165L659 155Z',
     'M775 104L786 89L807 76L832 77L852 83L861 100V140L821 157L789 149Z'
    ][i]))
    const x0=[113,260,632,772][i],width=[125,96,103,92][i]
    if(i===3){c.translate(0,125);c.transform(1,-.15,0,1,0,0)}
    c.drawImage(base,555,90,112,139,x0,58.6,width,90.5)
    c.drawImage(base,555,184,112,38,x0,148,width,25)
    c.restore()
    c.save()
    c.translate(x,y+4);c.scale(i<2?-1:1,1);c.rotate(-.11)
    const bun=v.hairstyle==='Bun'
    const side=bun?330:306
    c.scale(w/(bun?218:189),w/(bun?218:189))
    c.translate(bun?-165:-172,bun?-280:-219)
    c.clip(new Path2D(bun?'M17 0H319V299L195 278L119 278L71 295L69 245L46 211L24 202Z':['Short','Buzz cut','Cap','Bald'].includes(v.hairstyle)?'M40 0H306V226L251 222L201 205L168 213L99 211L99 158L110 149L83 104L40 101Z':'M42 0H306V226L251 222L201 205L168 213L84 223L47 165L59 121Z'))
    c.drawImage(head,0,0,side,side)
    c.restore()
    badge(c,bx,by,bw,false)
   })
   ref.current.dataset.rendered='true'
  }
  render().catch(()=>{if(!stale&&ref.current)ref.current.dataset.rendered='false'})
  return ()=>{stale=true}
 },[JSON.stringify(players)])
 return <div class="ready-court"><canvas width="1536" height="548" ref={ref} aria-label="Cosmic Arena"/>
 {spots.map(([x],i)=><button type="button" aria-label={'P'+(i+1)} style={{left:(x/10-8)+'%'}} onClick={()=>choose(i)}/>)}</div>
}
