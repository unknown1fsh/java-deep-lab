import { Check, Table2, X } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/ui/panel'
import type { TraceEvent } from '@/types/trace'

/** One row inside `event.data.matrix` from the permission-matrix lab (issue SEC-02 #148). */
export interface MatrixRow {
  label: string
  cells: boolean[]
}

/** The shape the backend puts in `event.data.matrix` for the permission-matrix lab (issue SEC-02 #148). */
export interface MatrixSnapshot {
  title: string
  rowHeader: string
  columns: string[]
  rows: MatrixRow[]
}

export function isMatrix(value: unknown): value is MatrixSnapshot {
  if (!value || typeof value !== 'object') return false
  const v = value as MatrixSnapshot
  return (
    typeof v.title === 'string' &&
    typeof v.rowHeader === 'string' &&
    Array.isArray(v.columns) &&
    v.columns.every((col) => typeof col === 'string') &&
    Array.isArray(v.rows) &&
    v.rows.every(
      (row) =>
        !!row &&
        typeof row === 'object' &&
        typeof row.label === 'string' &&
        Array.isArray(row.cells) &&
        row.cells.length === v.columns.length &&
        row.cells.every((cell) => typeof cell === 'boolean'),
    )
  )
}

/** The matrix at the current event: the last snapshot at or before it, so stepping through other events keeps it. */
export function matrixAt(events: TraceEvent[], index: number): { event: TraceEvent; matrix: MatrixSnapshot } | null {
  for (let i = Math.min(index, events.length - 1); i >= 0; i--) {
    const matrix = events[i].data?.matrix
    if (isMatrix(matrix)) return { event: events[i], matrix }
  }
  return null
}

export function MatrixView({ events, index }: { events: TraceEvent[]; index: number }) {
  const { t } = useTranslation('lab')
  const found = matrixAt(events, index)
  if (!found) {
    return (
      <EmptyState icon={<Table2 />} title={t('matrix.emptyTitle')}>
        {t('matrix.emptyBody')}
      </EmptyState>
    )
  }

  const { event, matrix } = found
  const captionText = matrix.title.trim() || t('matrix.label')
  const allowedLabel = t('matrix.allowed')
  const deniedLabel = t('matrix.denied')

  return (
    <div className="min-w-0 space-y-3 p-3 text-xs">
      <p className="font-semibold">{event.title}</p>

      <div className="max-w-full overflow-x-auto rounded-md border border-border bg-surface-2/40 scrollbar-thin">
        <table className="w-full border-collapse text-left text-[11px]">
          <caption className="border-b border-border bg-surface-2/80 px-2.5 py-1.5 text-left font-sans text-[11px] font-semibold text-text">
            {captionText}
          </caption>
          <thead>
            <tr className="border-b border-border bg-surface-2">
              <th
                scope="col"
                className="sticky left-0 z-10 bg-surface-2 px-2.5 py-1.5 text-left font-sans text-[10px] font-semibold tracking-wide whitespace-nowrap text-muted uppercase"
              >
                {matrix.rowHeader}
              </th>
              {matrix.columns.map((column, colIdx) => (
                <th
                  key={`${column}-${colIdx}`}
                  scope="col"
                  className="max-w-[11rem] min-w-[5.5rem] border-l border-border/60 px-2 py-1.5 text-center align-bottom font-mono text-[10px] leading-snug font-semibold break-words whitespace-normal text-text"
                >
                  {column}
                </th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y divide-border/60">
            {matrix.rows.map((row, rowIdx) => (
              <tr key={`${row.label}-${rowIdx}`} className="bg-surface">
                <th
                  scope="row"
                  className="sticky left-0 z-10 bg-surface-2 px-2.5 py-1.5 text-left font-mono text-[11px] font-semibold whitespace-nowrap text-text"
                >
                  {row.label}
                </th>
                {row.cells.map((allowed, colIdx) => {
                  const statusText = allowed ? allowedLabel : deniedLabel
                  return (
                    <td
                      key={colIdx}
                      data-testid={`matrix-cell-${rowIdx}-${colIdx}`}
                      className="border-l border-border/60 px-2 py-1.5 text-center align-middle"
                    >
                      <span
                        title={statusText}
                        className={`inline-flex items-center justify-center rounded border p-1 ${
                          allowed ? 'border-ok/50 bg-ok/10 text-ok' : 'border-err/50 bg-err/10 text-err'
                        }`}
                      >
                        {allowed ? (
                          <Check className="size-3.5 shrink-0" aria-hidden="true" />
                        ) : (
                          <X className="size-3.5 shrink-0" aria-hidden="true" />
                        )}
                        <span className="sr-only">{statusText}</span>
                      </span>
                    </td>
                  )
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {event.explanation && <p className="leading-relaxed">{event.explanation}</p>}

      <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[11px] text-muted">
        <span className="inline-flex items-center gap-1">
          <span className="inline-flex items-center justify-center rounded border border-ok/50 bg-ok/10 p-0.5 text-ok">
            <Check className="size-3" aria-hidden="true" />
          </span>
          <span>{allowedLabel}</span>
        </span>
        <span className="inline-flex items-center gap-1">
          <span className="inline-flex items-center justify-center rounded border border-err/50 bg-err/10 p-0.5 text-err">
            <X className="size-3" aria-hidden="true" />
          </span>
          <span>{deniedLabel}</span>
        </span>
        <span>{t('matrix.legend')}</span>
      </div>
    </div>
  )
}
