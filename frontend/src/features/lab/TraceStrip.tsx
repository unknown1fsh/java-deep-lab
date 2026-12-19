import { Trash } from 'lucide-react'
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

  return (
    <div className="flex h-10 shrink-0 items-center gap-1.5 overflow-x-auto border-b border-border bg-surface px-2 scrollbar-thin">
      <span className="shrink-0 px-1 text-[10px] font-semibold tracking-wider text-muted uppercase">{t('traces.title')}</span>
      {traces.length === 0 && <span className="text-xs text-muted">{t('traces.empty')}</span>}
      {traces.slice(-30).map((trace) => (
        <button
          key={trace.traceId}
          type="button"
          onClick={() => selectTrace(trace.traceId)}
          title={t('traces.itemTitle', {
            method: trace.method,
            path: trace.path,
            events: trace.events.length,
            sql: trace.sqlCount,
            traceId: trace.traceId,
          })}
          className={cn(
            'flex h-7 shrink-0 items-center gap-1.5 rounded-md border px-2 font-mono text-[11px]',
            trace.traceId === selectedId ? 'border-accent bg-accent/10' : 'border-border hover:border-muted',
          )}
        >
          <span className="font-semibold">{trace.method}</span>
          <span className="max-w-48 truncate text-muted">{trace.path.replace('/api/v1', '')}</span>
          <HttpStatusBadge status={trace.httpStatus} />
          {trace.sqlCount > 0 && <Badge>{trace.sqlCount} SQL</Badge>}
          {trace.hasRollback && <Badge color="var(--err)">rollback</Badge>}
        </button>
      ))}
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
