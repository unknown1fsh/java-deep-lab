import { useEffect, useRef } from 'react'
import { ListTree } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { ObservationBadge } from '@/components/ui/badge'
import { EmptyState } from '@/components/ui/panel'
import { LAYER_META, STATUS_COLOR } from '@/lib/trace'
import { cn, formatMicros } from '@/lib/utils'
import { useTraceStore } from '@/stores/traceStore'
import type { TraceEvent } from '@/types/trace'

export function Timeline({ events, index }: { events: TraceEvent[]; index: number }) {
  const { t } = useTranslation('lab')
  const setCursor = useTraceStore((s) => s.setCursor)
  const setMode = useTraceStore((s) => s.setMode)
  const mode = useTraceStore((s) => s.mode)
  const activeRef = useRef<HTMLLIElement>(null)
  const start = events.length ? Date.parse(events[0].timestamp) : 0

  useEffect(() => {
    activeRef.current?.scrollIntoView({ block: 'nearest' })
  }, [index])

  if (events.length === 0) {
    return (
      <EmptyState icon={<ListTree />} title={t('timeline.emptyTitle')}>
        {t('timeline.emptyBody')}
      </EmptyState>
    )
  }

  return (
    <ol className="divide-y divide-border/60 font-mono text-xs" aria-label={t('timeline.ariaLabel')}>
      {events.map((event, i) => {
        const meta = LAYER_META[event.layer]
        const active = i === index
        return (
          <li
            key={event.id}
            ref={active ? activeRef : undefined}
            aria-current={active ? 'step' : undefined}
            onClick={() => {
              if (mode === 'live') setMode('replay')
              setCursor(i)
            }}
            className={cn(
              'grid cursor-pointer grid-cols-[2.5rem_4.5rem_8.5rem_1fr_auto_4.5rem] items-center gap-2 px-2 py-1',
              active ? 'bg-accent/12' : i > index ? 'opacity-45 hover:opacity-80' : 'hover:bg-surface-2/60',
            )}
            style={{ borderLeft: `3px ${event.observationType === 'OBSERVED' ? 'solid' : 'dashed'} ${meta.color}` }}
          >
            <span className="text-right text-muted">#{event.sequence}</span>
            <span className="text-muted">+{Math.max(0, Date.parse(event.timestamp) - start)} ms</span>
            <span className="truncate" style={{ color: meta.color }}>
              {t(`layers.${event.layer}.label`)}
            </span>
            <span className="flex min-w-0 items-center gap-1.5 font-sans">
              <span
                className="size-1.5 shrink-0 rounded-full"
                style={{ background: STATUS_COLOR[event.status] }}
                aria-label={event.status}
              />
              <span className="truncate">{event.title}</span>
            </span>
            {event.observationType === 'OBSERVED' ? <span /> : <ObservationBadge type={event.observationType} />}
            <span className="text-right text-muted">
              {event.durationMicros != null ? formatMicros(event.durationMicros) : ''}
            </span>
          </li>
        )
      })}
    </ol>
  )
}
