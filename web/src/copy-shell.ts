// The few words from the report, feed and training parts that the main screens show (home tiles, shared report).
// They live here, not in those parts' big word lists, so the main screens load without them. Same format:
// [English, Español, Català], {} filled in order.
import type { Lg } from './i18n'

export type Row = [en: string, es: string, ca: string]
const IX: Record<Lg, number> = { EN: 0, ES: 1, CA: 2 }

export function f(lg: Lg | undefined, row: Row, ...args: (string | number)[]): string {
  let i = 0
  return row[IX[lg ?? 'EN'] ?? 0].replace(/\{\}/g, () => String(args[i++] ?? ''))
}
const r = (en: string, es: string, ca: string): Row => [en, es, ca]

/** Match report (insights/copy W). */
export const INSIGHTS_SHELL = {
  title: r('MATCH INSIGHTS', 'ANÁLISIS DEL PARTIDO', 'ANÀLISI DEL PARTIT'),
  sharedBy: r('Shared from PadelPop', 'Compartido desde PadelPop', 'Compartit des de PadelPop'),
  getApp: r('SCORE YOUR OWN MATCHES', 'APUNTA TUS PARTIDOS', 'APUNTA ELS TEUS PARTITS'),
  getAppSub: r('Free, no account. Opens PadelPop.', 'Gratis, sin cuenta. Abre PadelPop.', 'Gratis, sense compte. Obre PadelPop.'),
  badLink: r('This link is incomplete. Ask for it to be shared again.', 'Este enlace está incompleto. Pide que lo compartan otra vez.', "Aquest enllaç està incomplet. Demana que el tornin a compartir."),
}

/** Feed (social/copy O). */
export const SOCIAL_SHELL = {
  feed: r('FEED', 'MURO', 'MUR'),
  tile: r('FRIENDS · POSTS', 'AMIGOS · PUBLICACIONES', 'AMICS · PUBLICACIONS'),
  privacy: r('Privacy policy', 'Política de privacidad', 'Política de privadesa'),
}

/** Training (training/copy W). */
export const TRAINING_SHELL = {
  tile: r('TRAIN', 'ENTRENA', 'ENTRENA'),
  tileSub: r('PROGRAMS · WORKOUTS', 'PROGRAMAS · SESIONES', 'PROGRAMES · SESSIONS'),
}
