import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { Rest, RestDay, RestGap } from '../api/types'
import { fakeServer, json } from '../test/fakeServer'
import { ada, logIn, pageOf, project, schedule } from '../test/fixtures'
import { renderApp } from '../test/renderApp'

const day = (overrides: Partial<RestDay> = {}): RestDay => ({
  date: '2027-03-05',
  venue: 'Brighton Pier',
  call: '09:00:00',
  wrap: '04:00:00',
  hours: '19h',
  minutes: 1140,
  overnight: true,
  overTwelve: true,
  overFourteen: true,
  ...overrides,
})

const gap = (overrides: Partial<RestGap> = {}): RestGap => ({
  fromDate: '2027-03-01',
  toDate: '2027-03-02',
  onPaper: '10h 30m',
  onPaperMinutes: 630,
  afterMove: '7h 30m',
  afterMoveMinutes: 450,
  moveTaken: '3h',
  fromVenue: 'Brighton Pier',
  toVenue: 'Dungeness Beach',
  breachesFloor: false,
  underTwelve: true,
  travelBreaks: true,
  ...overrides,
})

const LIMITATION =
  'These are the hours the call sheet plans, not the hours anybody works. Every figure is the most rest available rather than the rest taken.'

const rest = (overrides: Partial<Rest> = {}): Rest => ({
  days: [day()],
  rests: [gap()],
  runs: [{ from: '2027-03-01', to: '2027-03-05', days: 5, longest: '19h' }],
  overTwelve: 5,
  overFourteen: 5,
  breaches: 4,
  travelBreaks: 1,
  movesKnown: 4,
  movesUnknown: 0,
  summary: 'This schedule asks for 4 turnarounds under the ten hours agreements provide.',
  limitation: LIMITATION,
  ...overrides,
})

function server(extra: Parameters<typeof fakeServer>[0] = {}) {
  return fakeServer({
    'GET /api/auth/me': () => json(ada),
    'GET /api/projects/p1': () => json(project()),
    'GET /api/projects/p1/scenes?page=0&size=24': () => json(pageOf([])),
    'GET /api/projects/p1/moves': () => json({ days: [], warnAfterMinutes: 60, attribution: '' }),
    'GET /api/projects/p1/schedule': () => json(schedule),
    'GET /api/projects/p1/schedule/rest': () => json(rest()),
    ...extra,
  })
}

/** Waits for the figures rather than the heading: the section renders its spinner straight away. */
async function open(waitFor = /turnarounds under the ten hours|Every day is inside twelve hours/) {
  renderApp('/projects/p1?tab=schedule')
  await logIn()
  const panel = within(await screen.findByRole('region', { name: /Can this schedule be worked/ }))
  await panel.findByText(waitFor)
  return panel
}

describe('whether the schedule can be worked', () => {
  it('counts the days past twelve and fourteen hours and the turnarounds under ten', async () => {
    server()
    const panel = await open()

    expect(panel.getByText('Past 14 hours').nextSibling).toHaveTextContent('5')
    expect(panel.getByText('Under 10h rest').nextSibling).toHaveTextContent('4')
    expect(panel.getByText(/4 turnarounds under the ten hours/)).toBeInTheDocument()
  })

  it('shows the turnaround after the move, with the paper figure and the move beneath it', async () => {
    // The clock starts at wrap and stops at call, so travel sits inside it as though it were rest.
    // Showing only the paper figure would hide exactly the problem.
    server()
    const panel = await open()

    expect(panel.getByText('7h 30m')).toBeInTheDocument()
    expect(panel.getByText(/10h 30m on paper, less 3h moving from Brighton Pier to Dungeness Beach/)).toBeInTheDocument()
  })

  it('says plainly when a turnaround has no route for its move rather than implying it has none', async () => {
    server({
      'GET /api/projects/p1/schedule/rest': () =>
        json(rest({ rests: [gap({ afterMove: null, afterMoveMinutes: null, moveTaken: null, travelBreaks: false })], movesUnknown: 1 })),
    })
    const panel = await open()

    expect(panel.getByText(/wrap to call only — no route on record for the move/)).toBeInTheDocument()
  })

  it('marks a day that wraps the next morning, because it reads wrong otherwise', async () => {
    // A nine in the evening call wrapping at four is a night shoot, not a short day.
    server()
    const panel = await open()

    expect(panel.getByText('(wraps next morning)')).toBeInTheDocument()
    expect(panel.getByText('19h')).toBeInTheDocument()
  })

  it('shows runs of long days as the pattern, and says a day off breaks it', async () => {
    server()
    const panel = await open()

    expect(panel.getByRole('heading', { name: 'Long days in a row' })).toBeInTheDocument()
    expect(panel.getByText('5 days')).toBeInTheDocument()
    expect(panel.getByText(/a day off breaks it, which is what a day off is for/)).toBeInTheDocument()
  })

  it('says what the figures are not, where it cannot be missed', async () => {
    server()
    const panel = await open()

    expect(panel.getByText(LIMITATION)).toBeInTheDocument()
  })

  it('says so plainly when the schedule is fine rather than showing an empty panel', async () => {
    server({
      'GET /api/projects/p1/schedule/rest': () =>
        json(rest({
          runs: [], overTwelve: 0, overFourteen: 0, breaches: 0, travelBreaks: 0,
          summary: 'Every day is inside twelve hours and every turnaround clears ten, the unit moves included.',
        })),
    })
    const panel = await open()

    expect(panel.getByText(/Every day is inside twelve hours/)).toBeInTheDocument()
    expect(panel.queryByRole('heading', { name: 'Long days in a row' })).toBeNull()
  })
})
