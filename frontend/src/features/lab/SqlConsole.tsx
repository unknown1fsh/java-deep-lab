import { Database } from 'lucide-react'
import { Badge, ObservationBadge } from '@/components/ui/badge'
import { EmptyState } from '@/components/ui/panel'
import { cn, formatMicros } from '@/lib/utils'
import { useTraceStore } from '@/stores/traceStore'
import type { TraceEvent } from '@/types/trace'

const KEYWORDS =
  /\b(select|from|where|join|left join|inner join|order by|group by|offset|fetch first|values|set|insert into|update|delete from|returning)\b/gi

function formatSql(sql: string): string {
  return sql.replace(KEYWORDS, (keyword) => `\n${keyword.toUpperCase()}`).trim()
}

/** Normalises literals away so the same statement with different parameters counts as a repeat. */
function shape(sql: string): string {
  return sql
    .replace(/\s+/g, ' ')
    .replace(/'[^']*'|\b\d+\b/g, '?')
    .toLowerCase()
}

export function SqlConsole({ events, visibleEvents }: { events: TraceEvent[]; visibleEvents: TraceEvent[] }) {
  const setCursor = useTraceStore((s) => s.setCursor)
  const setMode = useTraceStore((s) => s.setMode)
  const sqlEvents = events.filter((e) => e.eventType === 'SQL')

  if (sqlEvents.length === 0) {
    return (
      <EmptyState icon={<Database />} title="Bu trace'te SQL yok">
        Örneğin validation hatası ya da 403 durumunda istek veritabanına hiç ulaşmaz — bu da bir öğrenme sonucudur.
      </EmptyState>
    )
  }

  const totalMicros = sqlEvents.reduce((sum, e) => sum + (e.durationMicros ?? 0), 0)
  const repeats = new Map<string, number>()
  sqlEvents.forEach((e) => repeats.set(shape(e.sqlStatement ?? ''), (repeats.get(shape(e.sqlStatement ?? '')) ?? 0) + 1))
  const suspicious = [...repeats.values()].some((count) => count >= 3)

  return (
    <div className="space-y-3 p-3 text-xs">
      <div className="flex flex-wrap items-center gap-2">
        <Badge>{sqlEvents.length} sorgu</Badge>
        <Badge>toplam {formatMicros(totalMicros)}</Badge>
        {suspicious && (
          <span className="flex items-center gap-1 text-warn">
            <ObservationBadge type="INFERRED" /> Aynı sorgu kalıbı ≥3 kez tekrarlandı: olası N+1
          </span>
        )}
      </div>
      <ol className="space-y-2">
        {sqlEvents.map((event, i) => {
          const failed = event.status === 'FAILED'
          const rows = event.data?.['affectedRows'] ?? event.data?.['rowCount']
          return (
            <li key={event.id} className={cn('rounded-md border bg-bg', failed ? 'border-err/50' : 'border-border')}>
              <button
                type="button"
                className="flex w-full items-center gap-2 border-b border-border px-2 py-1 text-left"
                onClick={() => {
                  const index = visibleEvents.findIndex((e) => e.id === event.id)
                  if (index >= 0) {
                    setMode('replay')
                    setCursor(index)
                  }
                }}
                title="Timeline'da bu event'e git"
              >
                <span className="font-mono text-muted">#{i + 1}</span>
                <span className="font-semibold">{event.title}</span>
                {event.transactionId && <Badge>{event.transactionId}</Badge>}
                {failed && <Badge color="var(--err)">HATA</Badge>}
                {rows != null && <Badge>{String(rows)} satır</Badge>}
                <span className="ml-auto font-mono text-muted">{formatMicros(event.durationMicros)}</span>
              </button>
              <pre className="overflow-x-auto px-2 py-1.5 font-mono text-[11px] leading-relaxed whitespace-pre-wrap text-accent-2">
                {formatSql(event.sqlStatement ?? '')}
              </pre>
              {event.queryParameters && event.queryParameters.length > 0 && (
                <p className="border-t border-border px-2 py-1 font-mono text-[11px] text-muted">
                  parametreler: {event.queryParameters}
                </p>
              )}
              {failed && event.outputSummary && (
                <p className="border-t border-border px-2 py-1 text-[11px] text-err">{event.outputSummary}</p>
              )}
            </li>
          )
        })}
      </ol>
    </div>
  )
}
