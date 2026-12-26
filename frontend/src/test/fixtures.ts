import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type {
  Location,
  LocationVideos,
  LogisticsReport,
  OutreachDraft,
  Page,
  Project,
  ProjectLocation,
  ProjectProgress,
  Scene,
  Schedule,
  ScheduledScene,
  User,
} from '../api/types'

export const ada: User = { id: 'u1', email: 'ada@example.com', displayName: 'Ada', role: 'USER', createdAt: '2026-09-01T10:00:00Z' }
export const PASSWORD = 'a-long-password'

export function project(overrides: Partial<Project> = {}): Project {
  return {
    id: 'p1',
    title: 'Night Shift',
    description: 'A thriller set in a hospital.',
    locationArea: 'Brooklyn, New York',
    status: 'ACTIVE',
    sceneCount: 12,
    confirmedSceneCount: 3,
    posterImageUrl: null,
    role: 'OWNER',
    followUpCount: 0,
    createdAt: '2026-09-01T10:00:00Z',
    updatedAt: '2026-09-01T10:00:00Z',
    ...overrides,
  }
}

export function scene(overrides: Partial<Scene> = {}): Scene {
  return {
    id: 's1',
    projectId: 'p1',
    sceneNumber: 12,
    title: 'INT. DINER - NIGHT',
    sourceText: 'A near-empty diner. Rain on the windows. Two detectives talk in low voices.',
    shootDateStart: null,
    shootDateEnd: null,
    callTime: null,
    wrapTime: null,
    parseStatus: 'PENDING',
    requirements: null,
    characters: [],
    parsedAt: null,
    createdAt: '2026-09-01T10:00:00Z',
    updatedAt: '2026-09-01T10:00:00Z',
    ...overrides,
  }
}

export function location(overrides: Partial<Location> = {}): Location {
  return {
    id: 'l1',
    sceneId: 's1',
    name: 'Tom’s Diner',
    address: '782 Washington Ave, Brooklyn, NY',
    latitude: null,
    longitude: null,
    sourceUrl: 'https://www.toms-diner.example/',
    sourceProvider: 'parallel',
    sourceExcerpt: 'A classic Brooklyn diner since 1936.',
    fitReason: 'Neon sign and red booths match the mood.',
    fitScore: 82,
    bookingFriction: 'COMMERCIAL',
    frictionNote: 'Needs the owner’s permission; closed Mondays.',
    footprintWarnings: ['Narrow street: no room for a generator truck', 'Subway noise every 10 minutes'],
    logistics: null,
    logisticsFetchedAt: null,
    status: 'SUGGESTED',
    notes: null,
    rejectionReason: null,
    coverPhotoId: null,
    recce: {},
    contactName: null,
    contactEmail: null,
    contactPhone: null,
    quote: null,
    // Looked up already, so a page showing it does not look it up again unless a test asks for that.
    imageUrl: null,
    imageCheckedAt: '2026-09-01T10:00:00Z',
    createdAt: '2026-09-01T10:00:00Z',
    updatedAt: '2026-09-01T10:00:00Z',
    ...overrides,
  }
}

/** A row of the project-wide list: the diner, for scene 12. */
export function projectLocation(overrides: Partial<ProjectLocation> = {}): ProjectLocation {
  return {
    id: 'l1',
    sceneId: 's1',
    sceneNumber: 12,
    sceneTitle: 'INT. DINER - NIGHT',
    name: 'Tom’s Diner',
    address: '782 Washington Ave, Brooklyn, NY',
    latitude: null,
    longitude: null,
    sourceUrl: 'https://www.toms-diner.example/',
    fitScore: 82,
    fitReason: 'Neon sign and red booths match the mood.',
    bookingFriction: 'COMMERCIAL',
    status: 'SUGGESTED',
    notes: null,
    imageUrl: null,
    createdAt: '2026-09-01T10:00:00Z',
    updatedAt: '2026-09-01T10:00:00Z',
    ...overrides,
  }
}

export function projectProgress(overrides: Partial<ProjectProgress> = {}): ProjectProgress {
  return {
    scenes: 12,
    scenesWithLocations: 7,
    scenesConfirmed: 3,
    locations: 3,
    locationsByStatus: { SUGGESTED: 2, SHORTLISTED: 1, REJECTED: 0, CONTACTED: 0, CONFIRMED: 0 },
    ...overrides,
  }
}

/**
 * Based on a real report for a Brooklyn venue (2026-09-25). The live map service was down then, so the
 * surroundings are made up in the shape the server sends.
 */
export function logisticsReport(overrides: Partial<LogisticsReport> = {}): LogisticsReport {
  return {
    version: 1,
    generatedAt: '2026-09-25T22:30:19.412560Z',
    position: { latitude: 40.67447, longitude: -73.963316, geocoded: true },
    timeZone: 'America/New_York',
    shootWindow: { start: '2026-09-28', end: '2026-09-29', assumed: false, truncated: false },
    solar: {
      timeOfDay: 'Night',
      sceneLight: 'NIGHT',
      days: [
        {
          date: '2026-09-28',
          sunrise: '2026-09-28T06:49:00-04:00',
          sunset: '2026-09-28T18:43:00-04:00',
          solarNoon: '2026-09-28T12:46:00-04:00',
          daylightMinutes: 713,
          goldenHours: [
            { start: '2026-09-28T06:33:00-04:00', end: '2026-09-28T07:26:00-04:00' },
            { start: '2026-09-28T18:07:00-04:00', end: '2026-09-28T19:00:00-04:00' },
          ],
          blueHours: [
            { start: '2026-09-28T06:22:00-04:00', end: '2026-09-28T06:33:00-04:00' },
            { start: '2026-09-28T19:00:00-04:00', end: '2026-09-28T19:10:00-04:00' },
          ],
          sceneWindows: [
            { start: '2026-09-28T00:00:00-04:00', end: '2026-09-28T06:22:00-04:00' },
            { start: '2026-09-28T19:10:00-04:00', end: '2026-09-29T00:00:00-04:00' },
          ],
        },
      ],
      moonDays: [
        {
          date: '2026-09-28',
          moonrise: '2026-09-28T19:26:00-04:00',
          moonset: '2026-09-28T09:01:00-04:00',
          illuminationPercent: 92,
          phase: 'Waning gibbous',
          moonlitDarkness: [
            { start: '2026-09-28T00:00:00-04:00', end: '2026-09-28T06:22:00-04:00' },
            { start: '2026-09-28T19:26:00-04:00', end: '2026-09-29T00:00:00-04:00' },
          ],
          moonPath: [
            { at: '2026-09-28T22:00:00-04:00', azimuth: 89.2, altitude: 27.7, compass: 'E', text: 'Moon from E (89°), 28° high at 22:00' },
          ],
          summary: 'Waning gibbous, 92% lit: moonlight after dark 00:00 to 06:22 and 19:26 to 00:00.',
        },
      ],
    },
    shadow: {
      status: 'OK',
      message: null,
      radiusMeters: 200,
      buildingsUsed: 12,
      days: [
        {
          date: '2026-09-28',
          sunOnTheSpot: [{ start: '2026-09-28T11:05:00-04:00', end: '2026-09-28T15:40:00-04:00' }],
          inShade: [
            { start: '2026-09-28T06:33:00-04:00', end: '2026-09-28T11:05:00-04:00' },
            { start: '2026-09-28T15:40:00-04:00', end: '2026-09-28T18:07:00-04:00' },
          ],
          sunMinutes: 275,
          shadeMinutes: 419,
          atMoments: [
            {
              at: '2026-09-28T07:00:00-04:00',
              sunUp: true,
              inShade: true,
              blockedBy: '75 Ninth Avenue',
              text: 'In the shadow of 75 Ninth Avenue at 07:00 (28.0 m, 34 m away)',
            },
            { at: '2026-09-28T13:00:00-04:00', sunUp: true, inShade: false, blockedBy: null, text: 'Sun on the spot at 13:00, from S' },
          ],
          blockers: [
            { name: '75 Ninth Avenue', heightMeters: 28, heightEstimated: false, distanceMeters: 34, minutes: 272 },
            { name: 'an unnamed building', heightMeters: 12, heightEstimated: true, distanceMeters: 61, minutes: 147 },
          ],
          summary: '4h 35m of sun on the spot and 6h 59m in the shade of a building, mostly 75 Ninth Avenue.',
        },
      ],
    },
    weather: {
      status: 'OK',
      message: null,
      days: [
        {
          date: '2026-09-28',
          basis: 'FORECAST',
          referenceDate: '2026-09-28',
          summary: 'Rain',
          temperatureMaxC: 16.4,
          temperatureMinC: 14.3,
          precipitationMm: 7.0,
          precipitationProbabilityPercent: 89,
          windSpeedMaxKmh: 27.4,
          windGustsMaxKmh: 53.6,
          cloudCoverPercent: 100,
          warnings: ['Rain likely: plan cover for cast, crew and equipment'],
        },
      ],
    },
    environment: {
      status: 'OK',
      message: null,
      acousticSensitivity: 'HIGH',
      noiseRisk: 'HIGH',
      noiseSources: [
        { kind: 'MAJOR_ROAD', name: 'Atlantic Avenue', distanceMeters: 120, level: 'HIGH', advice: 'Traffic noise all day: record sound early or late' },
      ],
      nearbyServices: [
        { kind: 'HOSPITAL', name: 'Interfaith Medical Center', distanceMeters: 1900, latitude: 40.6786, longitude: -73.9446 },
        { kind: 'PARKING', name: null, distanceMeters: 240, latitude: null, longitude: null },
      ],
    },
    quietHours: {
      status: 'OK',
      message: null,
      minQuietMinutes: 15,
      days: [
        {
          date: '2026-09-28',
          dayShape: 'WEEKDAY',
          shootWindow: { start: '07:00', end: '19:00' },
          shootWindowAssumed: false,
          sources: [
            {
              kind: 'MAJOR_ROAD',
              name: 'Atlantic Avenue',
              distanceMeters: 120,
              windows: [{ start: '07:00', end: '19:00' }],
              allDay: true,
              assumed: true,
              basis: 'No daily rhythm assumed: it could be heard at any hour.',
            },
          ],
          quiet: [],
          coveredMinutes: 720,
        },
        {
          date: '2026-09-29',
          dayShape: 'SUNDAY',
          shootWindow: { start: '08:00', end: '18:00' },
          shootWindowAssumed: true,
          sources: [
            {
              kind: 'CONSTRUCTION',
              name: 'Site hoarding',
              distanceMeters: 90,
              windows: [],
              allDay: false,
              assumed: true,
              basis: 'No noisy building work is permitted on a Sunday under the hours councils publish.',
            },
          ],
          quiet: [{ start: '08:00', end: '18:00' }],
          coveredMinutes: 0,
        },
      ],
    },
    unitBase: {
      status: 'OK',
      message: null,
      radiusMeters: 1000,
      sites: [
        { name: 'Pier 5 Lot', kind: 'Open car park', capacity: 120, areaSquareMeters: 3820, distanceMeters: 640, latitude: 40.6931, longitude: -73.9995 },
        { name: null, kind: 'Roadside bays (lay-by)', capacity: null, areaSquareMeters: null, distanceMeters: 210, latitude: 40.6751, longitude: -73.9633 },
      ],
    },
    aerial: {
      status: 'OK',
      message: null,
      aircraft: 'DJI Inspire 3',
      inFlightLimitKmh: 50.4,
      takeoffLimitKmh: 43.2,
      heightMeters: 100,
      aboveOpenCategoryCeiling: false,
      days: [
        {
          date: '2026-09-28',
          verdict: 'GROUNDED',
          summary: '1 window comfortably inside the limit.',
          hours: [
            { time: '06:00:00', speed10mKmh: 11.2, speedAtHeightKmh: 20.3, gustAtHeightKmh: 30.5, verdict: 'FLYABLE', reason: 'Wind at 100 m is 20 km/h, against a 50 km/h limit.' },
            { time: '07:00:00', speed10mKmh: 12.6, speedAtHeightKmh: 22.1, gustAtHeightKmh: 33.2, verdict: 'FLYABLE', reason: 'Wind at 100 m is 22 km/h, against a 50 km/h limit.' },
            { time: '08:00:00', speed10mKmh: 40.0, speedAtHeightKmh: 65.3, gustAtHeightKmh: 98.0, verdict: 'GROUNDED', reason: "Gusts at 100 m reach 98 km/h, the aircraft's in-flight limit of 50 km/h." },
            { time: '09:00:00', speed10mKmh: null, speedAtHeightKmh: null, gustAtHeightKmh: null, verdict: null, reason: 'The forecast reported no wind at any height for this hour.' },
          ],
          windows: [{ from: '06:00:00', to: '07:00:00', verdict: 'FLYABLE' }],
        },
      ],
      caveats: [
        'Wind above 10 m is interpolated between the forecast’s own 10, 80, 120 and 180 m levels, on a logarithm of height. It is a forecast, not a measurement: check the wind on site.',
        'This says nothing about whether you may fly here. Airspace restrictions are not held in CineScout: check the venue against the NATS UAS restriction zone service, and allow 21 days for a restricted-airspace request.',
      ],
    },
    notes: ["The coordinates were looked up from the venue's address; check the pin on a map and correct it if it is wrong."],
    attribution: ['Geocoding by Nominatim, map data © OpenStreetMap contributors (ODbL)', 'Weather data by Open-Meteo.com (CC BY 4.0)'],
    ...overrides,
  }
}

export function draft(overrides: Partial<OutreachDraft> = {}): OutreachDraft {
  return {
    id: 'd1',
    locationId: 'l1',
    recipientName: 'Tom Miller',
    recipientEmail: 'tom@toms-diner.example',
    subject: 'Filming request: Night Shift at Tom’s Diner',
    body: 'Dear Tom,\n\nWe are making a thriller called Night Shift and would love to film one night scene in your diner.\n\nBest,\nAda',
    tone: 'PROFESSIONAL',
    generatedBy: 'ibm/granite-3-8b-instruct',
    status: 'DRAFT',
    sentAt: null,
    replyTo: null,
    followUpFlaggedAt: null,
    followUpOfId: null,
    createdAt: '2026-09-20T10:00:00Z',
    updatedAt: '2026-09-20T10:00:00Z',
    ...overrides,
  }
}

/** One entry of a schedule: the diner scene on 12 October, confirmed at Tom’s Diner. */
export function scheduled(overrides: Partial<ScheduledScene> = {}): ScheduledScene {
  return {
    id: 's1',
    sceneNumber: 12,
    title: 'INT. DINER - NIGHT',
    shootDateStart: '2026-10-12',
    shootDateEnd: '2026-10-12',
    callTime: null,
    wrapTime: null,
    settingType: 'Late-night diner',
    timeOfDay: 'Night',
    characters: ['MARA', 'DET. JONES'],
    pageEighths: 3,
    venues: [{ id: 'l1', name: 'Tom’s Diner', address: '782 Washington Ave, Brooklyn, NY', latitude: null, longitude: null, contactName: 'Tom Miller', contactPhone: '+1 718 555 0100', day: { sunrise: '07:04', sunset: '18:20', weather: 'Clear sky', temperatureMinC: 12.4, temperatureMaxC: 23.1, warnings: ['Strong wind: secure lights and flags'], sun: [] }, booking: null }],
    candidates: 3,
    covers: [],
    ...overrides,
  }
}

/** Two shoot days and one scene still to be dated. */
export const schedule: Schedule = {
  days: [
    {
      date: '2026-10-12',
      scenes: [scheduled(), scheduled({ id: 's2', sceneNumber: 13, title: 'EXT. ROOFTOP - DAWN', shootDateEnd: '2026-10-14', settingType: null, timeOfDay: null, venues: [], candidates: 2 })],
    },
    { date: '2026-10-20', scenes: [scheduled({ id: 's3', sceneNumber: null, title: 'Montage', shootDateStart: '2026-10-20', shootDateEnd: null, venues: [], candidates: 0 })] },
  ],
  unscheduled: [scheduled({ id: 's4', sceneNumber: 40, title: 'INT. CAR - DAY', shootDateStart: null, shootDateEnd: null, venues: [], candidates: 1 })],
  conflicts: [],
}

/** Fills in and submits the login form that a logged-out visit lands on. */
export function locationVideos(overrides: Partial<LocationVideos> = {}): LocationVideos {
  return {
    query: 'Tom’s Diner 782 Washington Ave, Brooklyn, NY',
    fetchedAt: '2026-09-20T10:00:00Z',
    videos: [
      { id: 'dQw4w9WgXcQ', title: 'Inside Tom’s Diner, Brooklyn', channel: 'NYC Eats', publishedAt: '2023-04-01T12:00:00Z' },
      { id: 'abcDEF12_-3', title: 'Prospect Heights walk', channel: 'Walks', publishedAt: null },
    ],
    ...overrides,
  }
}

export async function logIn(user = userEvent.setup()) {
  await user.type(await screen.findByLabelText('Email'), ada.email)
  await user.type(screen.getByLabelText('Password'), PASSWORD)
  await user.click(screen.getByRole('button', { name: 'Log in' }))
  return user
}

/** A list as the API pages it: by default everything on one page, as the app asks for it. */
export function pageOf<T>(items: T[], overrides: Partial<Page<T>> = {}): Page<T> {
  return { items, page: 0, size: 24, totalItems: items.length, totalPages: items.length === 0 ? 0 : 1, ...overrides }
}
