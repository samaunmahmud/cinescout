import { useState } from 'react'
import { CircleHelp, Truck, TriangleAlert, Ruler } from 'lucide-react'
import type { MoveClearance } from '../api/types'

const LOOK: Record<MoveClearance['verdict'], { tone: string; label: string }> = {
  BLOCKED: { tone: 'text-stop-ink', label: "Won't fit" },
  TIGHT: { tone: 'text-stop-ink', label: 'Tight' },
  UNKNOWN: { tone: 'text-muted', label: 'Not known' },
  CLEAR: { tone: 'text-graphite', label: 'Fits' },
}

/**
 * Whether the unit's vehicles fit along one company move.
 *
 * <p>The worst verdict is on the line, because a producer reading a schedule needs the one that
 * stops the day, not a list. Everything found opens underneath.
 *
 * <p>A move that was not checked shows nothing at all rather than a reassuring tick: the one thing
 * this must never do is let silence read as a clear road.
 */
export function TruckClearance({ clearance, sheet = false }: { clearance: MoveClearance; sheet?: boolean }) {
  const [open, setOpen] = useState(false)
  const look = LOOK[clearance.verdict]
  const worrying = clearance.verdict === 'BLOCKED' || clearance.verdict === 'TIGHT'

  if (sheet) {
    // The call sheet is read on paper at six in the morning, so only the thing that stops the day
    // goes on it, spelt out rather than flagged.
    if (!worrying) return null
    return (
      <p className="mt-0.5 font-bold">
        ! {clearance.text}
        {clearance.limits
          .filter((limit) => limit.verdict === 'BLOCKED' || limit.verdict === 'TIGHT')
          .map((limit) => ` ${limit.text}`)
          .join('')}
      </p>
    )
  }

  return (
    <div className="mt-1">
      <button
        type="button"
        onClick={() => setOpen(!open)}
        aria-expanded={open}
        className={`flex items-start gap-1.5 text-left text-xs ${look.tone} hover:underline`}
      >
        {worrying ? (
          <TriangleAlert aria-hidden className="mt-0.5 size-3.5 shrink-0" />
        ) : clearance.verdict === 'UNKNOWN' ? (
          <CircleHelp aria-hidden className="mt-0.5 size-3.5 shrink-0" />
        ) : (
          <Truck aria-hidden className="mt-0.5 size-3.5 shrink-0" />
        )}
        <span>
          <strong className="font-semibold">{look.label}:</strong> {clearance.text}
          {clearance.found > 0 && <> {open ? 'Hide' : 'Show'} the {clearance.found}.</>}
        </span>
      </button>

      {open && clearance.found > 0 && (
        <ul className="mt-1 space-y-1 border-l-2 border-line-soft pl-3 text-xs text-muted">
          {clearance.limits.map((limit) => (
            <li key={`${limit.latitude},${limit.longitude},${limit.sort}`} className="flex items-start gap-1.5">
              <Ruler aria-hidden className="mt-0.5 size-3 shrink-0" />
              <span>
                <span className={LOOK[limit.verdict].tone}>{limit.text}</span>{' '}
                <a
                  className="underline"
                  href={`https://www.openstreetmap.org/?mlat=${limit.latitude}&mlon=${limit.longitude}#map=18/${limit.latitude}/${limit.longitude}`}
                  target="_blank"
                  rel="noreferrer"
                >
                  See it on the map
                </a>
                {limit.physical && <> (the structure, not a sign)</>}
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
