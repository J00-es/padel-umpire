import {Art,Headshot} from './beta-scenes'
import {useState,useEffect} from 'preact/hooks'
import {Bg,Header} from './kit'
import {currentUser,setComposerHost,useMe} from './social/api'
import type {Draft} from './social/types'
import {roster,newId} from './roster'
import {training} from './training/data'
import {store} from './store'
import {compScore,type Competition,type Game} from './competition'

type Note={id:string;title:string;text:string;at:number}
type Cup=Competition & {simulated?:string[]}
function key(k:string){return 'pp.beta.'+(currentUser()?.id||'guest')+'.'+k}
function read<T>(k:string):T[]{try{return JSON.parse(localStorage.getItem(key(k))||'[]')}catch{return []}}
function put(k:string,data:unknown){localStorage.setItem(key(k),JSON.stringify(data))}
function saveNote(title:string,text:string){
 put('notes',[{id:newId(),title,text,at:Date.now()},...read<Note>('notes')].slice(0,200))
}
export function PrivateComposer(){
 const [draft,set]=useState<Draft|null>(null)
 useEffect(()=>{setComposerHost(set);return()=>setComposerHost(null)},[])
 if(!draft)return null
 return <div class="dim"><form class="dlg pp-local" onSubmit={e=>{e.preventDefault();saveNote(draft.title,String(new FormData(e.currentTarget).get('note')));set(null)}}>
 <Art scene="win"/><h2 class="it">{draft.title}</h2><p>Private journal · Only the title and note are saved on this browser.</p>
 <textarea name="note" maxLength={700} defaultValue={draft.text||''} placeholder="What went well?"/>
 <button class="it">Save note</button><button type="button" onClick={()=>set(null)}>Cancel</button></form></div>
}
export function Journal(p:{back:()=>void;matches:()=>void;train:()=>void}){
 const [tab,page]=useState('Activity')
 const [thread,open]=useState('')
 const [replies,saveReplies]=useState(()=>read<Note>('replies'))
 const [notes,set]=useState(()=>read<Note>('notes'))
 const rows=[...notes,...training.get().log.map(x=>({id:x.id,title:x.kind+' · '+x.minutes+' min',at:x.at,text:'Training',open:p.train})),...Object.values<any>(store.history()).filter(x=>x.endedAt||x.quit).map(x=>({id:x.id,title:[x.nameThem||'Red',x.nameUs||'Blue'].join(' vs '),at:x.startedAt,text:x.quit?'Unfinished match':'Match report',open:p.matches}))].sort((a,b)=>b.at-a.at)
 return <div class="pop"><Bg still/><div class="pop-scroll"><div class="cards pp-local">
 <Header title="MY ACTIVITY" back={p.back}/><div class="pp-tabs">{['Activity','Discover','New post'].map(n=><button aria-pressed={tab===n} onClick={()=>page(n)}>{n}</button>)}</div>
 {tab==='Discover'?<><Art scene="practice"/><button onClick={p.train}>Browse drills ›</button><Art scene="pair"/><button onClick={p.matches}>Review matches ›</button></>:<>
 <Art scene={tab==='New post'?'win':'pair'}/>
 <form onSubmit={e=>{e.preventDefault();const n=String(new FormData(e.currentTarget).get('note')).trim();if(n){saveNote('Court note',n);set(read('notes'));page('Activity');e.currentTarget.reset()}}}>
 <p>Private on this device. No followers or public posts.</p>
 <textarea required name="note" maxLength={700} placeholder="What did you learn today?"/><button class="it">Save note</button></form>
 {tab==='Activity'&&!rows.length&&<p>Your sessions, matches and notes will appear here.</p>}
 {tab==='Activity'&&rows.map(x=><section key={x.id}><small>{new Date(x.at).toLocaleString()}</small><h3 class="it">{x.title}</h3>
 {'open' in x?<button onClick={x.open}>{x.text} ›</button>:<><p>{x.text}</p><button onClick={()=>{const a=notes.filter(n=>n.id!==x.id);put('notes',a);set(a);const next=replies.filter(y=>y.title!==x.id);put('replies',next);saveReplies(next)}}>Delete note</button></>}
 <button onClick={()=>open(thread===x.id?'':x.id)}>Replies · {replies.filter(y=>y.title===x.id).length}</button>
 {thread===x.id&&<><Art scene="pair"/>{replies.filter(y=>y.title===x.id).map(y=><p>{y.text}</p>)}<form onSubmit={e=>{e.preventDefault();const text=String(new FormData(e.currentTarget).get('reply')).trim();if(text){const next=[...replies,{id:newId(),at:Date.now(),text,title:x.id}];put('replies',next);saveReplies(next);e.currentTarget.reset()}}}><input name="reply" placeholder="Private reply" required maxLength={500}/><button>Save reply</button></form></>}
 </section>)}</>}
 </div></div></div>
}
function record(c:Cup,g:Game,score:number[][],sim=false){
 const wins=score.filter(([a,b])=>a>b).length
 const games=c.games.map(x=>x.id===g.id?{...x,score,winner:wins>score.length/2?g.a:g.b}:x)
 const next:Cup={...c,games,state:games.every(x=>x.winner!=null)?'done':'playing',simulated:sim?[...c.simulated||[],g.id]:c.simulated}
 put('cups',read<Cup>('cups').map(x=>x.code===c.code?next:x))
 return next
}
export function LocalClub(p:{back:()=>void;me:string;edit:(id:string)=>void;play:()=>void;start:(c:Cup,g:Game)=>void;live:boolean;version:number}){
 const account=useMe()
 const [page,show]=useState(()=>{const l=compScore.get();return l?.score&&read<Cup>('cups').some(c=>c.code===l.code)?l.code:'club'}),[size,resize]=useState(2),[best,format]=useState(3)
 const [selected,select]=useState<string[]>([]),[title,titleSet]=useState(''),[rule,change]=useState('ADVANTAGE')
 const [names,rename]=useState<string[]>([])
 const [error,warn]=useState('')
 const players=[...new Set([p.me,...roster.list().map(x=>x.name)])]
 const lineup=selected.filter(n=>players.includes(n))
 const [cups,update]=useState(()=>read<Cup>('cups'))
 const cup=cups.find(c=>c.code===page)
 const open=(code:string)=>{warn('');show(code);document.querySelector('.pp-local')?.parentElement?.scrollTo(0,0)}
 const create=()=>{
 if(lineup.length!==size*2)return
 const teams=Array.from({length:size},(_,i)=>lineup.slice(i*2,i*2+2))
 const games:Game[]=[]
 for(let a=0;a<size;a++)for(let b=a+1;b<size;b++)games.push({a,b,round:games.length+1,id:newId(),confirmed:[]})
 const c:Cup={owner:account?.id||'guest',code:'local-'+newId(),kind:'tournament',title:title.trim()||'PadelPop Cup',competitive:false,bestOf:best,deuce:rule,teams,names:teams.map((t,i)=>names[i]?.trim()||t.join(' · ')),games,state:'open'}
 const next=[c,...cups];put('cups',next);update(next);open(c.code);select([]);titleSet('');rename([])
 }
 const linked=compScore.get()
 const standings=cup?.names.map((n,i)=>({n,wins:cup.games.filter(g=>g.winner===i).length,sets:cup.games.reduce((d,g)=>d+(g.score||[]).reduce((a,[x,y])=>a+Math.sign(x-y)*(g.a===i?1:g.b===i?-1:0),0),0)})).sort((a,b)=>b.wins-a.wins||b.sets-a.sets)
 return <div class="pop"><Bg still/><div class="pop-scroll"><div class="cards pp-local">
 <Header title={page==='club'?'MATCH CLUB':page==='new'?'CREATE CUP':'MY CUP'} back={()=>page==='club'?p.back():open('club')}/>
 <div class="pp-banner trophy"><b class="it">{cup?.title||'Local tournament'}</b><small>{account?'@'+account.handle:'Guest'} · On this device</small></div>
 {error&&<p role="alert">{error}</p>}
 {page==='club'&&<>
 <button class="run it" onClick={p.play}>{p.live?'Resume match':'Create match'} ▶</button>
 <button class="it" onClick={()=>open('new')}>Create tournament +</button>
 {cups.map(c=><button onClick={()=>open(c.code)}>{c.title} · {c.games.filter(x=>x.score).length}/{c.games.length} ›</button>)}
 <section><h2 class="it">My players</h2><p>Simulated profiles stay in this browser. No email or invitation needed.</p>
 <button class="it" onClick={()=>p.edit('')}>+ Create player</button>
 {roster.list().map(x=><button class="pp-row" key={x.id} onClick={()=>p.edit(x.id)}><Headshot name={x.name}/>{x.name} · Edit</button>)}</section></>}
 {page==='new'&&<><section>
 <input aria-label="Cup name" placeholder="Cup name" value={title} maxLength={38} onInput={e=>titleSet(e.currentTarget.value)}/>
 <p>Round robin · Each pair plays every other pair once.</p>
 <select aria-label="Teams" value={size} onChange={e=>{const n=+e.currentTarget.value;resize(n);select(lineup.slice(0,n*2))}}>{[2,3,4].map(n=><option value={n}>{n} teams · {n*2} players</option>)}</select>
 <select aria-label="Format" value={best} onChange={e=>format(+e.currentTarget.value)}>{[1,3,5].map(n=><option value={n}>Best of {n}</option>)}</select>
 <select aria-label="Deuce" value={rule} onChange={e=>change(e.currentTarget.value)}>{['ADVANTAGE','GOLDEN_POINT','STAR_POINT'].map(n=><option value={n}>{n.replace('_',' ')}</option>)}</select>
 </section><section><h2 class="it">Pick pairs in order</h2>
 {Array.from({length:size},(_,i)=><div><input value={names[i]||''} maxLength={18} placeholder={'Team '+(i+1)} onInput={e=>{const a=names.slice();a[i]=e.currentTarget.value;rename(a)}}/><small>{lineup.slice(i*2,i*2+2).join(' · ')||'Choose two players'}</small></div>)}
 <div class="pp-list">{players.map(n=><button class="pp-row" aria-pressed={lineup.includes(n)} disabled={!lineup.includes(n)&&lineup.length>=size*2} onClick={()=>select(lineup.includes(n)?lineup.filter(x=>x!==n):[...lineup,n])}><Headshot name={n}/>{lineup.includes(n)?'✓ ':''}{n}</button>)}</div>
 <button onClick={()=>p.edit('')}>+ Create player</button></section>
 <button class="run it" disabled={lineup.length!==size*2} onClick={create}>Create schedule · {lineup.length}/{size*2}</button></>}
 {cup&&<>
 <section><h2 class="it">{cup.state==='done'?'Final standings':'Standings'}</h2>
 {standings?.map(x=><p>{x.n} · {x.wins} wins · {x.sets>0?'+':''}{x.sets} set difference</p>)}</section>
 {cup.games.map(g=>{
 const pending=linked?.code===cup.code&&linked.game===g.id&&linked.score?.length
 const finish=(score:number[][],sim=false)=>{record(cup,g,score,sim);update(read('cups'))}
 return <section><small>Match {g.round} · Best of {cup.bestOf}</small><h3>{cup.names[g.a]} vs {cup.names[g.b]}</h3>
 {cup.names[g.a]!==cup.teams[g.a].join(' · ')||cup.names[g.b]!==cup.teams[g.b].join(' · ')?<p>{cup.teams[g.a].join(' · ')} / {cup.teams[g.b].join(' · ')}</p>:null}
 {g.score?<b>{g.score.map(x=>x.join('–')).join('   ')} {cup.simulated?.includes(g.id)?' · Simulated':''}</b>:pending?<button class="run" onClick={()=>{finish(linked!.score!);compScore.set(null)}}>Confirm {linked!.score!.map(x=>x.join('–')).join(' ')}</button>:<>
 <button disabled={p.live} onClick={()=>{if(compScore.get()?.code.startsWith('local-')&&compScore.get()?.score)return warn('Confirm the previous score before starting another cup match.');p.start(cup,g)}}>Play match ▶</button>
 <button disabled={p.live} onClick={()=>{const left=Math.random()<.5;finish(Array.from({length:(cup.bestOf+1)/2},()=>left?[6,Math.floor(Math.random()*5)]:[Math.floor(Math.random()*5),6]),true)}}>Simulate result</button></>}
 </section>})}
 {p.live&&<button onClick={p.play}>Resume current match</button>}
 <button onClick={()=>{if(confirm('Remove this cup and its standings?')){const a=cups.filter(c=>c!==cup);put('cups',a);update(a);if(linked?.code===cup.code)compScore.set(null);open('club')}}}>Remove cup</button>
 </>}
 </div></div></div>
}
