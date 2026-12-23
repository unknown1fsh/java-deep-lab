import { MemoryStick } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/ui/panel'
import type { TraceEvent } from '@/types/trace'

/** The shape the backend's memory probe puts in `event.data.memory` (issue #79). */
export interface MemorySnapshot {
  frames: { name: string; variables: { name: string; ref: string }[] }[]
  objects: { ref: string; type: string; value: string }[]
}

// One colour per object; the letter next to it carries the same meaning, so colour is never the only signal.
const TONES = [
  'text-accent border-accent/60',
  'text-accent-2 border-accent-2/60',
  'text-ok border-ok/60',
  'text-warn border-warn/60',
  'text-sim border-sim/60',
]

/** `event.data.comparison` of the String pool and Integer cache lab (issue #84). */
interface Comparison {
  sameReference: boolean
  equal: boolean
}

function isComparison(value: unknown): value is Comparison {
  const v = value as Comparison | null
  return !!v && typeof v.sameReference === 'boolean' && typeof v.equal === 'boolean'
}

function isSnapshot(value: unknown): value is MemorySnapshot {
  const v = value as MemorySnapshot | null
  return !!v && Array.isArray(v.frames) && Array.isArray(v.objects)
}

/** The memory at the current event: the last snapshot at or before it, so stepping through other events keeps it. */
export function memoryAt(events: TraceEvent[], index: number): { event: TraceEvent; memory: MemorySnapshot } | null {
  for (let i = Math.min(index, events.length - 1); i >= 0; i--) {
    const memory = events[i].data?.memory
    if (isSnapshot(memory)) return { event: events[i], memory }
  }
  return null
}

export function MemoryView({ events, index }: { events: TraceEvent[]; index: number }) {
  const { t } = useTranslation('lab')
  const found = memoryAt(events, index)
  if (!found) {
    return (
      <EmptyState icon={<MemoryStick />} title={t('memory.emptyTitle')}>
        {t('memory.emptyBody')}
      </EmptyState>
    )
  }
  const { event, memory } = found
  const comparison = isComparison(event.data?.comparison) ? event.data.comparison : null
  const label = new Map(
    memory.objects.map((o, i) => [o.ref, { letter: String.fromCharCode(65 + i), tone: TONES[i % TONES.length] }]),
  )
  const tag = (ref: string) => {
    const l = label.get(ref)
    return (
      <span
        className={`rounded border px-1 font-mono font-semibold ${l?.tone ?? 'border-border text-muted'}`}
        title={`ref ${ref}`}
      >
        {l?.letter ?? '?'}
      </span>
    )
  }
  return (
    <div className="space-y-3 p-3 text-xs" aria-label={t('memory.label')}>
      <p className="font-semibold">{event.title}</p>
      {comparison && (
        <dl className="flex gap-2 font-mono" aria-label={t('memory.comparison')}>
          {(
            [
              ['left == right', comparison.sameReference],
              ['left.equals(right)', comparison.equal],
            ] as const
          ).map(([label, value]) => (
            <div
              key={label}
              className={`flex gap-1.5 rounded-md border px-2 py-1 ${value ? 'border-ok/60 text-ok' : 'border-err/60 text-err'}`}
            >
              <dt>{label}</dt>
              <dd className="font-semibold">{String(value)}</dd>
            </div>
          ))}
        </dl>
      )}
      <div className="grid grid-cols-2 gap-3">
        <section>
          <p className="mb-1 text-[11px] font-semibold text-muted uppercase">{t('memory.stack')}</p>
          <ol className="space-y-2">
            {[...memory.frames].reverse().map((frame) => (
              <li
                key={frame.name}
                className="rounded-md border border-border bg-surface-2 p-2"
                data-testid={`frame-${frame.name}`}
              >
                <p className="mb-1 font-mono text-[11px] text-muted">{frame.name}()</p>
                <ul className="space-y-1">
                  {frame.variables.map((v) => (
                    <li key={v.name} className="flex items-center gap-1.5 font-mono">
                      <span>{v.name}</span>
                      <span aria-hidden>→</span>
                      <span className="sr-only">{t('memory.pointsTo')}</span>
                      {tag(v.ref)}
                    </li>
                  ))}
                </ul>
              </li>
            ))}
          </ol>
        </section>
        <section>
          <p className="mb-1 text-[11px] font-semibold text-muted uppercase">{t('memory.heap')}</p>
          <ul className="space-y-2">
            {memory.objects.map((o) => (
              <li key={o.ref} className="flex items-center gap-1.5 rounded-md border border-border bg-surface-2 p-2 font-mono">
                {tag(o.ref)}
                <span className="text-muted">{o.type}</span>
                <span>"{o.value}"</span>
              </li>
            ))}
          </ul>
        </section>
      </div>
      {event.explanation && <p className="leading-relaxed">{event.explanation}</p>}
      <p className="text-[11px] text-muted">{t('memory.legend')}</p>
    </div>
  )
}
