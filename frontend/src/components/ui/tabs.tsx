import { useId, type KeyboardEvent, type ReactNode } from 'react'
import { cn } from '@/lib/utils'

export interface TabItem {
  id: string
  label: ReactNode
  content: ReactNode
}

/** Accessible tabs (WAI-ARIA pattern: roving arrow keys). */
export function Tabs({
  items,
  value,
  onChange,
  className,
}: {
  items: TabItem[]
  value: string
  onChange: (id: string) => void
  className?: string
}) {
  const baseId = useId()
  const active = items.find((item) => item.id === value) ?? items[0]

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key !== 'ArrowRight' && event.key !== 'ArrowLeft') return
    const index = items.findIndex((item) => item.id === active.id)
    const next = items[(index + (event.key === 'ArrowRight' ? 1 : items.length - 1)) % items.length]
    onChange(next.id)
    document.getElementById(`${baseId}-tab-${next.id}`)?.focus()
  }

  return (
    <div className={cn('flex h-full min-h-0 flex-col', className)}>
      <div
        role="tablist"
        onKeyDown={onKeyDown}
        className="flex h-9 shrink-0 items-end gap-1 overflow-x-auto border-b border-border bg-surface-2/60 px-2 scrollbar-thin"
      >
        {items.map((item) => {
          const selected = item.id === active.id
          return (
            <button
              key={item.id}
              id={`${baseId}-tab-${item.id}`}
              role="tab"
              type="button"
              aria-selected={selected}
              aria-controls={`${baseId}-panel-${item.id}`}
              tabIndex={selected ? 0 : -1}
              onClick={() => onChange(item.id)}
              className={cn(
                'flex h-8 items-center gap-1.5 border-b-2 px-2.5 text-xs font-medium whitespace-nowrap [&_svg]:size-3.5',
                selected ? 'border-accent text-text' : 'border-transparent text-muted hover:text-text',
              )}
            >
              {item.label}
            </button>
          )
        })}
      </div>
      <div
        role="tabpanel"
        id={`${baseId}-panel-${active.id}`}
        aria-labelledby={`${baseId}-tab-${active.id}`}
        className="min-h-0 flex-1 overflow-auto scrollbar-thin"
      >
        {active.content}
      </div>
    </div>
  )
}
