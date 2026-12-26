import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent, type ReactNode } from 'react'
import { ArrowRight, Lock, Shuffle, TriangleAlert, Undo2 } from 'lucide-react'
import { queryKeys } from '../api/queryKeys'
import type { CastTerms, SceneMove, ShootOrder, ShootOrderOptions, ShootOrderPerson } from '../api/types'
import { useSession } from '../auth/context'
import { shortDay } from '../lib/format'
import { castBoard, undo, verdict, waitingText, type DayCode } from '../lib/shootOrder'
import { useCanEdit } from './projectRole'
import { Section } from './surfaces'
import { Badge, Button, ErrorAlert, Spinner, TextField } from './ui'

const TITLE = 'What order should we shoot in?'

/**
 * The order that pays the cast least for waiting between their days, beside the order the schedule has.
 *
 * Asked for rather than shown on arrival: a long shoot is a second or two of work for the server, and most visits to the
 * schedule are not about this.
 */
export function ShootOrderPanel({ projectId }: { projectId: string }) {
  const { api } = useSession()
  const [asked, setAsked] = useState(false)
  const [options, setOptions] = useState<ShootOrderOptions>({ keep: [], venuesTogether: true, payDaysOff: false })
  const order = useQuery({
    queryKey: queryKeys.shootOrder(projectId, options),
    queryFn: () => api.projects.shootOrder(projectId, options),
    enabled: asked,
    // Ticking a box should change the answer in place, not blank the panel while it is worked out.
    placeholderData: keepPreviousData,
  })

  return (
    <Section titleId="shoot-order" title={TITLE} icon={Shuffle}>
      {!asked ? (
        <>
          <p className="max-w-prose text-sm text-muted">
            Somebody who works on Monday and Friday is usually paid for the days between. Which days those are depends only on the order
            you shoot in, so this looks for the order with the least waiting, on the dates you already have.
          </p>
          <Button onClick={() => setAsked(true)}>Work out the order</Button>
        </>
      ) : order.isPending ? (
        <Spinner label="Working out the order" />
      ) : order.isError ? (
        <ErrorAlert error={order.error} onRetry={() => order.refetch()} />
      ) : (
        <Answer projectId={projectId} order={order.data} options={options} onOptions={setOptions} busy={order.isFetching} />
      )}
    </Section>
  )
}

function Answer({
  projectId,
  order,
  options,
  onOptions,
  busy,
}: {
  projectId: string
  order: ShootOrder
  options: ShootOrderOptions
  onOptions: (options: ShootOrderOptions) => void
  busy: boolean
}) {
  const canEdit = useCanEdit()
  if (order.days.length === 0) return <p className="text-sm text-muted">{verdict(order)}</p>
  const missing = order.cast.filter((person) => person.mayWait && person.dayRate === null).map((person) => person.name)
  const text = (amount: number) => waitingText(order, amount)

  return (
    <div className="space-y-6 text-sm" aria-busy={busy}>
      <p role="status" className="max-w-prose text-base font-medium text-ink">
        {verdict(order)}
      </p>

      <dl className="grid grid-cols-1 gap-3 sm:grid-cols-3">
        <Figure label="Waiting as scheduled" value={text(order.costNow)} />
        {order.costThen !== null && (
          <>
            <Figure label="Waiting in this order" value={text(order.costThen)} />
            <Figure label="No order goes below" value={text(order.floor)} />
          </>
        )}
      </dl>
      {missing.length > 0 && (
        <p className="text-muted">
          Counted in days, because {names(missing)} {missing.length === 1 ? 'has' : 'have'} no day rate yet. Give everybody a rate to count it in
          money: a day of the lead waiting is not worth the same as a day of anybody else.
        </p>
      )}

      {order.brokenNow.length > 0 && (
        <section aria-labelledby="shoot-order-broken" className="space-y-2 rounded-lg border border-stop/40 bg-stop-wash p-4">
          <h3 id="shoot-order-broken" className="flex items-center gap-2 font-semibold text-stop-ink">
            <TriangleAlert aria-hidden className="size-4" />
            Today’s order already breaks a rule
          </h3>
          <ul className="list-disc space-y-1 pl-5 text-ink">
            {order.brokenNow.map((sentence) => (
              <li key={sentence}>{sentence}</li>
            ))}
          </ul>
        </section>
      )}

      <fieldset className="space-y-2">
        <legend className="font-semibold text-ink">Rules</legend>
        <Tick checked={options.venuesTogether} onChange={(venuesTogether) => onOptions({ ...options, venuesTogether })}>
          Finish a venue before going anywhere else
          {options.venuesTogether && order.costApart !== null && order.costThen !== null && (
            <span className="text-muted">
              {order.costThen === order.costApart ? ' (costs nothing in waiting)' : ` (adds ${text(order.costThen - order.costApart)} of waiting)`}
            </span>
          )}
        </Tick>
        <Tick checked={options.payDaysOff} onChange={(payDaysOff) => onOptions({ ...options, payDaysOff })}>
          The cast are paid for days off while they wait
        </Tick>
      </fieldset>

      <Board order={order} />
      <Days order={order} options={options} onOptions={onOptions} />
      {canEdit && <Take projectId={projectId} order={order} busy={busy} />}
      {canEdit && <TermsForm key={termsKey(order.cast)} projectId={projectId} order={order} />}

      <p className="border-t border-line-soft pt-3 text-xs text-muted">
        {order.daysWithoutTimes > 0 &&
          `${order.daysWithoutTimes === 1 ? '1 day has' : `${order.daysWithoutTimes} days have`} no call or no wrap time, so the ten hours’ rest around ${order.daysWithoutTimes === 1 ? 'it' : 'them'} was not checked. `}
        Waiting is counted at the full day rate for every shoot day between somebody’s first and last. Your agreements may pay less, or let you
        release somebody and bring them back. This does not know about the weather, permits, travel, sets being built, or which scenes an
        actor needs to play first.
      </p>
    </div>
  )
}

function Figure({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded-lg border border-line bg-paper px-4 py-3">
      <dt className="text-xs text-muted">{label}</dt>
      <dd className="mt-1 text-xl font-semibold text-ink tabular-nums">{value}</dd>
    </div>
  )
}

function Tick({ checked, onChange, children }: { checked: boolean; onChange: (checked: boolean) => void; children: ReactNode }) {
  return (
    <label className="flex items-start gap-2.5 text-graphite">
      <input type="checkbox" checked={checked} onChange={(event) => onChange(event.target.checked)} className="mt-0.5 size-4 shrink-0 accent-brand" />
      <span>{children}</span>
    </label>
  )
}

const codeNames: Record<Exclude<DayCode, null>, string> = {
  SW: 'Starts work',
  W: 'Works',
  WF: 'Works and finishes',
  SWF: 'Works their only day',
  H: 'Waits',
}

/** The day-out-of-days report for either order. A hold is marked by its letter and its outline, not by colour alone. */
function Board({ order }: { order: ShootOrder }) {
  const [chosen, setChosen] = useState<'now' | 'then'>('then')
  const proposed = chosen === 'then' && order.costThen !== null
  const board = castBoard(order, proposed)
  if (board.rows.length === 0) return <p className="text-muted">No speaking parts were found in the dated scenes, so there is nobody to keep waiting.</p>
  return (
    <section aria-labelledby="shoot-order-board" className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h3 id="shoot-order-board" className="font-semibold text-ink">
          Who works and who waits
        </h3>
        {order.costThen !== null && (
          <div role="group" aria-label="Order shown" className="inline-flex overflow-hidden rounded-lg border border-line">
            {(['now', 'then'] as const).map((key) => (
              <button
                key={key}
                type="button"
                aria-pressed={chosen === key}
                onClick={() => setChosen(key)}
                className={`px-3 py-1.5 font-semibold transition focus-visible:ring-4 focus-visible:ring-cue/30 focus-visible:outline-none ${
                  chosen === key ? 'bg-night text-white' : 'bg-paper text-graphite hover:text-ink'
                }`}
              >
                {key === 'now' ? 'As scheduled' : 'This order'}
              </button>
            ))}
          </div>
        )}
      </div>
      <div className="board-card relative overflow-x-auto rounded-lg bg-paper" tabIndex={0} role="region" aria-label="Day out of days, scrolls sideways">
        <table className="w-full border-collapse">
          <caption className="sr-only">{proposed ? 'Who works and who waits in this order' : 'Who works and who waits as scheduled'}</caption>
          <thead>
            <tr className="border-b border-line text-left text-xs text-muted">
              <th scope="col" className="sticky left-0 bg-paper px-4 py-2 font-semibold">
                Cast
              </th>
              {board.dates.map((date) => (
                <th key={date} scope="col" className="px-1.5 py-2 text-center font-semibold whitespace-nowrap">
                  {shortDay(date)}
                </th>
              ))}
              <th scope="col" className="px-4 py-2 text-right font-semibold">
                Waits
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line-soft">
            {board.rows.map(({ name, codes, waits }) => (
              <tr key={name}>
                <th scope="row" className="sticky left-0 bg-paper px-4 py-2 text-left font-semibold whitespace-nowrap text-ink">
                  {name}
                </th>
                {codes.map((code, day) => (
                  <td key={board.dates[day]} className="px-1.5 py-2 text-center">
                    {code && (
                      <span
                        className={`inline-flex h-6 min-w-6 items-center justify-center rounded px-1 text-xs font-bold ${
                          code === 'H' ? 'border border-dashed border-stop-ink bg-stop-wash text-stop-ink' : 'bg-go-wash text-go-ink'
                        }`}
                      >
                        <span aria-hidden>{code}</span>
                        <span className="sr-only">{codeNames[code]}</span>
                      </span>
                    )}
                  </td>
                ))}
                <td className="px-4 py-2 text-right font-semibold text-graphite tabular-nums">{waits}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="text-xs text-muted">SW starts work, W works, WF works and finishes, SWF works their only day, H waits.</p>
    </section>
  )
}

/** What is shot on each date, and where that work comes from. */
function Days({ order, options, onOptions }: { order: ShootOrder; options: ShootOrderOptions; onOptions: (options: ShootOrderOptions) => void }) {
  const byDate = new Map(order.days.map((day) => [day.date, day]))
  const keep = (date: string, kept: boolean) =>
    onOptions({ ...options, keep: kept ? [...options.keep, date].sort() : options.keep.filter((other) => other !== date) })
  return (
    <section aria-labelledby="shoot-order-days" className="space-y-3">
      <h3 id="shoot-order-days" className="font-semibold text-ink">
        {order.costThen === null ? 'The days as scheduled' : 'Day by day in this order'}
      </h3>
      <ol className="board-card divide-y divide-line-soft rounded-lg bg-paper">
        {order.days.map(({ date, takesFrom }) => {
          const work = byDate.get(takesFrom)
          if (!work) return null
          const moves = takesFrom !== date
          return (
            <li key={date} className="flex flex-wrap items-center gap-x-4 gap-y-1.5 px-4 py-2.5">
              <span className="w-24 shrink-0 font-semibold text-ink">{shortDay(date)}</span>
              <span className="min-w-0 flex-1 basis-48">
                <span className="block text-graphite">{work.scenes.map((scene) => scene.title).join(', ')}</span>
                {moves && (
                  <span className="flex items-center gap-1 text-xs text-cue-ink">
                    <ArrowRight aria-hidden className="size-3" />
                    moved from {shortDay(takesFrom)}
                  </span>
                )}
              </span>
              {work.fixed === 'VENUE_BOOKED' ? (
                <Badge>
                  <Lock aria-hidden className="size-3" />
                  Venue held or booked
                </Badge>
              ) : (
                <Tick checked={options.keep.includes(takesFrom)} onChange={(kept) => keep(takesFrom, kept)}>
                  Keep on {shortDay(takesFrom)}
                </Tick>
              )}
            </li>
          )
        })}
      </ol>
    </section>
  )
}

/** Puts the order into effect, after asking, and offers the way back. */
function Take({ projectId, order, busy }: { projectId: string; order: ShootOrder; busy: boolean }) {
  const { api } = useSession()
  const queryClient = useQueryClient()
  const [asking, setAsking] = useState(false)
  const [taken, setTaken] = useState<SceneMove[] | null>(null)
  const move = useMutation({
    mutationFn: ({ moves }: { moves: SceneMove[]; back: boolean }) => api.projects.moveScenes(projectId, moves),
    onSuccess: (_, { moves, back }) => {
      setTaken(back ? null : moves)
      setAsking(false)
      moves.forEach(({ sceneId }) => queryClient.invalidateQueries({ queryKey: queryKeys.scene(sceneId) }))
      queryClient.invalidateQueries({ queryKey: queryKeys.sceneList(projectId) })
      queryClient.invalidateQueries({ queryKey: queryKeys.projectMoves(projectId) })
      queryClient.invalidateQueries({ queryKey: queryKeys.projectScheduleRest(projectId) })
      return queryClient.invalidateQueries({ queryKey: queryKeys.projectSchedule(projectId) })
    },
  })
  const count = order.moves.length === 1 ? '1 scene' : `${order.moves.length} scenes`

  return (
    <div className="space-y-3">
      <ErrorAlert error={move.error} />
      {taken && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-go-mid bg-go-wash px-4 py-3 text-go-ink">
          <p role="status">
            The schedule is in the new order. Pencilled venues, permits and the company moves were for the old dates, so check those next.
          </p>
          <Button variant="secondary" busy={move.isPending} onClick={() => move.mutate({ moves: undo(taken), back: true })}>
            <Undo2 aria-hidden className="size-4" />
            Put it back
          </Button>
        </div>
      )}
      {order.moves.length > 0 &&
        (asking ? (
          <div className="flex flex-wrap items-center gap-3 rounded-lg bg-ground p-4 ring-1 ring-line">
            <p className="text-ink">This changes the shoot dates of {count} for everybody on the production.</p>
            <Button busy={move.isPending} disabled={busy} onClick={() => move.mutate({ moves: order.moves, back: false })}>
              Move {count}
            </Button>
            <Button variant="ghost" disabled={move.isPending} onClick={() => setAsking(false)}>
              Cancel
            </Button>
          </div>
        ) : (
          <Button disabled={busy} onClick={() => setAsking(true)}>
            Use this order
          </Button>
        ))}
    </div>
  )
}

/** Changes when what is saved does, so the form starts again from what the server holds. */
function termsKey(cast: ShootOrderPerson[]) {
  return JSON.stringify(cast.map(({ name, dayRate, availableFrom, availableUntil }) => [name, dayRate, availableFrom, availableUntil]))
}

type Draft = Record<string, { rate: string; from: string; until: string }>

/** What each of the cast is paid a day and when they can work. */
function TermsForm({ projectId, order }: { projectId: string; order: ShootOrder }) {
  const { api } = useSession()
  const queryClient = useQueryClient()
  const [draft, setDraft] = useState<Draft>(() =>
    Object.fromEntries(
      order.cast.map((person) => [
        person.name,
        { rate: person.dayRate?.toString() ?? '', from: person.availableFrom ?? '', until: person.availableUntil ?? '' },
      ]),
    ),
  )
  const save = useMutation({
    mutationFn: (cast: CastTerms[]) => api.projects.setCastTerms(projectId, cast),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queryKeys.projectSchedule(projectId) }),
  })
  if (order.cast.length === 0) return null
  const backwards = (name: string) => draft[name].from !== '' && draft[name].until !== '' && draft[name].until < draft[name].from
  const wrongRate = (name: string) => draft[name].rate.trim() !== '' && !/^\d{1,7}(\.\d{1,2})?$/.test(draft[name].rate.trim())
  const wrong = order.cast.some(({ name }) => backwards(name) || wrongRate(name))
  const set = (name: string, change: Partial<Draft[string]>) => setDraft((all) => ({ ...all, [name]: { ...all[name], ...change } }))

  function submit(event: FormEvent) {
    event.preventDefault()
    if (wrong) return
    save.mutate(
      order.cast.map(({ name }) => ({
        name,
        dayRate: draft[name].rate.trim() === '' ? null : Number(draft[name].rate),
        availableFrom: draft[name].from || null,
        availableUntil: draft[name].until || null,
      })),
    )
  }

  return (
    <details className="board-card rounded-lg bg-paper">
      <summary className="cursor-pointer px-4 py-3 font-semibold text-ink focus-visible:outline-2 focus-visible:outline-ink">
        Day rates and dates the cast can work
      </summary>
      <form onSubmit={submit} noValidate aria-label="Cast day rates and dates" className="space-y-4 border-t border-line p-4">
        {order.cast.map(({ name, mayWait }) => (
          <fieldset key={name} className="grid gap-3 sm:grid-cols-3">
            <legend className="mb-1 font-semibold text-ink">
              {name}
              {!mayWait && <span className="font-normal text-muted"> (works one day, so never waits)</span>}
            </legend>
            <TextField
              label={`Day rate (${order.currency})`}
              inputMode="decimal"
              value={draft[name].rate}
              onChange={(event) => set(name, { rate: event.target.value })}
              error={wrongRate(name) ? 'Enter an amount like 450 or 450.50.' : undefined}
            />
            <TextField label="Can work from" type="date" value={draft[name].from} onChange={(event) => set(name, { from: event.target.value })} />
            <TextField
              label="Can work until"
              type="date"
              value={draft[name].until}
              onChange={(event) => set(name, { until: event.target.value })}
              error={backwards(name) ? 'This is before the first date.' : undefined}
            />
          </fieldset>
        ))}
        <ErrorAlert error={save.error} />
        <Button type="submit" busy={save.isPending} disabled={wrong}>
          Save and work it out again
        </Button>
      </form>
    </details>
  )
}

/** "MARA", "MARA and JONES", "MARA, JONES and KAPLAN". */
function names(list: string[]): string {
  return list.length < 2 ? list.join('') : `${list.slice(0, -1).join(', ')} and ${list[list.length - 1]}`
}
