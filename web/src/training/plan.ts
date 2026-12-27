// Training programs and how a session is put together from your choices: how often, your level, how hard, how long.
// Each session is warm-up, a circuit done for a few rounds, then a cool-down. Every fourth week is a lighter week.
import type { Row } from './copy'
import { EXI } from './exercises'

export type Sport = 'padel' | 'tennis'
export type Level = 'beg' | 'int' | 'adv'
export type Intensity = 'easy' | 'mod' | 'hard'
export type Template = { name: Row; ex: string[] }
export type Program = {
  id: string; sports: Sport[]; name: Row; focus: Row; blurb: Row; cover: string; color: string
  warm: string[]; cool: string[]; sessions: Template[]
}

const WARM = ['armcircles', 'legswing', 'lungetwist', 'splitstep']

export const PROGRAMS: Program[] = [
  {
    id: 'ready', sports: ['padel', 'tennis'], cover: 'squat', color: '#7BE33D',
    name: ['Court Ready', 'Listo para la pista', 'A punt per a la pista', '코트 레디'],
    focus: ['All-round basics', 'Base completa', 'Base completa', '기본기 전반'],
    blurb: ['Legs, core and shoulders for players starting out or coming back. The best first program.', 'Piernas, core y hombros para quien empieza o vuelve. El mejor primer programa.', 'Cames, core i espatlles per a qui comença o torna. El millor primer programa.', '처음 시작하거나 다시 돌아온 선수를 위한 다리, 코어, 어깨. 첫 프로그램으로 가장 좋아요.'],
    warm: WARM, cool: ['hipflexor', 'hamstretch', 'crossbody'],
    sessions: [
      { name: ['Legs and core', 'Piernas y core', 'Cames i core', '다리와 코어'], ex: ['squat', 'revlunge', 'bridge', 'plank', 'birddog', 'calfraise'] },
      { name: ['Move and protect', 'Moverse y protegerse', 'Moure’s i protegir-se', '움직임과 보호'], ex: ['splitstep', 'latlunge', 'pullapart', 'extrot', 'deadbug', 'balance'] },
      { name: ['Full body', 'Cuerpo entero', 'Cos sencer', '전신'], ex: ['squat', 'pushup', 'woodchop', 'sideplank', 'shuffle', 'wristecc'] },
    ],
  },
  {
    id: 'feet', sports: ['padel', 'tennis'], cover: 'shuffle', color: '#2F8BFF',
    name: ['Fast Feet', 'Pies rápidos', 'Peus ràpids', '패스트 피트'],
    focus: ['Speed and agility', 'Velocidad y agilidad', 'Velocitat i agilitat', '스피드와 민첩성'],
    blurb: ['Split steps, side steps and quick bursts so you reach more balls and recover sooner.', 'Split step, desplazamientos y arrancadas para llegar a más bolas y recuperar antes.', 'Split step, desplaçaments i arrencades per arribar a més pilotes i recuperar abans.', '스플릿 스텝, 사이드 스텝, 짧은 질주로 더 많은 공을 잡고 빨리 복귀해요.'],
    warm: ['pogo', 'legswing', 'lungetwist', 'splitstep'], cool: ['hipflexor', 'calfstretch', 'hamstretch'],
    sessions: [
      { name: ['Agility', 'Agilidad', 'Agilitat', '민첩성'], ex: ['splitstep', 'shuffle', 'shuttle', 'skater', 'highknees', 'plank'] },
      { name: ['Leg power', 'Potencia de piernas', 'Potència de cames', '다리 파워'], ex: ['squatjump', 'revlunge', 'latlunge', 'balance', 'calfraise', 'sideplank'] },
      { name: ['Rally engine', 'Motor de punto', 'Motor de punt', '랠리 엔진'], ex: ['highknees', 'mountain', 'shuffle', 'skater', 'squatjump', 'shuttle'] },
    ],
  },
  {
    id: 'power', sports: ['padel', 'tennis'], cover: 'smash', color: '#FF3550',
    name: ['Smash Power', 'Potencia de remate', 'Potència de rematada', '스매시 파워'],
    focus: ['Rotation and power', 'Rotación y potencia', 'Rotació i potència', '회전과 파워'],
    blurb: ['Hips, trunk and shoulders working together for harder smashes and drives.', 'Cadera, tronco y hombros juntos para remates y drives más fuertes.', 'Maluc, tronc i espatlles junts per a rematades i drives més forts.', '골반, 몸통, 어깨가 함께 움직여 더 강한 스매시와 포핸드를 만들어요.'],
    warm: WARM, cool: ['crossbody', 'forearm', 'hipflexor'],
    sessions: [
      { name: ['Rotation', 'Rotación', 'Rotació', '회전'], ex: ['woodchop', 'smash', 'sideplank', 'deadbug', 'pushup', 'lungetwist'] },
      { name: ['Lower body power', 'Potencia de piernas', 'Potència de cames', '하체 파워'], ex: ['squatjump', 'skater', 'revlunge', 'bridge', 'calfraise', 'plank'] },
      { name: ['Strong shoulders', 'Hombros fuertes', 'Espatlles fortes', '튼튼한 어깨'], ex: ['pushup', 'pullapart', 'extrot', 'smash', 'wristecc', 'birddog'] },
    ],
  },
  {
    id: 'shield', sports: ['padel', 'tennis'], cover: 'extrot', color: '#9B5CFF',
    name: ['Injury Shield', 'Escudo antilesiones', 'Escut antilesions', '부상 방지'],
    focus: ['Elbow, shoulder, knee, back', 'Codo, hombro, rodilla, espalda', 'Colze, espatlla, genoll, esquena', '팔꿈치, 어깨, 무릎, 허리'],
    blurb: ['Targets the spots padel players hurt most: elbow, shoulder, calves, knees, ankles and lower back.', 'Trabaja las zonas que más se lesionan en pádel: codo, hombro, gemelos, rodillas, tobillos y lumbar.', 'Treballa les zones que més es lesionen en pàdel: colze, espatlla, bessons, genolls, turmells i lumbar.', '파델에서 가장 많이 다치는 팔꿈치, 어깨, 종아리, 무릎, 발목, 허리를 집중 관리해요.'],
    warm: ['armcircles', 'legswing', 'pogo', 'lungetwist'], cool: ['forearm', 'crossbody', 'calfstretch', 'childpose'],
    sessions: [
      { name: ['Elbow and shoulder', 'Codo y hombro', 'Colze i espatlla', '팔꿈치와 어깨'], ex: ['wristecc', 'extrot', 'pullapart', 'pushup', 'sideplank', 'birddog'] },
      { name: ['Knees and ankles', 'Rodillas y tobillos', 'Genolls i turmells', '무릎과 발목'], ex: ['balance', 'calfraise', 'latlunge', 'revlunge', 'bridge', 'squat'] },
      { name: ['Back and core', 'Espalda y core', 'Esquena i core', '허리와 코어'], ex: ['birddog', 'deadbug', 'bridge', 'plank', 'sideplank', 'woodchop'] },
    ],
  },
  {
    id: 'engine', sports: ['tennis', 'padel'], cover: 'shuttle', color: '#E6FF1A',
    name: ['Baseline Engine', 'Motor de fondo', 'Motor de fons', '베이스라인 엔진'],
    focus: ['Stamina for long matches', 'Resistencia para partidos largos', 'Resistència per a partits llargs', '긴 경기를 위한 체력'],
    blurb: ['Intervals and strength for tennis players and long padel matches: stay sharp in the third set.', 'Intervalos y fuerza para tenistas y partidos largos de pádel: llega fresco al tercer set.', 'Intervals i força per a tennistes i partits llargs de pàdel: arriba fresc al tercer set.', '테니스와 긴 파델 경기를 위한 인터벌과 근력. 3세트에도 날카롭게.'],
    warm: ['pogo', 'armcircles', 'legswing', 'splitstep'], cool: ['hamstretch', 'hipflexor', 'crossbody'],
    sessions: [
      { name: ['Intervals', 'Intervalos', 'Intervals', '인터벌'], ex: ['shuttle', 'shuffle', 'highknees', 'mountain', 'skater', 'splitstep'] },
      { name: ['Strength', 'Fuerza', 'Força', '근력'], ex: ['squat', 'revlunge', 'pushup', 'bridge', 'pullapart', 'plank'] },
      { name: ['Rotation and speed', 'Rotación y velocidad', 'Rotació i velocitat', '회전과 스피드'], ex: ['woodchop', 'smash', 'latlunge', 'skater', 'sideplank', 'extrot'] },
    ],
  },
]
export const PROG: Record<string, Program> = Object.fromEntries(PROGRAMS.map(p => [p.id, p]))

/** Ten minutes before a match: no program needed. */
export const MATCH_WARMUP: Template = {
  name: ['Match warm-up', 'Calentamiento de partido', 'Escalfament de partit', '경기 전 워밍업'],
  ex: ['pogo', 'armcircles', 'legswing', 'lungetwist', 'splitstep', 'shuffle', 'smash', 'highknees'],
}
/** Ten minutes after playing. */
export const COOL_DOWN: Template = {
  name: ['After-match stretch', 'Estiramientos tras el partido', 'Estiraments després del partit', '경기 후 스트레칭'],
  ex: ['hamstretch', 'hipflexor', 'calfstretch', 'crossbody', 'forearm', 'childpose'],
}

export type Plan = { id: string; program: string; sport: Sport; perWeek: number; level: Level; intensity: Intensity; weeks: number; startedAt: number }
export type Phase = 'warm' | 'main' | 'cool'
export type Step = { ex: string; phase: Phase; round: number; rounds: number; kind: 'reps' | 'time'; amount: number; side: boolean; rest: number }
export type Built = { title: Row; steps: Step[]; seconds: number }

const LVL = { beg: 0.7, int: 1, adv: 1.3 }
const ROUNDS = { beg: 2, int: 3, adv: 3 }
const WORK = { easy: 30, mod: 40, hard: 45 }
const REST = { easy: 40, mod: 25, hard: 15 }
const PUSH = { easy: 0.85, mod: 1, hard: 1.15 }
const ROUND_REST = 60
const r5 = (n: number) => Math.max(10, Math.round(n / 5) * 5)

/** Week 1 is the base; each week adds about 6%, and every fourth week drops back to let the body adapt. */
export const weekFactor = (w: number) => (1 + 0.06 * (w - 1)) * (w % 4 === 0 ? 0.85 : 1)
export const isEasyWeek = (w: number) => w % 4 === 0

export function stepSeconds(s: Step) {
  const work = s.kind === 'reps' ? s.amount * 3.5 : s.amount
  return work * (s.side ? 2 : 1) + s.rest
}

/** A session from a template at a level, an intensity and a week of the plan. */
export function build(t: Template, level: Level, intensity: Intensity, week: number, warm: string[], cool: string[], onlyWarm = false): Built {
  const steps: Step[] = []
  const simple = (ids: string[], phase: Phase) => ids.forEach(id => {
    const e = EXI[id]
    steps.push({ ex: id, phase, round: 1, rounds: 1, kind: e.kind, amount: e.kind === 'time' ? (phase === 'cool' ? e.base : 30) : Math.round(e.base * 0.75), side: !!e.side, rest: phase === 'cool' ? 5 : 10 })
  })
  if (onlyWarm) simple(t.ex, 'warm')
  else {
    simple(warm, 'warm')
    const rounds = ROUNDS[level], f = LVL[level] * weekFactor(week) * PUSH[intensity]
    for (let r = 1; r <= rounds; r++) {
      t.ex.forEach((id, i) => {
        const e = EXI[id]
        const last = i === t.ex.length - 1
        // Speed work runs on the interval clock; holds and reps grow with level, week and intensity.
        const amount = e.kind === 'reps' ? Math.max(4, Math.round(e.base * f))
          : e.area === 'speed' || e.area === 'warm' ? Math.round(WORK[intensity] * (level === 'beg' ? 0.8 : 1) * (isEasyWeek(week) ? 0.85 : 1) / 5) * 5
          : r5(e.base * f)
        steps.push({ ex: id, phase: 'main', round: r, rounds, kind: e.kind, amount, side: !!e.side, rest: last ? (r < rounds ? ROUND_REST : 0) : REST[intensity] })
      })
    }
    simple(cool, 'cool')
  }
  return { title: t.name, steps, seconds: steps.reduce((a, s) => a + stepSeconds(s), 0) }
}

const WEEK = 7 * 86400_000
/** Monday 00:00 of the week holding this time, in the phone's time zone. */
export function weekStart(t: number) { const d = new Date(t); d.setHours(0, 0, 0, 0); d.setDate(d.getDate() - ((d.getDay() + 6) % 7)); return d.getTime() }
export const weekOf = (plan: Plan, t = Date.now()) => Math.floor((weekStart(t) - weekStart(plan.startedAt)) / WEEK) + 1

export function planSession(plan: Plan, done: number, week: number): Built & { template: number } {
  const p = PROG[plan.program]
  const template = done % p.sessions.length
  return { ...build(p.sessions[template], plan.level, plan.intensity, Math.min(week, plan.weeks), p.warm, p.cool), template }
}
