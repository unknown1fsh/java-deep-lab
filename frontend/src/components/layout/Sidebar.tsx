import { NavLink } from 'react-router'
import { FlaskConical } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useCatalog } from '@/hooks/queries'
import { cn } from '@/lib/utils'
import { useUiStore } from '@/stores/uiStore'
import type { CatalogModule } from '@/types/laboratory'
import { ModuleIcon } from './moduleIcon'

export function moduleHref(module: CatalogModule): string {
  return module.status !== 'PLANNED' && module.laboratoryIds.length ? `/labs/${module.laboratoryIds[0]}` : `/modules/${module.id}`
}

const STATUS_DOT: Record<string, string> = {
  AVAILABLE: 'bg-ok',
  PARTIAL: 'bg-warn',
  PLANNED: 'bg-border',
}

export function Sidebar() {
  const { t } = useTranslation()
  const collapsed = useUiStore((s) => s.sidebarCollapsed)
  const { data, isError } = useCatalog()

  return (
    <nav
      aria-label={t('nav.modules')}
      className={cn(
        'flex h-full shrink-0 flex-col border-r border-border bg-surface transition-[width]',
        collapsed ? 'w-14' : 'w-64',
      )}
    >
      <NavLink to="/" className="flex h-12 shrink-0 items-center gap-2 border-b border-border px-4">
        <FlaskConical className="size-5 text-accent" aria-hidden />
        {!collapsed && <span className="text-sm font-semibold tracking-tight">Java Deep Lab</span>}
      </NavLink>
      <div className="min-h-0 flex-1 overflow-y-auto py-2 scrollbar-thin">
        {isError && !collapsed && <p className="px-4 text-xs text-err">{t('errors.catalogLoadFailed')}</p>}
        {data?.groups.map((group) => (
          <div key={group.id} className="mb-2">
            {!collapsed && (
              <p className="px-4 pt-2 pb-1 text-[10px] font-semibold tracking-wider text-muted uppercase">{group.title}</p>
            )}
            <ul>
              {group.modules.map((module) => (
                <li key={module.id}>
                  <NavLink
                    to={moduleHref(module)}
                    title={`${module.title} — ${module.status}`}
                    className={({ isActive }) =>
                      cn(
                        'mx-2 flex h-7 items-center gap-2 rounded-md px-2 text-[13px]',
                        isActive ? 'bg-surface-2 text-text' : 'text-muted hover:bg-surface-2/60 hover:text-text',
                        module.status === 'PLANNED' && 'opacity-60',
                      )
                    }
                  >
                    <ModuleIcon name={module.icon} className="size-4 shrink-0" />
                    {!collapsed && <span className="truncate">{module.title}</span>}
                    {!collapsed && (
                      <span
                        className={cn('ml-auto size-1.5 shrink-0 rounded-full', STATUS_DOT[module.status])}
                        aria-label={module.status}
                      />
                    )}
                  </NavLink>
                </li>
              ))}
            </ul>
          </div>
        ))}
      </div>
      {!collapsed && (
        <div className="flex shrink-0 gap-3 border-t border-border px-4 py-2 text-[10px] text-muted">
          <span className="flex items-center gap-1">
            <span className="size-1.5 rounded-full bg-ok" />
            {t('status.available')}
          </span>
          <span className="flex items-center gap-1">
            <span className="size-1.5 rounded-full bg-warn" />
            {t('status.partial')}
          </span>
          <span className="flex items-center gap-1">
            <span className="size-1.5 rounded-full bg-border" />
            {t('status.planned')}
          </span>
        </div>
      )}
    </nav>
  )
}
