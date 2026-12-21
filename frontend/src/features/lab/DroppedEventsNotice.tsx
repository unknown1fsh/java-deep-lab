import { TriangleAlert } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { useTraceStore } from '@/stores/traceStore'

/** TE-08: tells the learner that the trace on screen is incomplete because the server dropped events. */
export function DroppedEventsNotice() {
  const { t } = useTranslation('lab')
  const count = useTraceStore((s) => s.droppedEvents - s.dismissedDrops)
  const dismissDrops = useTraceStore((s) => s.dismissDrops)

  return (
    <div role="status">
      {count > 0 && (
        <div className="flex items-center gap-2 border-b border-border bg-warn/10 px-3 py-1.5 text-xs text-text">
          <TriangleAlert className="size-3.5 shrink-0 text-warn" aria-hidden />
          <span className="min-w-0 flex-1">{t('dropped.message', { count })}</span>
          <Button variant="ghost" size="sm" onClick={dismissDrops}>
            {t('dropped.dismiss')}
          </Button>
        </div>
      )}
    </div>
  )
}
