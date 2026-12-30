// "Edit score" and "Who serves first?", the same as the Android PadelPop screens.
import { inApp } from './native'
import { useMemo, useState } from 'preact/hooks'
import { T, type Lg } from './i18n'

type Team = 'US' | 'THEM'
export type SetR = { us: number; them: number; tiebreakUs?: number | null; tiebreakThem?: number | null; matchTiebreak?: boolean }
/** The rules and score the engine starts the editor from (WebMatch.editStart). Points are raw counts: 3-3 is 40-40. */
export type Start = {
  gamesPerSet: number; tiebreakPoints: number; matchTiebreakPoints: number; setsToWin: number; open: boolean
  finalSetMatchTiebreak: boolean; deuceRule: string
  sets: SetR[]; gamesUs: number; gamesThem: number; pointsUs: number; pointsThem: number; server: Team
}
export type Draft = { sets: SetR[]; gamesA: number; gamesB: number; pointsA: number; pointsB: number; server: Team }

const tr = (l: Lg, en: string, sp: string) => T(l, en, sp)
const winner = (s: SetR): Team => (s.us > s.them ? 'US' : 'THEM')

/** The rules of the stepper buttons, as on Android (EditRules). */
export const Rules = {
  inMatchTiebreak(d: Draft, c: Start) {
    const a = d.sets.filter(s => winner(s) === 'US').length, b = d.sets.length - a
    return c.finalSetMatchTiebreak && !c.open && a === c.setsToWin - 1 && b === c.setsToWin - 1
  },
  tiebreak(d: Draft, c: Start) { return (d.gamesA === c.gamesPerSet && d.gamesB === c.gamesPerSet) || Rules.inMatchTiebreak(d, c) },
  pointLabel(d: Draft, c: Start, t: Team) {
    const p = t === 'US' ? d.pointsA : d.pointsB, o = t === 'US' ? d.pointsB : d.pointsA
    if (Rules.tiebreak(d, c)) return String(p)
    if (p >= 3 && o >= 3) return p > o ? 'AD' : '40'
    return ['0', '15', '30', '40'][Math.min(p, 3)]
  },
  /** One more point for t, or null when that point would win the game (score it on the board instead). */
  pointUp(d: Draft, c: Start, t: Team): Draft | null {
    let p = t === 'US' ? d.pointsA : d.pointsB, o = t === 'US' ? d.pointsB : d.pointsA
    if (Rules.tiebreak(d, c)) {
      const target = Rules.inMatchTiebreak(d, c) ? c.matchTiebreakPoints : c.tiebreakPoints
      if (p + 1 >= target && p + 1 - o >= 2) return null
      p++
    } else if (c.deuceRule==='STAR_POINT') {
      if ((p===5&&o===5)||(p+1>=4&&p+1-o>=2)) return null
      p++
    } else if (p < 3) p++
    else if (c.deuceRule === 'GOLDEN_POINT') return null
    else if (o < 3 || p > o) return null
    else if (o > p) o = 3 // advantage the other way goes back to deuce
    else p = 4 // deuce to advantage
    return t === 'US' ? { ...d, pointsA: p, pointsB: o } : { ...d, pointsA: o, pointsB: p }
  },
  pointDown(d: Draft, c: Start, t: Team): Draft | null {
    let p = t === 'US' ? d.pointsA : d.pointsB, o = t === 'US' ? d.pointsB : d.pointsA
    if (p === 0) return null
    p--
    if (Rules.tiebreak(d, c)) {
      const target = Rules.inMatchTiebreak(d, c) ? c.matchTiebreakPoints : c.tiebreakPoints
      if (o >= target && o - p >= 2) return null
    } else if (c.deuceRule==='STAR_POINT') { if(o>=4&&o-p>=2)return null }
    else if (o === 4 && p < 3) o = 3
    return t === 'US' ? { ...d, pointsA: p, pointsB: o } : { ...d, pointsA: o, pointsB: p }
  },
  /** Games in the set being played; points start again from 0-0 when the games change. */
  games(d: Draft, t: Team, delta: number): Draft | null {
    const g = (t === 'US' ? d.gamesA : d.gamesB) + delta
    if (g < 0 || g > 7) return null
    return { ...(t === 'US' ? { ...d, gamesA: g } : { ...d, gamesB: g }), pointsA: 0, pointsB: 0 }
  },
  setGames(d: Draft, i: number, t: Team, delta: number, make: (us: number, them: number) => SetR): Draft | null {
    const s = d.sets[i]
    if (!s || s.matchTiebreak) return null
    const us = s.us + (t === 'US' ? delta : 0), them = s.them + (t === 'THEM' ? delta : 0)
    if (us < 0 || us > 7 || them < 0 || them > 7) return null
    const sets = d.sets.slice(); sets[i] = make(us, them)
    return { ...d, sets }
  },
  finished(s: SetR, c: Start) {
    if (s.matchTiebreak) return true
    const g = c.gamesPerSet, hi = Math.max(s.us, s.them), lo = Math.min(s.us, s.them)
    return (hi === g && lo <= g - 2) || (hi === g + 1 && (lo === g - 1 || lo === g))
  },
  /** Why this score cannot be saved, or null when it can. */
  problem(d: Draft, c: Start, lang: Lg, reachable: (d: Draft) => boolean): string | null {
    for (let i = 0; i < d.sets.length; i++) {
      const s = d.sets[i]
      if (!Rules.finished(s, c)) return tr(lang, `Set ${i + 1} at ${s.us}-${s.them} isn't finished. A set ends 6-4 or better, 7-5 or 7-6.`,
        `El set ${i + 1} con ${s.us}-${s.them} no está terminado. Un set acaba 6-4 o más, 7-5 o 7-6.`)
    }
    const a = d.sets.filter(s => winner(s) === 'US').length, b = d.sets.length - a
    if (!c.open && Math.max(a, b) > c.setsToWin) return tr(lang, 'Too many sets for this match.', 'Demasiados sets para este partido.')
    if (!c.open && Math.max(a, b) === c.setsToWin && (d.gamesA + d.gamesB + d.pointsA + d.pointsB > 0 || a === b))
      return tr(lang, 'Those sets already finish the match.', 'Con esos sets el partido ya ha terminado.')
    const g = c.gamesPerSet, hi = Math.max(d.gamesA, d.gamesB), lo = Math.min(d.gamesA, d.gamesB)
    if (hi > g || (hi === g && lo < g - 1)) return tr(lang, `${d.gamesA}-${d.gamesB} would finish the set. Add it as a finished set instead.`,
      `${d.gamesA}-${d.gamesB} terminaría el set. Añádelo como set terminado.`)
    if (!reachable(d)) return tr(lang, "That score can't happen.", 'Ese marcador no es posible.')
    return null
  },
}

export const target = (d: Draft) => ({ sets: d.sets, gamesUs: d.gamesA, gamesThem: d.gamesB, pointsUs: d.pointsA, pointsThem: d.pointsB, server: d.server })
const draftOf = (c: Start): Draft => ({ sets: c.sets, gamesA: c.gamesUs, gamesB: c.gamesThem, pointsA: c.pointsUs, pointsB: c.pointsThem, server: c.server })

type Engine = { editSet(us: number, them: number): string; canReach(targetJson: string): boolean }

/**
 * The whole score on one screen: plus and minus for points, games and each finished set, who serves, and a reset to 0-0.
 * Save puts the match straight there; Undo on the scoreboard takes the edit back.
 */
export function EditScore(p: {
  lang: Lg; start: Start; engine: Engine; nameA: string; nameB: string; colorA: string; colorB: string; redFirst?: boolean
  save: (targetJson: string) => boolean; close: () => void
}) {
  const { lang, start: c } = p
  const [d, setD] = useState<Draft>(() => draftOf(c))
  const [failed, setFailed] = useState(false)
  const make = (us: number, them: number) => JSON.parse(p.engine.editSet(us, them)) as SetR
  const problem = useMemo(() => Rules.problem(d, c, lang, x => p.engine.canReach(JSON.stringify(target(x)))), [d])
  const put = (n: Draft | null) => { if (n) { setD(n); setFailed(false) } }
  const step = (label: string, value: string, minus: (() => Draft | null) | null, plus: (() => Draft | null) | null, id: string) => (
    <span class="stp">
      <button class="it" aria-label={`${label} minus`} data-test={`${id}-minus`} disabled={!minus || !minus()} onClick={() => put(minus && minus())}>−</button>
      <b class="it">{value}</b>
      <button class="it" aria-label={`${label} plus`} data-test={`${id}-plus`} disabled={!plus || !plus()} onClick={() => put(plus && plus())}>+</button>
    </span>
  )
  const row = (title: string, a: ReturnType<typeof step>, b: ReturnType<typeof step>) => (
    <div class="erow"><span class="lab it">{title}</span>{p.redFirst?b:a}{p.redFirst?a:b}</div>
  )
  const tb = Rules.tiebreak(d, c)
  return (
    <div class="edit" role="dialog" aria-modal="true" data-test="editScore" onPointerDown={e => e.stopPropagation()} onPointerUp={e => e.stopPropagation()}>
      <div class="edit-body">
        <h2 class="it">{tr(lang, 'EDIT SCORE', 'CORREGIR MARCADOR')}</h2>
        <p class="sub">{tr(lang, 'Set the score as it really is. Undo on the scoreboard takes this change back.', 'Pon el marcador como va de verdad. Deshacer en el marcador quita este cambio.')}</p>
        <div class="erow head"><span />{(p.redFirst?['THEM','US']:['US','THEM']).map(t=><b class="it" style={{color:t==='US'?p.colorA:p.colorB}}>{t==='US'?p.nameA:p.nameB}</b>)}</div>
        {row(tb ? tr(lang, 'TIEBREAK', 'TIE-BREAK') : c.deuceRule==='STAR_POINT'&&d.pointsA===d.pointsB&&d.pointsA===5 ? 'STAR POINT' : c.deuceRule==='STAR_POINT'&&d.pointsA===d.pointsB&&d.pointsA>=3 ? 'DEUCE '+(d.pointsA-2) : tr(lang, 'POINTS', 'PUNTOS'),
          step(p.nameA + ' points', Rules.pointLabel(d, c, 'US'), () => Rules.pointDown(d, c, 'US'), () => Rules.pointUp(d, c, 'US'), 'points-A'),
          step(p.nameB + ' points', Rules.pointLabel(d, c, 'THEM'), () => Rules.pointDown(d, c, 'THEM'), () => Rules.pointUp(d, c, 'THEM'), 'points-B'))}
        {!Rules.inMatchTiebreak(d, c) && row(`${tr(lang, 'GAMES', 'JUEGOS')} · SET ${d.sets.length + 1}`,
          step(p.nameA + ' games', String(d.gamesA), () => Rules.games(d, 'US', -1), () => Rules.games(d, 'US', 1), 'games-A'),
          step(p.nameB + ' games', String(d.gamesB), () => Rules.games(d, 'THEM', -1), () => Rules.games(d, 'THEM', 1), 'games-B'))}
        {d.sets.map((s, i) => row(`SET ${i + 1}${s.matchTiebreak ? ' TB' : ''}`,
          step(`Set ${i + 1} ${p.nameA}`, s.matchTiebreak ? `${s.tiebreakUs}` : String(s.us), () => Rules.setGames(d, i, 'US', -1, make), () => Rules.setGames(d, i, 'US', 1, make), `set${i + 1}-A`),
          step(`Set ${i + 1} ${p.nameB}`, s.matchTiebreak ? `${s.tiebreakThem}` : String(s.them), () => Rules.setGames(d, i, 'THEM', -1, make), () => Rules.setGames(d, i, 'THEM', 1, make), `set${i + 1}-B`)))}
        <div class="eline">
          <button class="ghost it" data-test="addSet" onClick={() => put({ ...d, sets: [...d.sets, p.redFirst?make(0,c.gamesPerSet):make(c.gamesPerSet,0)] })}>+ {tr(lang, 'FINISHED SET', 'SET TERMINADO')}</button>
          {d.sets.length > 0 && <button class="ghost it" data-test="removeSet" onClick={() => put({ ...d, sets: d.sets.slice(0, -1) })}>− {tr(lang, 'LAST SET', 'ÚLTIMO SET')}</button>}
        </div>
        <div class="erow serve">
          <span class="lab it">{tr(lang, 'SERVING', 'SAQUE')}</span>
          {((p.redFirst?['THEM','US']:['US','THEM']) as Team[]).map(t => (
            <button class={`eserve it ${d.server === t ? 'on' : ''}`} data-test={t === 'US' ? 'serveA' : 'serveB'} aria-pressed={d.server === t}
              style={{ '--tc': t === 'US' ? p.colorA : p.colorB } as any} onClick={() => put({ ...d, server: t })}>
              {d.server === t ? '● ' : ''}{t === 'US' ? p.nameA : p.nameB}
            </button>
          ))}
        </div>
        {(problem || failed) && <p class="eprob" data-test="editProblem" role="alert">{problem ?? tr(lang, "That score can't happen.", 'Ese marcador no es posible.')}</p>}
        <div class="eline end">
          <button class="ghost it" data-test="reset" onClick={() => put({ sets: [], gamesA: 0, gamesB: 0, pointsA: 0, pointsB: 0, server: d.server })}>{tr(lang, 'RESET 0-0', 'A CERO')}</button>
          <button class="ghost it" data-test="cancel" onClick={p.close}>{tr(lang, 'CANCEL', 'CANCELAR')}</button>
          <button class="save it" data-test="save" disabled={!!problem} onClick={() => { if (p.save(JSON.stringify(target(d)))) p.close(); else setFailed(true) }}>{tr(lang, 'SAVE', 'GUARDAR')}</button>
        </div>
      </div>
    </div>
  )
}

/** Before the first point: who serves? Tap a side, or with a clicker 1 press for the first team, 2 for the second. */
export function ServeFirst(p: { lang: Lg; nameA: string; nameB: string; colorA: string; colorB: string; portrait: boolean; nearTeam?: Team; clicker: boolean; redFirst?: boolean; choose: (t: Team) => void; skip: () => void }) {
  const { lang } = p
  const side = (t: Team) => {
    const color = t === 'US' ? p.colorA : p.colorB
    return (
      <button class="sf-side" data-test={t === 'US' ? 'firstA' : 'firstB'} style={{ '--tc': color } as any} onClick={() => p.choose(t)}>
        <b class="it">{t === 'US' ? p.nameA : p.nameB}</b>
        <span class="it">{tr(lang, 'SERVES', 'SACA')}</span>
        {p.clicker && <small class="it">{inApp
          ? (t === 'US' ? tr(lang, 'clicker: short press', 'mando: pulsación corta') : tr(lang, 'clicker: long press', 'mando: pulsación larga'))
          : (t === 'US' ? tr(lang, 'clicker: 1 press', 'mando: 1 pulsación') : tr(lang, 'clicker: 2 presses', 'mando: 2 pulsaciones'))}</small>}
      </button>
    )
  }
  return (
    <div class={`serve-first ${p.portrait ? 'tall' : ''}`} role="dialog" aria-modal="true" data-test="serveFirst" onPointerDown={e => e.stopPropagation()} onPointerUp={e => e.stopPropagation()}>
      <div class="sf-top"><h2 class="it">{tr(lang, 'WHO SERVES FIRST?', '¿QUIÉN SACA PRIMERO?')}</h2><button class="sf-skip it" onClick={p.skip}>{tr(lang, 'SKIP', 'SALTAR')}</button></div>
      <div class="sf-sides">{side(p.portrait ? (p.nearTeam === 'THEM' ? 'US' : 'THEM') : p.redFirst?'THEM':'US')}{side(p.portrait ? (p.nearTeam === 'THEM' ? 'THEM' : 'US') : p.redFirst?'US':'THEM')}</div>
    </div>
  )
}

/**
 * One step up or down on a number of the scoreboard: points, games or sets of one team.
 * Gives the score to set, or null when that step can't be taken. Server is left to fall as it would.
 * Points up are real points (scored on the board), so they are not handled here.
 */
export function step(c: Start, kind: 'points' | 'games' | 'sets', t: Team, delta: number, engine: Engine): string | null {
  const make = (us: number, them: number) => JSON.parse(engine.editSet(us, them)) as SetR
  const reach = (x: Draft) => engine.canReach(JSON.stringify({ ...target(x), server: null }))
  const ok = (x: Draft | null) => x && !Rules.problem(x, c, 'EN', reach) ? JSON.stringify({ ...target(x), server: null }) : null
  const d = draftOf(c)
  const a = t === 'US'
  if (kind === 'points') return delta < 0 ? ok(Rules.pointDown(d, c, t)) : ok(Rules.pointUp(d, c, t))
  if (kind === 'games') {
    const ga = d.gamesA + (a ? delta : 0), gb = d.gamesB + (a ? 0 : delta)
    if (ga < 0 || gb < 0) return null
    // A game that wins the set closes it: it goes to the finished sets and the next set starts at 0-0.
    if (delta > 0 && Rules.finished({ us: ga, them: gb }, c))
      return ok({ ...d, sets: [...d.sets, make(ga, gb)], gamesA: 0, gamesB: 0, pointsA: 0, pointsB: 0 })
    return ok({ ...d, gamesA: ga, gamesB: gb, pointsA: 0, pointsB: 0 })
  }
  if (delta > 0) {
    const set = a ? make(c.gamesPerSet, 0) : make(0, c.gamesPerSet)
    return ok({ ...d, sets: [...d.sets, set] }) ?? ok({ ...d, sets: [...d.sets, set], gamesA: 0, gamesB: 0, pointsA: 0, pointsB: 0 })
  }
  let i = -1
  d.sets.forEach((s, k) => { if (winner(s) === t) i = k })
  return i < 0 ? null : ok({ ...d, sets: d.sets.filter((_, k) => k !== i) })
}

