import { Command, Moon, PanelLeft, Sun, Wifi, WifiOff } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Kbd } from '@/components/ui/field'
import { cn } from '@/lib/utils'
import { useTraceStore, type StreamStatus } from '@/stores/traceStore'
import { useUiStore } from '@/stores/uiStore'

const STREAM_LABEL: Record<StreamStatus, string> = {
  connecting: 'Bağlanıyor',
  live: 'Canlı trace akışı',
  reconnecting: 'Yeniden bağlanıyor',
  offline: 'Bağlantı yok',
}

export function TopBar({ sessionId }: { sessionId: string }) {
  const { theme, toggleTheme, toggleSidebar, setPaletteOpen } = useUiStore()
  const streamStatus = useTraceStore((s) => s.streamStatus)
  const eventCount = useTraceStore((s) => s.events.length)
  const live = streamStatus === 'live'

  return (
    <header className="flex h-12 shrink-0 items-center gap-2 border-b border-border bg-surface px-3">
      <Button variant="ghost" size="icon" aria-label="Kenar çubuğunu daralt/genişlet ( [ )" onClick={toggleSidebar}>
        <PanelLeft />
      </Button>
      <button
        type="button"
        onClick={() => setPaletteOpen(true)}
        className="flex h-8 w-72 items-center gap-2 rounded-md border border-border bg-bg px-2 text-xs text-muted hover:border-muted"
      >
        <Command className="size-3.5" aria-hidden />
        Laboratuvar, senaryo ara…
        <span className="ml-auto">
          <Kbd>Ctrl K</Kbd>
        </span>
      </button>
      <div className="ml-auto flex items-center gap-3">
        <span
          className="hidden font-mono text-[11px] text-muted md:inline"
          title="Bu sekmenin lab oturumu: trace akışı sadece bu oturumun isteklerini gösterir"
        >
          session: {sessionId}
        </span>
        <span
          className={cn(
            'flex items-center gap-1.5 text-xs',
            live ? 'text-ok' : streamStatus === 'offline' ? 'text-err' : 'text-warn',
          )}
          aria-live="polite"
        >
          {live ? <Wifi className="size-3.5" aria-hidden /> : <WifiOff className="size-3.5" aria-hidden />}
          {STREAM_LABEL[streamStatus]}
          <span className="font-mono text-muted">· {eventCount} event</span>
        </span>
        <Button
          variant="ghost"
          size="icon"
          aria-label={theme === 'dark' ? 'Açık temaya geç' : 'Koyu temaya geç'}
          onClick={toggleTheme}
        >
          {theme === 'dark' ? <Sun /> : <Moon />}
        </Button>
      </div>
    </header>
  )
}
