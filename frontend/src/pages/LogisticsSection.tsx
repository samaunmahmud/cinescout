import { useMutation, useQueryClient } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { queryKeys } from '../api/queryKeys'
import type {
  Aerial,
  AerialDay,
  FlyingVerdict,
  DayShape,
  Location,
  LogisticsReport,
  MoonDay,
  NoiseDay,
  ShadowDay,
  NoiseLevel,
  PlaceKind,
  SceneLight,
  SectionStatus,
  QuietHours,
  SolarDay,
  UnitBase,
  UnitBaseSite,
  WeatherBasis,
  WeatherDay,
} from '../api/types'
import { useSession } from '../auth/context'
import { CloudSun, Ear, Plane, Sun, Sunset, Trees, Truck, type LucideIcon } from 'lucide-react'
import { EmptyState, Section } from '../components/surfaces'
import { Badge, Button, ErrorAlert, Spinner } from '../components/ui'
import { formatDate, formatShootWindow } from '../lib/format'
import {
  clockTime,
  formatDaylight,
  formatDistance,
  formatSpan,
  hourWindow,
  localTime,
  temperatureRange,
  timeWindow,
  wallMinutes,
  wallWindow,
  windLimit,
} from '../lib/logisticsFormat'
import { useCanEdit } from '../components/projectRole'

/** The report shape this page understands (LogisticsReport.VERSION on the server). */
const SUPPORTED_VERSION = 1

const sceneLightLabels: Record<SceneLight, string> = {
  DAWN: 'Dawn',
  DUSK: 'Dusk',
  GOLDEN_HOUR: 'Golden hour',
  BLUE_HOUR: 'Blue hour',
  NIGHT: 'Night',
  DAY: 'Daylight',
}

const placeLabels: Record<PlaceKind, string> = {
  HOSPITAL: 'Hospital',
  PHARMACY: 'Pharmacy',
  PARKING: 'Parking',
  FOOD: 'Food',
  TOILETS: 'Toilets',
  FUEL: 'Fuel',
  LODGING: 'Lodging',
  HARDWARE: 'Hardware store',
  GROCERY: 'Grocery',
  AIRPORT: 'Airport',
  HELIPORT: 'Heliport',
  STADIUM: 'Stadium',
  RAILWAY: 'Railway',
  EMERGENCY_STATION: 'Emergency station',
  CONSTRUCTION: 'Construction',
  MAJOR_ROAD: 'Major road',
  SCHOOL: 'School',
  NIGHTLIFE: 'Nightlife',
  PLACE_OF_WORSHIP: 'Place of worship',
  UNIT_BASE: 'Unit base',
}

const noiseTones: Record<NoiseLevel, 'green' | 'cue' | 'red'> = { LOW: 'green', MEDIUM: 'cue', HIGH: 'red' }
const noiseLabels: Record<NoiseLevel, string> = { LOW: 'Low', MEDIUM: 'Medium', HIGH: 'High' }

const generatedFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' })

/** A location's shoot logistics: the light, the weather and the surroundings on the scene's shoot days. */
export function LogisticsSection({ location }: { location: Location }) {
  const canEdit = useCanEdit()
  const { api } = useSession()
  const queryClient = useQueryClient()

  const refresh = useMutation({
    mutationFn: () => api.locations.refreshLogistics(location.id),
    onSuccess: (report) => {
      // Show the report at once; the refetch picks up the coordinates the server may have looked up and kept.
      queryClient.setQueryData<Location>(queryKeys.location(location.id), (current) => current && { ...current, logistics: report })
      queryClient.invalidateQueries({ queryKey: queryKeys.location(location.id) })
      queryClient.invalidateQueries({ queryKey: queryKeys.locationList(location.sceneId) })
    },
  })

  const report = location.logistics
  return (
    <Section
      titleId="logistics-heading"
      title="Logistics"
      eyebrow="The day of the shoot"
      icon={Sun}
      description={report && `Worked out ${generatedFormat.format(new Date(report.generatedAt))}`}
      actions={
        canEdit && <Button variant={report ? 'secondary' : 'primary'} busy={refresh.isPending} onClick={() => refresh.mutate()}>
          {report ? 'Refresh' : 'Work out logistics'}
        </Button>
      }
    >

      {refresh.isPending ? (
        <Spinner label="Checking the light, weather and surroundings. This can take up to half a minute." />
      ) : (
        <ErrorAlert error={refresh.error} />
      )}

      {!report ? (
        !refresh.isPending && (
          <EmptyState icon={Sunset}>
            Not worked out yet. CineScout checks golden and blue hours, the weather and nearby noise and services for the scene's shoot
            days.
          </EmptyState>
        )
      ) : report.version !== SUPPORTED_VERSION ? (
        <p className="text-sm text-muted">This report was saved in a format this page does not know. Refresh it to see it.</p>
      ) : (
        <Report report={report} />
      )}
    </Section>
  )
}

function Report({ report }: { report: LogisticsReport }) {
  const { shootWindow } = report
  return (
    <div className="space-y-6">
      <p className="text-sm text-graphite">
        {formatShootWindow(shootWindow.start, shootWindow.end)} · times are local to the venue ({report.timeZone})
      </p>
      {(report.notes.length > 0 || shootWindow.assumed || shootWindow.truncated) && (
        <ul aria-label="About this report" className="space-y-1 rounded-md border border-cue bg-cue-wash px-4 py-3 text-sm text-cue-ink">
          {shootWindow.assumed && <li>The scene has no shoot dates yet, so this covers the coming days.</li>}
          {shootWindow.truncated && <li>The shoot window is longer than one report covers; this shows its start.</li>}
          {report.notes.map((note) => (
            <li key={note}>{note}</li>
          ))}
        </ul>
      )}
      <Light solar={report.solar} />
      {report.shadow && <Shade shadow={report.shadow} />}
      <Weather weather={report.weather} />
      <Surroundings environment={report.environment} />
      <QuietWindows quietHours={report.quietHours} />
      <UnitBaseSites unitBase={report.unitBase} />
      <AerialUnit aerial={report.aerial} />
      {report.attribution.length > 0 && (
        <footer className="text-xs text-subtle">
          {report.attribution.map((credit) => (
            <p key={credit}>{credit}</p>
          ))}
        </footer>
      )}
    </div>
  )
}

const panelIcons: Record<string, LucideIcon> = {
  Light: Sunset,
  Weather: CloudSun,
  Surroundings: Trees,
  'Quiet windows': Ear,
  'Unit base': Truck,
  'Aerial unit': Plane,
}

function Panel({ title, children }: { title: string; children: ReactNode }) {
  const Icon = panelIcons[title]
  return (
    <section aria-label={title} className="space-y-4 board-card rounded-lg bg-paper p-5">
      <h3 className="flex items-center gap-2 font-display text-2xl leading-none text-ink">
        {Icon && (
          <span className="flex size-8 items-center justify-center rounded-full bg-cue-wash text-cue-ink ring-1 ring-cue">
            <Icon aria-hidden className="size-4" />
          </span>
        )}
        {title}
      </h3>
      {children}
    </section>
  )
}

/** Why a section has no (or not all) data, as the server put it. */
function SectionMessage({ status, message }: { status: SectionStatus; message: string | null }) {
  if (status === 'OK') return null
  const fallback = status === 'PARTIAL' ? 'Some days could not be looked up.' : 'Not available right now; refresh later.'
  return <p className="text-sm text-muted">{message ?? fallback}</p>
}

const windows = (list: SolarDay['goldenHours'], day: string) => (list.length === 0 ? '—' : list.map((w) => timeWindow(w, day)).join(', '))

const formatMinutes = (minutes: number) => (minutes === 0 ? 'None' : formatDaylight(minutes))

/**
 * Whether the sun actually reaches the venue, once the buildings around it are taken into account. A scout
 * stands in the street to find this out; here it comes from the map.
 */
function Shade({ shadow }: { shadow: NonNullable<LogisticsReport['shadow']> }) {
  if (shadow.status !== 'OK') {
    return (
      <Panel title="Sun on the spot">
        <p className="text-sm text-muted">{shadow.message ?? 'Not available right now; refresh later.'}</p>
      </Panel>
    )
  }
  return (
    <Panel title="Sun on the spot">
      <p className="text-sm text-muted">
        Whether the buildings around the venue stand between it and the sun, from {shadow.buildingsUsed}{' '}
        {shadow.buildingsUsed === 1 ? 'building' : 'buildings'} within {shadow.radiusMeters} m that say how tall they are.
      </p>
      <div className="overflow-x-auto">
        <table className="w-full text-left text-sm">
          <thead className="text-xs tracking-wide text-subtle uppercase">
            <tr>
              <th scope="col" className="py-2 pr-4 font-medium">Day</th>
              <th scope="col" className="py-2 pr-4 font-medium">Sun on the spot</th>
              <th scope="col" className="py-2 pr-4 font-medium">In shade</th>
              <th scope="col" className="py-2 font-medium">What blocks it</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line-soft">
            {shadow.days.map((day: ShadowDay) => (
              <tr key={day.date}>
                <th scope="row" className="py-2 pr-4 font-medium whitespace-nowrap">{formatDate(day.date)}</th>
                <td className="py-2 pr-4">
                  <span className="block whitespace-nowrap">{formatMinutes(day.sunMinutes)}</span>
                  <span className="block text-xs text-graphite">{windows(day.sunOnTheSpot, day.date)}</span>
                </td>
                <td className="py-2 pr-4">
                  <span className="block whitespace-nowrap">{formatMinutes(day.shadeMinutes)}</span>
                  <span className="block text-xs text-graphite">{windows(day.inShade, day.date)}</span>
                </td>
                <td className="py-2 text-xs text-graphite">
                  {day.blockers.length === 0
                    ? '—'
                    : day.blockers.slice(0, 3).map((blocker) => (
                        <span key={blocker.name} className="block">
                          {blocker.name}, {blocker.heightMeters} m{blocker.heightEstimated ? ' (from its floors)' : ''},{' '}
                          {blocker.distanceMeters} m away · {formatDaylight(blocker.minutes)}
                        </span>
                      ))}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {shadow.days[0]?.atMoments.length ? (
        <ul className="space-y-1 text-sm" aria-label="During the scene">
          {shadow.days[0].atMoments.map((moment) => (
            <li key={moment.at} className={moment.inShade ? 'text-cue-ink' : undefined}>{moment.text}</li>
          ))}
        </ul>
      ) : null}
      <p className="text-xs text-muted">
        Building outlines and heights from OpenStreetMap, where a height is often missing or estimated from the
        number of floors. The ground is taken as level, and trees and scaffolding are not on the map.
      </p>
    </Panel>
  )
}

/**
 * The moon on each shoot day. Only shown for a scene shot in the dark, where it is the light the crew has
 * when the sun has gone.
 */
function Moon({ days }: { days: MoonDay[] }) {
  return (
    <div className="mt-6 space-y-2">
      <h4 className="text-xs font-medium tracking-wide text-subtle uppercase">Moon</h4>
      <div className="overflow-x-auto">
        <table className="w-full text-left text-sm">
          <thead className="text-xs tracking-wide text-subtle uppercase">
            <tr>
              <th scope="col" className="py-2 pr-4 font-medium">Day</th>
              <th scope="col" className="py-2 pr-4 font-medium">Phase</th>
              <th scope="col" className="py-2 pr-4 font-medium">Moonrise</th>
              <th scope="col" className="py-2 pr-4 font-medium">Moonset</th>
              <th scope="col" className="py-2 font-medium">Moonlight after dark</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line-soft">
            {days.map((day) => (
              <tr key={day.date}>
                <th scope="row" className="py-2 pr-4 font-medium whitespace-nowrap">{formatDate(day.date)}</th>
                <td className="py-2 pr-4 whitespace-nowrap">{day.phase}, {day.illuminationPercent}% lit</td>
                <td className="py-2 pr-4">{day.moonrise ? localTime(day.moonrise, day.date) : 'None'}</td>
                <td className="py-2 pr-4">{day.moonset ? localTime(day.moonset, day.date) : 'None'}</td>
                <td className="py-2">{windows(day.moonlitDarkness, day.date)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="text-xs text-muted">The moon's times are worked out here from the date and the position, like the sun's.</p>
    </div>
  )
}

function Light({ solar }: { solar: LogisticsReport['solar'] }) {
  const sceneLight = solar.sceneLight && sceneLightLabels[solar.sceneLight]
  const withSun = solar.days.some((day) => (day.sunPath?.length ?? 0) > 0)
  return (
    <Panel title="Light">
      {solar.timeOfDay && (
        <p className="text-sm text-muted">
          The scene is set at “{solar.timeOfDay}”
          {sceneLight ? `, read as ${sceneLight.toLowerCase()}.` : ', which names no natural light.'}
        </p>
      )}
      <div className="overflow-x-auto">
        <table className="w-full text-left text-sm">
          <thead className="text-xs tracking-wide text-subtle uppercase">
            <tr>
              <th scope="col" className="py-2 pr-4 font-medium">Day</th>
              <th scope="col" className="py-2 pr-4 font-medium">Sunrise</th>
              <th scope="col" className="py-2 pr-4 font-medium">Sunset</th>
              <th scope="col" className="py-2 pr-4 font-medium">Daylight</th>
              <th scope="col" className="py-2 pr-4 font-medium">Golden hour</th>
              <th scope="col" className="py-2 pr-4 font-medium">Blue hour</th>
              {sceneLight && <th scope="col" className="py-2 pr-4 font-medium text-cue-ink">{sceneLight} (scene)</th>}
              {withSun && <th scope="col" className="py-2 font-medium">Sun during the scene</th>}
            </tr>
          </thead>
          <tbody className="divide-y divide-line-soft">
            {solar.days.map((day) => (
              <tr key={day.date}>
                <th scope="row" className="py-2 pr-4 font-medium whitespace-nowrap">{formatDate(day.date)}</th>
                <td className="py-2 pr-4">{day.sunrise ? localTime(day.sunrise, day.date) : 'None'}</td>
                <td className="py-2 pr-4">{day.sunset ? localTime(day.sunset, day.date) : 'None'}</td>
                <td className="py-2 pr-4 whitespace-nowrap">{formatDaylight(day.daylightMinutes)}</td>
                <td className="py-2 pr-4">{windows(day.goldenHours, day.date)}</td>
                <td className="py-2 pr-4">{windows(day.blueHours, day.date)}</td>
                {sceneLight && <td className="py-2 pr-4 text-cue-ink">{day.sceneWindows.length === 0 ? 'Does not occur' : windows(day.sceneWindows, day.date)}</td>}
                {withSun && (
                  <td className="py-2 text-xs text-graphite">
                    {(day.sunPath ?? []).map((position) => (
                      <span key={position.at} className="block whitespace-nowrap">
                        {position.text}
                      </span>
                    ))}
                  </td>
                )}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {(solar.moonDays?.length ?? 0) > 0 && <Moon days={solar.moonDays!} />}
    </Panel>
  )
}

function basisLabel(day: WeatherDay): string {
  const labels: Record<WeatherBasis, string> = {
    FORECAST: 'Forecast',
    RECORDED: 'Recorded',
    PAST_YEAR: `Too far ahead to forecast: as recorded on ${formatDate(day.referenceDate)}`,
  }
  return labels[day.basis]
}

function Weather({ weather }: { weather: LogisticsReport['weather'] }) {
  return (
    <Panel title="Weather">
      <SectionMessage status={weather.status} message={weather.message} />
      {weather.days.length > 0 && (
        <ul className="divide-y divide-line-soft">
          {weather.days.map((day) => {
            const facts = [
              temperatureRange(day.temperatureMinC, day.temperatureMaxC),
              day.precipitationMm != null &&
                `${day.precipitationMm} mm rain${day.precipitationProbabilityPercent != null ? ` (${day.precipitationProbabilityPercent}% chance)` : ''}`,
              day.windSpeedMaxKmh != null &&
                `Wind ${Math.round(day.windSpeedMaxKmh)} km/h${day.windGustsMaxKmh != null ? `, gusts ${Math.round(day.windGustsMaxKmh)} km/h` : ''}`,
              day.cloudCoverPercent != null && `${day.cloudCoverPercent}% cloud`,
            ].filter(Boolean)
            return (
              <li key={day.date} aria-label={formatDate(day.date)} className="space-y-1 py-3 first:pt-0 last:pb-0">
                <div className="flex flex-wrap items-baseline gap-x-3">
                  <span className="font-medium">{formatDate(day.date)}</span>
                  {day.summary && <span className="text-ink">{day.summary}</span>}
                  <span className="text-xs text-subtle">{basisLabel(day)}</span>
                </div>
                {facts.length > 0 && <p className="text-sm text-muted">{facts.join(' · ')}</p>}
                {day.warnings.length > 0 && (
                  <ul className="list-inside list-disc text-sm text-cue-ink">
                    {day.warnings.map((warning) => (
                      <li key={warning}>{warning}</li>
                    ))}
                  </ul>
                )}
              </li>
            )
          })}
        </ul>
      )}
    </Panel>
  )
}

const subheading = 'pt-2 text-sm font-semibold text-graphite'

function Surroundings({ environment }: { environment: LogisticsReport['environment'] }) {
  // Grouped by kind, in the server's order (nearest first within a kind).
  const services = new Map<PlaceKind, LogisticsReport['environment']['nearbyServices']>()
  for (const service of environment.nearbyServices) services.set(service.kind, [...(services.get(service.kind) ?? []), service])

  return (
    <Panel title="Surroundings">
      <SectionMessage status={environment.status} message={environment.message} />
      {environment.noiseRisk && (
        <p className="flex flex-wrap items-center gap-2 text-sm">
          Noise risk <Badge tone={noiseTones[environment.noiseRisk]}>{noiseLabels[environment.noiseRisk]}</Badge>
          {environment.acousticSensitivity && (
            <span className="text-muted">for a scene whose sound sensitivity is {environment.acousticSensitivity.toLowerCase()}</span>
          )}
        </p>
      )}
      {environment.noiseSources.length > 0 && <h4 className={subheading}>Noise sources</h4>}
      {environment.noiseSources.length > 0 && (
        <ul aria-label="Noise sources" className="space-y-2 text-sm">
          {environment.noiseSources.map((source, i) => (
            <li key={`${source.kind}-${source.name}-${i}`}>
              <span className="font-medium">
                {placeLabels[source.kind]}
                {source.name && `: ${source.name}`}
              </span>{' '}
              <span className="text-muted">· {formatDistance(source.distanceMeters)}</span>{' '}
              <Badge tone={noiseTones[source.level]}>{noiseLabels[source.level]}</Badge>
              <p className="text-muted">{source.advice}</p>
            </li>
          ))}
        </ul>
      )}
      {environment.status !== 'UNAVAILABLE' && environment.noiseSources.length === 0 && (
        <p className="text-sm text-muted">No known noise sources nearby.</p>
      )}
      {services.size > 0 && <h4 className={subheading}>Nearby services</h4>}
      {services.size > 0 && (
        <dl aria-label="Nearby services" className="grid gap-x-6 gap-y-3 text-sm sm:grid-cols-2">
          {[...services].map(([kind, places]) => (
            <div key={kind}>
              <dt className="text-xs font-medium tracking-wide text-subtle uppercase">{placeLabels[kind]}</dt>
              {places.map((place, i) => (
                <dd key={i} className="text-ink">
                  {place.name ?? 'Unnamed'} <span className="text-muted">· {formatDistance(place.distanceMeters)}</span>
                </dd>
              ))}
            </div>
          ))}
        </dl>
      )}
    </Panel>
  )
}

const areaFormat = new Intl.NumberFormat(undefined, { maximumFractionDigits: 0 })

/** How big a site is, where the map says: its spaces, else its outline rounded to 100 m². */
const dayShapeLabels: Record<DayShape, string> = {
  WEEKDAY: 'Weekday',
  SATURDAY: 'Saturday',
  SUNDAY: 'Sunday',
  BANK_HOLIDAY: 'Bank holiday',
}

/**
 * When the nearby sources are expected to be heard on each shoot day, and what is left for dialogue.
 *
 * The hours are assumptions about each kind of source, not measurements at the venue, so the panel says that
 * plainly and shows the reasoning behind every source it lists.
 */
function QuietWindows({ quietHours }: { quietHours: QuietHours | null | undefined }) {
  if (!quietHours) {
    return (
      <Panel title="Quiet windows">
        <p className="text-sm text-muted">
          This report was made before CineScout worked out quiet windows. Refresh it to see them.
        </p>
      </Panel>
    )
  }
  return (
    <Panel title="Quiet windows">
      <p className="text-sm text-muted">
        When the sources nearby are likely to be heard during the shooting day, and the stretches of{' '}
        {formatSpan(quietHours.minQuietMinutes)} or more with none of them. These are the usual hours for each kind of
        source, not a measurement here: listen on the recce before you plan a dialogue scene around them.
      </p>
      {quietHours.days.some((day) => day.shootWindowAssumed) && (
        <p className="text-sm text-muted">
          The scene has no call and wrap time, so the days marked assumed are worked out over a working day of 08:00 to
          18:00. Set the scene's call and wrap for the hours you will actually be there.
        </p>
      )}
      <SectionMessage status={quietHours.status} message={quietHours.message} />
      {quietHours.status === 'OK' && quietHours.days.length === 0 && (
        <p className="text-sm text-muted">No shoot days to work out.</p>
      )}
      {quietHours.days.length > 0 && (
        <ol aria-label="Quiet windows by day" className="space-y-4">
          {quietHours.days.map((day) => (
            <QuietDay key={day.date} day={day} />
          ))}
        </ol>
      )}
    </Panel>
  )
}

function QuietDay({ day }: { day: NoiseDay }) {
  const heard = day.sources.filter((source) => source.windows.length > 0 || source.allDay)
  const silent = day.sources.filter((source) => source.windows.length === 0 && !source.allDay)
  const shootMinutes = wallMinutes(day.shootWindow)
  return (
    <li className="space-y-2 rounded-md border border-line-soft px-4 py-3">
      <div className="flex flex-wrap items-baseline gap-x-2">
        <h4 className="font-medium text-ink">{formatDate(day.date)}</h4>
        <span className="text-xs uppercase tracking-wide text-subtle">{dayShapeLabels[day.dayShape]}</span>
        <span className="text-sm text-muted">
          shooting {wallWindow(day.shootWindow)}
          {day.shootWindowAssumed && ' (assumed)'}
        </span>
      </div>

      {day.quiet.length > 0 ? (
        <p className="text-sm text-ink">
          <Badge tone="green">Clear</Badge>{' '}
          <span className="sr-only">Quiet windows: </span>
          {day.quiet.map((window) => `${wallWindow(window)} (${formatSpan(wallMinutes(window))})`).join(', ')}
        </p>
      ) : (
        <p className="text-sm text-ink">
          <Badge tone="red">No clear window</Badge>{' '}
          Something is expected throughout the shooting day. Plan for ADR, or move the dialogue to another location.
        </p>
      )}

      {heard.length > 0 && (
        <ul aria-label={`Expected during ${formatDate(day.date)}`} className="space-y-1 text-sm">
          {heard.map((source, i) => (
            <li key={`${source.kind}-${source.distanceMeters}-${i}`} className="flex flex-wrap items-baseline gap-x-2">
              <span className="font-medium text-ink">{source.name ?? placeLabels[source.kind]}</span>
              <span className="text-muted">
                {[
                  source.name ? placeLabels[source.kind] : null,
                  formatDistance(source.distanceMeters),
                  source.allDay ? 'any hour' : source.windows.map(wallWindow).join(', '),
                ]
                  .filter(Boolean)
                  .join(' · ')}
              </span>
              {source.assumed && (
                <span className="text-xs text-subtle" title={source.basis}>
                  assumed
                </span>
              )}
            </li>
          ))}
        </ul>
      )}

      {silent.length > 0 && (
        <p className="text-sm text-muted">
          Not expected today: {silent.map((source) => source.name ?? placeLabels[source.kind]).join(', ')}.
        </p>
      )}

      {day.coveredMinutes > 0 && (
        <p className="text-xs text-subtle">
          {formatSpan(day.coveredMinutes)} of the {formatSpan(shootMinutes)} shooting day has a source expected.
        </p>
      )}
    </li>
  )
}

function siteSize(site: UnitBaseSite): string | null {
  if (site.capacity != null) return `${site.capacity} ${site.capacity === 1 ? 'space' : 'spaces'}`
  if (site.areaSquareMeters != null) return `about ${areaFormat.format(Math.max(100, Math.round(site.areaSquareMeters / 100) * 100))} m²`
  return null
}

/** Where the trucks, trailers and catering could park: the biggest sites first where the map says, then the nearest. */
function UnitBaseSites({ unitBase }: { unitBase: UnitBase | null | undefined }) {
  if (!unitBase) {
    return (
      <Panel title="Unit base">
        <p className="text-sm text-muted">This report was made before CineScout looked for unit bases. Refresh it to see sites nearby.</p>
      </Panel>
    )
  }
  return (
    <Panel title="Unit base">
      <p className="text-sm text-muted">
        Open car parks, lay-bys and rest areas within {formatDistance(unitBase.radiusMeters)} that could take the trucks. The map
        does not say whether trucks are allowed: ask the owner before you plan on one.
      </p>
      <SectionMessage status={unitBase.status} message={unitBase.message} />
      {unitBase.status === 'OK' && unitBase.sites.length === 0 && unitBase.message && (
        <p className="text-sm text-muted">{unitBase.message}</p>
      )}
      {unitBase.sites.length > 0 && (
        <ol aria-label="Unit base sites" className="divide-y divide-line-soft text-sm">
          {unitBase.sites.map((site, i) => {
            const size = siteSize(site)
            return (
              <li key={`${site.name}-${site.distanceMeters}-${i}`} className="flex flex-wrap items-baseline gap-x-2 py-2 first:pt-0 last:pb-0">
                <span className="font-medium text-ink">{site.name ?? site.kind}</span>
                <span className="text-muted">
                  {[site.name ? site.kind : null, size, formatDistance(site.distanceMeters)].filter(Boolean).join(' · ')}
                </span>
                {site.latitude != null && site.longitude != null && (
                  <a
                    className="text-cue-ink underline underline-offset-2"
                    href={`https://www.openstreetmap.org/?mlat=${site.latitude}&mlon=${site.longitude}#map=18/${site.latitude}/${site.longitude}`}
                    target="_blank"
                    rel="noopener noreferrer"
                    aria-label={`Map of ${site.name ?? site.kind} (opens in a new tab)`}
                  >
                    Map
                  </a>
                )}
              </li>
            )
          })}
        </ol>
      )}
    </Panel>
  )
}

const verdictTones: Record<FlyingVerdict, 'green' | 'cue' | 'red'> = { FLYABLE: 'green', MARGINAL: 'cue', GROUNDED: 'red' }
const verdictLabels: Record<FlyingVerdict, string> = { FLYABLE: 'Flyable', MARGINAL: 'Marginal', GROUNDED: 'Grounded' }

/** The windows of a day, flyable ones first, as "09:00\u201311:00" with what they are worth. */
function AerialWindows({ day }: { day: AerialDay }) {
  if (day.windows.length === 0) return null
  return (
    <ul aria-label={`Flying windows on ${formatDate(day.date)}`} className="flex flex-wrap gap-2">
      {day.windows.map((window) => (
        <li key={`${window.from}-${window.to}`}>
          <Badge tone={verdictTones[window.verdict]}>
            {hourWindow(window.from, window.to)} · {verdictLabels[window.verdict]}
          </Badge>
        </li>
      ))}
    </ul>
  )
}

/**
 * Whether the aerial unit can fly the shot. The wind a crew reads off a weather app is the 10-metre wind; the
 * aircraft holding a shot a hundred metres up is in a stronger one, so both are shown side by side, hour by hour.
 */
function AerialUnit({ aerial }: { aerial: Aerial | null | undefined }) {
  if (!aerial) return null
  const flownAt = `${aerial.heightMeters} m`
  return (
    <Panel title="Aerial unit">
      <p className="text-sm text-muted">
        {aerial.aircraft ? `${aerial.aircraft}, flown at ${flownAt}` : `Flown at ${flownAt}`}. Its published limits are{' '}
        {windLimit(aerial.inFlightLimitKmh)} in flight and {windLimit(aerial.takeoffLimitKmh)} to take off and land.
      </p>
      <SectionMessage status={aerial.status} message={aerial.message} />
      {aerial.aboveOpenCategoryCeiling && (
        <p className="rounded-md border border-cue bg-cue-wash px-4 py-3 text-sm text-cue-ink">
          {flownAt} is above the Open Category&rsquo;s 120 m (400 ft) ceiling, so this shot needs an operational
          authorisation from the CAA.
        </p>
      )}
      {aerial.days.length > 0 && (
        <ul className="divide-y divide-line-soft">
          {aerial.days.map((day) => (
            <li key={day.date} aria-label={formatDate(day.date)} className="space-y-2 py-3 first:pt-0 last:pb-0">
              <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                <span className="font-medium">{formatDate(day.date)}</span>
                {day.verdict && <Badge tone={verdictTones[day.verdict]}>{verdictLabels[day.verdict]}</Badge>}
                <span className="text-sm text-muted">{day.summary}</span>
              </div>
              <AerialWindows day={day} />
              {day.hours.length > 0 && (
                <div className="overflow-x-auto">
                  <table className="w-full min-w-[30rem] text-left text-sm">
                    <caption className="sr-only">
                      Wind by the hour on {formatDate(day.date)}, at 10 m and at the {flownAt} the shot is flown at
                    </caption>
                    <thead className="text-xs text-subtle">
                      <tr>
                        <th scope="col" className="py-1 pr-4 font-medium">Hour</th>
                        <th scope="col" className="py-1 pr-4 font-medium">At 10 m</th>
                        <th scope="col" className="py-1 pr-4 font-medium">At {flownAt}</th>
                        <th scope="col" className="py-1 pr-4 font-medium">Gusts at {flownAt}</th>
                        <th scope="col" className="py-1 font-medium">Verdict</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-line-soft">
                      {day.hours.map((hour) => (
                        <tr key={hour.time}>
                          <th scope="row" className="py-1 pr-4 font-medium whitespace-nowrap">{clockTime(hour.time)}</th>
                          <td className="py-1 pr-4 text-muted">{speed(hour.speed10mKmh)}</td>
                          <td className="py-1 pr-4">{speed(hour.speedAtHeightKmh)}</td>
                          <td className="py-1 pr-4 text-muted">{speed(hour.gustAtHeightKmh)}</td>
                          <td className="py-1">
                            {hour.verdict ? (
                              <span title={hour.reason}>
                                <Badge tone={verdictTones[hour.verdict]}>{verdictLabels[hour.verdict]}</Badge>
                              </span>
                            ) : (
                              <span className="text-muted" title={hour.reason}>Not forecast</span>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
      {aerial.caveats.length > 0 && (
        <ul aria-label="What these figures are and are not" className="list-inside list-disc space-y-1 text-xs text-subtle">
          {aerial.caveats.map((caveat) => (
            <li key={caveat}>{caveat}</li>
          ))}
        </ul>
      )}
    </Panel>
  )
}

/** "22 km/h", or an em dash where the forecast carried no value. */
function speed(kmh: number | null): string {
  return kmh == null ? '\u2014' : `${Math.round(kmh)} km/h`
}
