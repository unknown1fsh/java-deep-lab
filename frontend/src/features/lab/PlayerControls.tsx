import { useEffect, useRef, useState, type ReactNode } from 'react'
import { ChevronLeft, ChevronRight, Download, Funnel, Pause, Play, Radio, SkipBack, SkipForward, Upload } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/field'
import { LAYER_META, OBSERVATION_META } from '@/lib/trace'
import { parseImportedTrace, TraceImportError } from '@/lib/traceImport'
import { cn } from '@/lib/utils'
import { useTraceStore } from '@/stores/traceStore'
import { LAYERS, type Layer, type ObservationType, type TraceStatus } from '@/types/trace'
import { labSessionId } from '@/lib/session'

const SPEEDS = [0.5, 1, 2, 4]
const STATUSES: TraceStatus[] = ['SUCCESS', 'FAILED', 'STARTED', 'INFO']

function toggle<T>(list: T[], value: T): T[] {
  return list.includes(value) ? list.filter((v) => v !== value) : [...list, value]
}

export function PlayerControls({ total, index, traceId }: { total: number; index: number; traceId: string | null }) {
  const { t } = useTranslation('lab')
  const { mode, playing, speed, filters, setMode, setPlaying, setSpeed, setCursor, setFilters } = useTraceStore()
  const importTrace = useTraceStore((s) => s.importTrace)
  const [showFilters, setShowFilters] = useState(false)
  const [importError, setImportError] = useState<TraceImportError | null>(null)
  const fileInput = useRef<HTMLInputElement>(null)
  const atEnd = index >= total - 1

  // TE-02: pick a trace export file, validate it, and hand it to the store for replay.
  const onImportFile = async (file: File) => {
    try {
      const { events } = parseImportedTrace(await file.text())
      importTrace(events)
      setImportError(null)
    } catch (error) {
      setImportError(error instanceof TraceImportError ? error : new TraceImportError('importErrors.notJson'))
    }
  }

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
          title={t('player.modeTitle')}
        >
          <Radio /> {mode === 'live' ? t('player.live') : t('player.replay')}
        </Button>
        <span className="mx-1 h-5 w-px bg-border" />
        <Button size="icon" variant="ghost" aria-label={t('player.toStart')} onClick={() => goTo(0)} disabled={total === 0}>
          <SkipBack />
        </Button>
        <Button
          size="icon"
          variant="ghost"
          aria-label={t('player.previous')}
          onClick={() => goTo(index - 1)}
          disabled={index <= 0}
        >
          <ChevronLeft />
        </Button>
        <Button
          size="icon"
          variant="ghost"
          aria-label={playing ? t('player.pause') : t('player.play')}
          onClick={togglePlay}
          disabled={total === 0}
        >
          {playing ? <Pause /> : <Play />}
        </Button>
        <Button size="icon" variant="ghost" aria-label={t('player.next')} onClick={() => goTo(index + 1)} disabled={atEnd}>
          <ChevronRight />
        </Button>
        <Button size="icon" variant="ghost" aria-label={t('player.toEnd')} onClick={() => goTo(total - 1)} disabled={total === 0}>
          <SkipForward />
        </Button>
        <select
          aria-label={t('player.speed')}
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
          aria-label={t('player.position')}
          min={0}
          max={Math.max(total - 1, 0)}
          value={Math.max(index, 0)}
          onChange={(e) => goTo(Number(e.target.value))}
          className="mx-2 min-w-24 flex-1 accent-[var(--accent)]"
          disabled={total === 0}
        />
        <span className="w-16 text-right font-mono text-[11px] text-muted" aria-live="polite" data-testid="player-position">
          {total === 0 ? '0 / 0' : `${index + 1} / ${total}`}
        </span>
        <Button
          size="sm"
          variant={showFilters || activeFilterCount ? 'secondary' : 'ghost'}
          onClick={() => setShowFilters(!showFilters)}
          aria-expanded={showFilters}
        >
          <Funnel /> {activeFilterCount ? t('player.filterCount', { count: activeFilterCount }) : t('player.filters')}
        </Button>
        {traceId && (
          <a
            href={`/api/v1/traces/${traceId}/export?session=${encodeURIComponent(labSessionId())}`}
            download={`trace-${traceId}.json`}
            className="inline-flex size-7 items-center justify-center rounded-md text-muted hover:bg-surface-2 hover:text-text"
            aria-label={t('player.download')}
            title={t('player.download')}
          >
            <Download className="size-4" />
          </a>
        )}
        <input
          ref={fileInput}
          type="file"
          accept="application/json,.json"
          className="hidden"
          data-testid="import-file-input"
          onChange={(e) => {
            const file = e.target.files?.[0]
            if (file) void onImportFile(file)
            // Reset so picking the same (fixed) file again fires another change event.
            e.target.value = ''
          }}
        />
        <button
          type="button"
          className="inline-flex size-7 items-center justify-center rounded-md text-muted hover:bg-surface-2 hover:text-text"
          aria-label={t('player.import')}
          title={t('player.import')}
          data-testid="import-trace"
          onClick={() => fileInput.current?.click()}
        >
          <Upload className="size-4" />
        </button>
      </div>
      {importError && (
        <p
          role="alert"
          data-testid="import-error"
          className="border-t border-border bg-[var(--err)]/10 px-3 py-1.5 text-xs text-[var(--err)]"
        >
          {t(importError.key, importError.params)}
        </p>
      )}
      {showFilters && (
        <div className="space-y-2 border-t border-border px-3 py-2">
          <div className="flex flex-wrap items-center gap-1">
            <span className="w-20 text-[11px] text-muted">{t('player.layer')}</span>
            {LAYERS.map((layer: Layer) => (
              <Chip
                key={layer}
                active={filters.layers.includes(layer)}
                color={LAYER_META[layer].color}
                onClick={() => setFilters({ layers: toggle(filters.layers, layer) })}
              >
                {t(`layers.${layer}.label`)}
              </Chip>
            ))}
          </div>
          <div className="flex flex-wrap items-center gap-1">
            <span className="w-20 text-[11px] text-muted">{t('player.observation')}</span>
            {(Object.keys(OBSERVATION_META) as ObservationType[]).map((type) => (
              <Chip
                key={type}
                active={filters.observationTypes.includes(type)}
                color={OBSERVATION_META[type].colorVar}
                onClick={() => setFilters({ observationTypes: toggle(filters.observationTypes, type) })}
              >
                {OBSERVATION_META[type].short} {t(`observations.${type}.label`)}
              </Chip>
            ))}
            <span className="ml-4 w-12 text-[11px] text-muted">{t('player.status')}</span>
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
            <span className="w-20 text-[11px] text-muted">{t('player.text')}</span>
            <Input
              value={filters.text}
              onChange={(e) => setFilters({ text: e.target.value })}
              placeholder={t('player.textPlaceholder')}
              className="h-7 max-w-64 text-xs"
              aria-label={t('player.textAria')}
            />
            <label className="flex items-center gap-1.5 text-xs text-muted">
              <input
                type="checkbox"
                checked={filters.hideFilterChain}
                onChange={(e) => setFilters({ hideFilterChain: e.target.checked })}
              />
              {t('player.hideFilterChain')}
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
