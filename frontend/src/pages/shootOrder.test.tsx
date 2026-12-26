import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { ShootOrder } from '../api/types'
import { axeFindings } from '../test/axe'
import { fakeServer, json, problem } from '../test/fakeServer'
import { ada, logIn, pageOf, project, schedule } from '../test/fixtures'
import { renderApp } from '../test/renderApp'

const FREE = 'venuesTogether=true&payDaysOff=false'
const move = { sceneId: 's4', from: { start: '2027-03-04', end: null }, to: { start: '2027-03-02', end: null } }

const day = (date: string, title: string, cast: string[], takesFrom: string, fixed: ShootOrder['days'][number]['fixed'] = null) => ({
  date, takesFrom, cast, fixed, scenes: [{ id: title, sceneNumber: null, title }],
})

const plan = (overrides: Partial<ShootOrder> = {}): ShootOrder => ({
  status: 'BEST',
  measure: 'MONEY',
  currency: 'GBP',
  costNow: 1000,
  costThen: 0,
  floor: 0,
  costApart: 0,
  brokenNow: [],
  days: [
    day('2027-03-01', 'Diner', ['MARA'], '2027-03-01', 'VENUE_BOOKED'),
    day('2027-03-02', 'Alley', ['JONES'], '2027-03-04'),
    day('2027-03-03', 'Office', ['JONES'], '2027-03-03'),
    day('2027-03-04', 'Rooftop', ['MARA'], '2027-03-02'),
  ],
  cast: [
    { name: 'MARA', dayRate: 500, availableFrom: null, availableUntil: null, works: 2, waitsNow: 2, waitsThen: 0, mayWait: true },
    { name: 'JONES', dayRate: 200, availableFrom: null, availableUntil: null, works: 2, waitsNow: 0, waitsThen: 0, mayWait: true },
  ],
  moves: [move],
  daysWithoutTimes: 1,
  ...overrides,
})

function server(extra: Parameters<typeof fakeServer>[0] = {}) {
  return fakeServer({
    'GET /api/auth/me': () => json(ada),
    'GET /api/projects/p1': () => json(project()),
    'GET /api/projects/p1/scenes?page=0&size=24': () => json(pageOf([])),
    'GET /api/projects/p1/moves': () => json({ days: [], warnAfterMinutes: 60, attribution: '' }),
    'GET /api/projects/p1/schedule': () => json(schedule),
    [`GET /api/projects/p1/schedule/order?${FREE}`]: () => json(plan()),
    ...extra,
  })
}

async function open() {
  renderApp('/projects/p1?tab=schedule')
  const user = await logIn()
  await user.click(await screen.findByRole('button', { name: 'Work out the order' }))
  const region = await screen.findByRole('region', { name: 'What order should we shoot in?' })
  return { user, region, panel: within(region) }
}

describe('what order to shoot in', () => {
  it('asks for nothing until it is asked', async () => {
    const { requests } = server()
    renderApp('/projects/p1?tab=schedule')
    await logIn()
    await screen.findByRole('button', { name: 'Work out the order' })
    expect(requests.some((request) => request.path.includes('/schedule/order'))).toBe(false)
  })

  it('says what the order saves, and shows who waits in each', async () => {
    server()
    const { user, panel } = await open()

    expect(await panel.findByText(/This order saves £1,000 of waiting/)).toBeInTheDocument()
    const mara = () => within(panel.getByRole('row', { name: /MARA/ }))
    expect(mara().queryByText('Waits')).toBeNull()
    await user.click(panel.getByRole('button', { name: 'As scheduled' }))
    expect(mara().getAllByText('Waits')).toHaveLength(2)
    expect(panel.getByText(/1 day has no call or no wrap time/)).toBeInTheDocument()
    expect(panel.getByText('Venue held or booked')).toBeInTheDocument()
  })

  it('has no accessibility failures, with an answer or without one', async () => {
    server()
    const { region, panel } = await open()
    await panel.findByText(/This order saves/)
    expect(await axeFindings(region)).toEqual([])
  })

  it('explains a broken schedule that no order can mend, accessibly', async () => {
    server({
      [`GET /api/projects/p1/schedule/order?${FREE}`]: () =>
        json(plan({ status: 'NO_ORDER', costThen: null, costApart: null, moves: [], brokenNow: ['MARA is scheduled on Thu 4 Mar, outside the dates they can work.'] })),
    })
    const { region, panel } = await open()
    expect(await panel.findByText(/No order of these days keeps every rule/)).toBeInTheDocument()
    expect(panel.getByText(/outside the dates they can work/)).toBeInTheDocument()
    expect(panel.queryByRole('button', { name: 'Use this order' })).toBeNull()
    expect(await axeFindings(region)).toEqual([])
  })

  it('works it out again when a day is kept', async () => {
    const { requests } = server({ [`GET /api/projects/p1/schedule/order?${FREE}&keep=2027-03-04`]: () => json(plan({ costThen: 1000, moves: [] })) })
    const { user, panel } = await open()
    await user.click(await panel.findByRole('checkbox', { name: 'Keep on Thu, Mar 4' }))
    expect(await panel.findByText(/already the best there is/)).toBeInTheDocument()
    expect(requests.at(-1)?.path).toContain('keep=2027-03-04')
  })

  it('moves the scenes only once that is confirmed, and can put them back', async () => {
    const { requests } = server({ 'POST /api/projects/p1/schedule/dates': () => new Response(null, { status: 204 }) })
    const posts = () => requests.filter((request) => request.method === 'POST')
    const { user, panel } = await open()

    await user.click(await panel.findByRole('button', { name: 'Use this order' }))
    expect(posts()).toHaveLength(0)
    await user.click(panel.getByRole('button', { name: 'Move 1 scene' }))
    await user.click(await panel.findByRole('button', { name: 'Put it back' }))

    expect(posts().map((request) => request.body)).toEqual([{ moves: [move] }, { moves: [{ sceneId: 's4', from: move.to, to: move.from }] }])
  })

  it('says so when the schedule changed underneath it', async () => {
    server({ 'POST /api/projects/p1/schedule/dates': () => problem(409, 'Conflict', 'The schedule has changed since this order was worked out.') })
    const { user, panel } = await open()
    await user.click(await panel.findByRole('button', { name: 'Use this order' }))
    await user.click(panel.getByRole('button', { name: 'Move 1 scene' }))
    expect(await panel.findByRole('alert')).toHaveTextContent('The schedule has changed')
    expect(panel.queryByRole('button', { name: 'Put it back' })).toBeNull()
  })

  it('counts in days until everybody has a rate, and saves the rates given', async () => {
    const unpaid = plan({ measure: 'DAYS', costNow: 2, cast: plan().cast.map((person) => ({ ...person, dayRate: person.name === 'MARA' ? 500 : null })) })
    const { requests } = server({
      [`GET /api/projects/p1/schedule/order?${FREE}`]: () => json(unpaid),
      'PUT /api/projects/p1/cast-terms': () => new Response(null, { status: 204 }),
    })
    const { user, panel } = await open()
    expect(await panel.findByText(/because JONES has no day rate yet/)).toBeInTheDocument()

    await user.click(panel.getByText('Day rates and dates the cast can work'))
    const jones = within(panel.getByRole('group', { name: 'JONES' }))
    await user.type(jones.getByLabelText('Day rate (GBP)'), 'lots')
    expect(jones.getByText('Enter an amount like 450 or 450.50.')).toBeInTheDocument()
    await user.clear(jones.getByLabelText('Day rate (GBP)'))
    await user.type(jones.getByLabelText('Day rate (GBP)'), '200.50')
    await user.click(panel.getByRole('button', { name: 'Save and work it out again' }))

    expect(requests.find((request) => request.method === 'PUT')?.body).toEqual({
      cast: [
        { name: 'MARA', dayRate: 500, availableFrom: null, availableUntil: null },
        { name: 'JONES', dayRate: 200.5, availableFrom: null, availableUntil: null },
      ],
    })
  })

  it('lets a viewer look but not change anything', async () => {
    server({ 'GET /api/projects/p1': () => json(project({ role: 'VIEWER' })) })
    const { panel } = await open()
    await panel.findByText(/This order saves/)
    expect(panel.queryByRole('button', { name: 'Use this order' })).toBeNull()
    expect(panel.queryByRole('form', { name: 'Cast day rates and dates' })).toBeNull()
  })

  it('offers to try again when it fails', async () => {
    server({ [`GET /api/projects/p1/schedule/order?${FREE}`]: () => problem(500, 'Internal error', 'Something went wrong on our side') })
    const { panel } = await open()
    expect(await panel.findByRole('button', { name: 'Try again' }, { timeout: 5000 })).toBeInTheDocument()
  })
})
