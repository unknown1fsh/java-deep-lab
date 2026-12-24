import { GitFork } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/ui/panel'
import type { TraceEvent } from '@/types/trace'

export type ThreadAction = 'START' | 'READ' | 'WAIT' | 'WRITE' | 'LOCK' | 'UNLOCK' | 'CAS' | 'END'

export interface ThreadLane {
  name: string
}

export interface ThreadStep {
  seq: number
  lane: string
  action: ThreadAction
  value?: string | null
  note?: string | null
}

/** The shape the backend puts in `event.data.threads` for the race-condition lab (issue #101). */
export interface ThreadsData {
  lanes: ThreadLane[]
  steps: ThreadStep[]
  expected: string
  actual: string
  lostUpdates: number
}

const ACTION_STYLE: Record<ThreadAction, { badge: string; symbol: string }> = {
  START: { badge: 'border-muted/50 bg-muted/10 text-muted', symbol: '▸' },
  READ: { badge: 'border-accent-2/50 bg-accent-2/10 text-accent-2', symbol: '←' },
  WAIT: { badge: 'border-warn/50 bg-warn/10 text-warn', symbol: '⧗' },
  WRITE: { badge: 'border-accent/50 bg-accent/10 text-accent', symbol: '→' },
  LOCK: { badge: 'border-ok/50 bg-ok/10 text-ok', symbol: '◆' },
  UNLOCK: { badge: 'border-muted/50 bg-muted/10 text-muted', symbol: '◇' },
  CAS: { badge: 'border-ok/50 bg-ok/10 text-ok', symbol: '⇄' },
  END: { badge: 'border-muted/50 bg-muted/10 text-muted', symbol: '■' },
}

function isThreadAction(value: unknown): value is ThreadAction {
  return typeof value === 'string' && Object.prototype.hasOwnProperty.call(ACTION_STYLE, value)
}

function isThreadsData(value: unknown): value is ThreadsData {
  const v = value as ThreadsData | null
  return (
    !!v &&
    Array.isArray(v.lanes) &&
    v.lanes.every((l) => !!l && typeof l.name === 'string') &&
    Array.isArray(v.steps) &&
    v.steps.every(
      (s) =>
        !!s &&
        typeof s.seq === 'number' &&
        typeof s.lane === 'string' &&
        isThreadAction(s.action) &&
        (s.value === undefined || s.value === null || typeof s.value === 'string') &&
        (s.note === undefined || s.note === null || typeof s.note === 'string'),
    ) &&
    typeof v.expected === 'string' &&
    typeof v.actual === 'string' &&
    typeof v.lostUpdates === 'number'
  )
}

/** The threads snapshot at the current event: the last one at or before it, so stepping through other events keeps it. */
export function threadsAt(events: TraceEvent[], index: number): { event: TraceEvent; threads: ThreadsData } | null {
  for (let i = Math.min(index, events.length - 1); i >= 0; i--) {
    const threads = events[i].data?.threads
    if (isThreadsData(threads)) return { event: events[i], threads }
  }
  return null
}

/** Finds seq numbers of WRITE steps whose value matches an earlier WRITE from another lane. */
function findLostWriteSeqs(sortedSteps: ThreadStep[]): Set<number> {
  const lost = new Set<number>()
  const writtenByValue = new Map<string, Set<string>>()

  for (const step of sortedSteps) {
    if (step.action !== 'WRITE' || step.value === undefined || step.value === null || step.value === '') {
      continue
    }
    const priorLanes = writtenByValue.get(step.value)
    if (priorLanes) {
      for (const priorLane of priorLanes) {
        if (priorLane !== step.lane) {
          lost.add(step.seq)
          break
        }
      }
      priorLanes.add(step.lane)
    } else {
      writtenByValue.set(step.value, new Set([step.lane]))
    }
  }

  return lost
}

export function ThreadView({ events, index }: { events: TraceEvent[]; index: number }) {
  const { t } = useTranslation('lab')
  const found = threadsAt(events, index)
  if (!found) {
    return (
      <EmptyState icon={<GitFork />} title={t('threads.emptyTitle')}>
        {t('threads.emptyBody')}
      </EmptyState>
    )
  }

  const { event, threads } = found
  const sortedSteps = [...threads.steps].sort((a, b) => a.seq - b.seq)
  const lostSeqs = findLostWriteSeqs(sortedSteps)
  const hasRace = threads.lostUpdates > 0

  return (
    <div className="space-y-3 p-3 text-xs">
      <p className="font-semibold">{event.title}</p>

      <dl className="grid grid-cols-3 gap-1.5 font-mono text-[11px]">
        <div className="rounded-md border border-border bg-surface-2 px-2 py-1">
          <dt className="font-sans text-[10px] text-muted">{t('threads.expected')}</dt>
          <dd data-testid="threads-expected" className="break-all font-semibold">
            {threads.expected || '—'}
          </dd>
        </div>
        <div className={`rounded-md border px-2 py-1 ${hasRace ? 'border-err/60 bg-err/10' : 'border-border bg-surface-2'}`}>
          <dt className="font-sans text-[10px] text-muted">{t('threads.actual')}</dt>
          <dd
            data-testid="threads-actual"
            className={`break-all font-semibold ${hasRace ? 'text-err' : threads.actual === threads.expected ? 'text-ok' : ''}`}
          >
            {threads.actual || '—'}
          </dd>
        </div>
        <div className={`rounded-md border px-2 py-1 ${hasRace ? 'border-err/60 bg-err/10' : 'border-border bg-surface-2'}`}>
          <dt className="font-sans text-[10px] text-muted">{t('threads.lostUpdates')}</dt>
          <dd data-testid="threads-lost" className={`font-semibold ${hasRace ? 'text-err' : 'text-ok'}`}>
            {threads.lostUpdates}
          </dd>
        </div>
      </dl>

      {hasRace && (
        <div
          data-testid="threads-race-banner"
          role="status"
          className="flex items-center gap-1.5 rounded-md border border-err/60 bg-err/10 px-2.5 py-1.5 text-[11px] leading-relaxed font-medium text-err"
        >
          <span aria-hidden>⚠</span>
          <span>
            {t('threads.raceBanner', {
              count: threads.lostUpdates,
              expected: threads.expected,
              actual: threads.actual,
            })}
          </span>
        </div>
      )}

      {threads.lanes.length > 0 && (
        <div className="overflow-x-auto rounded-md border border-border bg-surface-2/40">
          <table className="w-full border-collapse text-left text-[11px]">
            <caption className="sr-only">{t('threads.caption')}</caption>
            <thead>
              <tr className="border-b border-border bg-surface-2">
                <th scope="col" className="px-2 py-1.5 font-sans text-[10px] font-semibold text-muted uppercase">
                  {t('threads.step')}
                </th>
                {threads.lanes.map((lane) => (
                  <th
                    key={lane.name}
                    scope="col"
                    className="border-l border-border/60 px-2 py-1.5 font-mono text-[10px] font-semibold whitespace-nowrap text-text"
                  >
                    {lane.name}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-border/60">
              {sortedSteps.map((step) => {
                const isLost = lostSeqs.has(step.seq)
                const style = ACTION_STYLE[step.action]
                const actionLabel = t(`threads.actions.${step.action}`)
                return (
                  <tr key={step.seq} className="bg-surface">
                    <th
                      scope="row"
                      className="bg-surface-2/60 px-2 py-1.5 font-mono text-[11px] font-semibold tabular-nums whitespace-nowrap text-muted"
                    >
                      {step.seq}
                    </th>
                    {threads.lanes.map((lane) => {
                      if (lane.name !== step.lane) {
                        return <td key={lane.name} className="border-l border-border/60 px-2 py-1.5" />
                      }
                      return (
                        <td
                          key={lane.name}
                          data-testid={`thread-step-${step.seq}`}
                          className={`border-l border-border/60 px-2 py-1.5 align-top ${isLost ? 'bg-err/10' : ''}`}
                        >
                          <div className="flex flex-col gap-0.5">
                            <div className="flex flex-wrap items-center gap-1">
                              <span
                                className={`inline-flex items-center gap-0.5 rounded border px-1 py-px font-mono text-[10px] leading-4 font-medium whitespace-nowrap ${style.badge}`}
                              >
                                <span aria-hidden>{style.symbol}</span>
                                <span>{actionLabel}</span>
                              </span>
                              {step.value !== undefined && step.value !== null && step.value !== '' && (
                                <span className="font-mono text-[11px] font-semibold text-text">{step.value}</span>
                              )}
                              {isLost && (
                                <span
                                  data-testid={`thread-lost-${step.seq}`}
                                  className="inline-flex items-center gap-0.5 rounded border border-err/50 bg-err/10 px-1 py-px font-mono text-[10px] leading-4 font-medium whitespace-nowrap text-err"
                                >
                                  <span aria-hidden>✕</span>
                                  <span>{t('threads.lostUpdate')}</span>
                                </span>
                              )}
                            </div>
                            {step.note && <span className="text-[10px] leading-snug text-muted">{step.note}</span>}
                          </div>
                        </td>
                      )
                    })}
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}

      {event.explanation && <p className="leading-relaxed">{event.explanation}</p>}
      <p className="text-[11px] text-muted">{t('threads.legend')}</p>
    </div>
  )
}
