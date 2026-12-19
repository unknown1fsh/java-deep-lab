import type { CSSProperties, ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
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
  const { t } = useTranslation('lab')
  const meta = OBSERVATION_META[type]
  const label = t(`observations.${type}.label`)
  return (
    <Badge color={meta.colorVar} title={`${type}: ${label}`}>
      <span aria-hidden>{meta.short}</span>
      {compact ? <span className="sr-only">{label}</span> : label}
    </Badge>
  )
}

const MODULE_STATUS_COLOR: Record<string, string> = {
  AVAILABLE: 'var(--ok)',
  PARTIAL: 'var(--warn)',
  PLANNED: 'var(--muted)',
}

const MODULE_STATUS_KEY: Record<string, 'available' | 'partial' | 'planned'> = {
  AVAILABLE: 'available',
  PARTIAL: 'partial',
  PLANNED: 'planned',
}

export function ModuleStatusBadge({ status }: { status: string }) {
  const { t } = useTranslation()
  return (
    <Badge color={MODULE_STATUS_COLOR[status] ?? MODULE_STATUS_COLOR.PLANNED}>
      {t(`status.${MODULE_STATUS_KEY[status] ?? 'planned'}`)}
    </Badge>
  )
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
