import { useQuery } from '@tanstack/react-query'
import { BedDouble, Clock, TriangleAlert } from 'lucide-react'
import { queryKeys } from '../api/queryKeys'
import type { Rest, RestDay, RestGap } from '../api/types'
import { useSession } from '../auth/context'
import { Section } from './surfaces'
import { ErrorAlert, Spinner } from './ui'
import { formatDate } from '../lib/format'

/** The gap between wrap and call, with what the agreements leave out taken off underneath it. */
function Gap({ gap }: { gap: RestGap }) {
  const bad = gap.breachesFloor || gap.travelBreaks
  return (
    <li className="border-b border-line-soft py-2 last:border-0">
      <div className="flex items-baseline justify-between gap-3">
        <span className="min-w-0">
          <span className="font-medium text-graphite">{formatDate(gap.fromDate)}</span>
          <span className="text-muted"> wrap → {formatDate(gap.toDate)} call</span>
        </span>
        <span className={`shrink-0 font-semibold tabular-nums ${bad ? 'text-stop-ink' : 'text-graphite'}`}>
          {gap.afterMove ?? gap.onPaper}
        </span>
      </div>
      {gap.afterMove && gap.moveTaken && gap.moveTaken !== '0 min' ? (
        <p className="text-xs text-subtle">
          {gap.onPaper} on paper, less {gap.moveTaken} moving
          {gap.fromVenue && gap.toVenue ? ` from ${gap.fromVenue} to ${gap.toVenue}` : ''}
        </p>
      ) : null}
      {!gap.afterMove ? <p className="text-xs text-subtle">wrap to call only — no route on record for the move</p> : null}
    </li>
  )
}

/** One day's length. The overnight ones are marked, because they read wrong otherwise. */
function Day({ day }: { day: RestDay }) {
  return (
    <li className="flex items-baseline justify-between gap-3 border-b border-line-soft py-2 last:border-0">
      <span className="min-w-0">
        <span className="font-medium text-graphite">{formatDate(day.date)}</span>
        <span className="text-muted">
          {' '}
          {day.call.slice(0, 5)}–{day.wrap.slice(0, 5)}
        </span>
        {day.overnight ? <span className="ml-1 text-xs text-subtle">(wraps next morning)</span> : null}
      </span>
      <span className={`shrink-0 font-semibold tabular-nums ${day.overFourteen ? 'text-stop-ink' : 'text-graphite'}`}>
        {day.hours}
      </span>
    </li>
  )
}

/**
 * Whether the schedule can actually be worked.
 *
 * The hours are on the call sheet weeks before anybody works them, so a schedule that cannot be
 * worked safely is visible in advance and is usually noticed on the night instead.
 *
 * The figure that matters is not the one an agreement measures. The clock starts at wrap and stops
 * at call, so travel sits inside it as though it were rest; the overnight move is taken off here
 * where a route is already on record. The journey between the base and wherever people sleep is on
 * top of that and is not known, so every figure is the most rest available rather than the rest
 * taken — which the panel says rather than implies.
 */
export function CanThisBeWorked({ projectId }: { projectId: string }) {
  const { api } = useSession()
  const rest = useQuery({
    queryKey: queryKeys.projectScheduleRest(projectId),
    queryFn: () => api.projects.scheduleRest(projectId),
    refetchOnMount: 'always',
  })

  const data: Rest | undefined = rest.data
  const trouble = data ? data.breaches + data.travelBreaks + data.overFourteen + data.runs.length : 0

  return (
    <Section titleId="schedule-rest" title="Can this schedule be worked?" icon={BedDouble}>
      {rest.isPending ? <Spinner label="Reading the call times" /> : null}
      {rest.isError ? <ErrorAlert error={rest.error} /> : null}

      {data ? (
        <div className="text-sm">
          <p className={trouble > 0 ? 'font-medium text-stop-ink' : 'text-graphite'}>{data.summary}</p>

          {data.days.length > 0 ? (
            <dl className="mt-3 grid grid-cols-2 gap-3 sm:grid-cols-4">
              <div>
                <dt className="text-xs uppercase tracking-wide text-subtle">Past 12 hours</dt>
                <dd className="text-lg font-semibold tabular-nums text-graphite">{data.overTwelve}</dd>
              </div>
              <div>
                <dt className="text-xs uppercase tracking-wide text-subtle">Past 14 hours</dt>
                <dd className={`text-lg font-semibold tabular-nums ${data.overFourteen > 0 ? 'text-stop-ink' : 'text-graphite'}`}>
                  {data.overFourteen}
                </dd>
              </div>
              <div>
                <dt className="text-xs uppercase tracking-wide text-subtle">Under 10h rest</dt>
                <dd className={`text-lg font-semibold tabular-nums ${data.breaches > 0 ? 'text-stop-ink' : 'text-graphite'}`}>
                  {data.breaches}
                </dd>
              </div>
              <div>
                <dt className="text-xs uppercase tracking-wide text-subtle">Only once moving</dt>
                <dd className={`text-lg font-semibold tabular-nums ${data.travelBreaks > 0 ? 'text-stop-ink' : 'text-graphite'}`}>
                  {data.travelBreaks}
                </dd>
              </div>
            </dl>
          ) : null}

          {data.runs.length > 0 ? (
            <section className="mt-4">
              <h4 className="flex items-center gap-1.5 font-medium text-graphite">
                <TriangleAlert className="size-4" aria-hidden="true" />
                Long days in a row
              </h4>
              <p className="text-xs text-subtle">
                The pattern rather than any single shift: a day off breaks it, which is what a day off is for.
              </p>
              <ul className="mt-1">
                {data.runs.map((run) => (
                  <li key={run.from} className="border-b border-line-soft py-1.5 last:border-0">
                    <span className="font-medium text-graphite">{run.days} days</span>
                    <span className="text-muted">
                      {' '}
                      from {formatDate(run.from)} to {formatDate(run.to)}, longest {run.longest}
                    </span>
                  </li>
                ))}
              </ul>
            </section>
          ) : null}

          {data.rests.length > 0 ? (
            <section className="mt-4">
              <h4 className="flex items-center gap-1.5 font-medium text-graphite">
                <BedDouble className="size-4" aria-hidden="true" />
                Shortest turnarounds
              </h4>
              <ul className="mt-1">
                {data.rests.slice(0, 5).map((gap) => (
                  <Gap key={`${gap.fromDate}-${gap.toDate}`} gap={gap} />
                ))}
              </ul>
            </section>
          ) : null}

          {data.days.length > 0 ? (
            <section className="mt-4">
              <h4 className="flex items-center gap-1.5 font-medium text-graphite">
                <Clock className="size-4" aria-hidden="true" />
                Longest days
              </h4>
              <ul className="mt-1">
                {data.days.slice(0, 5).map((day) => (
                  <Day key={day.date} day={day} />
                ))}
              </ul>
            </section>
          ) : null}

          <p className="mt-4 border-t border-line-soft pt-2 text-xs text-subtle">{data.limitation}</p>
        </div>
      ) : null}
    </Section>
  )
}
