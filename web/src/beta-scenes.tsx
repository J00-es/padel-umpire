import {useState} from 'preact/hooks'
import {presentationMode} from './world'
import {profileRosterName,WorldAvatar,avatarKey} from './world-rig'
import {roster,rosterLook} from './roster'
import {C} from './kit'
import {playerKey} from './beta-keys'
import './beta-scenes.css'

export function Headshot({name=profileRosterName()}:{name?:string}){
 return <span class="pp-head"><WorldAvatar label={name} avatarKey={avatarKey(name)} personalKit look={rosterLook(name,C.blue,name)} size={58} pose="idle" portrait/></span>
}
export function Art({scene='court',name}:{scene?:'court'|'practice'|'club'|'pair'|'win'|'welcome'|'profile';name?:string}){
 if(presentationMode()!=='arcade')return null
 return <div aria-hidden="true" class={'pp-art art-'+scene}>
 {scene==='profile'&&<WorldAvatar label={name||profileRosterName()} avatarKey={avatarKey(name||profileRosterName())} personalKit look={rosterLook(name||profileRosterName(),C.blue,'Player')} size={150} pose="idle"/>}
 </div>
}
type Pass={code:string;names:string[]}
function getPass():Pass|null{
 try{return JSON.parse(localStorage.getItem(playerKey('pp.practicePass'))||'null')}catch{return null}
}
export function takeLineup(){
 const key=playerKey('pp.nextLineup')
 try{
 const list=JSON.parse(sessionStorage.getItem(key)||'[]')
 const eligible=[profileRosterName(),...roster.list().map(p=>p.name)]
 return Array.from({length:4},(_,i)=>eligible.includes(list[i])?list[i]:'')
 }catch{return ['','','','']}
}
export function Lobby({join,onGo}:{join?:boolean;onGo:()=>void}){
 const [saved,save]=useState(getPass)
 const [code,type]=useState('')
 const [names,set]=useState<string[]>([profileRosterName()])
 const [message,tell]=useState('')
 const [found,show]=useState(false)
 const lineup=join?saved?.names||[]:names
 const start=()=>{
  sessionStorage.setItem(playerKey('pp.nextLineup'),JSON.stringify(lineup))
  onGo()
 }
 return <details class="pp-room" onToggle={e=>{if(e.currentTarget.open)save(getPass())}}>
 <summary class="it">{join?'Join with code':'Invite local players'}</summary>
 <Art scene="pair"/>
 <p>Practice on this browser only. No invitations are sent.</p>
 {join?<><form onSubmit={e=>{e.preventDefault();const valid=!!saved&&saved.code===code.trim().toUpperCase();show(valid);tell(valid?'':'No local lineup matches this code.')}}>
 <input aria-label="Local match code" maxLength={8} placeholder="Local code" value={code} onInput={e=>{type(e.currentTarget.value);show(false)}}/>
 <button>View lineup</button></form>{found&&lineup.map(n=><div class="pp-row"><Headshot name={n}/>{n}</div>)}</>:<>
 <p>{names.length} / 4 players · First pair red, second pair blue</p>
 {[...new Set([profileRosterName(),...roster.list().map(p=>p.name)])].map(n=><button type="button" class="pp-row" aria-pressed={names.includes(n)} disabled={!names.includes(n)&&names.length===4} onClick={()=>{tell('');set(names.includes(n)?names.filter(x=>x!==n):[...names,n])}}><Headshot name={n}/>{n} {names.includes(n)?'· P'+(names.indexOf(n)+1):''}</button>)}
 <button disabled={!names.length} onClick={()=>{
 const pass={names,code:'POP'+Math.floor(1000+Math.random()*9000)}
 localStorage.setItem(playerKey('pp.practicePass'),JSON.stringify(pass));save(pass);tell('Saved lineup · '+pass.code)
 }}>Save local code</button></>}
 <strong role="status">{message}</strong>
 {(!join||found)&&<button disabled={!lineup.length} class="it" onClick={start}>Use lineup ▶</button>}
 </details>
}
