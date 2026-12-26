import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import type { Move, MoveCarbon, MoveClearance, Moves } from '../api/types'
import { fakeServer, json, problem } from '../test/fakeServer'
import { ada, logIn, pageOf, project, schedule } from '../test/fixtures'
import { renderApp } from '../test/renderApp'

function move(overrides: Partial<Move> = {}): Move {
  return {
    fromLocationId: 'l1',
    fromName: 'Tom’s Diner',
    fromSceneId: 's1',
    toLocationId: 'l2',
    toName: 'Sky Bar',
    toSceneId: 's2',
    status: 'OK',
    minutes: 21,
    kilometres: 7.8,
    tooLong: false,
    text: 'Tom’s Diner to Sky Bar: 21 min, 7.8 km by road',
    carbon: carbon(7.8),
    clearance: null,
    ...overrides,
  }
}

/** The published 2026 factors over this distance, for 4 cars and 2 vans. */
function carbon(kilometres: number): MoveCarbon {
  const kilograms = kilometres * (4 * 0.16591 + 2 * 0.25612)
  return {
    kilograms,
    kilometres,
    convoy: '4 cars and 2 vans',
    savingIfElectric: kilometres * 4 * (0.16591 - 0.02951),
    text: `${kilometres} km with 4 cars and 2 vans: ${Math.round(kilograms)} kg CO2e`,
  }
}

const moves: Moves = {
  days: [
    {
      date: '2026-10-12',
      moves: [
        move(),
        move({ fromLocationId: 'l2', fromName: 'Sky Bar', toLocationId: 'l3', toName: 'Brighton Pier', minutes: 95, kilometres: 88.4, tooLong: true,
          text: 'Sky Bar to Brighton Pier: 1 h 35 min, 88.4 km by road', carbon: carbon(88.4) }),
      ],
      carbon: carbon(96.2),
    },
    {
      date: '2026-10-13',
      moves: [move({ status: 'UNPLACED', minutes: null, kilometres: null, carbon: null, text: 'Tom’s Diner to Sky Bar: set both venues’ pins to work out the drive' })],
      carbon: null,
    },
  ],
  warnAfterMinutes: 60,
  attribution: 'Routing by OSRM, map data © OpenStreetMap contributors (ODbL)',
  carbon: carbon(96.2),
}

const base = {
  'GET /api/auth/me': () => json(ada),
  'GET /api/projects/p1': () => json(project()),
  'GET /api/projects/p1/scenes?page=0&size=24': () => json(pageOf([])),
  'GET /api/projects/p1/schedule': () => json(schedule),
  'GET /api/projects/p1/moves': () => json(moves),
  'GET /api/projects/p1/call-sheet-link': () => problem(404, 'Not found', 'Not shared'),
}

describe('company moves', () => {
  it('are listed under each shoot day, a long one flagged, and those of later days gathered at the end', async () => {
    fakeServer(base)
    renderApp('/projects/p1?tab=schedule')
    await logIn()

    const day = within(await screen.findByRole('region', { name: /Monday.*October.*2026/ }))
    expect(await day.findByText('Company moves')).toBeInTheDocument()
    expect(day.getByText('Tom’s Diner to Sky Bar: 21 min, 7.8 km by road')).toBeInTheDocument()
    expect(day.getByText(/Sky Bar to Brighton Pier/)).toHaveTextContent('Sky Bar to Brighton Pier: 1 h 35 min, 88.4 km by road (over 60 min)')
    const later = within(screen.getByRole('region', { name: 'Company moves on later shoot days' }))
    expect(later.getByText(/set both venues’ pins/)).toBeInTheDocument()
  })

  it('are on the call sheet with the routing credit', async () => {
    fakeServer(base)
    renderApp('/projects/p1/call-sheet')
    await logIn()

    const sheet = within(await screen.findByRole('article', { name: 'Call sheet' }))
    expect(await sheet.findByText('! Sky Bar to Brighton Pier: 1 h 35 min, 88.4 km by road (over 60 min)')).toBeInTheDocument()
    expect(sheet.getByText(/Drive times without traffic\. Routing by OSRM/)).toBeInTheDocument()
  })

  it('show on the shared call sheet as far as they are known', async () => {
    fakeServer({
      'GET /api/auth/me': () => problem(401, 'Unauthorized', 'Log in'),
      'GET /api/public/call-sheets/tok': () => json({ projectTitle: 'Night Shift', locationArea: null, preparedBy: 'Ada', schedule, moves }),
    })
    renderApp('/call-sheet/tok')

    expect(await screen.findByText('Tom’s Diner to Sky Bar: 21 min, 7.8 km by road')).toBeInTheDocument()
  })

  it('says what the day’s moves cost the air, and which convoy that assumes', async () => {
    fakeServer(base)
    renderApp('/projects/p1?tab=schedule')
    await logIn()

    const day = within(await screen.findByRole('region', { name: /Monday.*October.*2026/ }))

    // 96.2 km for 4 cars and 2 vans at the published factors is about 113 kg.
    expect(await day.findByText(/113 kg CO/)).toBeInTheDocument()
    expect(day.getByText(/assuming 4 cars and 2 vans/)).toBeInTheDocument()
    expect(day.getByText(/less with electric cars/)).toBeInTheDocument()
  })

  it('claims nothing for a day whose moves could not be worked out', async () => {
    fakeServer(base)
    renderApp('/projects/p1?tab=schedule')
    await logIn()

    const later = within(await screen.findByRole('region', { name: 'Company moves on later shoot days' }))
    expect(await later.findByText(/set both venues’ pins/)).toBeInTheDocument()
    expect(later.queryByText(/kg CO/)).not.toBeInTheDocument()
  })
})

/**
 * Whether the unit's vehicles fit the drive. The route comes from OSRM's car profile, so the one
 * thing the screen must never do is let a move with no check on it read as a clear road.
 */
describe('company moves: will the trucks fit', () => {
  function clearance(overrides: Partial<MoveClearance> = {}): MoveClearance {
    return {
      verdict: 'BLOCKED',
      found: 1,
      toCheck: 0,
      limits: [{
        sort: 'HEIGHT', verdict: 'BLOCKED', road: 'Bridge Road', limit: 3.8, raw: '3.8',
        physical: true, latitude: 51.5, longitude: -0.1,
        text: 'The 7.5t truck stands 4.00 m and the limit on Bridge Road is 3.80 m. It does not fit.',
      }],
      text: '1 limit on this route stops the 7.5t truck. The unit needs another way round.',
      ...overrides,
    }
  }

  /** The schedule with the first move carrying this clearance, and the day it is on. */
  async function dayWith(checked: MoveClearance | null) {
    const first = move({ clearance: checked })
    fakeServer({
      ...base,
      'GET /api/projects/p1/moves': () => json({
        ...moves,
        days: [{ ...moves.days[0], moves: [first, ...moves.days[0].moves.slice(1)] }, ...moves.days.slice(1)],
      }),
    })
    renderApp('/projects/p1?tab=schedule')
    await logIn()
    return within(await screen.findByRole('region', { name: /Monday.*October.*2026/ }))
  }

  it('says on the move itself when a bridge stops the truck, and shows the limit when asked', async () => {
    const user = userEvent.setup()
    const day = await dayWith(clearance())

    expect(await day.findByText(/needs another way round/)).toBeInTheDocument()

    await user.click(day.getByRole('button', { name: /needs another way round/ }))
    expect(day.getByText(/the limit on Bridge Road is 3\.80 m/)).toBeInTheDocument()
    expect(day.getByRole('link', { name: /see it on the map/i })).toHaveAttribute(
      'href', expect.stringContaining('mlat=51.5') as unknown as string)
  })

  it('shows nothing at all for a move it has not checked, rather than a tick', async () => {
    const day = await dayWith(null)

    expect(await day.findByText('Tom’s Diner to Sky Bar: 21 min, 7.8 km by road')).toBeInTheDocument()
    expect(day.queryByText(/Fits:|Won’t fit:|Not known:|Tight:/)).not.toBeInTheDocument()
  })

  it('calls an empty result not known, because nobody having surveyed a road is not a clear road', async () => {
    const day = await dayWith(clearance({
      verdict: 'UNKNOWN', found: 0, limits: [],
      text: 'No height, width or weight limit is recorded along this route. That is not the same'
        + ' as none being there: OpenStreetMap has only what somebody has surveyed, so a driver'
        + ' still has to read the signs.',
    }))

    expect(await day.findByText(/still has to read the signs/)).toBeInTheDocument()
    expect(day.getByText(/Not known:/)).toBeInTheDocument()
    expect(day.queryByText(/Show the/)).not.toBeInTheDocument()
  })
})
