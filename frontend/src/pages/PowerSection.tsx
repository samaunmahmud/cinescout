import { useMutation } from '@tanstack/react-query'
import { AlertTriangle, Check, Plug, Plus, Trash2, TriangleAlert } from 'lucide-react'
import { useId, useMemo, useState, type ReactNode } from 'react'
import { fieldErrors } from '../api/errors'
import type { Location, PowerPlan, PowerPlanLoad } from '../api/types'
import { useSession } from '../auth/context'
import { Section } from '../components/surfaces'
import { Button, ErrorAlert, Spinner } from '../components/ui'

const inputClass =
  'block w-full rounded-lg border border-line bg-paper px-3 py-2 text-[15px] text-ink focus:ring-4 focus:ring-cue/25 focus:outline-none'

type Row = { id: number; name: string; watts: string; quantity: string; continuous: boolean }

let nextId = 0
const emptyRow = (): Row => ({ id: nextId++, name: '', watts: '', quantity: '1', continuous: true })

/** A recce answer as a number, or null when it was not recorded. */
function recceNumber(location: Location, field: string): number | null {
  const value = location.recce[field]?.value
  return typeof value === 'number' ? value : null
}

const VERDICTS: Record<PowerPlan['verdict'], { label: string; tone: string; Icon: typeof Check }> = {
  FITS: { label: 'The supply carries it', tone: 'border-go-mid/40 bg-go-wash text-go-ink', Icon: Check },
  TIGHT: { label: 'It fits, but only just', tone: 'border-cue-soft bg-highlight text-cue-ink', Icon: TriangleAlert },
  NEEDS_MORE_POWER: {
    label: 'Not enough power',
    tone: 'border-stop/40 bg-stop-wash text-stop-ink',
    Icon: AlertTriangle,
  },
  NO_SUPPLY_RECORDED: {
    label: 'No supply recorded',
    tone: 'border-line bg-tape text-graphite',
    Icon: TriangleAlert,
  },
}

function kw(watts: number): string {
  return watts < 1000 ? `${watts} W` : `${(watts / 1000).toFixed(1)} kW`
}

/**
 * Will the power hold? The supply comes from the tech recce, the load list from whoever is planning the day.
 * Both tech-scout checklists CineScout follows put power first, and this is the arithmetic they describe.
 * Nothing is saved: the list belongs to this page.
 */
export function PowerSection({ location }: { location: Location }) {
  const { api } = useSession()
  const headingId = useId()
  const recordedVolts = recceNumber(location, 'supplyVolts')
  const recordedAmps = recceNumber(location, 'circuitAmps')
  const recordedCount = recceNumber(location, 'circuitCount')

  const [volts, setVolts] = useState(String(recordedVolts ?? 230))
  const [circuitAmps, setCircuitAmps] = useState(String(recordedAmps ?? 32))
  const [circuitCount, setCircuitCount] = useState(String(recordedCount ?? 0))
  const [rows, setRows] = useState<Row[]>([emptyRow()])

  const loads: PowerPlanLoad[] = useMemo(
    () =>
      rows
        .filter((row) => row.name.trim() !== '' && Number(row.watts) > 0 && Number(row.quantity) > 0)
        .map((row) => ({
          name: row.name.trim(),
          watts: Number(row.watts),
          quantity: Number(row.quantity),
          continuous: row.continuous,
        })),
    [rows],
  )

  const plan = useMutation({
    mutationFn: () =>
      api.power.plan({
        volts: Number(volts),
        circuitAmps: Number(circuitAmps),
        circuitCount: Number(circuitCount),
        loads,
      }),
  })
  const errors = fieldErrors(plan.error)

  const setRow = (id: number, patch: Partial<Row>) =>
    setRows((current) => current.map((row) => (row.id === id ? { ...row, ...patch } : row)))

  const result = plan.data
  const verdict = result ? VERDICTS[result.verdict] : null

  return (
    <Section
      titleId={headingId}
      title="Will the power hold?"
      icon={Plug}
      eyebrow="Power"
      description={
        <>
          What the venue's supply can carry, against what you mean to plug in. A load running three hours or more
          is sized at 125% of its draw, which is the same as keeping a breaker at 80% of its rating. A planning
          estimate, not an electrical design: a qualified electrician makes any tie-in to a venue's supply.
        </>
      }
    >
      <div className="space-y-8">
        <div>
          <h3 className="text-sm font-semibold text-ink">The supply</h3>
          <p className="mt-1 text-xs text-muted">
            {recordedAmps === null || recordedCount === null
              ? 'The recce has not recorded the board yet, so these are starting figures. Ask the owner what is on it, and how much of it you may use.'
              : 'Taken from the tech recce. Change them here to try a different board; nothing is saved.'}
          </p>
          <div className="mt-3 grid gap-4 sm:grid-cols-3">
            <SupplyField label="Volts" value={volts} onChange={setVolts} min={100} max={250} error={errors.volts} />
            <SupplyField
              label="Circuit rating (A)"
              value={circuitAmps}
              onChange={setCircuitAmps}
              min={1}
              max={400}
              error={errors.circuitAmps}
            />
            <SupplyField
              label="Circuits you may use"
              value={circuitCount}
              onChange={setCircuitCount}
              min={0}
              max={200}
              error={errors.circuitCount}
            />
          </div>
        </div>

        <div>
          <h3 className="text-sm font-semibold text-ink">The load list</h3>
          <p className="mt-1 text-xs text-muted">
            Your own kit and its wattage; CineScout does not guess what a lamp draws. Untick anything that will not
            be on for three hours or more.
          </p>
          <ul className="mt-3 space-y-3">
            {rows.map((row, index) => (
              <li key={row.id} className="grid gap-3 sm:grid-cols-[1fr_7rem_5rem_auto] sm:items-end">
                <LoadField label="Lamp or kit" hideLabel={index > 0}>
                  {(id) => (
                    <input
                      id={id}
                      type="text"
                      maxLength={80}
                      value={row.name}
                      placeholder="2k fresnel"
                      onChange={(e) => setRow(row.id, { name: e.target.value })}
                      className={inputClass}
                    />
                  )}
                </LoadField>
                <LoadField label="Watts each" hideLabel={index > 0}>
                  {(id) => (
                    <input
                      id={id}
                      type="number"
                      inputMode="numeric"
                      min={1}
                      max={100000}
                      value={row.watts}
                      placeholder="2000"
                      onChange={(e) => setRow(row.id, { watts: e.target.value })}
                      className={inputClass}
                    />
                  )}
                </LoadField>
                <LoadField label="How many" hideLabel={index > 0}>
                  {(id) => (
                    <input
                      id={id}
                      type="number"
                      inputMode="numeric"
                      min={1}
                      max={500}
                      value={row.quantity}
                      onChange={(e) => setRow(row.id, { quantity: e.target.value })}
                      className={inputClass}
                    />
                  )}
                </LoadField>
                <div className="flex items-center gap-3 pb-1">
                  <label className="flex items-center gap-2 text-sm text-muted">
                    <input
                      type="checkbox"
                      checked={row.continuous}
                      onChange={(e) => setRow(row.id, { continuous: e.target.checked })}
                      className="size-4 rounded border-line text-cue focus:ring-4 focus:ring-cue/25"
                    />
                    3 h+
                  </label>
                  <button
                    type="button"
                    onClick={() => setRows((current) => (current.length === 1 ? [emptyRow()] : current.filter((r) => r.id !== row.id)))}
                    className="rounded-lg p-2 text-muted hover:bg-tape hover:text-ink focus:ring-4 focus:ring-cue/25 focus:outline-none"
                    aria-label={`Remove ${row.name.trim() === '' ? `row ${index + 1}` : row.name}`}
                  >
                    <Trash2 className="size-4" aria-hidden />
                  </button>
                </div>
              </li>
            ))}
          </ul>
          <div className="mt-4 flex flex-wrap items-center gap-3">
            <Button variant="secondary" onClick={() => setRows((current) => [...current, emptyRow()])}>
              <Plus className="size-4" aria-hidden />
              Add kit
            </Button>
            <Button onClick={() => plan.mutate()} busy={plan.isPending} disabled={loads.length === 0}>
              Work it out
            </Button>
            {loads.length === 0 && <p className="text-xs text-muted">Add a lamp with a wattage first.</p>}
          </div>
        </div>

        {plan.isPending && <Spinner label="Working out the power" />}
        {plan.error !== null && <ErrorAlert error={plan.error} onRetry={() => plan.mutate()} />}

        {result && verdict && !plan.isPending && (
          <div className="space-y-4">
            <div className={`flex items-start gap-3 rounded-xl border p-4 ${verdict.tone}`}>
              <verdict.Icon className="mt-0.5 size-5 shrink-0" aria-hidden />
              <div>
                <p className="font-semibold">{verdict.label}</p>
                <p className="text-sm">
                  {kw(result.connectedWatts)} on the list, needing {result.requiredAmps} A
                  {result.availableAmps > 0 && ` of the ${result.availableAmps} A on the board`}
                  {result.shortfallWatts > 0 && `, short by ${kw(result.shortfallWatts)}`}.
                </p>
              </div>
            </div>
            <dl className="grid grid-cols-2 gap-4 sm:grid-cols-4">
              <Figure label="On the list" value={kw(result.connectedWatts)} />
              <Figure label="Running 3 h+" value={kw(result.continuousWatts)} />
              <Figure label="Supply needed" value={`${result.requiredAmps} A`} />
              <Figure label="Circuits filled" value={String(result.circuitsNeeded)} />
            </dl>
            <ul className="space-y-2 text-sm text-muted">
              {result.explanation.map((line) => (
                <li key={line} className="flex gap-2">
                  <span aria-hidden className="text-muted">
                    &bull;
                  </span>
                  <span>{line}</span>
                </li>
              ))}
            </ul>
          </div>
        )}
      </div>
    </Section>
  )
}

function Figure({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded-xl border border-line bg-ground p-3">
      <dt className="text-xs text-muted">{label}</dt>
      <dd className="mt-0.5 text-lg font-semibold text-ink tabular-nums">{value}</dd>
    </div>
  )
}

function SupplyField({
  label,
  value,
  onChange,
  min,
  max,
  error,
}: {
  label: string
  value: string
  onChange: (value: string) => void
  min: number
  max: number
  error?: string
}) {
  const id = useId()
  return (
    <div className="space-y-1.5">
      <label htmlFor={id}>{label}</label>
      <input
        id={id}
        type="number"
        inputMode="numeric"
        min={min}
        max={max}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? `${id}-error` : undefined}
        className={inputClass}
      />
      {error && (
        <p id={`${id}-error`} className="text-sm text-stop-ink">
          {error}
        </p>
      )}
    </div>
  )
}

/**
 * The label is shown above the first row only; later rows keep it for screen readers, so the grid stays
 * readable without leaving any field unlabelled. The field is given the id so the label really points at it.
 */
function LoadField({
  label,
  hideLabel,
  children,
}: {
  label: string
  hideLabel: boolean
  children: (id: string) => ReactNode
}) {
  const id = useId()
  return (
    <div className="space-y-1.5">
      <label htmlFor={id} className={hideLabel ? 'sr-only' : undefined}>
        {label}
      </label>
      {children(id)}
    </div>
  )
}
