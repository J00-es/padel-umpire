// Who keeps the score: the player with the watch (or the phone). On an upright board their team is always at the bottom
// and each player stands on the side they play, so the board matches what that person sees on court.

/** The four places on court: Blue left, Blue right, Red left, Red right. */
export type Slot = 0 | 1 | 2 | 3
export type Holder = { name: string; slot: Slot }

const KEY = 'pp.holder'
const norm = (n: unknown) => String(n ?? '').trim().toUpperCase()
export const lineupNames = (L: Record<string, any> | null | undefined): string[] =>
  [L?.usLeft, L?.usRight, L?.themLeft, L?.themRight].map(norm)

export const holderPick = {
  get(): Holder | null { try { return JSON.parse(localStorage.getItem(KEY) ?? 'null') } catch { return null } },
  set(h: Holder | null) { if (h) localStorage.setItem(KEY, JSON.stringify(h)); else localStorage.removeItem(KEY) },
}

/**
 * Where the scorekeeper plays, or null when nobody said. The person picked comes first, wherever they play today; then
 * this phone's own profile. A place picked without a name only counts while that place has no name.
 */
export function holderSlot(names: string[], pick: Holder | null, profileName: string): Slot | null {
  if (pick?.name) { const i = names.indexOf(norm(pick.name)); if (i >= 0) return i as Slot }
  else if (pick && !names[pick.slot]) return pick.slot
  const me = norm(profileName)
  const i = me ? names.indexOf(me) : -1
  return i >= 0 ? i as Slot : null
}
