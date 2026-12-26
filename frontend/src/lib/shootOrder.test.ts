import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import type { ShootOrder } from '../api/types'
import { castBoard, dayCodes, undo, verdict } from './shootOrder'

interface Example {
  name: string
  rates: number[]
  blocks: { cast: number[][] }[]
  daysOffAfter: number[]
  payDaysOff: boolean
  expected: { costNow: number }
}

/** Written by tools/shoot_order_reference.py; the Java engine is held to the same file. */
const { cases } = JSON.parse(readFileSync(resolve(process.cwd(), '../docs/shoot-order/worked-example.json'), 'utf8')) as { cases: Example[] }

const order = (overrides: Partial<ShootOrder> = {}): ShootOrder => ({
  status: 'BEST', measure: 'MONEY', currency: 'GBP', costNow: 1000, costThen: 400, floor: 400, costApart: null,
  brokenNow: [], days: [], cast: [], moves: [], daysWithoutTimes: 0, ...overrides,
})

describe('dayCodes', () => {
  it('marks the days between the first and last as a wait, and nothing outside them', () => {
    expect(dayCodes([false, true, false, true, true, false])).toEqual([null, 'SW', 'H', 'W', 'WF', null])
    expect(dayCodes([false, true])).toEqual([null, 'SWF'])
    expect(dayCodes([false, false])).toEqual([null, null])
  })

  it('draws the same waiting that the independent reference prices', () => {
    expect(cases.length).toBeGreaterThan(40)
    for (const example of cases) {
      const days = example.blocks.flatMap((block) => block.cast)
      let cost = 0
      example.rates.forEach((rate, who) => {
        dayCodes(days.map((cast) => cast.includes(who))).forEach((code, day, codes) => {
          if (code === 'H') cost += rate
          // A paid day off falls between two days on both of which they are on the shoot.
          if (example.payDaysOff && code !== null && codes[day + 1]) cost += rate * example.daysOffAfter[day]
        })
      })
      expect(cost, example.name).toBe(example.expected.costNow)
    }
  })
})

describe('castBoard', () => {
  it('puts each day’s cast on the date the order gives it', () => {
    const day = (date: string, cast: string[], takesFrom: string) => ({ date, cast, takesFrom, scenes: [], fixed: null })
    const plan = order({
      days: [day('2027-03-01', ['MARA'], '2027-03-01'), day('2027-03-02', ['JONES'], '2027-03-03'), day('2027-03-03', ['MARA'], '2027-03-02')],
      cast: [{ name: 'MARA', dayRate: 1, availableFrom: null, availableUntil: null, works: 2, waitsNow: 1, waitsThen: 0, mayWait: true }],
    })
    expect(castBoard(plan, false).rows[0]).toEqual({ name: 'MARA', codes: ['SW', 'H', 'WF'], waits: 1 })
    expect(castBoard(plan, true).rows[0]).toEqual({ name: 'MARA', codes: ['SW', 'WF', null], waits: 0 })
  })
})

describe('verdict', () => {
  const move = { sceneId: 's1', from: { start: '2027-03-01', end: null }, to: { start: '2027-03-02', end: null } }

  it('calls an order the best only when that was proven', () => {
    expect(verdict(order())).toMatch(/saves £600 of waiting. It is the best there is/)
    const found = verdict(order({ status: 'FOUND', floor: 150 }))
    expect(found).toMatch(/too long to prove it is the best, but no order could save more than £250 beyond it/)
    expect(found).not.toMatch(/is the best there is/)
  })

  it('says when there is nothing to save, and when keeping the rules costs more', () => {
    expect(verdict(order({ costThen: 1000 }))).toMatch(/already the best there is/)
    expect(verdict(order({ costThen: 1000, moves: [move] }))).toMatch(/keeps every rule/)
    expect(verdict(order({ costNow: 0, costThen: 0 }))).toMatch(/Nobody waits/)
    expect(verdict(order({ costThen: 1200 }))).toMatch(/costs £200 more/)
  })

  it('does not claim an order is impossible on a shoot it could not search', () => {
    expect(verdict(order({ status: 'NO_ORDER', costThen: null }))).toMatch(/^No order of these days/)
    expect(verdict(order({ status: 'NO_ORDER', costThen: null, costApart: 300 }))).toMatch(/There is one if the unit may leave a venue and come back to it, with £300 of waiting/)
    expect(verdict(order({ status: 'UNKNOWN', costThen: null }))).toMatch(/there may still be one/)
  })

  it('undoes a move by swapping it round', () => {
    expect(undo([move])).toEqual([{ sceneId: 's1', from: move.to, to: move.from }])
  })
})
