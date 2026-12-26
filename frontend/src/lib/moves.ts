import type { Move, MoveCarbon, Moves } from '../api/types'

/** The moves of one shoot day, or none. */
export function movesOn(moves: Moves | undefined, date: string): Move[] {
  return moves?.days.find((day) => day.date === date)?.moves ?? []
}

/** What that day's moves cost the air, or null if none of them could be worked out. */
export function carbonOn(moves: Moves | undefined, date: string): MoveCarbon | null {
  return moves?.days.find((day) => day.date === date)?.carbon ?? null
}
