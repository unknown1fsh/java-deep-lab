import { Command, Moon, PanelLeft, Sun, Wifi, WifiOff } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Kbd } from '@/components/ui/field'
import { changeLanguage, SUPPORTED_LANGUAGES, type Language } from '@/i18n'
import { cn } from '@/lib/utils'
import { useTraceStore, type StreamStatus } from '@/stores/traceStore'
import { useUiStore } from '@/stores/uiStore'
import { maskSessionId } from '@/lib/session'

function streamLabel(status: StreamStatus, t: ReturnType<typeof useTranslation>['t']): string {
  switch (status) {
    case 'connecting':
      return t('topbar.stream.connecting')
    case 'live':
      return t('topbar.stream.live')
    case 'reconnecting':
      return t('topbar.stream.reconnecting')
    case 'offline':
      return t('topbar.stream.offline')
  }
}

/** EN / TR segmented control — one click switches the whole UI without a reload (issue #33). */
export function LanguageSwitcher() {
  const { i18n, t } = useTranslation()
  const current = i18n.language
  return (
    <div
      role="group"
      aria-label={t('topbar.languageAria')}
      className="flex items-center rounded-md border border-border text-[11px] font-semibold"
    >
      {SUPPORTED_LANGUAGES.map((language: Language) => (
        <button
          key={language}
          type="button"
          aria-pressed={current === language}
          onClick={() => changeLanguage(language)}
          className={cn('h-6 w-8 uppercase', current === language ? 'bg-surface-2 text-text' : 'text-muted hover:text-text')}
        >
          {language}
        </button>
      ))}
    </div>
  )
}

export function TopBar({ sessionId }: { sessionId: string }) {
  const { t } = useTranslation()
  const { theme, toggleTheme, toggleSidebar, setPaletteOpen } = useUiStore()
  const streamStatus = useTraceStore((s) => s.streamStatus)
  const eventCount = useTraceStore((s) => s.events.length)
  const live = streamStatus === 'live'

  return (
    <header className="flex h-12 shrink-0 items-center gap-2 border-b border-border bg-surface px-3">
      <Button variant="ghost" size="icon" aria-label={t('topbar.toggleSidebar')} onClick={toggleSidebar}>
        <PanelLeft />
      </Button>
      <button
        type="button"
        onClick={() => setPaletteOpen(true)}
        className="flex h-8 w-72 items-center gap-2 rounded-md border border-border bg-bg px-2 text-xs text-muted hover:border-muted"
      >
        <Command className="size-3.5" aria-hidden />
        {t('topbar.searchPlaceholder')}
        <span className="ml-auto">
          <Kbd>Ctrl K</Kbd>
        </span>
      </button>
      <div className="ml-auto flex items-center gap-3">
        <span className="hidden font-mono text-[11px] text-muted md:inline" title={t('topbar.sessionTitle')}>
          session: {maskSessionId(sessionId)}
        </span>
        <span
          className={cn(
            'flex items-center gap-1.5 text-xs',
            live ? 'text-ok' : streamStatus === 'offline' ? 'text-err' : 'text-warn',
          )}
          aria-live="polite"
        >
          {live ? <Wifi className="size-3.5" aria-hidden /> : <WifiOff className="size-3.5" aria-hidden />}
          {streamLabel(streamStatus, t)}
          <span className="font-mono text-muted">{t('topbar.eventCount', { count: eventCount })}</span>
        </span>
        <LanguageSwitcher />
        <Button
          variant="ghost"
          size="icon"
          aria-label={theme === 'dark' ? t('topbar.toLightTheme') : t('topbar.toDarkTheme')}
          onClick={toggleTheme}
        >
          {theme === 'dark' ? <Sun /> : <Moon />}
        </Button>
      </div>
    </header>
  )
}
