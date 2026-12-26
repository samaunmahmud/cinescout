import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { CalendarClock, CalendarDays, CalendarOff, CircleAlert, List, MapPin as PinIcon, Printer, Rows3, SunMedium, TriangleAlert, Umbrella, Users } from 'lucide-react'
import { Link } from 'react-router'
import { queryKeys } from '../api/queryKeys'
import type { Moves, Schedule, ScheduleConflict, ScheduledScene } from '../api/types'
import { dayOutOfDays } from '../lib/dayOutOfDays'
import { useSession } from '../auth/context'
import { linkButton } from '../components/buttonStyles'
import { EmptyState, Section, Slate } from '../components/surfaces'
import { Badge, Button, ErrorAlert, Spinner, TextField } from '../components/ui'
import { availabilityLabels, bookingText, clockTime, timeWindow } from '../lib/availability'
import { batchLogisticsSummary, dayConditions, formatDate, formatDay, scheduleSummary, shortDay } from '../lib/format'
import { useCanEdit } from '../components/projectRole'
import { CompanyMoves } from '../components/CompanyMoves'
import { ScheduleWeather } from '../components/ScheduleWeather'
import { CanThisBeWorked } from '../components/CanThisBeWorked'
import { ShootOrderPanel } from '../components/ShootOrderPanel'
import { carbonOn, movesOn } from '../lib/moves'
import { Stripboard } from './Stripboard'

/**
 * The shoot laid out by day: which scenes start when, and where each is shot. What is missing stands out: a
 * dated scene without a confirmed location, and the scenes without a date. Refetched on every visit, as
 * dates and confirmations change on other pages.
 */
export function ScheduleSection({ projectId }: { projectId: string }) {
  const canEdit = useCanEdit()
  const { api } = useSession()
  const schedule = useQuery({
    queryKey: queryKeys.projectSchedule(projectId),
    queryFn: () => api.projects.schedule(projectId),
    refetchOnMount: 'always',
  })
  const queryClient = useQueryClient()
  const [view, setView] = useScheduleView()
  // Drives between a day's venues; shown when they come, never holding up the schedule.
  const moves = useQuery({
    queryKey: queryKeys.projectMoves(projectId),
    queryFn: () => api.projects.moves(projectId),
    enabled: schedule.isSuccess,
    retry: false,
    refetchOnMount: 'always',
  })
  const conditions = useMutation({
    mutationFn: () => api.projects.refreshLogistics(projectId),
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.projectSchedule(projectId) }),
  })
  // Worth offering while a dated scene's confirmed venue has nothing to say about its day yet.
  // Or the report's sun path does not start at the scene's call time (worked out before it was set or moved).
  const missingConditions =
    schedule.data?.days.some((day) =>
      day.scenes.some((scene) =>
        scene.venues.some(
          (venue) => venue.day === null || (scene.callTime !== null && venue.day.sun[0]?.time !== clockTime(scene.callTime)),
        ),
      ),
    ) ?? false

  return (
    <Section
      titleId="schedule-heading"
      title="Schedule"
      eyebrow="The shoot, day by day"
      icon={CalendarDays}
      description={schedule.data && scheduleSummary(schedule.data)}
      actions={
        schedule.data &&
        schedule.data.days.length > 0 && (
          <>
            {canEdit && missingConditions && (
              <Button variant="ghost" busy={conditions.isPending} onClick={() => conditions.mutate()}>
                {!conditions.isPending && <SunMedium aria-hidden className="size-4" />}
                Get light and weather
              </Button>
            )}
            <Link to={`/projects/${projectId}/call-sheet`} className={linkButton('secondary')}>
              <Printer aria-hidden className="size-4" />
              Call sheet
            </Link>
          </>
        )
      }
    >
      {conditions.isPending ? (
        <Spinner label="Working out the light and weather at each confirmed venue. This takes a few seconds a venue." />
      ) : conditions.isError ? (
        <ErrorAlert error={conditions.error} />
      ) : (
        conditions.data && (
          <p role="status" className="rounded-lg border border-go-mid bg-go-wash px-4 py-3 text-sm text-go-ink">
            {batchLogisticsSummary(conditions.data)}
          </p>
        )
      )}
      {schedule.isPending ? (
        <Spinner label="Loading schedule" />
      ) : schedule.isError ? (
        <ErrorAlert error={schedule.error} onRetry={() => schedule.refetch()} />
      ) : schedule.data.days.length === 0 && schedule.data.unscheduled.length === 0 ? (
        <EmptyState icon={CalendarDays}>No scenes yet. Add scenes with their shoot dates and the schedule builds itself.</EmptyState>
      ) : (
        <div className="space-y-6">
          <ViewSwitch view={view} onChange={setView} />
          {schedule.data.conflicts.length > 0 && <Conflicts conflicts={schedule.data.conflicts} />}
          {view === 'board' ? (
            <Stripboard projectId={projectId} schedule={schedule.data} />
          ) : (
            <>
              {schedule.data.days.map((day) => (
                <Day key={day.date} titleId={`day-${day.date}`} title={formatDay(day.date)} scenes={day.scenes} dated projectId={projectId}
                  moves={moves.data} date={day.date} />
              ))}
              <LaterMoves moves={moves.data} schedule={schedule.data} />
              {schedule.data.unscheduled.length > 0 && (
                <Day titleId="day-unscheduled" title="Not scheduled yet" scenes={schedule.data.unscheduled} dated={false} projectId={projectId} />
              )}
              <CastDays schedule={schedule.data} />
              {schedule.data.days.length > 0 && <ShootOrderPanel projectId={projectId} />}
              {schedule.data.days.length > 0 && <ScheduleWeather projectId={projectId} />}
              {/* The weather is one way a schedule fails. This is the other, and it is on the call
                  sheet weeks beforehand rather than in the forecast. */}
              {schedule.data.days.length > 0 && <CanThisBeWorked projectId={projectId} />}
            </>
          )}
        </div>
      )}
    </Section>
  )
}

type ScheduleView = 'days' | 'board'
const VIEW_KEY = 'cinescout.scheduleView'

/** Day by day or as a stripboard; the choice is remembered on this browser. */
function useScheduleView(): [ScheduleView, (view: ScheduleView) => void] {
  const [view, setViewState] = useState<ScheduleView>(() => {
    try {
      return localStorage.getItem(VIEW_KEY) === 'board' ? 'board' : 'days'
    } catch {
      return 'days'
    }
  })
  const setView = (next: ScheduleView) => {
    setViewState(next)
    try {
      localStorage.setItem(VIEW_KEY, next)
    } catch {
      // Not remembered; the choice still holds on this page.
    }
  }
  return [view, setView]
}

function ViewSwitch({ view, onChange }: { view: ScheduleView; onChange: (view: ScheduleView) => void }) {
  const options = [
    { key: 'days', label: 'Day by day', icon: List },
    { key: 'board', label: 'Stripboard', icon: Rows3 },
  ] as const
  return (
    <div role="group" aria-label="Schedule view" className="inline-flex overflow-hidden rounded-lg border border-line">
      {options.map(({ key, label, icon: Icon }) => (
        <button
          key={key}
          type="button"
          aria-pressed={view === key}
          onClick={() => onChange(key)}
          className={`flex items-center gap-1.5 px-3 py-1.5 text-sm font-semibold transition focus-visible:ring-4 focus-visible:ring-cue/30 focus-visible:outline-none ${
            view === key ? 'bg-night text-white' : 'bg-paper text-graphite hover:text-ink'
          }`}
        >
          <Icon aria-hidden className="size-4" />
          {label}
        </button>
      ))}
    </div>
  )
}

/** What stands in the way of the schedule: problems to sort out, then warnings, each linking to its venue. */
function Conflicts({ conflicts }: { conflicts: ScheduleConflict[] }) {
  const problems = conflicts.filter((conflict) => conflict.problem).length
  const warnings = conflicts.length - problems
  const summary = [problems > 0 && `${problems} to sort out`, warnings > 0 && `${warnings} to check`].filter(Boolean).join(', ')
  return (
    <section aria-labelledby="conflicts-heading" className={`space-y-3 rounded-lg border-2 p-4 ${problems > 0 ? 'border-stop bg-stop-wash' : 'border-cue bg-cue-wash'}`}>
      <h3 id="conflicts-heading" className={`flex items-center gap-2 font-semibold ${problems > 0 ? 'text-stop-ink' : 'text-cue-ink'}`}>
        <CircleAlert aria-hidden className="size-4" />
        Clashes: {summary}
      </h3>
      <ul className="space-y-2">
        {conflicts.map((conflict, i) => (
          <li key={`${conflict.kind}-${conflict.date}-${conflict.locationId}-${i}`} className="flex items-start gap-2 text-sm text-ink">
            <Badge tone={conflict.problem ? 'red' : 'cue'}>{conflict.problem ? 'Problem' : 'Check'}</Badge>
            <span className="min-w-0">
              {conflict.message}{' '}
              <Link to={`/locations/${conflict.locationId}`} className="font-semibold text-cue-deep underline-offset-2 hover:underline">
                Open {conflict.venueName}
              </Link>
            </span>
          </li>
        ))}
      </ul>
    </section>
  )
}

/**
 * Moves on the later days of scenes shot over several days: those days have no heading of their own (a scene is listed
 * on its first day), so their moves are gathered here.
 */
function LaterMoves({ moves, schedule }: { moves?: Moves; schedule: Schedule }) {
  if (!moves) return null
  const listed = new Set(schedule.days.map((day) => day.date))
  const later = moves.days.filter((day) => !listed.has(day.date) && day.moves.length > 0)
  if (later.length === 0) return null
  return (
    <section aria-labelledby="later-moves" className="overflow-hidden board-card rounded-lg bg-paper">
      <h3 id="later-moves" className="border-b border-line px-4 py-3 font-semibold text-cue-ink">Company moves on later shoot days</h3>
      {later.map((day) => (
        <div key={day.date}>
          <p className="px-4 pt-3 text-sm font-semibold text-ink">{formatDay(day.date)}</p>
          <CompanyMoves moves={day.moves} warnAfterMinutes={moves.warnAfterMinutes} attribution={moves.attribution} carbon={day.carbon} />
        </div>
      ))}
    </section>
  )
}

function Day({
  titleId,
  title,
  scenes,
  dated,
  projectId,
  moves,
  date,
}: {
  titleId: string
  title: string
  scenes: ScheduledScene[]
  dated: boolean
  projectId: string
  moves?: Moves
  date?: string
}) {
  const Icon = dated ? CalendarDays : CalendarOff
  return (
    <section aria-labelledby={titleId} className="overflow-hidden board-card rounded-lg bg-paper">
      <h3 id={titleId} className={`flex items-center gap-2 border-b border-line px-4 py-3 font-semibold ${dated ? 'text-cue-ink' : 'text-muted'}`}>
        <Icon aria-hidden className="size-4" />
        {title}
      </h3>
      <ul className="divide-y divide-line-soft">
        {scenes.map((scene) => (
          <li key={scene.id}>
            <SceneRow scene={scene} projectId={projectId} dated={dated} />
          </li>
        ))}
      </ul>
      {moves && date && <CompanyMoves moves={movesOn(moves, date)} warnAfterMinutes={moves.warnAfterMinutes} attribution={moves.attribution} carbon={carbonOn(moves, date)} />}
    </section>
  )
}

/** Day out of days: who of the cast works on which shoot day, for planning their calls. */
function CastDays({ schedule }: { schedule: Schedule }) {
  const report = dayOutOfDays(schedule)
  if (report.cast.length === 0 || report.days.length === 0) return null
  return (
    <section aria-labelledby="cast-days" className="space-y-3">
      <h3 id="cast-days" className="flex items-center gap-2 font-display text-2xl leading-none text-ink">
        <Users aria-hidden className="size-5 text-cue-ink" />
        Day out of days
      </h3>
      <div className="relative overflow-x-auto board-card rounded-lg bg-paper">
        <table className="w-full border-collapse text-sm">
          <caption className="sr-only">Which of the cast works on which shoot day</caption>
          <thead>
            <tr className="border-b border-line text-left text-[11px] tracking-wider text-subtle uppercase">
              <th scope="col" className="px-4 py-2 font-semibold">Cast</th>
              {report.days.map((day) => (
                <th key={day} scope="col" className="px-3 py-2 text-center font-semibold">
                  {shortDay(day)}
                </th>
              ))}
              <th scope="col" className="px-4 py-2 text-right font-semibold">Days</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line-soft">
            {report.cast.map(({ name, days }) => (
              <tr key={name}>
                <th scope="row" className="px-4 py-2 text-left font-semibold text-ink">
                  {name}
                </th>
                {report.days.map((day) => (
                  <td key={day} className="px-3 py-2 text-center">
                    {days.has(day) ? (
                      <span className="inline-flex size-6 items-center justify-center rounded bg-cue-wash text-xs font-bold text-cue-ink ring-1 ring-cue">
                        W<span className="sr-only">orks</span>
                      </span>
                    ) : (
                      <span className="text-subtle">·</span>
                    )}
                  </td>
                ))}
                <td className="px-4 py-2 text-right text-graphite">{days.size}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  )
}

/**
 * One scene of the schedule. Its dates can be set right here, which is how an unscheduled scene gets onto a day
 * and a scheduled one is moved: saving refetches the schedule, and the scene turns up under its new day.
 */
function SceneRow({ scene, projectId, dated }: { scene: ScheduledScene; projectId: string; dated: boolean }) {
  const canEdit = useCanEdit()
  const { api } = useSession()
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState(false)
  const [start, setStart] = useState('')
  const [end, setEnd] = useState('')
  const [call, setCall] = useState('')
  const [wrap, setWrap] = useState('')
  const save = useMutation({
    mutationFn: () =>
      api.scenes.reschedule(scene.id, { shootDateStart: start || null, shootDateEnd: end || null, callTime: call || null, wrapTime: wrap || null }),
    onSuccess: (updated) => {
      queryClient.setQueryData(queryKeys.scene(updated.id), updated)
      queryClient.invalidateQueries({ queryKey: queryKeys.sceneList(projectId) })
      setEditing(false)
      return queryClient.invalidateQueries({ queryKey: queryKeys.projectSchedule(projectId) })
    },
  })
  const backwards = start !== '' && end !== '' && end < start

  function edit() {
    setStart(scene.shootDateStart ?? '')
    setEnd(scene.shootDateEnd ?? '')
    setCall(clockTime(scene.callTime) ?? '')
    setWrap(clockTime(scene.wrapTime) ?? '')
    save.reset()
    setEditing(true)
  }

  function submit(e: FormEvent) {
    e.preventDefault()
    if (!backwards) save.mutate()
  }

  return (
    <div className="space-y-3 px-4 py-3">
      <div className="flex flex-wrap items-center gap-4">
        <Slate number={scene.sceneNumber} />
        <div className="min-w-0 flex-1 space-y-1">
          <Link to={`/scenes/${scene.id}`} className="block truncate text-lg font-semibold text-ink hover:text-cue-deep">
            {scene.title}
          </Link>
          <p className="flex flex-wrap gap-x-3 text-sm text-muted">
            {scene.settingType && <span className="text-graphite">{scene.settingType}</span>}
            {scene.timeOfDay && <span>{scene.timeOfDay}</span>}
            {timeWindow(scene.callTime, scene.wrapTime) && <span className="text-graphite">{timeWindow(scene.callTime, scene.wrapTime)}</span>}
            {scene.characters.length > 0 && <span className="text-graphite">{scene.characters.join(', ')}</span>}
            {scene.shootDateStart && scene.shootDateEnd && scene.shootDateEnd !== scene.shootDateStart && (
              <span>until {formatDate(scene.shootDateEnd)}</span>
            )}
            {!scene.shootDateStart && scene.shootDateEnd && <span>last day; no first day set</span>}
          </p>
        </div>
        <Venues scene={scene} urgent={dated} />
        {canEdit && !editing && (
          <Button variant="ghost" aria-label={`${dated ? 'Change the dates of' : 'Schedule'} ${scene.title}`} onClick={edit}>
            <CalendarClock aria-hidden className="size-4" />
            {dated ? 'Dates' : 'Schedule'}
          </Button>
        )}
      </div>
      {editing && (
        <form onSubmit={submit} aria-label={`Shoot dates of ${scene.title}`} className="flex flex-wrap items-end gap-3 rounded-lg bg-ground p-3 ring-1 ring-line" noValidate>
          <ErrorAlert error={save.error} />
          <TextField label="First shoot day" type="date" value={start} onChange={(e) => setStart(e.target.value)} />
          <TextField
            label="Last shoot day"
            type="date"
            value={end}
            onChange={(e) => setEnd(e.target.value)}
            error={backwards ? 'The last shoot day cannot be before the first.' : undefined}
          />
          <TextField label="Call" type="time" className="w-32" value={call} onChange={(e) => setCall(e.target.value)} />
          <TextField
            label="Wrap"
            type="time"
            className="w-32"
            hint={call && wrap && wrap <= call ? 'The next morning.' : undefined}
            value={wrap}
            onChange={(e) => setWrap(e.target.value)}
          />
          <div className="flex gap-2">
            <Button type="submit" busy={save.isPending} disabled={backwards}>
              Save dates
            </Button>
            <Button variant="ghost" disabled={save.isPending} onClick={() => setEditing(false)}>
              Cancel
            </Button>
          </div>
        </form>
      )}
    </div>
  )
}

/** Where the scene is shot, or what stands between it and a confirmed location; then its cover sets. */
function Venues({ scene, urgent }: { scene: ScheduledScene; urgent: boolean }) {
  return (
    <div className="w-full space-y-2 sm:w-72">
      <Confirmed scene={scene} urgent={urgent} />
      {scene.covers.length > 0 && (
        <ul aria-label={`Cover sets for ${scene.title}`} className="space-y-1 border-t border-dashed border-line pt-2">
          {scene.covers.map((cover) => (
            <li key={cover.id} className="flex items-start gap-1.5 text-sm">
              <Umbrella aria-hidden className="mt-0.5 size-3.5 shrink-0 text-cue-ink" />
              <span className="min-w-0">
                <span className="text-xs font-semibold tracking-wide text-subtle uppercase">Cover </span>
                <Link to={`/locations/${cover.locationId}`} className="font-semibold text-ink hover:underline">
                  {cover.name}
                </Link>
                {cover.trigger && <span className="block text-xs text-cue-ink">{cover.trigger}</span>}
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function Confirmed({ scene, urgent }: { scene: ScheduledScene; urgent: boolean }) {
  if (scene.venues.length > 0) {
    return (
      <ul aria-label={`Confirmed for ${scene.title}`} className="w-full space-y-1">
        {scene.venues.map((venue) => (
          <li key={venue.id} className="flex items-start gap-1.5 text-sm">
            <PinIcon aria-hidden className="mt-0.5 size-3.5 shrink-0 text-go-ink" />
            <span className="min-w-0">
              <Link to={`/locations/${venue.id}`} className="font-semibold text-go-ink hover:underline">
                {venue.name}
              </Link>
              {venue.address && <span className="block truncate text-muted">{venue.address}</span>}
              {venue.booking && (
                <span className="mt-0.5 block">
                  <Badge tone={availabilityLabels[venue.booking.state].tone}>{bookingText(venue.booking)}</Badge>
                </span>
              )}
              {dayConditions(venue.day) && <span className="block text-xs text-cue-ink">{dayConditions(venue.day)}</span>}
              {venue.day?.warnings.map((warning) => (
                <span key={warning} className="flex items-start gap-1 text-xs text-cue-ink">
                  <TriangleAlert aria-hidden className="mt-0.5 size-3 shrink-0" />
                  {warning}
                </span>
              ))}
            </span>
          </li>
        ))}
      </ul>
    )
  }
  const next =
    scene.candidates === 0 ? 'Not scouted yet' : scene.candidates === 1 ? '1 candidate, none confirmed' : `${scene.candidates} candidates, none confirmed`
  return (
    <p className={`flex w-full items-center gap-1.5 text-sm ${urgent ? 'text-cue-ink' : 'text-muted'}`}>
      {urgent && <TriangleAlert aria-hidden className="size-3.5 shrink-0" />}
      {next}
    </p>
  )
}
