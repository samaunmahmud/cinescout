// Formatting for the logistics report. Its local times carry the venue's own UTC offset
// ("2026-09-28T06:49:00-04:00"), and a crew needs the venue's clock, not the viewer's: so the clock time is
// read straight from the string and never converted to the browser's zone.

import type { LocalWindow, TimeWindow } from '../api/types'

/**
 * "06:49" for a time on `day` (yyyy-mm-dd); "24:00" for the midnight that ends it, and "+1d" on any other time
 * that falls on the next day (a night window running past midnight).
 */
export function localTime(iso: string, day: string): string {
  const date = iso.slice(0, 10)
  const time = iso.slice(11, 16)
  if (date === day) return time
  return date > day && time === '00:00' ? '24:00' : `${time} ${date > day ? '+1d' : '-1d'}`
}

/** "18:07–19:00" */
export function timeWindow(window: TimeWindow, day: string): string {
  return `${localTime(window.start, day)}–${localTime(window.end, day)}`
}

/**
 * "08:00" for a wall-clock time on a shoot day ("08:00", "08:00:00" or "08:15:30" from the server).
 * The last instant of the day, which a local time cannot hold as midnight, reads as "24:00".
 */
export function wallTime(time: string): string {
  return time.startsWith('23:59:59') ? '24:00' : time.slice(0, 5)
}

/** "08:00–13:00" for a stretch of one shoot day. */
export function wallWindow(window: LocalWindow): string {
  return `${wallTime(window.start)}–${wallTime(window.end)}`
}

/** "2 h 30 min", "45 min" or "none". */
export function formatSpan(minutes: number): string {
  if (minutes <= 0) return 'none'
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  if (h === 0) return `${m} min`
  return m === 0 ? `${h} h` : `${h} h ${m} min`
}

/** The minutes between two wall-clock times on the same day; the end of the day counts as midnight. */
export function wallMinutes(window: LocalWindow): number {
  return Math.round(toMinutes(window.end) - toMinutes(window.start))
}

function toMinutes(time: string): number {
  if (time.startsWith('23:59:59')) return 1440
  const [h, m] = time.split(':')
  return Number(h) * 60 + Number(m)
}

/** "11 h 53 min", "24 h" or "0 min". */
export function formatDaylight(minutes: number): string {
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  if (h === 0) return `${m} min`
  return m === 0 ? `${h} h` : `${h} h ${m} min`
}

/** "240 m" or "1.9 km". */
export function formatDistance(meters: number): string {
  return meters < 1000 ? `${Math.round(meters)} m` : `${(meters / 1000).toFixed(1).replace(/\.0$/, '')} km`
}

/** "14–16 °C", "16 °C" or null, rounded to whole degrees. */
export function temperatureRange(min: number | null, max: number | null): string | null {
  if (min == null && max == null) return null
  if (min == null || max == null) return `${Math.round((min ?? max)!)} °C`
  const [lo, hi] = [Math.round(min), Math.round(max)]
  return lo === hi ? `${lo} °C` : `${lo}–${hi} °C`
}

/** "09:00" from a local time of day ("09:00:00"), which the aerial hours and windows carry. */
export function clockTime(time: string): string {
  return time.slice(0, 5)
}

/** "09:00–11:00", a window's first hour to its last. A single hour reads as just "09:00". */
export function hourWindow(from: string, to: string): string {
  return from === to ? clockTime(from) : `${clockTime(from)}\u2013${clockTime(to)}`
}

/** "50 km/h (14 m/s)": the manufacturer publishes m/s, the forecast comes in km/h, so both are shown. */
export function windLimit(kmh: number): string {
  return `${Math.round(kmh)} km/h (${(kmh / 3.6).toFixed(1).replace(/\.0$/, '')} m/s)`
}
