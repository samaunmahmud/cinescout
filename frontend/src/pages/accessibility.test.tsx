import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { Budget } from '../api/types'
import { axeFindings } from '../test/axe'
import { fakeServer, json, problem } from '../test/fakeServer'
import { ada, location, locationVideos, logIn, logisticsReport, pageOf, project, scene, schedule } from '../test/fixtures'
import { renderApp } from '../test/renderApp'

/*
 * One automated WCAG 2.1 AA pass over the pages a user actually lands on, and over the loading, empty and
 * error states that are easy to get wrong because nobody looks at them twice.
 *
 * axe checks the part of WCAG a machine can check — roughly a third of the criteria. A clean run here is a
 * floor, not a certificate: it says no known automated failure, not that the app is usable with a screen
 * reader. Keyboard order, focus handling and whether the words make sense still need a person.
 */

const me = { 'GET /api/auth/me': () => json(ada) }

const diner = location({ status: 'SHORTLISTED', notes: 'Owner is keen.', quote: '$400 a night', logistics: logisticsReport() })
const bistro = location({ id: 'l2', name: 'Corner Bistro', fitScore: 61, status: 'CONTACTED' })

const budget: Budget = {
  currency: 'GBP',
  total: 5000,
  totals: { planned: 1600, committed: 1600, paid: 0, remaining: 3400 },
  byCategory: [{ category: 'VENUE', amount: 1600 }],
  items: [],
  unbudgetedVenues: [],
}

const sceneRoutes = {
  ...me,
  'GET /api/projects/p1': () => json(project()),
  'GET /api/scenes/s1': () => json(scene()),
  'GET /api/scenes/s1/covers?page=0&size=50': () => json(pageOf([], { size: 50 })),
  'GET /api/scenes/s1/shots': () => json([]),
  'GET /api/scenes/s1/locations?page=0&size=24': () => json(pageOf([diner, bistro])),
  'GET /api/scenes/s1/locations?page=0&size=100': () => json(pageOf([diner, bistro], { size: 100 })),
  'GET /api/scenes/s1/director-responses?page=0&size=100': () => json(pageOf([], { size: 100 })),
}

const venueRoutes = {
  ...me,
  'GET /api/locations/l1': () => json(diner),
  'GET /api/locations/l1/director-responses?page=0&size=100': () => json(pageOf([], { size: 100 })),
  'GET /api/locations/l1/photos?page=0&size=30': () => json(pageOf([], { size: 30 })),
  'GET /api/locations/l1/availability?page=0&size=100': () => json(pageOf([], { size: 100 })),
  'GET /api/scenes/s1': () => json(scene()),
  'GET /api/projects/p1': () => json(project()),
  'GET /api/locations/l1/videos': () => json(locationVideos({ videos: [] })),
}

const scheduleRoutes = {
  ...me,
  'GET /api/projects/p1': () => json(project()),
  'GET /api/projects/p1/scenes?page=0&size=24': () => json(pageOf([])),
  'GET /api/projects/p1/moves': () => json({ days: [], warnAfterMinutes: 60, attribution: '' }),
  'GET /api/projects/p1/schedule': () => json(schedule),
  'GET /api/projects/p1/call-sheet-link': () => problem(404, 'Not found', 'Not shared'),
}

/** Renders a page, waits for the thing that proves it has arrived, and reports what axe found. */
async function findingsFor(path: string, settled: () => Promise<unknown>, signedIn = true) {
  const { container } = renderApp(path)
  if (signedIn) await logIn()
  await settled()
  return axeFindings(container)
}

describe('WCAG 2.1 AA, as far as axe can check it', () => {
  it('signs in with no failures', async () => {
    fakeServer({})
    expect(await findingsFor('/login', () => screen.findByRole('heading', { level: 1 }), false)).toEqual([])
  })

  it('lists the projects with no failures', async () => {
    fakeServer({ ...me, 'GET /api/projects?status=ACTIVE&page=0&size=24': () => json(pageOf([project()])) })
    expect(await findingsFor('/projects', () => screen.findByText('Night Shift'))).toEqual([])
  })

  it('shows an empty project list with no failures', async () => {
    fakeServer({ ...me, 'GET /api/projects?status=ACTIVE&page=0&size=24': () => json(pageOf([])) })
    expect(await findingsFor('/projects', () => screen.findByRole('heading', { level: 1 }))).toEqual([])
  })

  it('reports a failed project list with no failures of its own', async () => {
    fakeServer({ ...me, 'GET /api/projects?status=ACTIVE&page=0&size=24': () => problem(500, 'Server Error', 'Something broke') })
    expect(await findingsFor('/projects', () => screen.findByRole('heading', { level: 1 }))).toEqual([])
  })

  it('shows a scene and its venues with no failures', async () => {
    fakeServer(sceneRoutes)
    expect(await findingsFor('/scenes/s1', () => screen.findByText('Corner Bistro'))).toEqual([])
  })

  it('compares venues with no failures', async () => {
    fakeServer(sceneRoutes)
    expect(await findingsFor('/scenes/s1/compare', () => screen.findByText('Corner Bistro'))).toEqual([])
  })

  it('shows a venue with no failures', async () => {
    fakeServer(venueRoutes)
    expect(await findingsFor('/locations/l1', () => screen.findByRole('heading', { level: 1 }))).toEqual([])
  })

  it('shows the schedule with no failures', async () => {
    fakeServer(scheduleRoutes)
    expect(await findingsFor('/projects/p1?tab=schedule', () => screen.findByRole('heading', { level: 1 }))).toEqual([])
  })

  it('prints a call sheet with no failures', async () => {
    fakeServer(scheduleRoutes)
    expect(await findingsFor('/projects/p1/call-sheet', () => screen.findByRole('article', { name: 'Call sheet' }))).toEqual([])
  })

  it('shows the budget with no failures', async () => {
    fakeServer({
      ...me,
      'GET /api/projects/p1': () => json(project()),
      'GET /api/projects/p1/scenes?page=0&size=24': () => json(pageOf([])),
      'GET /api/projects/p1/budget': () => json(budget),
    })
    expect(await findingsFor('/projects/p1?tab=budget', () => screen.findByRole('heading', { level: 1 }))).toEqual([])
  })

  it('says a page is missing with no failures', async () => {
    fakeServer(me)
    expect(await findingsFor('/nope', () => screen.findByRole('heading', { level: 1 }))).toEqual([])
  })
})
