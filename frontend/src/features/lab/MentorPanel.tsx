import { GraduationCap } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/ui/panel'
import type { Scenario } from '@/types/laboratory'
import type { TraceEvent } from '@/types/trace'

const SECTIONS: (keyof Scenario['mentor'])[] = [
  'whatHappened',
  'why',
  'underTheHood',
  'alternative',
  'productionRisk',
  'interviewAngle',
]

export function MentorPanel({ scenario, event }: { scenario: Scenario | null; event: TraceEvent | null }) {
  const { t } = useTranslation('lab')
  if (!scenario) {
    return (
      <EmptyState icon={<GraduationCap />} title={t('mentor.noScenarioTitle')}>
        {t('mentor.noScenarioBody')}
      </EmptyState>
    )
  }
  return (
    <div className="space-y-3 p-3 text-xs leading-relaxed">
      <h3 className="text-sm font-semibold">{scenario.title}</h3>
      {event?.explanation && (
        <section className="rounded-md border border-accent-2/40 bg-accent-2/8 p-2">
          <p className="mb-0.5 text-[11px] font-semibold text-accent-2 uppercase">
            {t('mentor.selectedEvent', { title: event.title })}
          </p>
          <p>{event.explanation}</p>
          {event.educationalNote && <p className="mt-1 text-muted">{event.educationalNote}</p>}
        </section>
      )}
      {SECTIONS.map((key) =>
        scenario.mentor?.[key] ? (
          <section key={key}>
            <p className="mb-0.5 text-[11px] font-semibold text-muted uppercase">{t(`mentor.sections.${key}`)}</p>
            <p>{scenario.mentor[key]}</p>
          </section>
        ) : null,
      )}
    </div>
  )
}
