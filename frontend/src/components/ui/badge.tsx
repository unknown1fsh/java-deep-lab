import type { CSSProperties, ReactNode } from 'react'
import { cn } from '@/lib/utils'
import { OBSERVATION_META } from '@/lib/trace'
import type { ObservationType } from '@/types/trace'

export function Badge({
  children,
  color,
  className,
  title,
}: {
  children: ReactNode
  color?: string
  className?: string
  title?: string
}) {
  const style: CSSProperties | undefined = color
    ? {
        color,
        borderColor: `color-mix(in srgb, ${color} 45%, transparent)`,
        background: `color-mix(in srgb, ${color} 12%, transparent)`,
      }
    : undefined
  return (
    <span
      title={title}
      style={style}
      className={cn(
        'inline-flex items-center gap-1 rounded border border-border px-1.5 py-px text-[11px] leading-4 font-medium whitespace-nowrap',
        className,
      )}
    >
      {children}
    </span>
  )
}

/** Never colour-only: symbol + text (docs/FRONTEND_DESIGN_SYSTEM.md "Observation type görsel dili"). */
export function ObservationBadge({ type, compact = false }: { type: ObservationType; compact?: boolean }) {
  const meta = OBSERVATION_META[type]
  return (
    <Badge color={meta.colorVar} title={`${type}: ${meta.label}`}>
      <span aria-hidden>{meta.short}</span>
      {compact ? <span className="sr-only">{meta.label}</span> : meta.label}
    </Badge>
  )
}

const MODULE_STATUS: Record<string, { label: string; color: string }> = {
  AVAILABLE: { label: 'Hazır', color: 'var(--ok)' },
  PARTIAL: { label: 'Kısmi', color: 'var(--warn)' },
  PLANNED: { label: 'Planlandı', color: 'var(--muted)' },
}

export function ModuleStatusBadge({ status }: { status: string }) {
  const meta = MODULE_STATUS[status] ?? MODULE_STATUS.PLANNED
  return <Badge color={meta.color}>{meta.label}</Badge>
}

export function HttpStatusBadge({ status }: { status: number | null }) {
  if (status == null) return <Badge>…</Badge>
  const color = status >= 500 ? 'var(--err)' : status >= 400 ? 'var(--warn)' : 'var(--ok)'
  return (
    <Badge color={color} className="font-mono">
      {status}
    </Badge>
  )
}
