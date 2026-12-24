import { LayoutGrid } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/ui/panel'
import type { TraceEvent } from '@/types/trace'

/** One entry inside a bucket of `event.data.hashTable` from the HashMap Internals lab (issue #91). */
export interface HashEntry {
  key: string
  hashCode: number
  spread: number
  moved?: boolean
}

export interface HashBucket {
  index: number
  entries: HashEntry[]
}

/** The shape the backend puts in `event.data.hashTable` for the modelled HashMap table (issue #91). */
export interface HashTableSnapshot {
  capacity: number
  threshold: number
  loadFactor: number
  size: number
  resized: boolean
  previousCapacity?: number | null
  highlight?: number | null
  buckets: HashBucket[]
}

function isHashTable(value: unknown): value is HashTableSnapshot {
  const v = value as HashTableSnapshot | null
  return (
    !!v &&
    typeof v.capacity === 'number' &&
    v.capacity > 0 &&
    typeof v.threshold === 'number' &&
    typeof v.loadFactor === 'number' &&
    typeof v.size === 'number' &&
    typeof v.resized === 'boolean' &&
    Array.isArray(v.buckets) &&
    v.buckets.every(
      (b) =>
        !!b &&
        typeof b.index === 'number' &&
        Array.isArray(b.entries) &&
        b.entries.every(
          (e) => !!e && typeof e.key === 'string' && typeof e.hashCode === 'number' && typeof e.spread === 'number',
        ),
    )
  )
}

/** The bucket table at the current event: the last snapshot at or before it, so stepping through other events keeps it. */
export function bucketsAt(events: TraceEvent[], index: number): { event: TraceEvent; hashTable: HashTableSnapshot } | null {
  for (let i = Math.min(index, events.length - 1); i >= 0; i--) {
    const hashTable = events[i].data?.hashTable
    if (isHashTable(hashTable)) return { event: events[i], hashTable }
  }
  return null
}

export function BucketView({ events, index }: { events: TraceEvent[]; index: number }) {
  const { t } = useTranslation('lab')
  const found = bucketsAt(events, index)
  if (!found) {
    return (
      <EmptyState icon={<LayoutGrid />} title={t('buckets.emptyTitle')}>
        {t('buckets.emptyBody')}
      </EmptyState>
    )
  }
  const { event, hashTable } = found
  const bySlot = new Map(hashTable.buckets.map((b) => [b.index, b.entries]))
  const slots = Array.from({ length: hashTable.capacity }, (_, slotIndex) => ({
    index: slotIndex,
    entries: bySlot.get(slotIndex) ?? [],
  }))

  return (
    <div className="space-y-3 p-3 text-xs">
      <p className="font-semibold">{event.title}</p>

      <p className="rounded-md border border-sim/40 bg-sim/10 px-2 py-1.5 text-[11px] leading-relaxed text-sim">
        <span aria-hidden>◌ </span>
        {t('buckets.simulatedNotice')}
      </p>

      <dl className="grid grid-cols-3 gap-1.5 font-mono text-[11px]">
        <div className="rounded-md border border-border bg-surface-2 px-2 py-1">
          <dt className="font-sans text-[10px] text-muted">
            {t('buckets.size')} / {t('buckets.threshold')}
          </dt>
          <dd className="font-semibold">
            {hashTable.size} / {hashTable.threshold}
          </dd>
        </div>
        <div className="rounded-md border border-border bg-surface-2 px-2 py-1">
          <dt className="font-sans text-[10px] text-muted">{t('buckets.capacity')}</dt>
          <dd className="font-semibold">{hashTable.capacity}</dd>
        </div>
        <div className="rounded-md border border-border bg-surface-2 px-2 py-1">
          <dt className="font-sans text-[10px] text-muted">{t('buckets.loadFactor')}</dt>
          <dd className="font-semibold">{hashTable.loadFactor}</dd>
        </div>
      </dl>

      {hashTable.resized && (
        <div
          data-testid="resize-banner"
          role="status"
          className="flex items-center gap-1.5 rounded-md border border-warn/60 bg-warn/10 px-2.5 py-1.5 font-mono text-[11px] font-semibold text-warn"
        >
          <span aria-hidden>⇄</span>
          <span>
            {t('buckets.resized', {
              from: hashTable.previousCapacity ?? Math.floor(hashTable.capacity / 2),
              to: hashTable.capacity,
            })}
          </span>
        </div>
      )}

      <ol className="grid grid-cols-[repeat(auto-fill,minmax(8.5rem,1fr))] gap-1.5" aria-label={t('buckets.label')}>
        {slots.map(({ index: slotIndex, entries }) => {
          const isHighlighted = hashTable.highlight === slotIndex
          const isEmpty = entries.length === 0
          const slotTone = isHighlighted
            ? 'border-accent bg-accent/10 ring-1 ring-accent/40'
            : isEmpty
              ? 'border-border/60 bg-surface-2/40 text-muted opacity-60'
              : 'border-border bg-surface-2'
          return (
            <li
              key={slotIndex}
              data-testid={`bucket-${slotIndex}`}
              aria-current={isHighlighted ? 'true' : undefined}
              className={`rounded-md border p-1.5 ${slotTone}`}
            >
              <div className="flex items-center justify-between gap-1 font-mono text-[11px]">
                <span className={isHighlighted ? 'font-semibold text-accent' : 'text-muted'}>
                  <span className="sr-only">{t('buckets.index', { index: slotIndex })}</span>
                  <span aria-hidden>[{slotIndex}]</span>
                </span>
                {isEmpty ? (
                  <span className="text-[10px] text-muted">
                    <span className="sr-only">{t('buckets.emptySlot')}</span>
                    <span aria-hidden>—</span>
                  </span>
                ) : (
                  entries.length > 1 && <span className="rounded bg-surface px-1 text-[10px] text-muted">×{entries.length}</span>
                )}
              </div>

              {!isEmpty && (
                <div className="mt-1 space-y-1">
                  {entries.map((entry, entryIdx) => (
                    <div key={`${entry.key}-${entryIdx}`}>
                      {entryIdx > 0 && (
                        <div className="mb-1 text-center font-mono text-[10px] leading-none text-muted" aria-hidden>
                          ↓
                        </div>
                      )}
                      <div
                        data-testid={`entry-${entry.key}`}
                        className={`rounded border p-1.5 ${
                          entry.moved ? 'border-warn/60 bg-warn/10' : 'border-border bg-surface'
                        }`}
                      >
                        <div className="flex items-center justify-between gap-1">
                          <span className="break-all font-mono text-[11px] font-semibold text-text">{entry.key}</span>
                          {entry.moved && (
                            <span className="inline-flex shrink-0 items-center gap-0.5 rounded border border-warn/60 px-1 font-mono text-[10px] font-semibold text-warn">
                              <span aria-hidden>↗</span>
                              {t('buckets.moved')}
                            </span>
                          )}
                        </div>
                        <dl className="mt-0.5 grid grid-cols-[auto_1fr] gap-x-1.5 font-mono text-[10px] text-muted">
                          <dt>{t('buckets.hashCode')}</dt>
                          <dd className="break-all text-text">{entry.hashCode}</dd>
                          <dt>{t('buckets.spread')}</dt>
                          <dd className="break-all text-text">{entry.spread}</dd>
                        </dl>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </li>
          )
        })}
      </ol>

      {event.explanation && <p className="leading-relaxed">{event.explanation}</p>}
      <p className="text-[11px] text-muted">{t('buckets.legend')}</p>
    </div>
  )
}
