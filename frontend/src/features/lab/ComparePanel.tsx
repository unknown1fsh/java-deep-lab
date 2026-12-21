import { useMemo, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Badge, HttpStatusBadge } from '@/components/ui/badge'
import { EmptyState } from '@/components/ui/panel'
import { compareTraces, formatMicros, type AlignedRow } from '@/lib/compareTraces'
import { LAYER_META } from '@/lib/trace'
import { cn } from '@/lib/utils'
import { useTraceStore } from '@/stores/traceStore'
import type { TraceGroup } from '@/lib/trace'
import type { TraceEvent } from '@/types/trace'

/**
 * TE-01 Compare Executions: two traces of the same operation side by side. Header cards show what differs at a
 * glance (query count, duration, transaction outcome); the UPDATE-columns card answers "why did this one write
 * more?"; the aligned table below walks both executions step by step, matched work paired and extra work
 * highlighted on its side.
 */
export function ComparePanel({ traces }: { traces: TraceGroup[] }) {
  const { t, i18n } = useTranslation('lab')
  const compareMode = useTraceStore((s) => s.compareMode)
  const compareIds = useTraceStore((s) => s.compareIds)

  const left = traces.find((trace) => trace.traceId === compareIds[0]) ?? null
  const right = traces.find((trace) => trace.traceId === compareIds[1]) ?? null
  const comparison = useMemo(() => (left && right ? compareTraces(left, right) : null), [left, right])

  if (!comparison || !left || !right) {
    const picked = [left, right].filter(Boolean).length
    return (
      <EmptyState title={t('compare.title')}>
        <p>{compareMode ? t('compare.pickHint') : t('compare.enableHint')}</p>
        {picked > 0 && <p>{t('compare.pickMore', { count: 2 - picked })}</p>}
      </EmptyState>
    )
  }

  const { rows, left: leftStats, right: rightStats, matchedCount } = comparison
  const columnDiff = columnDiffOf(leftStats.updateColumns, rightStats.updateColumns)

  return (
    <div className="flex h-full min-h-0 flex-col overflow-y-auto scrollbar-thin" data-testid="compare-panel">
      <section
        aria-label={t('compare.headerLabel')}
        className="grid grid-cols-[1fr_auto_1fr] items-center gap-2 border-b border-border p-3"
      >
        <TraceCard trace={left} marker="A" />
        <span className="px-1 text-xs font-semibold tracking-wider text-muted uppercase">{t('compare.vs')}</span>
        <TraceCard trace={right} marker="B" />
      </section>

      <section aria-label={t('compare.summaryLabel')} className="space-y-2 border-b border-border p-3 text-xs">
        <SummaryRow
          label={t('compare.sqlCount')}
          left={<span>{leftStats.sqlCount}</span>}
          right={<span>{rightStats.sqlCount}</span>}
          diff={leftStats.sqlCount !== rightStats.sqlCount}
        />
        <SummaryRow
          label={t('compare.duration')}
          left={<span>{formatMicros(leftStats.durationMicros, i18n.language)}</span>}
          right={<span>{formatMicros(rightStats.durationMicros, i18n.language)}</span>}
          diff={leftStats.durationMicros !== rightStats.durationMicros}
        />
        <SummaryRow
          label={t('compare.events')}
          left={<span>{leftStats.eventCount}</span>}
          right={<span>{rightStats.eventCount}</span>}
          diff={leftStats.eventCount !== rightStats.eventCount}
        />
        <SummaryRow
          label={t('compare.transaction')}
          left={<TxBadge committed={leftStats.committed} rolledBack={leftStats.rolledBack} />}
          right={<TxBadge committed={rightStats.committed} rolledBack={rightStats.rolledBack} />}
          diff={leftStats.rolledBack !== rightStats.rolledBack}
        />
      </section>

      <section aria-label={t('compare.updateColumns')} className="border-b border-border p-3">
        <h3 className="mb-2 text-xs font-semibold tracking-wider text-muted uppercase">{t('compare.updateColumns')}</h3>
        <div className="grid grid-cols-2 gap-2" data-testid="compare-update-columns">
          <ColumnList columns={leftStats.updateColumns} diff={columnDiff} side="left" />
          <ColumnList columns={rightStats.updateColumns} diff={columnDiff} side="right" />
        </div>
        <p className="mt-2 text-xs text-muted">
          {columnDiff.size === 0 ? t('compare.columnsEqual') : t('compare.columnsDiffer', { count: columnDiff.size })}
          {' · '}
          {t('compare.matchedCount', { matched: matchedCount, total: rows.length })}
        </p>
      </section>

      <section aria-label={t('compare.alignedTitle')} className="min-h-0 flex-1 p-2">
        <h3 className="mb-1 px-1 text-xs font-semibold tracking-wider text-muted uppercase">{t('compare.alignedTitle')}</h3>
        <ol className="space-y-0.5" data-testid="compare-rows">
          {rows.map((row, index) => (
            <AlignedRowView key={row.left?.id ?? `r-${index}`} row={row} />
          ))}
        </ol>
      </section>
    </div>
  )
}

function TraceCard({ trace, marker }: { trace: TraceGroup; marker: 'A' | 'B' }) {
  return (
    <div className="min-w-0 rounded-md border border-border bg-bg p-2 font-mono text-xs">
      <div className="mb-1 flex items-center gap-1.5">
        <Badge color="var(--accent-2)">{marker}</Badge>
        <span className="font-semibold">{trace.method}</span>
        <span className="truncate text-muted">{trace.path.replace('/api/v1', '')}</span>
        <HttpStatusBadge status={trace.httpStatus} />
      </div>
      <div className="flex items-center gap-2 text-[11px] text-muted">
        <span>{trace.sqlCount} SQL</span>
        <span>
          {trace.events.length} {trace.events.length === 1 ? 'event' : 'events'}
        </span>
      </div>
    </div>
  )
}

function SummaryRow({ label, left, right, diff }: { label: string; left: ReactNode; right: ReactNode; diff: boolean }) {
  return (
    <div className="grid grid-cols-[1fr_auto_1fr] items-center gap-2">
      <div className={cn('text-right', diff && 'font-semibold text-accent-2')}>{left}</div>
      <span className="text-muted">{label}</span>
      <div className={cn(diff && 'font-semibold text-accent-2')}>{right}</div>
    </div>
  )
}

function TxBadge({ committed, rolledBack }: { committed: boolean; rolledBack: boolean }) {
  const { t } = useTranslation('lab')
  if (rolledBack) return <Badge color="var(--err)">{t('compare.txRolledBack')}</Badge>
  if (committed) return <Badge color="var(--ok)">{t('compare.txCommitted')}</Badge>
  return <span className="text-muted">{t('compare.txNone')}</span>
}

function ColumnList({ columns, diff, side }: { columns: string[]; diff: Set<string>; side: 'left' | 'right' }) {
  const { t } = useTranslation('lab')
  if (columns.length === 0) return <p className="text-xs text-muted">{t('compare.updateNone')}</p>
  return (
    <ul className="flex flex-wrap gap-1" aria-label={side === 'left' ? 'A' : 'B'}>
      {columns.map((column) => (
        <li key={column}>
          <Badge color={diff.has(column) ? 'var(--warn)' : undefined}>{column}</Badge>
        </li>
      ))}
    </ul>
  )
}

function columnDiffOf(left: string[], right: string[]): Set<string> {
  const diff = new Set<string>()
  for (const column of left) if (!right.includes(column)) diff.add(column)
  for (const column of right) if (!left.includes(column)) diff.add(column)
  return diff
}

function AlignedRowView({ row }: { row: AlignedRow }) {
  const matched = row.left && row.right
  return (
    <li
      className={cn(
        'grid grid-cols-[1fr_auto_1fr] items-center gap-1 rounded-md border px-1.5 py-0.5 font-mono text-[11px]',
        matched ? 'border-transparent' : 'border-warn/40',
      )}
    >
      <EventCell event={row.left} align="right" />
      <span aria-hidden className={cn('h-1.5 w-1.5 shrink-0 rounded-full', matched ? 'bg-muted' : 'bg-warn')} />
      <EventCell event={row.right} align="left" />
    </li>
  )
}

function EventCell({ event, align }: { event: TraceEvent | null; align: 'left' | 'right' }) {
  if (!event) return <span className="min-h-5" />
  return (
    <span className={cn('flex min-w-0 items-center gap-1.5', align === 'right' && 'justify-end')}>
      {align === 'right' && <EventText event={event} />}
      <span aria-hidden className="h-2 w-2 shrink-0 rounded-sm" style={{ background: LAYER_META[event.layer].color }} />
      {align === 'left' && <EventText event={event} />}
    </span>
  )
}

function EventText({ event }: { event: TraceEvent }) {
  return (
    <span className="min-w-0 truncate" title={event.title}>
      {event.title}
    </span>
  )
}
