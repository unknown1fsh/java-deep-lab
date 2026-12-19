import { useEffect, useState, type ReactNode } from 'react'
import { ChevronLeft, ChevronRight, Download, Funnel, Pause, Play, Radio, SkipBack, SkipForward } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/field'
import { LAYER_META, OBSERVATION_META } from '@/lib/trace'
import { cn } from '@/lib/utils'
import { useTraceStore } from '@/stores/traceStore'
import { LAYERS, type Layer, type ObservationType, type TraceStatus } from '@/types/trace'

const SPEEDS = [0.5, 1, 2, 4]
const STATUSES: TraceStatus[] = ['SUCCESS', 'FAILED', 'STARTED', 'INFO']

function toggle<T>(list: T[], value: T): T[] {
  return list.includes(value) ? list.filter((v) => v !== value) : [...list, value]
}

export function PlayerControls({ total, index, traceId }: { total: number; index: number; traceId: string | null }) {
  const { mode, playing, speed, filters, setMode, setPlaying, setSpeed, setCursor, setFilters } = useTraceStore()
  const [showFilters, setShowFilters] = useState(false)
  const atEnd = index >= total - 1

  // Replay clock: advance one event per tick; stop at the end.
  useEffect(() => {
    if (mode !== 'replay' || !playing) return
    if (atEnd) {
      setPlaying(false)
      return
    }
    const timer = window.setTimeout(() => setCursor(index + 1), 650 / speed)
    return () => window.clearTimeout(timer)
  }, [mode, playing, speed, index, atEnd, setCursor, setPlaying])

  const goTo = (target: number) => {
    if (mode === 'live') setMode('replay')
    setCursor(Math.min(Math.max(target, 0), Math.max(total - 1, 0)))
  }

  const togglePlay = () => {
    if (mode === 'live') {
      setMode('replay')
      setCursor(0)
      setPlaying(true)
      return
    }
    if (atEnd) setCursor(0)
    setPlaying(!playing)
  }

  // Keyboard: Space play/pause, ←/→ step (not while typing).
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement
      if (['INPUT', 'TEXTAREA', 'SELECT', 'BUTTON'].includes(target.tagName) || target.isContentEditable) return
      if (target.closest('.monaco-editor')) return
      if (event.key === ' ') {
        event.preventDefault()
        togglePlay()
      }
      if (event.key === 'ArrowRight') {
        event.preventDefault()
        goTo(index + 1)
      }
      if (event.key === 'ArrowLeft') {
        event.preventDefault()
        goTo(index - 1)
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  })

  const activeFilterCount =
    filters.layers.length + filters.observationTypes.length + filters.statuses.length + (filters.text ? 1 : 0)

  return (
    <div className="shrink-0 border-b border-border bg-surface-2/60">
      <div className="flex h-10 items-center gap-1 px-2">
        <Button
          size="sm"
          variant={mode === 'live' ? 'primary' : 'secondary'}
          onClick={() => setMode(mode === 'live' ? 'replay' : 'live')}
          aria-pressed={mode === 'live'}
          title="Live: en yeni event'i takip et · Replay: adım adım oynat"
        >
          <Radio /> {mode === 'live' ? 'Live' : 'Replay'}
        </Button>
        <span className="mx-1 h-5 w-px bg-border" />
        <Button size="icon" variant="ghost" aria-label="Başa dön" onClick={() => goTo(0)} disabled={total === 0}>
          <SkipBack />
        </Button>
        <Button size="icon" variant="ghost" aria-label="Önceki event (←)" onClick={() => goTo(index - 1)} disabled={index <= 0}>
          <ChevronLeft />
        </Button>
        <Button
          size="icon"
          variant="ghost"
          aria-label={playing ? 'Duraklat (Space)' : 'Oynat (Space)'}
          onClick={togglePlay}
          disabled={total === 0}
        >
          {playing ? <Pause /> : <Play />}
        </Button>
        <Button size="icon" variant="ghost" aria-label="Sonraki event (→)" onClick={() => goTo(index + 1)} disabled={atEnd}>
          <ChevronRight />
        </Button>
        <Button size="icon" variant="ghost" aria-label="Sona git" onClick={() => goTo(total - 1)} disabled={total === 0}>
          <SkipForward />
        </Button>
        <select
          aria-label="Oynatma hızı"
          value={speed}
          onChange={(e) => setSpeed(Number(e.target.value))}
          className="h-7 rounded-md border border-border bg-bg px-1 text-xs"
        >
          {SPEEDS.map((s) => (
            <option key={s} value={s}>
              {s}×
            </option>
          ))}
        </select>
        <input
          type="range"
          aria-label="Trace içinde konum"
          min={0}
          max={Math.max(total - 1, 0)}
          value={Math.max(index, 0)}
          onChange={(e) => goTo(Number(e.target.value))}
          className="mx-2 min-w-24 flex-1 accent-[var(--accent)]"
          disabled={total === 0}
        />
        <span className="w-16 text-right font-mono text-[11px] text-muted" aria-live="polite">
          {total === 0 ? '0 / 0' : `${index + 1} / ${total}`}
        </span>
        <Button
          size="sm"
          variant={showFilters || activeFilterCount ? 'secondary' : 'ghost'}
          onClick={() => setShowFilters(!showFilters)}
          aria-expanded={showFilters}
        >
          <Funnel /> Filtre{activeFilterCount ? ` (${activeFilterCount})` : ''}
        </Button>
        {traceId && (
          <a
            href={`/api/v1/traces/${traceId}/export`}
            download={`trace-${traceId}.json`}
            className="inline-flex size-7 items-center justify-center rounded-md text-muted hover:bg-surface-2 hover:text-text"
            aria-label="Trace'i JSON olarak indir"
            title="Trace'i JSON olarak indir"
          >
            <Download className="size-4" />
          </a>
        )}
      </div>
      {showFilters && (
        <div className="space-y-2 border-t border-border px-3 py-2">
          <div className="flex flex-wrap items-center gap-1">
            <span className="w-20 text-[11px] text-muted">Katman</span>
            {LAYERS.map((layer: Layer) => (
              <Chip
                key={layer}
                active={filters.layers.includes(layer)}
                color={LAYER_META[layer].color}
                onClick={() => setFilters({ layers: toggle(filters.layers, layer) })}
              >
                {LAYER_META[layer].label}
              </Chip>
            ))}
          </div>
          <div className="flex flex-wrap items-center gap-1">
            <span className="w-20 text-[11px] text-muted">Gözlem</span>
            {(Object.keys(OBSERVATION_META) as ObservationType[]).map((type) => (
              <Chip
                key={type}
                active={filters.observationTypes.includes(type)}
                color={OBSERVATION_META[type].colorVar}
                onClick={() => setFilters({ observationTypes: toggle(filters.observationTypes, type) })}
              >
                {OBSERVATION_META[type].short} {OBSERVATION_META[type].label}
              </Chip>
            ))}
            <span className="ml-4 w-12 text-[11px] text-muted">Durum</span>
            {STATUSES.map((status) => (
              <Chip
                key={status}
                active={filters.statuses.includes(status)}
                onClick={() => setFilters({ statuses: toggle(filters.statuses, status) })}
              >
                {status}
              </Chip>
            ))}
          </div>
          <div className="flex items-center gap-3">
            <span className="w-20 text-[11px] text-muted">Metin</span>
            <Input
              value={filters.text}
              onChange={(e) => setFilters({ text: e.target.value })}
              placeholder="sınıf, method, SQL…"
              className="h-7 max-w-64 text-xs"
              aria-label="Metin filtresi"
            />
            <label className="flex items-center gap-1.5 text-xs text-muted">
              <input
                type="checkbox"
                checked={filters.hideFilterChain}
                onChange={(e) => setFilters({ hideFilterChain: e.target.checked })}
              />
              Security filter zincirini gizle
            </label>
          </div>
        </div>
      )}
    </div>
  )
}

function Chip({
  active,
  color,
  onClick,
  children,
}: {
  active: boolean
  color?: string
  onClick: () => void
  children: ReactNode
}) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        'rounded border px-1.5 py-px text-[11px]',
        active ? 'border-accent bg-accent/15 text-text' : 'border-border text-muted hover:text-text',
      )}
      style={active && color ? { borderColor: color } : undefined}
    >
      {children}
    </button>
  )
}
