import type { ReactNode } from 'react'
import { cn } from '@/lib/utils'

export function Panel({ children, className }: { children: ReactNode; className?: string }) {
  return <section className={cn('flex h-full min-h-0 flex-col bg-surface', className)}>{children}</section>
}

export function PanelHeader({
  title,
  icon,
  actions,
  className,
}: {
  title: ReactNode
  icon?: ReactNode
  actions?: ReactNode
  className?: string
}) {
  return (
    <header className={cn('flex h-9 shrink-0 items-center gap-2 border-b border-border bg-surface-2/60 px-3', className)}>
      {icon && <span className="text-muted [&_svg]:size-4">{icon}</span>}
      <h2 className="truncate text-xs font-semibold tracking-wide text-muted uppercase">{title}</h2>
      <div className="ml-auto flex items-center gap-1">{actions}</div>
    </header>
  )
}

export function EmptyState({ icon, title, children }: { icon?: ReactNode; title: string; children?: ReactNode }) {
  return (
    <div className="flex h-full flex-col items-center justify-center gap-2 p-6 text-center text-muted">
      {icon && <span className="[&_svg]:size-8 opacity-60">{icon}</span>}
      <p className="text-sm font-medium text-text">{title}</p>
      {children && <div className="max-w-sm text-xs leading-relaxed">{children}</div>}
    </div>
  )
}
