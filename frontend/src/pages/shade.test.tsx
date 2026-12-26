import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { LogisticsReport } from '../api/types'
import { fakeServer, json } from '../test/fakeServer'
import { ada, location, locationVideos, logIn, logisticsReport, pageOf, project, scene } from '../test/fixtures'
import { renderApp } from '../test/renderApp'

function venue(report: LogisticsReport) {
  fakeServer({
    'GET /api/auth/me': () => json(ada),
    'GET /api/locations/l1': () => json(location({ latitude: 40.67, longitude: -73.96, logistics: report })),
    'GET /api/locations/l1/director-responses?page=0&size=100': () => json(pageOf([], { size: 100 })),
    'GET /api/locations/l1/photos?page=0&size=30': () => json(pageOf([], { size: 30 })),
    'GET /api/locations/l1/availability?page=0&size=100': () => json(pageOf([], { size: 100 })),
    'GET /api/scenes/s1': () => json(scene()),
    'GET /api/projects/p1': () => json(project()),
    'GET /api/locations/l1/videos': () => json(locationVideos({ videos: [] })),
  })
  renderApp('/locations/l1?tab=logistics')
  return logIn()
}

const panel = async () =>
  (await screen.findByRole('heading', { name: 'Sun on the spot' })).closest('section') as HTMLElement

describe('sun on the spot', () => {
  it('says how much sun the venue itself gets and what takes the rest', async () => {
    await venue(logisticsReport())

    const section = await panel()
    expect(within(section).getByText(/12 buildings within 200 m/)).toBeInTheDocument()
    const row = within(section).getAllByRole('row')[1]
    expect(within(row).getByText('4 h 35 min')).toBeInTheDocument()
    expect(within(row).getByText('6 h 59 min')).toBeInTheDocument()
    expect(within(row).getByText(/75 Ninth Avenue, 28 m, 34 m away · 4 h 32 min/)).toBeInTheDocument()
    expect(within(row).getByText(/an unnamed building, 12 m \(from its floors\), 61 m away/)).toBeInTheDocument()
  })

  it('reads out the moments of the scene itself', async () => {
    await venue(logisticsReport())

    const moments = await screen.findByRole('list', { name: 'During the scene' })
    expect(within(moments).getByText('In the shadow of 75 Ninth Avenue at 07:00 (28.0 m, 34 m away)')).toBeInTheDocument()
    expect(within(moments).getByText('Sun on the spot at 13:00, from S')).toBeInTheDocument()
  })

  it('shows no sun at all as None rather than a blank', async () => {
    const report = logisticsReport()
    report.shadow!.days[0].sunMinutes = 0
    report.shadow!.days[0].sunOnTheSpot = []

    await venue(report)

    const section = await panel()
    expect(within(within(section).getAllByRole('row')[1]).getByText('None')).toBeInTheDocument()
  })

  it('explains itself instead of showing an empty table when the buildings could not be fetched', async () => {
    const report = logisticsReport()
    report.shadow = {
      status: 'UNAVAILABLE',
      message: 'The map of buildings is busy; try again shortly.',
      radiusMeters: 200,
      buildingsUsed: 0,
      days: [],
    }

    await venue(report)

    expect(await screen.findByText('The map of buildings is busy; try again shortly.')).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'During the scene' })).not.toBeInTheDocument()
  })

  it('leaves the panel out of reports made before it existed', async () => {
    const report = logisticsReport()
    report.shadow = null

    await venue(report)

    await screen.findByRole('heading', { name: 'Light' })
    expect(screen.queryByRole('heading', { name: 'Sun on the spot' })).not.toBeInTheDocument()
  })
})
