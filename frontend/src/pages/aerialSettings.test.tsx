import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { ProjectSettings } from '../api/types'
import { fakeServer, json } from '../test/fakeServer'
import { ada, logIn, project } from '../test/fixtures'
import { renderApp } from '../test/renderApp'

const noUnit: ProjectSettings = {
  followUpDays: 5,
  rainAlertPercent: 60,
  windAlertKmh: 40,
  aerialAircraft: null,
  aerialInFlightKmh: null,
  aerialTakeoffKmh: null,
  aerialHeightM: null,
}

const inspire: ProjectSettings = {
  ...noUnit,
  aerialAircraft: 'DJI Inspire 3',
  aerialInFlightKmh: 50,
  aerialTakeoffKmh: 43,
  aerialHeightM: 100,
}

function serverFor(initial: ProjectSettings, role: 'OWNER' | 'VIEWER' = 'OWNER') {
  let stored = initial
  return fakeServer({
    'GET /api/auth/me': () => json(ada),
    'GET /api/projects/p1': () => json(project({ role })),
    'GET /api/projects/p1/settings': () => json(stored),
    'PUT /api/projects/p1/settings': (req) => {
      stored = req.body as ProjectSettings
      return json(stored)
    },
  })
}

describe('the aerial unit settings', () => {
  it('describe the aircraft and the height the shot is flown at', async () => {
    const { requests } = serverFor(noUnit)
    renderApp('/projects/p1/settings?tab=aerial')
    const user = await logIn()

    const form = await screen.findByRole('form', { name: 'Aerial unit settings' })
    // Nothing to fill in until the production says it flies one.
    expect(within(form).queryByLabelText('In-flight limit (km/h)')).not.toBeInTheDocument()
    await user.click(within(form).getByLabelText('This production flies an aerial unit'))

    await user.type(within(form).getByLabelText('Aircraft (optional)'), 'DJI Inspire 3')
    await user.type(within(form).getByLabelText('In-flight limit (km/h)'), '50')
    await user.type(within(form).getByLabelText('Take-off limit (km/h)'), '43')
    await user.type(within(form).getByLabelText('Flown at (m)'), '100')
    await user.click(within(form).getByRole('button', { name: 'Save' }))

    expect(requests.find((r) => r.method === 'PUT')?.body).toEqual(inspire)
  })

  it('refuse a take-off limit above the in-flight limit', async () => {
    serverFor(inspire)
    renderApp('/projects/p1/settings?tab=aerial')
    const user = await logIn()

    const form = await screen.findByRole('form', { name: 'Aerial unit settings' })
    const takeoff = within(form).getByLabelText('Take-off limit (km/h)')
    await user.clear(takeoff)
    await user.type(takeoff, '60')

    expect(within(form).getByText('It cannot be above the in-flight limit.')).toBeInTheDocument()
    expect(within(form).getByRole('button', { name: 'Save' })).toBeDisabled()
  })

  it('refuse a height the forecast cannot reach', async () => {
    serverFor(inspire)
    renderApp('/projects/p1/settings?tab=aerial')
    const user = await logIn()

    const form = await screen.findByRole('form', { name: 'Aerial unit settings' })
    const height = within(form).getByLabelText('Flown at (m)')
    await user.clear(height)
    await user.type(height, '200')

    expect(within(form).getByText('Enter a whole height from 1 to 180 m.')).toBeInTheDocument()
    expect(within(form).getByRole('button', { name: 'Save' })).toBeDisabled()
  })

  it('clear all three figures together when the production stops flying one', async () => {
    const { requests } = serverFor(inspire)
    renderApp('/projects/p1/settings?tab=aerial')
    const user = await logIn()

    const form = await screen.findByRole('form', { name: 'Aerial unit settings' })
    await user.click(within(form).getByLabelText('This production flies an aerial unit'))
    await user.click(within(form).getByRole('button', { name: 'Save' }))

    expect(requests.find((r) => r.method === 'PUT')?.body).toEqual(noUnit)
  })

  it('warn about the ceiling and the airspace CineScout does not know about', async () => {
    serverFor(inspire)
    renderApp('/projects/p1/settings?tab=aerial')
    await logIn()

    const form = await screen.findByRole('form', { name: 'Aerial unit settings' })
    expect(form).toHaveTextContent('Above 120 m (400 ft) a shot is outside the Open Category')
    expect(form).toHaveTextContent('NATS UAS restriction zone service')
  })

  it('are a sentence for a viewer', async () => {
    serverFor(inspire, 'VIEWER')
    renderApp('/projects/p1/settings?tab=aerial')
    await logIn()

    expect(await screen.findByText(/DJI Inspire 3, flown at 100 m/)).toBeInTheDocument()
    expect(screen.queryByRole('form', { name: 'Aerial unit settings' })).not.toBeInTheDocument()
  })

  it('tell a viewer plainly when the production flies none', async () => {
    serverFor(noUnit, 'VIEWER')
    renderApp('/projects/p1/settings?tab=aerial')
    await logIn()

    expect(await screen.findByText(/flies no aerial unit/)).toBeInTheDocument()
  })
})
