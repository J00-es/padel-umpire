import { useEffect, useState } from 'preact/hooks'
import { Bg, Header } from './kit'
import { NameFlag } from './country'
import { call, useMe, SITE, type ApiError } from './social/api'
import type { User } from './social/types'
import './competition.css'

export type Game = { id:string; round:number; a:number; b:number; score?:number[][]; confirmed:string[]; winner?:number }
export type Competition = { code:string; owner:string; title:string; kind:'match'|'tournament'; competitive:boolean; bestOf:number; deuce:string; teams:(string|null)[][]; names:string[]; games:Game[]; state:'open'|'playing'|'done'|'cancelled'; champion?:number }
type Detail = {event:Competition;users:Record<string,User>}
type Ranking = {player:User;elo:number;played:number}
export type CompetitionScore = {code:string;game:string;matchId?:string;score?:number[][];patch?:Record<string,any>}
const read = ():CompetitionScore|null=>{try{return JSON.parse(localStorage.getItem('pp.compScore')||'null')}catch{return null}}
export const compScore = {get:read,set:(s:CompetitionScore|null)=>{if(s)localStorage.setItem('pp.compScore',JSON.stringify(s));else localStorage.removeItem('pp.compScore')} }
export const inviteFromPath = () => /^\/join\/([0-9a-f]{12})\/?$/i.exec(location.pathname)?.[1]?.toLowerCase() || ''
const errors: Record<string,string> = {
  auth:'Sign in again to continue.', invalid_score:'Enter a complete match score (e.g. 6-4, 7-5).', competition_conflict:'Someone updated this event. Refresh and try again.', slot_taken:'That spot has been taken. Refresh the lobby.', not_ready:'All players must join before starting.', invalid_code:'Enter a valid invite code.', competition_missing:'This invitation could not be found.', not_participant:'Only participants can access this match.', match_finished:'That match has already finished.', player_deleted:'A participant no longer has an account.', offline:'You are offline. Try again when connected.', server:'The online service could not complete the request.'
}
const parseScore=(s:string)=>s.trim().split(/[,;\s]+/).filter(Boolean).map(v=>{const m=/^(\d+)[-–:](\d+)$/.exec(v);return m?[Number(m[1]),Number(m[2])]:[]})
const scoreText=(s?:number[][])=>s?.map(x=>x.join('-')).join(', ')||''
const rule=(s:string)=>s==='STAR_POINT'?'Star Point':s==='GOLDEN_POINT'?'Golden Point':'Advantage'

export function CompetitionHub(p:{back:()=>void;signIn:()=>void;profile:()=>void;start:(e:Competition,g:Game,users:Record<string,User>)=>void;initialCode:string}) {
  const me=useMe()
  const [detail,setDetail]=useState<Detail|null>(null)
  const [list,setList]=useState<Competition[]>([])
  const [rankings,setRankings]=useState<Ranking[]|null>(null)
  const [code,setCode]=useState(p.initialCode||sessionStorage.getItem('pp.invite')||'')
  const [title,setTitle]=useState('')
  const [kind,setKind]=useState<'match'|'tournament'>('match')
  const [size,setSize]=useState(4)
  const [ranked,setRanked]=useState(false)
  const [bestOf,setBestOf]=useState(3)
  const [deuce,setDeuce]=useState('ADVANTAGE')
  const [drafts,setDrafts]=useState<Record<string,string>>({})
  const [pending,setPending]=useState(false)
  const [error,setError]=useState('')
  const [notice,setNotice]=useState('')
  const e=detail?.event
  const get=async(c:string)=>{const r=await call<Detail>('competition:get',undefined,{code:c});setDetail(r);setRankings(null);sessionStorage.removeItem('pp.invite')}
  const reload=async()=>{const r=await call<{events:Competition[]}>('competition:list');setList(r.events)}
  const run=async(f:()=>Promise<void>)=>{if(pending)return;setPending(true);setError('');setNotice('');try{await f()}catch(err){const c=(err as ApiError).code;setError(errors[c]||('Unable to complete that action. '+(c||'')))}finally{setPending(false)}}
  const action=(op:string,data:Record<string,unknown>={})=>run(async()=>{const r=await call<Detail>('competition:'+op,{code:e?.code,...data});setDetail(r);await reload()})
  useEffect(()=>{if(me){void run(async()=>{await reload();if(code)await get(code)})}},[me?.id])
  const player=(id:string|null)=>id?detail?.users[id]:null
  const name=(id:string|null)=>{const u=player(id);return u?<NameFlag name={u.name||u.handle} country={u.country} lg="EN"/>:id?'Deleted player':'Open spot'}
  const share=()=>run(async()=>{const url=(location.hostname.endsWith('.vercel.app')?location.origin:SITE)+'/join/'+e?.code;await navigator.clipboard.writeText(url);setNotice('Invitation link copied. Share it with the other players.')})
  const owner=e?.owner===me?.id
  const member=!!me&&!!e?.teams.flat().includes(me.id)
  return <div class="pop comp"><Bg still/><div class="pop-scroll"><div class="comp-wrap">
    <Header title="MATCH CLUB" back={p.back} glow/>
    {!me?<section class="comp-panel comp-welcome"><h2>Play together</h2><p>Sign in to create invitations, join tournaments and record ranked results. Quick Match still works without an account.</p><button class="comp-primary" onClick={()=>{if(code)sessionStorage.setItem('pp.invite',code);p.signIn()}}>SIGN IN / CREATE ACCOUNT</button></section>:<>
      <div class="comp-nav"><button onClick={()=>{setDetail(null);setRankings(null);void run(reload)}}>My events</button><button onClick={()=>void run(async()=>{setDetail(null);setRankings((await call<{rankings:Ranking[]}>('competition:rank')).rankings)})}>Rankings</button><button onClick={p.profile}>My profile</button></div>
      {pending&&<p role="status">Loading…</p>}{error&&<p class="comp-error" role="alert">{error}</p>}{notice&&<p role="status">{notice}</p>}
      {rankings!==null?<section class="comp-panel"><h2>Global ELO</h2><p>Competitive results confirmed by all four players count. Everyone starts at 1,500.</p><div class="comp-rank">{rankings.map((r,i)=><div key={r.player.id}><b>{i+1}</b><span><NameFlag name={r.player.name||r.player.handle} country={r.player.country} lg="EN"/><small>{r.played} matches</small></span><strong>{r.elo}</strong></div>)}</div>{!rankings.length&&<p>No verified competitive results yet.</p>}</section>
      :e?<section class="comp-panel">
        <div class="comp-heading"><div><small>{e.kind==='tournament'?'TOURNAMENT':e.competitive?'COMPETITIVE MATCH':'FRIENDLY MATCH'} · {e.state.toUpperCase()}</small><h2>{e.title}</h2><p>Best of {e.bestOf} · {rule(e.deuce)}{e.competitive?' · Ranked':''}</p></div><button disabled={pending} onClick={()=>void run(()=>get(e.code))}>Refresh</button></div>
        {e.state==='open'&&<><div class="comp-invite"><span>INVITE CODE</span><strong>{e.code.toUpperCase()}</strong><button onClick={share}>Copy invite link</button></div>
          <div class="comp-teams">{e.teams.map((team,i)=><div class="comp-team" key={i}><b>{e.names[i]}</b>{team.map((id,j)=><div class="comp-slot" key={j}><button disabled={pending||!!id&&id!==me.id} onClick={()=>void action('join',{team:i,slot:j})}>{name(id)}{!id?' +':''}{id===me.id?' (you)':''}</button>{owner&&id&&id!==me.id&&<button aria-label="Remove player" disabled={pending} onClick={()=>{if(confirm('Remove this player from the lobby?'))void action('remove',{team:i,slot:j})}}>×</button>}</div>)}
          {(owner||team.includes(me.id))&&<form onSubmit={ev=>{ev.preventDefault();const n=new FormData(ev.currentTarget).get('name');void action('team',{team:i,name:n})}}><input name="name" aria-label="Team name" defaultValue={e.names[i]} maxLength={40}/><button type="submit" disabled={pending}>Save</button></form>}</div>)}</div>
          {e.competitive&&<p>Joining means your confirmed results and ELO will appear in the rankings.</p>}
          {owner?<div class="comp-nav"><button class="comp-primary" disabled={pending||e.teams.flat().some(x=>!x)} onClick={()=>void action('start')}>START {e.kind==='tournament'?'TOURNAMENT':'MATCH'}</button><button disabled={pending} onClick={()=>{if(confirm('Cancel this invitation?'))void action('cancel')}}>Cancel</button></div>:member?<button disabled={pending} onClick={()=>void action('leave')}>Leave lobby</button>:<p>Choose an open spot to join.</p>}
        </>}
        {e.state==='playing'&&owner&&<button disabled={pending} onClick={()=>{if(confirm('Cancel the remaining games? Confirmed results and rankings will be kept.'))void action('cancel')}}>Cancel remaining games</button>}
        {e.state==='done'&&<h3 class="comp-winner">🏆 {e.names[e.champion??0]} wins!</h3>}
        {e.state==='cancelled'&&<p>This event was cancelled.</p>}
        {e.games.length>0&&<div class="comp-games">{[...new Set(e.games.map(g=>g.round))].map(round=><section key={round}><h3>{e.kind==='match'?'MATCH':e.teams.length/(2**round)===1?'FINAL':'ROUND '+round}</h3>{e.games.filter(g=>g.round===round).map(g=>{
          const participating=[...e.teams[g.a],...e.teams[g.b]].includes(me.id)
          const local=compScore.get()
          const hasScore=local?.code===e.code&&local?.game===g.id&&!!local.score
          const draft=drafts[g.id]??scoreText(g.score)
          return <div class="comp-game" key={g.id}><div class="comp-duel"><div><b>{e.names[g.a]}</b><span>{e.teams[g.a].map((id,i)=><span key={i}>{name(id)}</span>)}</span></div><strong>VS</strong><div><b>{e.names[g.b]}</b><span>{e.teams[g.b].map((id,i)=><span key={i}>{name(id)}</span>)}</span></div></div>
            {g.winner!==undefined?<p class="comp-winner">{e.names[g.winner]} · {scoreText(g.score)} · Confirmed</p>:participating&&e.state==='playing'?<>
              <button class="comp-primary" disabled={pending} onClick={()=>p.start(e,g,detail!.users)}>OPEN SCOREBOARD</button>
              {hasScore&&<button onClick={()=>setDrafts({...drafts,[g.id]:scoreText(local!.score)})}>Use completed scoreboard result</button>}
              <label>Set scores (left team first)<input placeholder="6-4, 7-5" value={draft} onInput={ev=>setDrafts({...drafts,[g.id]:ev.currentTarget.value})}/></label>
              <button disabled={pending||!draft.trim()} onClick={()=>void action('result',{game:g.id,score:parseScore(draft)})}>Submit result</button>
              {g.score&&<div class="comp-confirm"><p>Proposed: {scoreText(g.score)} · {g.confirmed.length}/4 confirmed</p><button disabled={pending||g.confirmed.includes(me.id)} onClick={()=>void action('confirm',{game:g.id,score:g.score})}>{g.confirmed.includes(me.id)?'You confirmed':'Confirm result'}</button></div>}
              <small>All four players must agree. Changing the score resets confirmations.</small>
            </>:<p>{g.score?scoreText(g.score)+' · '+g.confirmed.length+'/4 confirmed':'Awaiting result'}</p>}
          </div>
        })}</section>)}</div>}
      </section>:<>
        <section class="comp-panel"><h2>Join a match or tournament</h2><form class="comp-inline" onSubmit={ev=>{ev.preventDefault();void run(()=>get(code.trim().toLowerCase()))}}><input value={code} onInput={ev=>setCode(ev.currentTarget.value)} placeholder="Invitation code" aria-label="Invitation code"/><button disabled={pending}>Join</button></form></section>
        <section class="comp-panel comp-welcome"><h2>Create event</h2><div class="comp-nav"><button aria-pressed={kind==='match'} onClick={()=>setKind('match')}>Match</button><button aria-pressed={kind==='tournament'} onClick={()=>setKind('tournament')}>Tournament</button></div>
        <label>Event name<input value={title} onInput={ev=>setTitle(ev.currentTarget.value)} maxLength={40} placeholder={kind==='match'?'Friday match':'Club cup'}/></label>
        {kind==='tournament'&&<label>Number of doubles teams<select value={size} onChange={ev=>setSize(Number(ev.currentTarget.value))}>{[4,8,16].map(n=><option value={n}>{n} teams · {n*2} players</option>)}</select></label>}
        <div class="comp-fields"><label>Match type<select value={ranked?'ranked':'friendly'} onChange={ev=>setRanked(ev.currentTarget.value==='ranked')}><option value="friendly">Friendly</option><option value="ranked">Competitive (ranked)</option></select></label><label>Format<select value={bestOf} onChange={ev=>setBestOf(Number(ev.currentTarget.value))}>{[1,3,5].map(n=><option value={n}>Best of {n}</option>)}</select></label><label>At deuce<select value={deuce} onChange={ev=>setDeuce(ev.currentTarget.value)}><option value="ADVANTAGE">Advantage</option><option value="GOLDEN_POINT">Golden Point</option><option value="STAR_POINT">Star Point</option></select></label></div>
        {ranked&&<p>Confirmed competitive results and ELO will appear in the rankings.</p>}
        <button class="comp-primary" disabled={pending} onClick={()=>void action('create',{title,kind,size,competitive:ranked,bestOf,deuce})}>CREATE {kind.toUpperCase()}</button>{kind==='tournament'&&<small>Single elimination. Full teams join by invitation. Confirmed winners advance automatically.</small>}</section>
        <section class="comp-panel"><h2>Your events</h2>{list.length?list.map(x=><button class="comp-event" disabled={pending} key={x.code} onClick={()=>void run(()=>get(x.code))}><b>{x.title}</b><small>{x.kind} · {x.state}{x.competitive?' · Ranked':''}</small></button>):<p>No events yet.</p>}</section>
      </>}
    </>}
  </div></div></div>
}
