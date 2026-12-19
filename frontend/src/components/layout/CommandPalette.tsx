import { useEffect, useMemo, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { Search } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { ModuleStatusBadge } from '@/components/ui/badge'
import { useCatalog, useLaboratory } from '@/hooks/queries'
import { changeLanguage, SUPPORTED_LANGUAGES, type Language } from '@/i18n'
import { cn } from '@/lib/utils'
import { useUiStore } from '@/stores/uiStore'
import { moduleHref } from './Sidebar'

interface Entry {
  id: string
  title: string
  subtitle: string
  href?: string
  status?: string
  action?: () => void
}

export function CommandPalette() {
  const { paletteOpen, setPaletteOpen } = useUiStore()
  const { data: catalog } = useCatalog()
  const { data: crudLab } = useLaboratory('product-crud')
  const [query, setQuery] = useState('')
  const [active, setActive] = useState(0)
  const navigate = useNavigate()
  const inputRef = useRef<HTMLInputElement>(null)
  const { t, i18n } = useTranslation()

  const entries = useMemo<Entry[]>(() => {
    const modules: Entry[] =
      catalog?.groups.flatMap((group) =>
        group.modules.map((module) => ({
          id: `m:${module.id}`,
          title: module.title,
          subtitle: `${group.title} · ${module.description}`,
          href: moduleHref(module),
          status: module.status,
        })),
      ) ?? []
    const scenarios: Entry[] =
      crudLab?.scenarios.map((scenario) => ({
        id: `s:${scenario.id}`,
        title: scenario.title,
        subtitle: `${crudLab.title} · ${t('palette.scenarioSuffix')}`,
        href: `/labs/${crudLab.id}?scenario=${scenario.id}`,
      })) ?? []
    const language: Entry = {
      id: 'lang',
      title: t('palette.changeLanguage'),
      subtitle: t('palette.languageEntrySubtitle'),
      action: () => {
        const index = SUPPORTED_LANGUAGES.indexOf(i18n.language as Language)
        changeLanguage(SUPPORTED_LANGUAGES[(index + 1) % SUPPORTED_LANGUAGES.length])
      },
    }
    const all = [...scenarios, ...modules, language]
    const q = query.trim().toLocaleLowerCase(i18n.language)
    return q ? all.filter((e) => `${e.title} ${e.subtitle}`.toLocaleLowerCase(i18n.language).includes(q)) : all
  }, [catalog, crudLab, query, t, i18n.language])

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        setPaletteOpen(!useUiStore.getState().paletteOpen)
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [setPaletteOpen])

  useEffect(() => {
    if (paletteOpen) {
      setQuery('')
      setActive(0)
      requestAnimationFrame(() => inputRef.current?.focus())
    }
  }, [paletteOpen])

  if (!paletteOpen) return null

  const open = (entry: Entry | undefined) => {
    if (!entry) return
    setPaletteOpen(false)
    if (entry.action) entry.action()
    else if (entry.href) navigate(entry.href)
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-start justify-center bg-black/50 pt-[12vh]"
      onMouseDown={() => setPaletteOpen(false)}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-label={t('palette.ariaLabel')}
        className="w-full max-w-xl overflow-hidden rounded-lg border border-border bg-surface shadow-2xl"
        onMouseDown={(e) => e.stopPropagation()}
      >
        <div className="flex items-center gap-2 border-b border-border px-3">
          <Search className="size-4 text-muted" aria-hidden />
          <input
            ref={inputRef}
            value={query}
            onChange={(e) => {
              setQuery(e.target.value)
              setActive(0)
            }}
            onKeyDown={(e) => {
              if (e.key === 'Escape') setPaletteOpen(false)
              if (e.key === 'ArrowDown') {
                e.preventDefault()
                setActive((a) => Math.min(a + 1, entries.length - 1))
              }
              if (e.key === 'ArrowUp') {
                e.preventDefault()
                setActive((a) => Math.max(a - 1, 0))
              }
              if (e.key === 'Enter') open(entries[active])
            }}
            placeholder={t('palette.placeholder')}
            aria-label={t('palette.searchAria')}
            className="h-11 flex-1 bg-transparent text-sm outline-none placeholder:text-muted"
          />
        </div>
        <ul role="listbox" className="max-h-[50vh] overflow-y-auto p-1 scrollbar-thin">
          {entries.length === 0 && <li className="p-4 text-center text-xs text-muted">{t('palette.noResults')}</li>}
          {entries.map((entry, index) => (
            <li
              key={entry.id}
              role="option"
              aria-selected={index === active}
              onMouseEnter={() => setActive(index)}
              onClick={() => open(entry)}
              className={cn('flex cursor-pointer items-center gap-3 rounded-md px-3 py-2', index === active && 'bg-surface-2')}
            >
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm">{entry.title}</p>
                <p className="truncate text-xs text-muted">{entry.subtitle}</p>
              </div>
              {entry.status && <ModuleStatusBadge status={entry.status} />}
            </li>
          ))}
        </ul>
      </div>
    </div>
  )
}
