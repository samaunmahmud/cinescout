import { describe, expect, it } from 'vitest'
import type { Move, MoveCarbon, Moves } from '../api/types'
import { carbonOn, movesOn } from './moves'

const move = { fromName: 'Diner', toName: 'Rooftop', status: 'OK' } as Move

const carbon: MoveCarbon = {
  kilograms: 9.17,
  kilometres: 7.8,
  convoy: '4 cars and 2 vans',
  savingIfElectric: 4.26,
  text: '7.8 km with 4 cars and 2 vans: 9 kg CO2e',
}

const moves: Moves = {
  days: [
    { date: '2026-10-12', moves: [move], carbon },
    { date: '2026-10-13', moves: [move], carbon: null },
  ],
  warnAfterMinutes: 60,
  attribution: 'OSRM',
  carbon,
}

describe('movesOn', () => {
  it('gives the moves of the shoot day asked for', () => {
    expect(movesOn(moves, '2026-10-12')).toEqual([move])
  })

  it('gives none for another day or before the moves have loaded', () => {
    expect(movesOn(moves, '2026-10-14')).toEqual([])
    expect(movesOn(undefined, '2026-10-12')).toEqual([])
  })
})

describe('carbonOn', () => {
  it('gives what that day’s moves cost the air', () => {
    expect(carbonOn(moves, '2026-10-12')).toEqual(carbon)
  })

  it('gives nothing for a day where it could not be worked out, or a day that is not there', () => {
    expect(carbonOn(moves, '2026-10-13')).toBeNull()
    expect(carbonOn(moves, '2026-10-14')).toBeNull()
    expect(carbonOn(undefined, '2026-10-12')).toBeNull()
  })
})
