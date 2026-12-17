import { Link, useParams } from 'react-router'
import { ModuleStatusBadge } from '@/components/ui/badge'
import { EmptyState } from '@/components/ui/panel'
import { ModuleIcon } from '@/components/layout/moduleIcon'
import { useCatalog } from '@/hooks/queries'

/** Honest page for modules without a runnable lab yet: no fake content, just scope and roadmap phase. */
export function ModulePage() {
  const { moduleId } = useParams()
  const { data } = useCatalog()
  const entry = data?.groups
    .flatMap((group) => group.modules.map((module) => ({ group, module })))
    .find(({ module }) => module.id === moduleId)

  if (!data) return <EmptyState title="Katalog yükleniyor…" />
  if (!entry) return <EmptyState title="Modül bulunamadı" />
  const { group, module } = entry

  return (
    <div className="mx-auto max-w-2xl space-y-4 p-8">
      <p className="text-xs text-muted">{group.title}</p>
      <div className="flex items-center gap-3">
        <ModuleIcon name={module.icon} className="size-7 text-muted" />
        <h1 className="text-xl font-semibold">{module.title}</h1>
        <ModuleStatusBadge status={module.status} />
      </div>
      <p className="text-sm leading-relaxed">{module.description}</p>
      <div className="rounded-lg border border-border bg-surface p-4 text-sm leading-relaxed text-muted">
        {module.status === 'PLANNED' ? (
          <>
            Bu modülün çalışan laboratuvarı henüz yok. Yol haritasında <strong className="text-text">Faz {module.phase}</strong>{' '}
            içinde planlandı (docs/PRODUCT_ROADMAP.md). Tamamlanmamış bir özellik çalışıyormuş gibi gösterilmez.
          </>
        ) : (
          <>Bu modül kısmen hazır; kapsamı ilgili laboratuvarlar içinden işleniyor.</>
        )}
      </div>
      {module.laboratoryIds.map((id) => (
        <Link key={id} to={`/labs/${id}`} className="text-sm text-accent-2 hover:underline">
          İlgili laboratuvar: {id} →
        </Link>
      ))}
    </div>
  )
}
