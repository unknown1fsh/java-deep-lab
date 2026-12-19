import { Link } from 'react-router'
import { ArrowRight, FlaskConical } from 'lucide-react'
import { ModuleStatusBadge } from '@/components/ui/badge'
import { EmptyState } from '@/components/ui/panel'
import { moduleHref } from '@/components/layout/Sidebar'
import { ModuleIcon } from '@/components/layout/moduleIcon'
import { useCatalog } from '@/hooks/queries'

export function HomePage() {
  const { data, isLoading, isError } = useCatalog()

  if (isLoading) return <EmptyState title="Katalog yükleniyor…" />
  if (isError || !data) {
    return (
      <EmptyState icon={<FlaskConical />} title="Backend'e ulaşılamadı">
        Backend'i başlat (IntelliJ: "Backend (education)" run configuration) ve sayfayı yenile.
      </EmptyState>
    )
  }

  const modules = data.groups.flatMap((g) => g.modules)
  const ready = modules.filter((m) => m.status !== 'PLANNED')

  return (
    <div className="h-full overflow-y-auto scrollbar-thin">
      <div className="mx-auto max-w-6xl space-y-8 p-8">
        <section className="space-y-3">
          <h1 className="text-2xl font-semibold tracking-tight">Java Deep Lab</h1>
          <p className="max-w-3xl text-sm leading-relaxed text-muted">
            Bir isteğin Servlet Filter'dan PostgreSQL commit'ine kadar gerçekten nereden geçtiğini canlı izle. Ekrandaki her event
            backend'in o an ürettiği gerçek bir gözlemdir; doğrudan ölçülemeyen adımlar "çıkarım" olarak işaretlenir.
          </p>
          <Link
            to="/labs/product-crud"
            className="inline-flex h-9 items-center gap-2 rounded-md bg-accent px-4 text-sm font-medium text-black hover:brightness-110"
          >
            İlk laboratuvar: Product CRUD Lab <ArrowRight className="size-4" />
          </Link>
          <p className="text-xs text-muted">
            {ready.length} / {modules.length} modülde çalışan içerik var. Diğerleri yol haritasında "Planlandı" olarak duruyor.
          </p>
        </section>

        {data.groups.map((group) => (
          <section key={group.id} className="space-y-2">
            <h2 className="text-xs font-semibold tracking-wider text-muted uppercase">{group.title}</h2>
            <div className="grid grid-cols-1 gap-2 sm:grid-cols-2 xl:grid-cols-3">
              {group.modules.map((module) => (
                <Link
                  key={module.id}
                  to={moduleHref(module)}
                  className="flex gap-3 rounded-lg border border-border bg-surface p-3 hover:border-muted"
                >
                  <ModuleIcon name={module.icon} className="mt-0.5 size-5 shrink-0 text-muted" />
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <span className="truncate text-sm font-medium">{module.title}</span>
                      <span className="ml-auto">
                        <ModuleStatusBadge status={module.status} />
                      </span>
                    </div>
                    <p className="mt-0.5 line-clamp-2 text-xs text-muted">{module.description}</p>
                  </div>
                </Link>
              ))}
            </div>
          </section>
        ))}
      </div>
    </div>
  )
}
