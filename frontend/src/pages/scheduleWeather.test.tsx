import { fireEvent, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { ScheduleRisk, ScheduleRiskDay } from '../api/types'
import { fakeServer, json } from '../test/fakeServer'
import { ada, logIn, pageOf, project, schedule } from '../test/fixtures'
import { renderApp } from '../test/renderApp'

const day = (overrides: Partial<ScheduleRiskDay> = {}): ScheduleRiskDay => ({
  date: '2026-10-12',
  venue: "Tom's Diner",
  setting: 'EXT. ROOFTOP - DAWN',
  covered: false,
  washoutPercent: 35,
  low: 18,
  high: 57,
  years: 12,
  assumed: false,
  why: 'EXT. ROOFTOP - DAWN',
  ...overrides,
})

const risk = (overrides: Partial<ScheduleRisk> = {}): ScheduleRisk => ({
  shootDays: 10,
  exteriorDays: 6,
  coveredDays: 1,
  assumedExterior: 0,
  contingencyDays: 0,
  expectedLost: 1.8,
  overrunChance: 0.84,
  needForEighty: 3,
  needForNinety: 4,
  distribution: [0.16, 0.31, 0.27, 0.16, 0.07, 0.03],
  riskiest: [day()],
  worthCovering: [day()],
  thinEvidence: [],
  summary: 'Six days shoot outside. On the record you would expect to lose about 1.8 of them.',
  attribution: 'Open-Meteo historical archive',
  ...overrides,
})

function server(extra: Parameters<typeof fakeServer>[0] = {}) {
  return fakeServer({
    'GET /api/auth/me': () => json(ada),
    'GET /api/projects/p1': () => json(project()),
    'GET /api/projects/p1/scenes?page=0&size=24': () => json(pageOf([])),
    'GET /api/projects/p1/moves': () => json({ days: [], warnAfterMinutes: 60, attribution: '' }),
    'GET /api/projects/p1/schedule': () => json(schedule),
    'GET /api/projects/p1/schedule/risk?contingencyDays=0': () => json(risk()),
    ...extra,
  })
}

async function open() {
  renderApp('/projects/p1?tab=schedule')
  const user = await logIn()
  await user.click(await screen.findByRole('button', { name: 'Check the record' }))
  return user
}

describe('whether the schedule survives the weather', () => {
  it('reads nothing until it is asked, because it costs years of archive per venue', async () => {
    const { requests } = server()
    renderApp('/projects/p1?tab=schedule')
    await logIn()

    expect(await screen.findByRole('button', { name: 'Check the record' })).toBeInTheDocument()
    expect(requests.some((request) => request.path.includes('/schedule/risk'))).toBe(false)
  })

  it('leads with the chance of overrunning the contingency, not an average nobody can plan against', async () => {
    server()
    await open()

    const panel = within(await screen.findByRole('region', { name: /Will the schedule survive the weather/ }))
    expect(panel.getByText('84%')).toBeInTheDocument()
    expect(panel.getByText('1.8')).toBeInTheDocument()
    expect(panel.getByText('3 days')).toBeInTheDocument()
    expect(panel.getByText(/expect to lose about 1.8/)).toBeInTheDocument()
  })

  it('shows the whole spread of how many days could go, labelled for a screen reader', async () => {
    server()
    await open()

    const spread = await screen.findByRole('list', { name: 'Chance of losing each number of days' })
    expect(within(spread).getByLabelText('0 days lost: 16%')).toBeInTheDocument()
    expect(within(spread).getByLabelText('1 day lost: 31%')).toBeInTheDocument()
    expect(within(spread).getByLabelText('5 days lost: 3%')).toBeInTheDocument()
  })

  it('shows the width of each day figure, because a wide interval means a short record', async () => {
    server()
    await open()

    const panel = within(await screen.findByRole('region', { name: /Will the schedule survive the weather/ }))
    expect(panel.getByText('35%')).toBeInTheDocument()
    expect(panel.getByText('(18–57%, 12y)')).toBeInTheDocument()
  })

  it('names the days with no cover set rather than only the riskiest', async () => {
    server()
    await open()

    expect(await screen.findByRole('heading', { name: 'Worth a cover set' })).toBeInTheDocument()
  })

  it('says plainly when a day has too little record instead of printing a figure', async () => {
    server({
      'GET /api/projects/p1/schedule/risk?contingencyDays=0': () =>
        json(risk({ thinEvidence: [day({ date: '2026-10-20', washoutPercent: null, low: null, high: null, years: 2 })] })),
    })
    await open()

    const thin = within((await screen.findByRole('heading', { name: 'Too little record to say' })).closest('section')!)
    expect(thin.getByText('no record')).toBeInTheDocument()
    expect(thin.getByText(/counted as average rather than guessed at/)).toBeInTheDocument()
  })

  it('admits when a day is counted as exterior only because the setting could not be read', async () => {
    server({
      'GET /api/projects/p1/schedule/risk?contingencyDays=0': () => json(risk({ assumedExterior: 2 })),
    })
    await open()

    expect(await screen.findByText(/2 days are counted as exterior only/)).toBeInTheDocument()
    expect(screen.getByText(/pushes these figures up rather than down/)).toBeInTheDocument()
  })

  it('says on its face that it is a climatology and not a forecast', async () => {
    server()
    await open()

    expect(await screen.findByText(/useful now, worthless the week before/)).toBeInTheDocument()
    expect(screen.getByText(/Open-Meteo historical archive/)).toBeInTheDocument()
  })

  it('asks again when the contingency changes, because the overrun chance depends on it', async () => {
    const { requests } = server({
      'GET /api/projects/p1/schedule/risk?contingencyDays=4': () =>
        json(risk({ contingencyDays: 4, overrunChance: 0.1 })),
    })
    await open()
    await screen.findByText('84%')

    fireEvent.change(screen.getByLabelText('Weather days you are carrying'), { target: { value: '4' } })

    expect(await screen.findByText('10%')).toBeInTheDocument()
    expect(requests.some((request) => request.path.includes('contingencyDays=4'))).toBe(true)
  })

  it('says the weather cannot stop a shoot that is entirely indoors', async () => {
    server({
      'GET /api/projects/p1/schedule/risk?contingencyDays=0': () =>
        json(risk({ exteriorDays: 0, riskiest: [], worthCovering: [], summary: 'Nothing shoots outside.' })),
    })
    await open()

    expect(await screen.findByText(/Nothing on this schedule shoots outside/)).toBeInTheDocument()
  })
})
