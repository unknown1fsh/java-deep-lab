import { Calculator } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/ui/panel'
import type { TraceEvent } from '@/types/trace'

/** One line of `event.data.calculations` from the BigDecimal money lab (issue #86). */
export interface Calculation {
  expression: string
  type: string
  value: string
  expected: string | null
  /** `value === expected`, or null when the line only informs. */
  exact: boolean | null
}

function isCalculations(value: unknown): value is Calculation[] {
  return (
    Array.isArray(value) &&
    value.every((c) => !!c && typeof (c as Calculation).expression === 'string' && typeof (c as Calculation).value === 'string')
  )
}

/** The calculations at the current event: the last ones at or before it, so stepping through other events keeps them. */
export function calculationsAt(events: TraceEvent[], index: number): { event: TraceEvent; calculations: Calculation[] } | null {
  for (let i = Math.min(index, events.length - 1); i >= 0; i--) {
    const calculations = events[i].data?.calculations
    if (isCalculations(calculations)) return { event: events[i], calculations }
  }
  return null
}

export function CalculationView({ events, index }: { events: TraceEvent[]; index: number }) {
  const { t } = useTranslation('lab')
  const found = calculationsAt(events, index)
  if (!found) {
    return (
      <EmptyState icon={<Calculator />} title={t('calc.emptyTitle')}>
        {t('calc.emptyBody')}
      </EmptyState>
    )
  }
  const { event, calculations } = found
  return (
    <div className="space-y-3 p-3 text-xs">
      <p className="font-semibold">{event.title}</p>
      <ol className="space-y-2" aria-label={t('calc.label')}>
        {calculations.map((c, i) => {
          const tone = c.exact === false ? 'border-err/60' : c.exact ? 'border-ok/60' : 'border-border'
          return (
            <li key={i} className={`rounded-md border bg-surface-2 p-2 ${tone}`} data-testid={`calc-${i}`}>
              <code className="block font-mono text-[11px] break-all text-muted">{c.expression}</code>
              <dl className="mt-1 grid grid-cols-[auto_1fr] gap-x-2 gap-y-0.5 font-mono">
                <dt className="text-muted">{t('calc.value')}</dt>
                <dd className={`break-all font-semibold ${c.exact === false ? 'text-err' : c.exact ? 'text-ok' : ''}`}>
                  {c.value} <span className="font-normal text-muted">({c.type})</span>
                </dd>
                {c.expected !== null && (
                  <>
                    <dt className="text-muted">{t('calc.expected')}</dt>
                    <dd>
                      {c.expected}{' '}
                      <span className={c.exact ? 'text-ok' : 'text-err'}>
                        {c.exact ? `✓ ${t('calc.match')}` : `✗ ${t('calc.mismatch')}`}
                      </span>
                    </dd>
                  </>
                )}
              </dl>
            </li>
          )
        })}
      </ol>
      {event.explanation && <p className="leading-relaxed">{event.explanation}</p>}
      <p className="text-[11px] text-muted">{t('calc.legend')}</p>
    </div>
  )
}
