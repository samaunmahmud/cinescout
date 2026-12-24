import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { CloudRain, Umbrella, TriangleAlert, CircleHelp } from 'lucide-react'
import { queryKeys } from '../api/queryKeys'
import type { ScheduleRisk, ScheduleRiskDay } from '../api/types'
import { useSession } from '../auth/context'
import { Section } from './surfaces'
import { Button, ErrorAlert, Spinner } from './ui'
import { formatDate } from '../lib/format'

/** The most contingency the control offers. Beyond this the question is the schedule, not the weather. */
const MOST_CONTINGENCY = 20

function percent(value: number): string {
  return `${Math.round(value * 100)}%`
}

/**
 * One shoot day's chance of being rained off, with the width of the figure shown rather than hidden.
 *
 * A wide interval means a short record, not a volatile place, and a producer deciding whether to
 * pay for a cover set should be able to see which of those they are looking at.
 */
function RiskRow({ day }: { day: ScheduleRiskDay }) {
  return (
    <li className="flex items-baseline justify-between gap-3 border-b border-line-soft py-1.5 last:border-0">
      <span className="min-w-0">
        <span className="font-medium text-graphite">{formatDate(day.date)}</span>
        {day.venue ? <span className="text-muted"> · {day.venue}</span> : null}
        {day.assumed ? (
          <span className="ml-1 text-xs text-subtle" title="Counted as exterior because the setting could not be read">
            (setting unread)
          </span>
        ) : null}
      </span>
      <span className="shrink-0 tabular-nums">
        {day.washoutPercent === null ? (
          <span className="text-muted">no record</span>
        ) : (
          <>
            <span className="font-semibold text-stop-ink">{Math.round(day.washoutPercent)}%</span>
            {day.low !== null && day.high !== null ? (
              <span className="ml-1 text-xs text-subtle">
                ({Math.round(day.low)}–{Math.round(day.high)}%, {day.years}y)
              </span>
            ) : null}
          </>
        )}
      </span>
    </li>
  )
}

/**
 * How many days the schedule is likely to lose, drawn as the whole distribution rather than one number.
 *
 * An average of 1.8 days is a figure nobody can plan against: what a producer needs is how often it
 * is 0 and how often it is 5. The bars are labelled for a screen reader because the shape is the point.
 */
function Spread({ distribution, contingencyDays }: { distribution: number[]; contingencyDays: number }) {
  const tallest = Math.max(...distribution, 0.0001)
  return (
    <ol className="mt-2 flex items-end gap-1" aria-label="Chance of losing each number of days">
      {distribution.map((chance, lost) => (
        <li
          key={lost}
          className="flex min-w-0 flex-1 flex-col items-center gap-1"
          aria-label={`${lost} ${lost === 1 ? 'day' : 'days'} lost: ${percent(chance)}`}
        >
          <span
            className={`w-full rounded-t ${lost > contingencyDays ? 'bg-stop' : 'bg-go-mid'}`}
            style={{ height: `${Math.max(2, (chance / tallest) * 48)}px` }}
            aria-hidden="true"
          />
          <span className="text-[10px] text-subtle tabular-nums" aria-hidden="true">
            {lost}
          </span>
        </li>
      ))}
    </ol>
  )
}

/**
 * Whether the schedule survives its own weather.
 *
 * This is a climatology and not a forecast — what those weeks at those places are usually like —
 * so it says so on its face rather than leaving a producer to infer it from the dates. It is
 * useful while the schedule is still being written and worthless the week before the shoot, and a
 * number that is only right at one of those times should announce which.
 *
 * Nothing is fetched until it is asked for: it reads years of weather archive per venue, which is
 * not a thing to do on every page load.
 */
export function ScheduleWeather({ projectId }: { projectId: string }) {
  const { api } = useSession()
  const [contingencyDays, setContingencyDays] = useState(0)
  const [asked, setAsked] = useState(false)

  const risk = useQuery({
    queryKey: queryKeys.projectScheduleRisk(projectId, contingencyDays),
    queryFn: () => api.projects.scheduleRisk(projectId, contingencyDays),
    enabled: asked,
    staleTime: 60 * 60 * 1000,
  })

  if (!asked) {
    return (
      <Section titleId="schedule-weather" title="Will the schedule survive the weather?" icon={CloudRain}>
        <p className="text-sm text-muted">
          For every exterior day with a confirmed venue, how often the weather at that place stopped work on the
          same dates in earlier years — and what that adds up to across the shoot.
        </p>
        <Button className="mt-3" onClick={() => setAsked(true)}>
          Check the record
        </Button>
      </Section>
    )
  }

  return (
    <Section titleId="schedule-weather" title="Will the schedule survive the weather?" icon={CloudRain}>
      {risk.isPending ? <Spinner label="Reading the weather record" /> : null}
      {risk.isError ? <ErrorAlert error={risk.error} /> : null}
      {risk.data ? <Verdict risk={risk.data} contingencyDays={contingencyDays} onContingency={setContingencyDays} /> : null}
    </Section>
  )
}

function Verdict({
  risk,
  contingencyDays,
  onContingency,
}: {
  risk: ScheduleRisk
  contingencyDays: number
  onContingency: (days: number) => void
}) {
  if (risk.exteriorDays === 0) {
    return <p className="text-sm text-muted">Nothing on this schedule shoots outside, so the weather cannot stop it.</p>
  }

  return (
    <div className="text-sm">
      <p className="text-graphite">{risk.summary}</p>

      <dl className="mt-3 grid grid-cols-2 gap-3 sm:grid-cols-4">
        <div>
          <dt className="text-xs uppercase tracking-wide text-subtle">Days outside</dt>
          <dd className="text-lg font-semibold text-graphite tabular-nums">
            {risk.exteriorDays}
            <span className="text-sm font-normal text-muted">/{risk.shootDays}</span>
          </dd>
        </div>
        <div>
          <dt className="text-xs uppercase tracking-wide text-subtle">Expect to lose</dt>
          <dd className="text-lg font-semibold text-graphite tabular-nums">{risk.expectedLost.toFixed(1)}</dd>
        </div>
        <div>
          <dt className="text-xs uppercase tracking-wide text-subtle">Over your {contingencyDays}</dt>
          <dd
            className={`text-lg font-semibold tabular-nums ${risk.overrunChance > 0.2 ? 'text-stop-ink' : 'text-go-ink'}`}
          >
            {percent(risk.overrunChance)}
          </dd>
        </div>
        <div>
          <dt className="text-xs uppercase tracking-wide text-subtle">Safe 4 in 5</dt>
          <dd className="text-lg font-semibold text-graphite tabular-nums">{risk.needForEighty} days</dd>
        </div>
      </dl>

      <label className="mt-4 block">
        <span className="text-xs uppercase tracking-wide text-subtle">Weather days you are carrying</span>
        <input
          type="range"
          min={0}
          max={MOST_CONTINGENCY}
          value={contingencyDays}
          onChange={(event) => onContingency(Number(event.target.value))}
          className="mt-1 w-full"
        />
      </label>

      <Spread distribution={risk.distribution} contingencyDays={contingencyDays} />
      <p className="mt-1 text-xs text-subtle">
        Chance of losing each number of days. Red is past the {contingencyDays} you are carrying. Nineteen times in
        twenty you would get away with {risk.needForNinety}.
      </p>

      {risk.worthCovering.length > 0 ? (
        <section className="mt-4">
          <h4 className="flex items-center gap-1.5 font-medium text-graphite">
            <Umbrella className="size-4" aria-hidden="true" />
            Worth a cover set
          </h4>
          <p className="text-xs text-subtle">The exposed days most likely to go, with nowhere to move to.</p>
          <ul className="mt-1">
            {risk.worthCovering.map((day) => (
              <RiskRow key={day.date} day={day} />
            ))}
          </ul>
        </section>
      ) : null}

      {risk.thinEvidence.length > 0 ? (
        <section className="mt-4">
          <h4 className="flex items-center gap-1.5 font-medium text-graphite">
            <CircleHelp className="size-4" aria-hidden="true" />
            Too little record to say
          </h4>
          <p className="text-xs text-subtle">
            These days are counted as average rather than guessed at. The archive has too few comparable years.
          </p>
          <ul className="mt-1">
            {risk.thinEvidence.map((day) => (
              <RiskRow key={day.date} day={day} />
            ))}
          </ul>
        </section>
      ) : null}

      {risk.assumedExterior > 0 ? (
        <p className="mt-4 flex items-start gap-1.5 text-xs text-muted">
          <TriangleAlert className="mt-0.5 size-3.5 shrink-0" aria-hidden="true" />
          <span>
            {risk.assumedExterior} {risk.assumedExterior === 1 ? 'day is' : 'days are'} counted as exterior only
            because the setting could not be read. That pushes these figures up rather than down.
          </span>
        </p>
      ) : null}

      <p className="mt-3 border-t border-line-soft pt-2 text-xs text-subtle">
        What those weeks are usually like at those places, not a forecast — useful now, worthless the week before.
        Weather record: {risk.attribution}.
      </p>
    </div>
  )
}
