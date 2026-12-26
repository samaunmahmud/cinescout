import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { PowerPlan, RecceEntry } from '../api/types'
import { fakeServer, json } from '../test/fakeServer'
import { ada, location, locationVideos, logIn, pageOf, project, scene } from '../test/fixtures'
import { renderApp } from '../test/renderApp'

function entry(value: number): RecceEntry {
  return { value, byName: 'Ada', at: '2026-10-04T09:00:00Z' } as RecceEntry
}

function plan(overrides: Partial<PowerPlan> = {}): PowerPlan {
  return {
    verdict: 'FITS',
    connectedWatts: 6000,
    continuousWatts: 6000,
    requiredAmps: 33,
    availableAmps: 128,
    circuitsNeeded: 2,
    unplaceable: [],
    shortfallWatts: 0,
    explanation: ['The list draws 6.0 kW in total, all of it running three hours or more.'],
    ...overrides,
  }
}

function server(recce: Record<string, RecceEntry>, result: () => PowerPlan) {
  return fakeServer({
    'GET /api/auth/me': () => json(ada),
    'GET /api/locations/l1': () => json(location({ recce })),
    'GET /api/locations/l1/director-responses?page=0&size=100': () => json(pageOf([], { size: 100 })),
    'GET /api/scenes/s1': () => json(scene()),
    'GET /api/projects/p1': () => json(project()),
    'GET /api/locations/l1/videos': () => json(locationVideos({ videos: [] })),
    'POST /api/power/plan': () => json(result()),
  })
}

const RECORDED_BOARD = { supplyVolts: entry(230), circuitAmps: entry(32), circuitCount: entry(4) }

describe('will the power hold?', () => {
  it('starts from the board the recce recorded and sends the load list', async () => {
    const { requests } = server(RECORDED_BOARD, plan)
    renderApp('/locations/l1?tab=recce')
    const user = await logIn()

    const panel = within(await screen.findByRole('region', { name: 'Will the power hold?' }))
    expect(panel.getByLabelText('Volts')).toHaveValue(230)
    expect(panel.getByLabelText('Circuit rating (A)')).toHaveValue(32)
    expect(panel.getByLabelText('Circuits you may use')).toHaveValue(4)
    expect(panel.getByText(/Taken from the tech recce/)).toBeInTheDocument()

    await user.type(panel.getByLabelText('Lamp or kit'), '2k fresnel')
    await user.type(panel.getByLabelText('Watts each'), '2000')
    await user.clear(panel.getByLabelText('How many'))
    await user.type(panel.getByLabelText('How many'), '3')
    await user.click(panel.getByRole('button', { name: 'Work it out' }))

    expect(await screen.findByText('The supply carries it')).toBeInTheDocument()
    expect(requests.filter((r) => r.method === 'POST').map((r) => r.body)).toEqual([
      { volts: 230, circuitAmps: 32, circuitCount: 4, loads: [{ name: '2k fresnel', watts: 2000, quantity: 3, continuous: true }] },
    ])
  })

  it('says the board has not been recorded, and offers starting figures instead', async () => {
    server({}, plan)
    renderApp('/locations/l1?tab=recce')
    await logIn()

    const panel = within(await screen.findByRole('region', { name: 'Will the power hold?' }))
    expect(panel.getByText(/has not recorded the board yet/)).toBeInTheDocument()
    expect(panel.getByLabelText('Circuits you may use')).toHaveValue(0)
  })

  it('will not work anything out until there is a lamp with a wattage', async () => {
    server(RECORDED_BOARD, plan)
    renderApp('/locations/l1?tab=recce')
    await logIn()

    const panel = within(await screen.findByRole('region', { name: 'Will the power hold?' }))
    expect(panel.getByRole('button', { name: 'Work it out' })).toBeDisabled()
    expect(panel.getByText('Add a lamp with a wattage first.')).toBeInTheDocument()
  })

  it('marks a load that needs its own supply, and shows the shortfall', async () => {
    server(RECORDED_BOARD, () =>
      plan({
        verdict: 'NEEDS_MORE_POWER',
        connectedWatts: 50000,
        continuousWatts: 50000,
        requiredAmps: 272,
        shortfallWatts: 26448,
        unplaceable: ['5k fresnel'],
        explanation: ['The supply is short by 26.4 kW.'],
      }),
    )
    renderApp('/locations/l1?tab=recce')
    const user = await logIn()

    const panel = within(await screen.findByRole('region', { name: 'Will the power hold?' }))
    await user.type(panel.getByLabelText('Lamp or kit'), '5k fresnel')
    await user.type(panel.getByLabelText('Watts each'), '5000')
    await user.click(panel.getByRole('button', { name: 'Work it out' }))

    expect(await screen.findByText('Not enough power')).toBeInTheDocument()
    // Once in the summary line, once in the server's own explanation.
    expect(screen.getAllByText(/short by 26.4 kW/)).toHaveLength(2)
    expect(screen.getByText('272 A')).toBeInTheDocument()
  })

  it('does not pretend to know what a lamp draws', async () => {
    server(RECORDED_BOARD, plan)
    renderApp('/locations/l1?tab=recce')
    await logIn()

    const panel = within(await screen.findByRole('region', { name: 'Will the power hold?' }))
    expect(panel.getByText(/does not guess what a lamp draws/)).toBeInTheDocument()
    expect(panel.getByText(/not an electrical design/)).toBeInTheDocument()
  })
})
