import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { Location } from '../api/types'
import { formatDate } from '../lib/format'
import { fakeServer, json, problem } from '../test/fakeServer'
import { ada, location, logIn, logisticsReport, scene, locationVideos, pageOf, project } from '../test/fixtures'
import { renderApp } from '../test/renderApp'

function serverFor(current: () => Location, extra: Parameters<typeof fakeServer>[0] = {}) {
  return fakeServer({
    'GET /api/auth/me': () => json(ada),
    'GET /api/locations/l1': () => json(current()),
    'GET /api/locations/l1/director-responses?page=0&size=100': () => json(pageOf([], { size: 100 })),
    'GET /api/locations/l1/photos?page=0&size=30': () => json(pageOf([], { size: 30 })),
    'GET /api/locations/l1/availability?page=0&size=100': () => json(pageOf([], { size: 100 })),
    'GET /api/scenes/s1': () => json(scene()),
    'GET /api/projects/p1': () => json(project()),
    'GET /api/locations/l1/outreach-drafts?page=0&size=24': () => json(pageOf([])),
    'GET /api/locations/l1/agreements?page=0&size=50': () => json(pageOf([], { size: 50 })),
    'GET /api/locations/l1/videos': () => json(locationVideos({ videos: [] })),
    ...extra,
  })
}

describe("a location's logistics", () => {
  it('are worked out on request, keeping the coordinates the server looked up', async () => {
    const report = logisticsReport()
    let current = location()
    const { requests } = serverFor(() => current, {
      'POST /api/locations/l1/logistics': () => {
        current = location({ logistics: report, latitude: 40.67447, longitude: -73.963316 })
        return json(report)
      },
      'GET /api/scenes/s1/locations?page=0&size=24': () => json(pageOf([current])),
    })
    renderApp('/locations/l1?tab=logistics')
    const user = await logIn()

    expect(await screen.findByText(/Not worked out yet/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Work out logistics' }))

    const light = await screen.findByRole('region', { name: 'Light' })
    expect(requests.filter((r) => r.method === 'POST').map((r) => r.path)).toEqual(['/api/locations/l1/logistics'])
    expect(screen.getByRole('button', { name: 'Refresh' })).toBeInTheDocument()
    expect(screen.getByText(/times are local to the venue \(America\/New_York\)/)).toBeInTheDocument()
    expect(screen.getByRole('list', { name: 'About this report' })).toHaveTextContent('The coordinates were looked up')
    // The header's position tile, on every tab, picks up the coordinates the server looked up.
    expect(await screen.findByText('On the map')).toBeInTheDocument()

    // The venue's own clock, including the night window running to midnight.
    const [header, row] = within(light).getAllByRole('row')
    expect(within(header).getAllByRole('columnheader').map((c) => c.textContent)).toEqual([
      'Day', 'Sunrise', 'Sunset', 'Daylight', 'Golden hour', 'Blue hour', 'Night (scene)',
    ])
    expect([...row.children].map((c) => c.textContent)).toEqual([
      formatDate('2026-09-28'),
      '06:49',
      '18:43',
      '11 h 53 min',
      '06:33–07:26, 18:07–19:00',
      '06:22–06:33, 19:00–19:10',
      '00:00–06:22, 19:10–24:00',
    ])
    expect(light).toHaveTextContent('The scene is set at “Night”, read as night.')

    const weather = screen.getByRole('region', { name: 'Weather' })
    expect(weather).toHaveTextContent('Rain')
    expect(weather).toHaveTextContent('Forecast')
    expect(weather).toHaveTextContent('14–16 °C · 7 mm rain (89% chance) · Wind 27 km/h, gusts 54 km/h · 100% cloud')
    expect(weather).toHaveTextContent('Rain likely: plan cover for cast, crew and equipment')

    const surroundings = screen.getByRole('region', { name: 'Surroundings' })
    expect(surroundings).toHaveTextContent('Noise risk High')
    expect(within(surroundings).getByRole('list', { name: 'Noise sources' })).toHaveTextContent(
      'Major road: Atlantic Avenue · 120 m High' + 'Traffic noise all day: record sound early or late',
    )
    const services = within(surroundings).getByLabelText('Nearby services')
    expect(services).toHaveTextContent('HospitalInterfaith Medical Center · 1.9 km')
    expect(services).toHaveTextContent('ParkingUnnamed · 240 m')

    const unitBase = screen.getByRole('region', { name: 'Unit base' })
    expect(unitBase).toHaveTextContent('within 1 km')
    const sites = within(unitBase).getAllByRole('listitem')
    expect(sites[0]).toHaveTextContent('Pier 5 LotOpen car park · 120 spaces · 640 m')
    expect(sites[1]).toHaveTextContent('Roadside bays (lay-by)210 m')
    expect(within(sites[0]).getByRole('link', { name: /Map of Pier 5 Lot/ })).toHaveAttribute(
      'href',
      'https://www.openstreetmap.org/?mlat=40.6931&mlon=-73.9995#map=18/40.6931/-73.9995',
    )

    expect(screen.getByText('Weather data by Open-Meteo.com (CC BY 4.0)')).toBeInTheDocument()
  })

  it('are shown from the cache without being worked out again', async () => {
    const { requests } = serverFor(() => location({ logistics: logisticsReport() }))
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    expect(await screen.findByRole('region', { name: 'Light' })).toBeInTheDocument()
    expect(screen.getByText(/^Worked out /)).toBeInTheDocument()
    expect(requests.some((r) => r.method === 'POST')).toBe(false)
  })

  it('explain sections the providers could not fill, and the caveats of the dates used', async () => {
    const report = logisticsReport({
      shootWindow: { start: '2026-09-26', end: '2026-10-02', assumed: true, truncated: false },
      solar: { ...logisticsReport().solar, timeOfDay: 'interior, any time', sceneLight: null },
      weather: {
        status: 'PARTIAL',
        message: 'Some shoot days could not be looked up',
        days: [{ ...logisticsReport().weather.days[0], basis: 'PAST_YEAR', referenceDate: '2025-09-28', warnings: [] }],
      },
      environment: { ...logisticsReport().environment, status: 'UNAVAILABLE', message: 'The map service could not be reached; try again later', noiseRisk: null, noiseSources: [], nearbyServices: [] },
    })
    serverFor(() => location({ logistics: report }))
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    expect(await screen.findByRole('list', { name: 'About this report' })).toHaveTextContent('The scene has no shoot dates yet')
    const light = screen.getByRole('region', { name: 'Light' })
    expect(light).toHaveTextContent('which names no natural light')
    const [sunTable] = within(light).getAllByRole('table')
    expect(within(sunTable).getAllByRole('columnheader')).toHaveLength(6)
    const weather = screen.getByRole('region', { name: 'Weather' })
    expect(weather).toHaveTextContent('Some shoot days could not be looked up')
    expect(weather).toHaveTextContent(`Too far ahead to forecast: as recorded on ${formatDate('2025-09-28')}`)
    const surroundings = screen.getByRole('region', { name: 'Surroundings' })
    expect(surroundings).toHaveTextContent('The map service could not be reached; try again later')
    expect(surroundings).not.toHaveTextContent('No known noise sources')
  })

  it('say when there is nowhere for the trucks', async () => {
    const empty = logisticsReport({
      unitBase: { status: 'OK', message: 'Nothing on the map within 1000 m: ask the location about parking', radiusMeters: 1000, sites: [] },
    })
    serverFor(() => location({ logistics: empty }))
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    const unitBase = await screen.findByRole('region', { name: 'Unit base' })
    expect(unitBase).toHaveTextContent('Nothing on the map within 1000 m: ask the location about parking')
    expect(within(unitBase).queryByRole('list')).not.toBeInTheDocument()
  })

  it('say whether the aerial unit can fly, hour by hour, at the height the shot is flown at', async () => {
    serverFor(() => location({ logistics: logisticsReport() }))
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    const aerial = await screen.findByRole('region', { name: 'Aerial unit' })
    expect(aerial).toHaveTextContent('DJI Inspire 3, flown at 100 m')
    expect(aerial).toHaveTextContent('50 km/h (14 m/s) in flight')
    expect(aerial).toHaveTextContent('43 km/h (12 m/s) to take off and land')

    // The day is judged by its worst hour, and still lists the window it has.
    const day = within(aerial).getByLabelText(formatDate('2026-09-28'))
    expect(day).toHaveTextContent('Grounded')
    expect(within(aerial).getByRole('list', { name: `Flying windows on ${formatDate('2026-09-28')}` })).toHaveTextContent(
      '06:00–07:00 · Flyable',
    )

    // Both heights side by side: the 10 m wind a weather app shows, and the wind the aircraft is actually in.
    const rows = within(aerial).getAllByRole('row')
    expect(within(rows[0]).getAllByRole('columnheader').map((c) => c.textContent)).toEqual([
      'Hour', 'At 10 m', 'At 100 m', 'Gusts at 100 m', 'Verdict',
    ])
    expect([...rows[3].children].map((c) => c.textContent)).toEqual(['08:00', '40 km/h', '65 km/h', '98 km/h', 'Grounded'])
    // An hour the forecast said nothing about is not given a verdict.
    expect([...rows[4].children].map((c) => c.textContent)).toEqual(['09:00', '—', '—', '—', 'Not forecast'])

    expect(within(aerial).getByRole('list', { name: 'What these figures are and are not' })).toHaveTextContent(
      'NATS UAS restriction zone service',
    )
  })

  it('flag a shot flown above the Open Category ceiling as needing an authorisation', async () => {
    const high = logisticsReport()
    serverFor(() => location({ logistics: { ...high, aerial: { ...high.aerial!, heightMeters: 150, aboveOpenCategoryCeiling: true } } }))
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    expect(await screen.findByRole('region', { name: 'Aerial unit' })).toHaveTextContent(
      '150 m is above the Open Category’s 120 m (400 ft) ceiling',
    )
  })

  it('show no aerial panel at all for a production that flies no aerial unit', async () => {
    serverFor(() => location({ logistics: logisticsReport({ aerial: null }) }))
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    expect(await screen.findByRole('region', { name: 'Weather' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Aerial unit' })).not.toBeInTheDocument()
  })

  it('say when the wind forecast could not be reached, without dropping what the unit flies', async () => {
    const report = logisticsReport()
    serverFor(() =>
      location({
        logistics: {
          ...report,
          aerial: { ...report.aerial!, status: 'UNAVAILABLE', message: 'The wind forecast could not be reached; try again later.', days: [] },
        },
      }),
    )
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    const aerial = await screen.findByRole('region', { name: 'Aerial unit' })
    expect(aerial).toHaveTextContent('The wind forecast could not be reached; try again later.')
    expect(aerial).toHaveTextContent('DJI Inspire 3')
    expect(within(aerial).queryByRole('table')).not.toBeInTheDocument()
  })

  it('ask for a refresh of a report made before unit bases were looked up', async () => {
    serverFor(() => location({ logistics: logisticsReport({ unitBase: undefined }) }))
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    expect(await screen.findByRole('region', { name: 'Unit base' })).toHaveTextContent('Refresh it to see sites nearby')
  })

  it('say when during each shoot day the sources nearby are expected, and what is left for dialogue', async () => {
    serverFor(() => location({ logistics: logisticsReport() }))
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    const panel = await screen.findByRole('region', { name: 'Quiet windows' })
    const days = within(panel).getByRole('list', { name: 'Quiet windows by day' })

    // A main road runs all day, so there is nothing clear to offer.
    expect(within(days).getByText(/No clear window/)).toBeInTheDocument()
    expect(within(days).getByText(/any hour/)).toBeInTheDocument()

    // The Sunday has a building site that is not working, so the whole assumed day is clear.
    expect(within(days).getByText(/08:00–18:00 \(10 h\)/)).toBeInTheDocument()
    expect(within(days).getByText(/Not expected today: Site hoarding/)).toBeInTheDocument()
    expect(within(days).getByText(/shooting 08:00–18:00 \(assumed\)/)).toBeInTheDocument()
  })

  it('say the quiet windows are assumptions rather than a measurement', async () => {
    serverFor(() => location({ logistics: logisticsReport() }))
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    const panel = await screen.findByRole('region', { name: 'Quiet windows' })
    expect(panel).toHaveTextContent('not a measurement here')
    expect(panel).toHaveTextContent('listen on the recce')
    // One of the fixture's days has no call and wrap time, so the panel explains what it assumed instead.
    expect(panel).toHaveTextContent('working day of 08:00 to 18:00')
  })

  it('ask for a refresh of a report made before quiet windows were worked out', async () => {
    serverFor(() => location({ logistics: logisticsReport({ quietHours: undefined }) }))
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    expect(await screen.findByRole('region', { name: 'Quiet windows' })).toHaveTextContent('Refresh it to see them')
  })

  it('explain the quiet windows cannot be worked out when the map is down', async () => {
    serverFor(() =>
      location({
        logistics: logisticsReport({
          quietHours: {
            status: 'UNAVAILABLE',
            message: 'The quiet windows need the places around the venue, which could not be looked up; try again later.',
            minQuietMinutes: 15,
            days: [],
          },
        }),
      }),
    )
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    expect(await screen.findByRole('region', { name: 'Quiet windows' })).toHaveTextContent('could not be looked up')
  })

  it('explain a venue that cannot be found on the map', async () => {
    serverFor(() => location(), {
      'POST /api/locations/l1/logistics': () =>
        problem(409, 'Conflict', 'The venue could not be found on the map; set its coordinates first'),
    })
    renderApp('/locations/l1?tab=logistics')
    const user = await logIn()

    await user.click(await screen.findByRole('button', { name: 'Work out logistics' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The venue could not be found on the map; set its coordinates first')
  })

  it('ask for a refresh when the saved report is in an unknown format', async () => {
    serverFor(() => location({ logistics: logisticsReport({ version: 2 }) }))
    renderApp('/locations/l1?tab=logistics')
    await logIn()

    expect(await screen.findByText(/format this page does not know/)).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Light' })).toBeNull()
  })
})
