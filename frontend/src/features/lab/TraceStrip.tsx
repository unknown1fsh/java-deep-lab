import { GitCompareArrows, Trash } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Badge, HttpStatusBadge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'
import { useTraceStore } from '@/stores/traceStore'
import type { TraceGroup } from '@/lib/trace'

/** Horizontal list of this session's traces (one per HTTP request), newest last. */
export function TraceStrip({ traces, selectedId }: { traces: TraceGroup[]; selectedId: string | null }) {
  const { t } = useTranslation('lab')
  const selectTrace = useTraceStore((s) => s.selectTrace)
  const clear = useTraceStore((s) => s.clear)
  const compareMode = useTraceStore((s) => s.compareMode)
  const compareIds = useTraceStore((s) => s.compareIds)
  const importedTraceIds = useTraceStore((s) => s.importedTraceIds)
  const toggleCompareMode = useTraceStore((s) => s.toggleCompareMode)
  const toggleCompareId = useTraceStore((s) => s.toggleCompareId)

  return (
    <div className="flex h-10 shrink-0 items-center gap-1.5 overflow-x-auto border-b border-border bg-surface px-2 scrollbar-thin">
      <span className="shrink-0 px-1 text-[10px] font-semibold tracking-wider text-muted uppercase">{t('traces.title')}</span>
      <Button
        variant="ghost"
        size="icon"
        className="shrink-0"
        aria-pressed={compareMode}
        aria-label={t('traces.compare')}
        title={t('traces.compare')}
        data-testid="compare-toggle"
        onClick={toggleCompareMode}
      >
        <GitCompareArrows />
      </Button>
      {traces.length === 0 && <span className="text-xs text-muted">{t('traces.empty')}</span>}
      {traces.slice(-30).map((trace) => {
        const slot = compareIds[0] === trace.traceId ? 0 : compareIds[1] === trace.traceId ? 1 : null
        return (
          <button
            key={trace.traceId}
            type="button"
            onClick={() => (compareMode ? toggleCompareId(trace.traceId) : selectTrace(trace.traceId))}
            title={t('traces.itemTitle', {
              method: trace.method,
              path: trace.path,
              events: trace.events.length,
              sql: trace.sqlCount,
              traceId: trace.traceId,
            })}
            aria-pressed={slot != null}
            data-testid="trace-chip"
            className={cn(
              'flex h-7 shrink-0 items-center gap-1.5 rounded-md border px-2 font-mono text-[11px]',
              compareMode
                ? slot != null
                  ? 'border-accent-2 bg-accent-2/10'
                  : 'border-border hover:border-muted'
                : trace.traceId === selectedId
                  ? 'border-accent bg-accent/10'
                  : 'border-border hover:border-muted',
            )}
          >
            <span className="font-semibold">{trace.method}</span>
            <span className="max-w-48 truncate text-muted">{trace.path.replace('/api/v1', '')}</span>
            <HttpStatusBadge status={trace.httpStatus} />
            {importedTraceIds.includes(trace.traceId) && <Badge color="var(--sim)">{t('traces.imported')}</Badge>}
            {trace.sqlCount > 0 && <Badge>{trace.sqlCount} SQL</Badge>}
            {trace.hasRollback && <Badge color="var(--err)">rollback</Badge>}
            {slot != null && <Badge color="var(--accent-2)">{slot === 0 ? 'A' : 'B'}</Badge>}
          </button>
        )
      })}
      {traces.length > 0 && (
        <Button
          variant="ghost"
          size="icon"
          className="ml-auto shrink-0"
          aria-label={t('traces.clear')}
          title={t('traces.clear')}
          onClick={clear}
        >
          <Trash />
        </Button>
      )}
    </div>
  )
}
