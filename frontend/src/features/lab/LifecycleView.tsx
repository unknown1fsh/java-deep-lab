import { useId } from 'react'
import { Workflow } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/ui/panel'
import { cn } from '@/lib/utils'
import type { TraceEvent } from '@/types/trace'

export type LifecycleOperation = 'new' | 'persist' | 'flush' | 'detach' | 'merge' | 'remove' | 'clear' | 'find' | 'change'

export type LifecycleState = 'TRANSIENT' | 'MANAGED' | 'DETACHED' | 'REMOVED'

export interface LifecycleStep {
  seq: number
  operation: LifecycleOperation
  state: LifecycleState
  contains: boolean
  id: string | null
  note?: string | null
}

/** The shape the backend puts in `event.data.lifecycle` for the JPA entity lifecycle lab (issue #114). */
export interface LifecycleData {
  entity: string
  steps: LifecycleStep[]
  current: LifecycleState
}

const VALID_OPERATIONS: ReadonlySet<string> = new Set<LifecycleOperation>([
  'new',
  'persist',
  'flush',
  'detach',
  'merge',
  'remove',
  'clear',
  'find',
  'change',
])

const STATE_ORDER: readonly LifecycleState[] = ['TRANSIENT', 'MANAGED', 'DETACHED', 'REMOVED']

const STATE_STYLE: Record<
  LifecycleState,
  {
    badge: string
    activeRect: string
    activeDot: string
    activeText: string
    box: { x: number; y: number; w: number; h: number }
  }
> = {
  TRANSIENT: {
    badge: 'border-accent-2/50 bg-accent-2/10 text-accent-2',
    activeRect: 'fill-accent-2/15 stroke-accent-2',
    activeDot: 'fill-accent-2',
    activeText: 'fill-accent-2',
    box: { x: 160, y: 14, w: 120, h: 42 },
  },
  MANAGED: {
    badge: 'border-ok/50 bg-ok/10 text-ok',
    activeRect: 'fill-ok/15 stroke-ok',
    activeDot: 'fill-ok',
    activeText: 'fill-ok',
    box: { x: 160, y: 114, w: 120, h: 44 },
  },
  DETACHED: {
    badge: 'border-warn/50 bg-warn/10 text-warn',
    activeRect: 'fill-warn/15 stroke-warn',
    activeDot: 'fill-warn',
    activeText: 'fill-warn',
    box: { x: 24, y: 218, w: 120, h: 42 },
  },
  REMOVED: {
    badge: 'border-err/50 bg-err/10 text-err',
    activeRect: 'fill-err/15 stroke-err',
    activeDot: 'fill-err',
    activeText: 'fill-err',
    box: { x: 296, y: 218, w: 120, h: 42 },
  },
}

interface TransitionSpec {
  id: string
  from: LifecycleState
  to: LifecycleState
  label: string
  path: string
  labelX: number
  labelY: number
  anchor: 'start' | 'middle' | 'end'
}

const TRANSITIONS: readonly TransitionSpec[] = [
  {
    id: 'transient-managed',
    from: 'TRANSIENT',
    to: 'MANAGED',
    label: 'persist',
    path: 'M 220 56 L 220 109',
    labelX: 228,
    labelY: 87,
    anchor: 'start',
  },
  {
    id: 'managed-detached',
    from: 'MANAGED',
    to: 'DETACHED',
    label: 'detach/clear',
    path: 'M 160 136 Q 74 140 68 213',
    labelX: 82,
    labelY: 156,
    anchor: 'end',
  },
  {
    id: 'detached-managed',
    from: 'DETACHED',
    to: 'MANAGED',
    label: 'merge',
    path: 'M 116 218 Q 178 206 194 163',
    labelX: 176,
    labelY: 209,
    anchor: 'middle',
  },
  {
    id: 'managed-removed',
    from: 'MANAGED',
    to: 'REMOVED',
    label: 'remove',
    path: 'M 280 136 Q 366 140 372 213',
    labelX: 358,
    labelY: 156,
    anchor: 'start',
  },
  {
    id: 'removed-managed',
    from: 'REMOVED',
    to: 'MANAGED',
    label: 'persist',
    path: 'M 324 218 Q 262 206 246 163',
    labelX: 264,
    labelY: 209,
    anchor: 'middle',
  },
]

function isLifecycleState(value: unknown): value is LifecycleState {
  return typeof value === 'string' && Object.prototype.hasOwnProperty.call(STATE_STYLE, value)
}

function isLifecycleOperation(value: unknown): value is LifecycleOperation {
  return typeof value === 'string' && VALID_OPERATIONS.has(value)
}

function isLifecycleStep(value: unknown): value is LifecycleStep {
  if (!value || typeof value !== 'object') return false
  const s = value as Record<string, unknown>
  return (
    typeof s.seq === 'number' &&
    Number.isFinite(s.seq) &&
    isLifecycleOperation(s.operation) &&
    isLifecycleState(s.state) &&
    typeof s.contains === 'boolean' &&
    (s.id === null || typeof s.id === 'string') &&
    (s.note === undefined || s.note === null || typeof s.note === 'string')
  )
}

function isLifecycleData(value: unknown): value is LifecycleData {
  if (!value || typeof value !== 'object') return false
  const v = value as Record<string, unknown>
  return typeof v.entity === 'string' && isLifecycleState(v.current) && Array.isArray(v.steps) && v.steps.every(isLifecycleStep)
}

/** The lifecycle snapshot at the current event: the last valid one at or before index, so stepping through other events keeps it. */
export function lifecycleAt(events: TraceEvent[], index: number): { event: TraceEvent; lifecycle: LifecycleData } | null {
  for (let i = Math.min(index, events.length - 1); i >= 0; i--) {
    const lifecycle = events[i]?.data?.lifecycle
    if (isLifecycleData(lifecycle)) return { event: events[i], lifecycle }
  }
  return null
}

export function LifecycleView({ events, index }: { events: TraceEvent[]; index: number }) {
  const { t } = useTranslation('lab')
  const markerBaseId = useId()
  const found = lifecycleAt(events, index)

  if (!found) {
    return (
      <EmptyState icon={<Workflow />} title={t('lifecycle.emptyTitle')}>
        {t('lifecycle.emptyBody')}
      </EmptyState>
    )
  }

  const { event, lifecycle } = found
  const sortedSteps = [...lifecycle.steps].sort((a, b) => a.seq - b.seq)
  const latestStep = sortedSteps.length > 0 ? sortedSteps[sortedSteps.length - 1] : null
  const previousStep = sortedSteps.length > 1 ? sortedSteps[sortedSteps.length - 2] : null
  const currentStyle = STATE_STYLE[lifecycle.current]

  const arrowId = `${markerBaseId}-arrow`
  const activeArrowId = `${markerBaseId}-arrow-active`

  return (
    <div className="space-y-3 p-3 text-xs">
      <p className="font-semibold">{event.title}</p>

      <dl className="grid grid-cols-2 gap-1.5 font-mono text-[11px]">
        <div className="rounded-md border border-border bg-surface-2 px-2 py-1">
          <dt className="font-sans text-[10px] text-muted">{t('lifecycle.entity')}</dt>
          <dd data-testid="lifecycle-entity" className="truncate font-semibold text-text">
            {lifecycle.entity}
          </dd>
        </div>
        <div className="rounded-md border border-border bg-surface-2 px-2 py-1">
          <dt className="font-sans text-[10px] text-muted">{t('lifecycle.currentState')}</dt>
          <dd data-testid="lifecycle-current">
            <span
              className={cn(
                'inline-flex items-center rounded border px-1 py-px font-mono text-[10px] leading-4 font-semibold',
                currentStyle.badge,
              )}
            >
              {lifecycle.current}
            </span>
          </dd>
        </div>
      </dl>

      <div className="rounded-md border border-border bg-surface-2/40 p-2">
        <svg
          role="img"
          aria-label={t('lifecycle.diagramAria', { entity: lifecycle.entity, state: lifecycle.current })}
          viewBox="0 0 440 276"
          className="h-auto w-full select-none"
        >
          <defs>
            <marker
              id={arrowId}
              viewBox="0 0 10 10"
              refX="8"
              refY="5"
              markerWidth="6"
              markerHeight="6"
              orient="auto-start-reverse"
            >
              <path d="M 0 1.5 L 8.5 5 L 0 8.5 z" className="fill-muted" />
            </marker>
            <marker
              id={activeArrowId}
              viewBox="0 0 10 10"
              refX="8"
              refY="5"
              markerWidth="6"
              markerHeight="6"
              orient="auto-start-reverse"
            >
              <path d="M 0 1.5 L 8.5 5 L 0 8.5 z" className="fill-accent" />
            </marker>
          </defs>

          {TRANSITIONS.map((tr) => {
            const isActiveTransition =
              previousStep !== null &&
              latestStep !== null &&
              previousStep.state === tr.from &&
              latestStep.state === tr.to &&
              latestStep.state === lifecycle.current
            return (
              <g key={tr.id}>
                <path
                  d={tr.path}
                  fill="none"
                  strokeWidth={isActiveTransition ? 2 : 1.35}
                  markerEnd={`url(#${isActiveTransition ? activeArrowId : arrowId})`}
                  className={isActiveTransition ? 'stroke-accent' : 'stroke-muted/70'}
                />
                <text
                  x={tr.labelX}
                  y={tr.labelY}
                  textAnchor={tr.anchor}
                  className={cn('font-mono text-[10px]', isActiveTransition ? 'fill-accent font-semibold' : 'fill-muted')}
                >
                  {tr.label}
                </text>
              </g>
            )
          })}

          {STATE_ORDER.map((state) => {
            const style = STATE_STYLE[state]
            const { x, y, w, h } = style.box
            const isCurrent = lifecycle.current === state
            return (
              <g key={state} data-testid={`lifecycle-state-${state}`} data-current={isCurrent ? 'true' : 'false'}>
                <rect
                  x={x}
                  y={y}
                  width={w}
                  height={h}
                  rx={8}
                  strokeWidth={isCurrent ? 2.25 : 1.25}
                  className={isCurrent ? style.activeRect : 'fill-surface stroke-border'}
                />
                <circle
                  cx={x + 15}
                  cy={y + h / 2}
                  r={isCurrent ? 4 : 3}
                  className={isCurrent ? style.activeDot : 'fill-muted/40'}
                />
                <text
                  x={x + w / 2 + 6}
                  y={y + h / 2 + 4}
                  textAnchor="middle"
                  className={cn('font-mono text-[11px]', isCurrent ? cn(style.activeText, 'font-bold') : 'fill-text font-medium')}
                >
                  {state}
                </text>
              </g>
            )
          })}
        </svg>
      </div>

      {sortedSteps.length > 0 && (
        <section>
          <p className="mb-1.5 text-[11px] font-semibold text-muted uppercase">{t('lifecycle.stepsHeading')}</p>
          <ol aria-label={t('lifecycle.stepsAria')} className="space-y-1.5">
            {sortedSteps.map((step, idx) => {
              const stepStyle = STATE_STYLE[step.state]
              const isLatest = idx === sortedSteps.length - 1
              return (
                <li
                  key={step.seq}
                  data-testid={`lifecycle-step-${step.seq}`}
                  className={cn(
                    'rounded-md border px-2 py-1.5',
                    isLatest ? 'border-accent/60 bg-surface-2' : 'border-border bg-surface',
                  )}
                >
                  <div className="flex flex-wrap items-center gap-1.5 font-mono text-[11px]">
                    <span className="font-semibold tabular-nums text-muted">#{step.seq}</span>
                    <span className="rounded border border-border bg-surface-2 px-1 py-px text-[10px] font-semibold text-text">
                      {step.operation}
                    </span>
                    <span
                      className={cn(
                        'inline-flex items-center rounded border px-1 py-px text-[10px] leading-4 font-medium',
                        stepStyle.badge,
                      )}
                    >
                      {step.state}
                    </span>
                    <span className="ml-auto flex items-center gap-2 text-[10px] text-muted">
                      <span>
                        {t('lifecycle.contains')}:{' '}
                        <strong className={step.contains ? 'text-ok' : 'text-text'}>{String(step.contains)}</strong>
                      </span>
                      <span>
                        {t('lifecycle.id')}: <strong className="text-text">{step.id ?? t('lifecycle.nullId')}</strong>
                      </span>
                    </span>
                  </div>
                  {step.note && <p className="mt-1 text-[10px] leading-snug text-muted">{step.note}</p>}
                </li>
              )
            })}
          </ol>
        </section>
      )}

      {event.explanation && <p className="leading-relaxed">{event.explanation}</p>}
      <p className="text-[11px] text-muted">{t('lifecycle.legend')}</p>
    </div>
  )
}
