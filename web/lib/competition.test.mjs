import { test } from 'node:test'
import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { competition, winnerOf } from './competition.mjs'
const db = async cmd => {
  const values=cmd.map(String)
  return JSON.parse(execFileSync('redis-cli',['-2','--json',...values],{encoding:'utf8'}))
}
const us=Array.from({length:8},(_,i)=>'p'+String(i).padStart(11,'0'))
const users=Object.fromEntries(us.map(id=>[id,{id,name:id,handle:id}]))
const deps={redis:db,getUsers:async ids=>Object.fromEntries(ids.filter(id=>users[id]).map(id=>[id,users[id]])),fail:(code)=>{throw Error(code)}}
const call=(uid,op,body={})=>competition('competition:'+op,uid,body,deps)
test('standard results reject incomplete, extra and impossible sets',()=>{
  assert.equal(winnerOf([[6,4],[7,6]],3),0)
  assert.equal(winnerOf([[4,6],[1,6]],3),1)
  for(const s of [[[6,5],[6,0]],[[6,0]],[[6,0],[6,0],[0,6]],[[7,4],[6,0]],[[6,6],[7,6]]]) assert.equal(winnerOf(s,3),null)
})
test('real Redis: full tournament, confirmation, bracket advancement and atomic ELO',async()=>{
  for(const id of us) await db(['SET','pp:u:'+id,JSON.stringify(users[id])])
  const first=(await call(us[0],'create',{kind:'tournament',size:4,title:'CI tournament',bestOf:1,deuce:'STAR_POINT',competitive:true})).event
  const code=first.code
  await assert.rejects(call(us[1],'start',{code}),/not_participant/)
  await assert.rejects(call(us[0],'start',{code}),/not_ready/)
  await assert.rejects(call(us[1],'join',{code,team:0,slot:0}),/slot_taken/)
  for(let i=1;i<8;i++) await call(us[i],'join',{code,team:Math.floor(i/2),slot:i%2})
  assert.equal((await call(us[6],'list')).events.length,1)
  let e=(await call(us[0],'start',{code})).event
  assert.equal(e.games.length,2)
  const submit=async(game,indices)=>{
    const score=[[6,4]]
    await call(us[indices[0]],'result',{code,game,score})
    await assert.rejects(call(us[indices[1]],'confirm',{code,game,score:[[6,2]]}),/competition_conflict/)
    for(const i of indices.slice(1)) e=(await call(us[i],'confirm',{code,game,score})).event
  }
  await submit('1-0',[0,1,2,3])
  assert.equal(e.games[0].winner,0)
  await assert.rejects(call(us[0],'confirm',{code,game:'1-0',score:[[6,4]]}),/match_finished/)
  const rank=(await call(us[0],'rank')).rankings
  assert.equal(rank.length,4)
  assert.equal(rank[0].elo,1516)
  assert.equal(rank[3].elo,1484)
  await submit('1-1',[4,5,6,7])
  assert.equal(e.games.length,3)
  assert.deepEqual([e.games[2].a,e.games[2].b],[0,2])
  await submit('2-0',[0,1,4,5])
  assert.equal(e.state,'done')
  assert.equal(e.champion,0)
  const final=(await call(us[0],'rank')).rankings
  assert.equal(final.reduce((a,b)=>a+b.elo,0),8*1500)
  assert.equal(final.find(x=>x.player.id===us[0]).played,2)
  const friendly=(await call(us[0],'create',{kind:'match',bestOf:1,deuce:'ADVANTAGE',competitive:false})).event
  for(let i=1;i<4;i++)await call(us[i],'join',{code:friendly.code,team:Math.floor(i/2),slot:i%2})
  await call(us[0],'start',{code:friendly.code})
  await call(us[0],'result',{code:friendly.code,game:'1-0',score:[[6,0]]})
  for(let i=1;i<4;i++)await call(us[i],'confirm',{code:friendly.code,game:'1-0',score:[[6,0]]})
  assert.deepEqual((await call(us[0],'rank')).rankings,final)
})
