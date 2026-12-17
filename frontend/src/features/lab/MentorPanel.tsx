import { GraduationCap } from 'lucide-react'
import { EmptyState } from '@/components/ui/panel'
import type { Scenario } from '@/types/laboratory'
import type { TraceEvent } from '@/types/trace'

const SECTIONS: { key: keyof Scenario['mentor']; title: string }[] = [
  { key: 'whatHappened', title: 'Ne oldu?' },
  { key: 'why', title: 'Neden?' },
  { key: 'underTheHood', title: 'Arka planda' },
  { key: 'alternative', title: 'Alternatif' },
  { key: 'productionRisk', title: 'Production riski' },
  { key: 'interviewAngle', title: 'Mülakatta' },
]

export function MentorPanel({ scenario, event }: { scenario: Scenario | null; event: TraceEvent | null }) {
  if (!scenario) {
    return (
      <EmptyState icon={<GraduationCap />} title="Senaryo seçilmedi">
        Soldan bir senaryo seç.
      </EmptyState>
    )
  }
  return (
    <div className="space-y-3 p-3 text-xs leading-relaxed">
      <h3 className="text-sm font-semibold">{scenario.title}</h3>
      {event?.explanation && (
        <section className="rounded-md border border-accent-2/40 bg-accent-2/8 p-2">
          <p className="mb-0.5 text-[11px] font-semibold text-accent-2 uppercase">Seçili event: {event.title}</p>
          <p>{event.explanation}</p>
          {event.educationalNote && <p className="mt-1 text-muted">{event.educationalNote}</p>}
        </section>
      )}
      {SECTIONS.map(({ key, title }) =>
        scenario.mentor?.[key] ? (
          <section key={key}>
            <p className="mb-0.5 text-[11px] font-semibold text-muted uppercase">{title}</p>
            <p>{scenario.mentor[key]}</p>
          </section>
        ) : null,
      )}
    </div>
  )
}
