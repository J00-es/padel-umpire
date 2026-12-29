// What the phone feels like: a tick for a point, two buzzes for a game, longer for a set and the match, the same
// patterns as the watch. Phones that can't vibrate from a page (every iPhone) simply do nothing.

const buzz = (p: number | number[]) => { try { navigator.vibrate?.(p) } catch { /* not allowed yet */ } }

export const haptics = {
  point: () => buzz(60),
  undo: () => buzz([50, 70, 50]),
  sent: () => buzz(30),
  failed: () => buzz([70, 60, 70, 60, 70, 60, 70]),
}

type V = Record<string, any>
/** A game, a set or the match was just won: its own pattern, in place of the point's. */
export function feelMoment(before: V | null, after: V) {
  if (!before || before.id !== after.id || after.rallies <= before.rallies) return
  if (after.winner && !before.winner) buzz([500, 150, 500, 150, 500])
  else if (after.setsUs + after.setsThem > before.setsUs + before.setsThem) buzz([350, 120, 160, 120, 160])
  else if (after.gamesUs + after.gamesThem > before.gamesUs + before.gamesThem) buzz([180, 120, 180])
}
