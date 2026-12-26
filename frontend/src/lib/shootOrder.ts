import type { SceneMove, ShootOrder } from '../api/types'
import { formatMoney } from './budget'

/**
 * How a day-out-of-days report marks one person's day: W works, SW starts, WF finishes, SWF does both, and H is a hold,
 * a day between their first and last on which they wait. Null is a day they are not on the shoot at all.
 */
export type DayCode = 'SW' | 'W' | 'H' | 'WF' | 'SWF' | null

export function dayCodes(works: boolean[]): DayCode[] {
  const first = works.indexOf(true)
  const last = works.lastIndexOf(true)
  return works.map((working, day) => {
    if (first < 0 || day < first || day > last) return null
    if (!working) return 'H'
    if (first === last) return 'SWF'
    return day === first ? 'SW' : day === last ? 'WF' : 'W'
  })
}

export interface CastBoard {
  dates: string[]
  rows: { name: string; codes: DayCode[]; waits: number }[]
}

/** Who works and who waits on each date: as scheduled, or in the proposed order. */
export function castBoard(order: ShootOrder, proposed: boolean): CastBoard {
  const cast = new Map(order.days.map((day) => [day.date, new Set(day.cast)]))
  return {
    dates: order.days.map((day) => day.date),
    rows: order.cast.map((person) => ({
      name: person.name,
      codes: dayCodes(order.days.map((day) => cast.get(proposed ? day.takesFrom : day.date)?.has(person.name) ?? false)),
      waits: proposed ? person.waitsThen : person.waitsNow,
    })),
  }
}

/** "£1,200" or "3 days", whichever the order is counted in. */
export function waitingText(order: Pick<ShootOrder, 'measure' | 'currency'>, amount: number): string {
  return order.measure === 'MONEY' ? formatMoney(amount, order.currency) : amount === 1 ? '1 day' : `${amount} days`
}

/** The answer in a sentence or two, claiming no more than was proven. */
export function verdict(order: ShootOrder): string {
  const text = (amount: number) => waitingText(order, amount)
  switch (order.status) {
    case 'NOTHING_TO_ORDER':
      return 'There is nothing to put in order until at least two days have scenes on them.'
    case 'TOO_BIG':
      return 'This shoot is too long to work out: the limit is 60 shoot days, and 62 cast who work more than one of them.'
    case 'NO_ORDER':
      return order.costApart === null
        ? 'No order of these days keeps every rule. Something has to give: a date somebody can work, a day that is fixed, or the hours of a night shoot.'
        : `No order of these days keeps every rule. There is one if the unit may leave a venue and come back to it, with ${text(order.costApart)} of waiting.`
    case 'UNKNOWN':
      return 'No order was found that keeps every rule. This shoot is too long to check them all, so there may still be one.'
  }
  const then = order.costThen ?? order.costNow
  const saved = order.costNow - then
  if (saved < 0) {
    return `Today’s order breaks a rule. The cheapest order that keeps them all costs ${text(-saved)} more in waiting.`
  }
  if (order.status === 'BEST') {
    if (order.costNow === 0) return 'Nobody waits between their days. There is nothing to save.'
    if (saved === 0) {
      return order.moves.length === 0
        ? `Your order is already the best there is: no order that keeps the rules has less than ${text(then)} of waiting.`
        : `This order has the same ${text(then)} of waiting as today’s, and keeps every rule.`
    }
    return `This order saves ${text(saved)} of waiting. It is the best there is: no order that keeps the rules saves more.`
  }
  const left = then - order.floor
  const found = saved === 0 ? 'No better order was found.' : `This order saves ${text(saved)} of waiting.`
  return `${found} The shoot is too long to prove it is the best, but no order could save more than ${text(left)} beyond it.`
}

/** The moves that put everything back. */
export function undo(moves: SceneMove[]): SceneMove[] {
  return moves.map(({ sceneId, from, to }) => ({ sceneId, from: to, to: from }))
}
