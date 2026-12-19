import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { LaboratoryDefinition } from '@/types/laboratory'

function Details({ summary, children }: { summary: string; children: ReactNode }) {
  return (
    <details className="rounded-md border border-border bg-bg">
      <summary className="cursor-pointer px-2 py-1.5 font-medium select-none">{summary}</summary>
      <div className="border-t border-border px-2 py-1.5 leading-relaxed">{children}</div>
    </details>
  )
}

export function TheoryPanel({ lab }: { lab: LaboratoryDefinition }) {
  const { t } = useTranslation('lab')
  return (
    <div className="space-y-4 p-3 text-xs leading-relaxed">
      <section>
        <p className="mb-1 text-[11px] font-semibold text-muted uppercase">{t('theory.learningObjectives')}</p>
        <ul className="list-disc space-y-0.5 pl-4">
          {lab.learningObjectives.map((objective) => (
            <li key={objective}>{objective}</li>
          ))}
        </ul>
      </section>
      {lab.theoryContent.map((section) => (
        <section key={section.title}>
          <h3 className="mb-1 text-sm font-semibold">{section.title}</h3>
          <p className="whitespace-pre-line">{section.body}</p>
        </section>
      ))}
    </div>
  )
}

export function InterviewPanel({ lab }: { lab: LaboratoryDefinition }) {
  const { t } = useTranslation('lab')
  return (
    <div className="space-y-4 p-3 text-xs">
      <section className="space-y-1.5">
        <p className="text-[11px] font-semibold text-muted uppercase">{t('theory.interviewQuestions')}</p>
        {lab.interviewQuestions.map((q) => (
          <Details key={q.question} summary={`[${q.level}] ${q.question}`}>
            <p>{q.answer}</p>
            {q.followUps && q.followUps.length > 0 && (
              <ul className="mt-1 list-disc pl-4 text-muted">
                {q.followUps.map((followUp) => (
                  <li key={followUp}>{followUp}</li>
                ))}
              </ul>
            )}
          </Details>
        ))}
      </section>
      <section className="space-y-1.5">
        <p className="text-[11px] font-semibold text-muted uppercase">{t('theory.challenges')}</p>
        {lab.challenges.map((challenge) => (
          <div key={challenge.title} className="space-y-1 rounded-md border border-border p-2">
            <p className="font-semibold">{challenge.title}</p>
            <p>{challenge.description}</p>
            <Details summary={t('theory.hint')}>{challenge.hint}</Details>
            <Details summary={t('theory.solution')}>{challenge.solution}</Details>
          </div>
        ))}
      </section>
    </div>
  )
}
