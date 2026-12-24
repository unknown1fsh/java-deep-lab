import { Workflow } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/ui/panel'
import type { TraceEvent } from '@/types/trace'

export type PipelineOutcome = 'PASSED' | 'DROPPED' | 'MAPPED' | 'BUFFERED' | 'EMITTED'

export interface PipelineElement {
  index: number
  value: string
}

export interface PipelineCall {
  seq: number
  stageIndex: number
  elementIndex: number
  value: string
  outcome: PipelineOutcome
}

/** The shape the backend puts in `event.data.pipeline` for the Stream pipeline lab (issue #95). */
export interface PipelineData {
  stages: string[]
  elements: PipelineElement[]
  calls: PipelineCall[]
  result: string
  totalCalls: number
  untouchedElements: number
}

const OUTCOME_STYLE: Record<PipelineOutcome, { badge: string; symbol: string }> = {
  PASSED: { badge: 'border-ok/50 bg-ok/10 text-ok', symbol: '✓' },
  DROPPED: { badge: 'border-err/50 bg-err/10 text-err', symbol: '✕' },
  MAPPED: { badge: 'border-accent-2/50 bg-accent-2/10 text-accent-2', symbol: '→' },
  BUFFERED: { badge: 'border-warn/50 bg-warn/10 text-warn', symbol: '⧗' },
  EMITTED: { badge: 'border-accent/50 bg-accent/10 text-accent', symbol: '●' },
}

function isPipelineOutcome(value: unknown): value is PipelineOutcome {
  return typeof value === 'string' && Object.prototype.hasOwnProperty.call(OUTCOME_STYLE, value)
}

function isPipelineData(value: unknown): value is PipelineData {
  const v = value as PipelineData | null
  return (
    !!v &&
    Array.isArray(v.stages) &&
    v.stages.every((s) => typeof s === 'string') &&
    Array.isArray(v.elements) &&
    v.elements.every((e) => !!e && typeof e.index === 'number' && typeof e.value === 'string') &&
    Array.isArray(v.calls) &&
    v.calls.every(
      (c) =>
        !!c &&
        typeof c.seq === 'number' &&
        typeof c.stageIndex === 'number' &&
        typeof c.elementIndex === 'number' &&
        typeof c.value === 'string' &&
        isPipelineOutcome(c.outcome),
    ) &&
    typeof v.result === 'string' &&
    typeof v.totalCalls === 'number' &&
    typeof v.untouchedElements === 'number'
  )
}

/** The pipeline data at the current event: the last snapshot at or before it, so stepping through other events keeps it. */
export function pipelineAt(events: TraceEvent[], index: number): { event: TraceEvent; pipeline: PipelineData } | null {
  for (let i = Math.min(index, events.length - 1); i >= 0; i--) {
    const pipeline = events[i].data?.pipeline
    if (isPipelineData(pipeline)) return { event: events[i], pipeline }
  }
  return null
}

export function PipelineView({ events, index }: { events: TraceEvent[]; index: number }) {
  const { t } = useTranslation('lab')
  const found = pipelineAt(events, index)
  if (!found) {
    return (
      <EmptyState icon={<Workflow />} title={t('pipeline.emptyTitle')}>
        {t('pipeline.emptyBody')}
      </EmptyState>
    )
  }

  const { event, pipeline } = found
  const stageIndices = pipeline.stages.map((_, stageIndex) => stageIndex).slice(1)
  const callsByCell = new Map<string, PipelineCall[]>()
  for (const call of pipeline.calls) {
    const key = `${call.elementIndex}:${call.stageIndex}`
    const existing = callsByCell.get(key)
    if (existing) {
      existing.push(call)
    } else {
      callsByCell.set(key, [call])
    }
  }

  return (
    <div className="space-y-3 p-3 text-xs">
      <p className="font-semibold">{event.title}</p>

      <dl className="grid grid-cols-3 gap-1.5 font-mono text-[11px]">
        <div className="rounded-md border border-border bg-surface-2 px-2 py-1">
          <dt className="font-sans text-[10px] text-muted">{t('pipeline.totalCalls')}</dt>
          <dd data-testid="pipeline-total-calls" className="font-semibold">
            {pipeline.totalCalls}
          </dd>
        </div>
        <div className="rounded-md border border-border bg-surface-2 px-2 py-1">
          <dt className="font-sans text-[10px] text-muted">{t('pipeline.untouched')}</dt>
          <dd data-testid="pipeline-untouched" className="font-semibold">
            {pipeline.untouchedElements}
          </dd>
        </div>
        <div className="rounded-md border border-border bg-surface-2 px-2 py-1">
          <dt className="font-sans text-[10px] text-muted">{t('pipeline.result')}</dt>
          <dd data-testid="pipeline-result" className="break-all font-semibold">
            {pipeline.result || '—'}
          </dd>
        </div>
      </dl>

      {pipeline.totalCalls === 0 && (
        <div
          data-testid="pipeline-lazy"
          role="status"
          className="flex items-center gap-1.5 rounded-md border border-warn/60 bg-warn/10 px-2.5 py-1.5 text-[11px] leading-relaxed font-medium text-warn"
        >
          <span aria-hidden>⏸</span>
          <span>{t('pipeline.lazyNotice')}</span>
        </div>
      )}

      {stageIndices.length > 0 && (
        <div className="overflow-x-auto rounded-md border border-border bg-surface-2/40">
          <table className="w-full border-collapse text-left text-[11px]">
            <caption className="sr-only">{t('pipeline.caption')}</caption>
            <thead>
              <tr className="border-b border-border bg-surface-2">
                <th scope="col" className="px-2 py-1.5 font-sans text-[10px] font-semibold text-muted uppercase">
                  {t('pipeline.element')}
                </th>
                {stageIndices.map((stageIndex) => (
                  <th
                    key={stageIndex}
                    scope="col"
                    className="border-l border-border/60 px-2 py-1.5 font-mono text-[10px] font-semibold whitespace-nowrap text-text"
                  >
                    {pipeline.stages[stageIndex]}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-border/60">
              {pipeline.elements.map((element) => (
                <tr key={element.index} className="bg-surface">
                  <th
                    scope="row"
                    className="bg-surface-2/60 px-2 py-1.5 font-mono text-[11px] font-semibold whitespace-nowrap text-text"
                  >
                    {element.value}
                  </th>
                  {stageIndices.map((stageIndex) => {
                    const cellCalls = callsByCell.get(`${element.index}:${stageIndex}`)
                    return (
                      <td
                        key={stageIndex}
                        data-testid={`pipeline-cell-${element.index}-${stageIndex}`}
                        className="border-l border-border/60 px-2 py-1.5 align-middle"
                      >
                        {!cellCalls || cellCalls.length === 0 ? (
                          <span className="font-mono text-muted">
                            <span className="sr-only">{t('pipeline.unreached')}</span>
                            <span aria-hidden>—</span>
                          </span>
                        ) : (
                          <div className="flex flex-col gap-1">
                            {cellCalls.map((call) => {
                              const style = OUTCOME_STYLE[call.outcome]
                              const outcomeLabel = t(`pipeline.outcomes.${call.outcome}`)
                              return (
                                <div
                                  key={call.seq}
                                  title={`#${call.seq} · ${outcomeLabel} (${call.value})`}
                                  className="flex flex-wrap items-center gap-1"
                                >
                                  <span className="font-mono text-[10px] font-semibold text-muted">#{call.seq}</span>
                                  <span
                                    className={`inline-flex items-center gap-0.5 rounded border px-1 py-px font-mono text-[10px] leading-4 font-medium whitespace-nowrap ${style.badge}`}
                                  >
                                    <span aria-hidden>{style.symbol}</span>
                                    <span>{outcomeLabel}</span>
                                  </span>
                                  {call.outcome === 'MAPPED' && (
                                    <span className="font-mono text-[10px] text-text">{call.value}</span>
                                  )}
                                </div>
                              )
                            })}
                          </div>
                        )}
                      </td>
                    )
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {event.explanation && <p className="leading-relaxed">{event.explanation}</p>}
      <p className="text-[11px] text-muted">{t('pipeline.legend')}</p>
    </div>
  )
}
