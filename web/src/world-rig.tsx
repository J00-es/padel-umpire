import {playerKey} from './beta-keys'
import { useEffect, useRef, useState } from 'preact/hooks'
import { Avatar, img, SKINS, HAIRS, KITS, STYLES, type Look } from './kit'
import { roster } from './roster'
import { ART, rgb, makeMasks, tintMaterials, type ArtId, type MaterialMasks } from './world-avatar-art'

// The nine authored head silhouettes are the only shape combinations.
// Caps are complete paintings, not a headwear layer placed over a haircut.
// No separate racket, visor, headband or pose settings.
export const HAIRSTYLES = ['Short','Bob','Bun','Curly','Long','Ponytail','Buzz cut','Bald','Cap'] as const
export const SKIN_COLORS = ['#FCE2CF','#F6C39D','#DA9A73','#B77750','#8E5737','#633B2B']
export const HAIR_COLORS = ['#2F2445','#2B2525','#5A3A2A','#A96538','#E78F36','#F1CC66','#A9A7B3']
export const KIT_COLORS = ['#2F8BFF','#FF3550','#9B5CFF','#7BE33D','#F8B82D','#F5F5FF']
export type RigAppearance = {body?:'S'|'M'|'L';hairstyle:typeof HAIRSTYLES[number];skin:string;hair:string;kit:string}
export type RigPose = 'idle'|'ready'|'emote'
const STORAGE='pp.worldRigAppearance.v1'
const norm=(s?:string)=>String(s||'').trim().toUpperCase()
type SavedAppearance=Partial<RigAppearance>&{headwear?:string;racket?:string;emote?:string}
function allLooks():Record<string,SavedAppearance>{try{return JSON.parse(localStorage.getItem(playerKey(STORAGE))||'{}')||{}}catch{return {}}}
function profileData(){try{return JSON.parse(localStorage.getItem(playerKey('pp.profile'))||'{}')||{}}catch{return {}}}
export function profileRosterName(name?:string){return norm(name===undefined?profileData().name:name)||'YOU'}
export function isProfileName(name?:string){return !!norm(name)&&norm(name)===profileRosterName()}
export function avatarKey(name?:string){
 try{const u=JSON.parse(localStorage.getItem('pp.competitionPlayers')||'{}')[norm(name)];if(presentationMode()!=='arcade'&&u?.id)return 'account:'+u.id}catch{}
 if(isProfileName(name))return 'profile'
 const player=name?roster.byName(name):undefined
 return player?'roster:'+player.id:'player:'+(norm(name)||'PLAYER')
}
function closest(value:string|undefined,palette:readonly string[],fallback:string){
 if(!value||!/^#[0-9a-f]{6}$/i.test(value))return fallback
 const c=value.toUpperCase();if(palette.includes(c))return c
 const target=rgb(c)
 return palette.reduce((best,cur)=>{const d=(v:string)=>rgb(v).reduce((a,b,i)=>a+(b-target[i])**2,0);return d(cur)<d(best)?cur:best},palette[0])
}
const heads:Record<RigAppearance['hairstyle'],ArtId>={Short:'short',Bob:'bob',Bun:'bun',Curly:'curly',Long:'long',Ponytail:'pony','Buzz cut':'buzz',Bald:'bald',Cap:'cap-fair'}
// Preserve the six approved cinematic poses. They are used only for the
// matching built-in avatar at its original skin/hair; custom avatars always
// keep their exact complete HD artwork through every scene.
const presets:Record<string,{head:RigAppearance['hairstyle'];idle:ArtId;action:ArtId}>={
 'd-kim':{head:'Cap',idle:'cap-dark',action:'kim'},'d-lily':{head:'Bob',idle:'bob',action:'lily'},
 'd-pere':{head:'Cap',idle:'cap-fair',action:'pere'},'d-irina':{head:'Long',idle:'long',action:'irina'},
 'd-paula':{head:'Bob',idle:'bob',action:'paula'},'d-vicente':{head:'Short',idle:'short',action:'vicente'},
}
const presetOf=(key:string)=>key.startsWith('roster:')?presets[key.slice(7)]:undefined
function profileLook(fallback:Look):Look{
 const p=profileData()
 return {skin:SKINS[p.skin]||fallback.skin,hair:HAIRS[p.hair]||fallback.hair,shirt:KITS[p.kit]||KITS[0],style:STYLES[p.style]||fallback.style}
}
export function defaultAppearance(look:Look,key=''):RigAppearance{
 const preset=presetOf(key)
 if(preset){const a=ART[preset.idle];return {hairstyle:preset.head,skin:a.skin,hair:a.hair,kit:KIT_COLORS[0]}}
 if(key==='profile')look=profileLook(look)
 const style:RigAppearance['hairstyle']=look.style==='cap'?'Cap':look.style==='bun'?'Bun':look.style==='curly'?'Curly':look.style==='long'?(['#D98545','#F2CF6A'].includes(look.hair)?'Bob':'Long'):'Short'
 return normalize({hairstyle:style,skin:look.skin,hair:look.hair,kit:look.shirt},{hairstyle:style,skin:ART[heads[style]].skin,hair:ART[heads[style]].hair,kit:KIT_COLORS[0]})
}
function normalize(saved:SavedAppearance,base:RigAppearance):RigAppearance{
 // Old cap choices become a complete Cap style; unsupported overlays are
 // dropped without losing the underlying hairstyle or colors.
 const hairstyle=saved.headwear==='Cap'?'Cap':HAIRSTYLES.includes(saved.hairstyle as any)?saved.hairstyle!:base.hairstyle
 return {hairstyle,body:saved.body==='L'||saved.body==='S'?saved.body:'M',skin:closest(saved.skin,SKIN_COLORS,base.skin),hair:closest(saved.hair,HAIR_COLORS,base.hair),kit:closest(saved.kit,KIT_COLORS,base.kit)}
}
export function readAppearance(key:string,look:Look):RigAppearance{
 const base=defaultAppearance(look,key),all=allLooks()
 let saved=all[key]
 if(!saved&&key.startsWith('roster:')){
  const player=roster.list().find(p=>p.id===key.slice(7))
  const legacy=player&&all['player:'+norm(player.name)]
  if(legacy){saved=legacy;try{all[key]=normalize(legacy,base);localStorage.setItem(playerKey(STORAGE),JSON.stringify(all))}catch{}}
 }
 return saved?normalize(saved,base):base
}
export function saveAppearance(key:string,appearance:RigAppearance){const all=allLooks();all[key]=normalize(appearance,appearance);localStorage.setItem(playerKey(STORAGE),JSON.stringify(all))}
function artFor(key:string,app:RigAppearance,pose:RigPose):ArtId{
 const p=presetOf(key)
 if(p&&app.hairstyle===p.head){
  const base=ART[p.idle]
  if(app.skin===base.skin&&app.hair===base.hair)return pose==='emote'?p.action:p.idle
 }
 // The two complete cap paintings have the same pose. For deeper tones,
 // use the naturally warmer original cap artwork before applying the tint.
 if(app.hairstyle==='Cap'&&SKIN_COLORS.indexOf(app.skin)>=3)return 'cap-dark'
 return heads[app.hairstyle]
}
const imagePromises=new Map<string,Promise<HTMLImageElement>>()
function sheet(file:string){
 let p=imagePromises.get(file)
 if(!p){p=new Promise<HTMLImageElement>((ok,fail)=>{const i=new Image();i.onload=()=>ok(i);i.onerror=()=>fail(new Error('Avatar image unavailable: '+file));i.src=img(file)}).catch(e=>{imagePromises.delete(file);throw e});imagePromises.set(file,p)}
 return p
}
export function prewarmRig(){if(presentationMode()==='arcade')return Promise.resolve([]);return Promise.all([...new Set(Object.values(ART).map(a=>a.file))].map(file=>sheet(file).catch(()=>undefined)))}

type Prepared={w:number;h:number;original:Uint8ClampedArray;masks:MaterialMasks}
const materialCache=new Map<ArtId,Promise<Prepared>>()
const rendered=new Map<string,HTMLCanvasElement>()
// The alpha bounds are measured once per original artwork. The original
// transparent matte and all illustrated shading are preserved.
function prepare(id:ArtId){
 let p=materialCache.get(id)
 if(!p){
  p=sheet(ART[id].file).then(image=>{
   const a=ART[id],sw=Math.floor(image.naturalWidth/a.cols),sh=image.naturalHeight
   const raw=document.createElement('canvas');raw.width=sw;raw.height=sh
   const rg=raw.getContext('2d',{willReadFrequently:true})!
   rg.drawImage(image,sw*a.col,0,sw,sh,0,0,sw,sh)
   const frame=rg.getImageData(0,0,sw,sh),d=frame.data
   // Ignore isolated residue away from the principal connected character.
   const visited=new Uint8Array(sw*sh),stack=new Int32Array(sw*sh)
   let best=new Int32Array(0)
   for(let i=0;i<visited.length;i++){
    if(visited[i]||d[i*4+3]<95)continue
    let top=1,start=0;stack[0]=i;visited[i]=1
    while(start<top){
     const u=stack[start++],x=u%sw,y=(u/sw)|0
     for(const q of [x>0?u-1:-1,x<sw-1?u+1:-1,y>0?u-sw:-1,y<sh-1?u+sw:-1]){
      if(q>=0&&!visited[q]&&d[q*4+3]>=95){visited[q]=1;stack[top++]=q}
     }
    }
    if(top>best.length)best=stack.slice(0,top)
   }
   if(!best.length)throw Error('Blank avatar art')
   let x0=sw,y0=sh,x1=0,y1=0
   for(const i of best){const x=i%sw,y=(i/sw)|0;x0=Math.min(x0,x);y0=Math.min(y0,y);x1=Math.max(x1,x);y1=Math.max(y1,y)}
   // Crop against the main connected silhouette. The authored transparent
   // edge in the crop is retained; no geometry or parts are reconstructed.
   const w=x1-x0+1,h=y1-y0+1
   const cv=document.createElement('canvas');cv.width=w;cv.height=h
   const cg=cv.getContext('2d',{willReadFrequently:true})!;cg.drawImage(raw,x0,y0,w,h,0,0,w,h)
   const original=cg.getImageData(0,0,w,h).data
   const z=document.createElement('canvas');z.width=w;z.height=h
   const zg=z.getContext('2d',{willReadFrequently:true})!;zg.fillStyle='#fff'
   if(a.zone.length){zg.beginPath();a.zone.forEach(([x,y],i)=>{if(!i)zg.moveTo(x*w/100,y*h/100);else zg.lineTo(x*w/100,y*h/100)});zg.closePath();zg.fill()}
   const masks=makeMasks(original,zg.getImageData(0,0,w,h).data,w,h,id)
   return {w,h,original,masks}
  }).catch(e=>{materialCache.delete(id);throw e})
  materialCache.set(id,p)
 }
 return p
}
async function painted(id:ArtId,app:RigAppearance,team:string){
 const key=JSON.stringify([id,app.skin,app.hair,team])
 const old=rendered.get(key);if(old)return old
 const p=await prepare(id),cached=rendered.get(key);if(cached)return cached
 const c=document.createElement('canvas');c.width=p.w;c.height=p.h
 const g=c.getContext('2d')!,frame=g.createImageData(p.w,p.h)
 frame.data.set(tintMaterials(p.original,p.masks,id,app.skin,app.hair,team));g.putImageData(frame,0,0)
 // Bounded LRU-sized cache keeps switching colors responsive on a phone.
 if(rendered.size>=12)rendered.delete(rendered.keys().next().value!)
 rendered.set(key,c);return c
}
const focus:Partial<Record<ArtId,number>>={bun:.34,bob:.45,long:.43,curly:.39,short:.36,pony:.46,buzz:.35,bald:.35,'cap-dark':.34,'cap-fair':.34}
function draw(canvas:HTMLCanvasElement,art:HTMLCanvasElement,id:ArtId,pose:RigPose,portrait:boolean){
 const g=canvas.getContext('2d');if(!g)return
 if(portrait){
  // Identical HD source and colors, cropped proportionally to the face.
  canvas.width=480;canvas.height=480;g.imageSmoothingQuality='high'
  const side=Math.min(art.width,art.height*(id==='bun'||id==='pony'?.59:.53)),cx=art.width*(focus[id]||.42)
  g.drawImage(art,Math.max(0,Math.min(art.width-side,cx-side/2)),0,side,side,0,0,480,480);return
 }
 const w=960,h=pose==='emote'?1200:960
 canvas.width=w;canvas.height=h;g.imageSmoothingQuality='high'
 const scale=Math.min(w*.965/art.width,h*.962/art.height),dw=art.width*scale,dh=art.height*scale
 g.drawImage(art,(w-dw)/2,h*.98-dh,dw,dh)
}
import {Athlete} from './beta-athlete'
import {presentationMode} from './world'
export function WorldAvatar(props:Parameters<typeof PaintedAvatar>[0]){
 if(presentationMode()!=='arcade'||props.look.photo)return <PaintedAvatar {...props}/>
 const key=props.avatarKey??avatarKey(props.label),app=props.appearance??readAppearance(key,props.look)
 const team=props.personalKit?app.kit:props.look.shirt
 const value={...app,kit:team}
 if(props.appearance)return <Athlete value={value} interactive es={props.es}/>
 return <div role="img" aria-label={props.label||'Player'} data-avatar-key={key} class={'world-athlete rig-athlete'+(props.portrait?' portrait':'')+(props.pose==='emote'?' emote':'')} style={{width:props.size,'--team':team} as any}><Athlete value={value} portrait={props.portrait} action={props.pose==='emote'} ready={props.onReady}/></div>
}
function PaintedAvatar(props:{es?:boolean;look:Look;size:number;pose:RigPose;label?:string;portrait?:boolean;appearance?:RigAppearance;avatarKey?:string;personalKit?:boolean;replay?:number;onReady?:()=>void}){
 const cv=useRef<HTMLCanvasElement>(null),[failed,setFailed]=useState(false)
 const key=props.avatarKey??avatarKey(props.label),app=props.appearance??readAppearance(key,props.look)
 const paint=app.hairstyle==='Cap'?{...app,hair:ART['cap-fair'].hair}:app
 const team=props.personalKit?app.kit:props.look.shirt,id=artFor(key,paint,props.pose),spec=JSON.stringify([id,paint.skin,paint.hair,team])
 useEffect(()=>{if(props.look.photo||failed)props.onReady?.()},[props.look.photo,failed])
 useEffect(()=>{
  if(!cv.current||props.look.photo)return
  let stopped=false
  painted(id,paint,team).then(art=>{if(stopped||!cv.current)return;draw(cv.current,art,id,props.pose,!!props.portrait);props.onReady?.()}).catch(()=>{if(!stopped)setFailed(true)})
  return()=>{stopped=true}
 },[spec,props.pose,props.portrait,props.look.photo])
 if(props.look.photo||failed)return <Avatar look={props.look} size={props.size} label={props.label} bg="#191440"/>
 return <div role="img" aria-label={props.label||'Player'} data-avatar-art={id} data-avatar-key={key} class={'world-athlete rig-athlete'+(props.portrait?' portrait':'')+(props.pose==='emote'?' emote':'')} style={{width:props.size,'--team':team} as any}><canvas ref={cv} aria-hidden="true"/></div>
}
const ESP:Record<string,string>={'Short':'Corto','Bob':'Melena corta','Bun':'Moño','Curly':'Rizado','Long':'Largo','Ponytail':'Coleta','Buzz cut':'Rapado','Bald':'Calvo','Cap':'Gorra'}
const PALETTE_NAMES={skin:['Very fair','Fair','Tan','Warm brown','Deep brown','Dark brown'],hair:['Plum black','Black','Brown','Chestnut','Ginger','Blonde','Silver'],kit:['Blue','Red','Violet','Green','Gold','White']}
const PALETTE_ES={skin:['Muy claro','Claro','Bronceado','Marrón cálido','Marrón oscuro','Muy oscuro'],hair:['Negro ciruela','Negro','Castaño','Cobrizo','Pelirrojo','Rubio','Canoso'],kit:['Azul','Rojo','Violeta','Verde','Dorado','Blanco']}
export function AvatarControls(p:{value:RigAppearance;change:(v:RigAppearance,preview:RigPose)=>void;es?:boolean;compact?:boolean}){
 const v=p.value,tx=(s:string)=>p.es?ESP[s]||s:s
 const colors=(name:string,k:'skin'|'hair'|'kit',options:string[])=><section class="rig-option"><h3 class="it">{name}</h3><div class="rig-color-row">{options.map((color,i)=>{const label=(p.es?PALETTE_ES:PALETTE_NAMES)[k][i];return <button type="button" class={'rig-swatch'+(v[k]===color?' selected':'')} aria-label={name+': '+label} aria-pressed={v[k]===color} title={label} style={{background:color}} onClick={()=>p.change({...v,[k]:color},'idle')}/>})}</div></section>
 return <div class={'rig-options'+(p.compact?' compact':'')}>
  <section class="rig-option"><h3 class="it">{p.es?'PEINADO Y GORRA':'HAIRSTYLE & CAP'}</h3><div class="rig-choice-row">{HAIRSTYLES.map(o=><button type="button" class={'rig-choice'+(v.hairstyle===o?' selected':'')} aria-pressed={v.hairstyle===o} onClick={()=>p.change({...v,hairstyle:o},'idle')}>{tx(o)}</button>)}</div></section>
  {presentationMode()==='arcade'&&<section class="rig-option"><h3 class="it">{p.es?'COMPLEXIÓN':'BODY TYPE'}</h3><div class="rig-choice-row">{(['S','M','L'] as const).map(body=><button type="button" class={'rig-choice pp-size'+((v.body||'M')===body?' selected':'')} aria-pressed={(v.body||'M')===body} onClick={()=>p.change({...v,body},'idle')}>{body}</button>)}</div></section>}
  {colors(p.es?'COLOR DE PIEL':'SKIN TONE','skin',SKIN_COLORS)}
  {v.hairstyle!=='Bald'&&v.hairstyle!=='Cap'&&colors(p.es?'COLOR DE PELO':'HAIR COLOR','hair',HAIR_COLORS)}
  {colors(p.es?'EQUIPACIÓN':'KIT COLOR','kit',KIT_COLORS)}
  <small class="rig-preview-note">{p.es?'El color de equipo se aplica durante el partido.':'Your chosen kit is personal; match kits use team colours.'}</small>
 </div>
}
