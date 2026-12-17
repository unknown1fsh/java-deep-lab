import { useEffect } from 'react'
import { Outlet } from 'react-router'
import { useTraceStream } from '@/hooks/useTraceStream'
import { labSessionId } from '@/lib/session'
import { useUiStore } from '@/stores/uiStore'
import { CommandPalette } from './CommandPalette'
import { Sidebar } from './Sidebar'
import { TopBar } from './TopBar'

const sessionId = labSessionId()

export function AppShell() {
  const theme = useUiStore((s) => s.theme)
  const toggleSidebar = useUiStore((s) => s.toggleSidebar)
  useTraceStream(sessionId)

  useEffect(() => {
    document.documentElement.classList.toggle('dark', theme === 'dark')
  }, [theme])

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement
      if (event.key === '[' && !['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName) && !target.isContentEditable) {
        toggleSidebar()
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [toggleSidebar])

  return (
    <div className="flex h-full">
      <Sidebar />
      <div className="flex min-w-0 flex-1 flex-col">
        <TopBar sessionId={sessionId} />
        <main className="min-h-0 flex-1">
          <Outlet context={{ sessionId }} />
        </main>
      </div>
      <CommandPalette />
    </div>
  )
}
