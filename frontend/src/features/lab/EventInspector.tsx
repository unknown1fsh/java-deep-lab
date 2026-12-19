import type { ReactNode } from 'react'
import { MousePointerClick } from 'lucide-react'
import { Bar, BarChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { Badge, ObservationBadge } from '@/components/ui/badge'
import { EmptyState } from '@/components/ui/panel'
import { durationByLayer, LAYER_META, STATUS_COLOR } from '@/lib/trace'
import { formatMicros, prettyJson } from '@/lib/utils'
import type { TraceEvent } from '@/types/trace'

type Changes = Record<string, { before: string; after: string }>

function Row({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="grid grid-cols-[7.5rem_1fr] gap-2 py-0.5">
      <dt className="text-muted">{label}</dt>
      <dd className="min-w-0 break-words font-mono">{children}</dd>
    </div>
  )
}

function Code({ title, text }: { title: string; text: string | null }) {
  if (!text) return null
  return (
    <div>
      <p className="mb-1 text-[11px] font-semibold text-muted uppercase">{title}</p>
      <pre className="max-h-64 overflow-auto rounded-md border border-border bg-bg p-2 font-mono text-[11px] leading-relaxed scrollbar-thin">
        {prettyJson(text)}
      </pre>
    </div>
  )
}

/** Data Inspector: everything the backend recorded for one event, plus Hibernate before/after diffs. */
export function EventInspector({ event, traceEvents }: { event: TraceEvent | null; traceEvents: TraceEvent[] }) {
  if (!event) {
    return (
      <EmptyState icon={<MousePointerClick />} title="Event seçilmedi">
        Timeline'dan bir event seç ya da Replay ile adım adım ilerle.
      </EmptyState>
    )
  }
  const changes = event.data?.['changes'] as Changes | undefined
  const after = event.data?.['after'] as Record<string, unknown> | undefined
  const otherData = event.data
    ? Object.fromEntries(Object.entries(event.data).filter(([key]) => !['changes', 'before', 'after'].includes(key)))
    : null
  const layerDurations = durationByLayer(traceEvents)

  return (
    <div className="space-y-4 p-3 text-xs">
      <div>
        <div className="mb-1 flex flex-wrap items-center gap-1.5">
          <Badge color={LAYER_META[event.layer].color}>{LAYER_META[event.layer].label}</Badge>
          <Badge>{event.eventType}</Badge>
          <Badge color={STATUS_COLOR[event.status]}>{event.status}</Badge>
          <ObservationBadge type={event.observationType} />
        </div>
        <h3 className="text-sm font-semibold">{event.title}</h3>
        {event.observationType === 'INFERRED' && (
          <p className="mt-1 text-[11px] text-warn">
            Bu event doğrudan ölçülmedi; çevresindeki gözlemlenen event'lerden çıkarıldı (ör. validator veya HandlerAdapter iç
            adımı).
          </p>
        )}
      </div>

      <dl>
        {event.className && <Row label="Sınıf">{event.className}</Row>}
        {event.methodName && <Row label="Method">{event.methodName}()</Row>}
        {event.annotation && <Row label="Annotation">{event.annotation}</Row>}
        <Row label="Thread">{event.threadName ?? '—'}</Row>
        <Row label="Zaman">
          {new Date(event.timestamp).toLocaleTimeString('tr-TR', { hour12: false, fractionalSecondDigits: 3 })}
        </Row>
        {event.durationMicros != null && <Row label="Süre">{formatMicros(event.durationMicros)}</Row>}
        {event.transactionId && (
          <Row label="Transaction">
            {event.transactionId}
            {event.transactionStatus ? ` · ${event.transactionStatus}` : ''}
          </Row>
        )}
        <Row label="Span">
          {event.spanId}
          {event.parentSpanId ? ` ← ${event.parentSpanId}` : ''}
        </Row>
      </dl>

      {event.explanation && (
        <div className="rounded-md border border-accent-2/40 bg-accent-2/8 p-2 leading-relaxed">{event.explanation}</div>
      )}
      {event.educationalNote && (
        <div className="rounded-md border border-accent/40 bg-accent/8 p-2 leading-relaxed">💡 {event.educationalNote}</div>
      )}

      {event.sqlStatement && <Code title="SQL" text={event.sqlStatement} />}
      {event.queryParameters && event.queryParameters.length > 0 && <Row label="Parametreler">{event.queryParameters}</Row>}

      {changes && Object.keys(changes).length > 0 && (
        <div>
          <p className="mb-1 text-[11px] font-semibold text-muted uppercase">Dirty checking: değişen alanlar</p>
          <table className="w-full border-collapse font-mono text-[11px]">
            <thead>
              <tr className="text-left text-muted">
                <th className="py-1 pr-2">alan</th>
                <th className="pr-2">önce</th>
                <th>sonra</th>
              </tr>
            </thead>
            <tbody>
              {Object.entries(changes).map(([field, change]) => (
                <tr key={field} className="border-t border-border">
                  <td className="py-1 pr-2">{field}</td>
                  <td className="pr-2 text-err line-through decoration-err/50">{change.before}</td>
                  <td className="text-ok">{change.after}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {!changes && after && <Code title="Entity state (after)" text={JSON.stringify(after)} />}

      <Code title="Girdi" text={event.inputSummary} />
      <Code title="Çıktı" text={event.outputSummary} />
      {otherData && Object.keys(otherData).length > 0 && <Code title="Ek veri" text={JSON.stringify(otherData)} />}

      {layerDurations.length > 0 && (
        <div>
          <p className="mb-1 text-[11px] font-semibold text-muted uppercase">Katman başına en uzun süre (bu trace)</p>
          <p className="mb-2 text-[11px] text-muted">
            Süreler kapsayıcıdır: controller süresi service süresini içerir, toplanmaz.
          </p>
          <div style={{ height: Math.max(80, layerDurations.length * 22) }}>
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={layerDurations.map((d) => ({ ...d, name: LAYER_META[d.layer].label, ms: d.micros / 1000 }))}
                layout="vertical"
                margin={{ left: 0, right: 16 }}
              >
                <XAxis type="number" hide />
                <YAxis
                  type="category"
                  dataKey="name"
                  width={110}
                  tick={{ fontSize: 10, fill: 'var(--muted)' }}
                  axisLine={false}
                  tickLine={false}
                />
                <Tooltip
                  cursor={{ fill: 'var(--surface-2)' }}
                  contentStyle={{ background: 'var(--surface)', border: '1px solid var(--border)', fontSize: 11 }}
                  formatter={(value) => [`${Number(value).toFixed(2)} ms`, 'süre']}
                />
                <Bar dataKey="ms" fill="var(--accent-2)" radius={[0, 3, 3, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
      )}
    </div>
  )
}
