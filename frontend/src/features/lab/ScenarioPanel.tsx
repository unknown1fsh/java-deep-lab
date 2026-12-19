import { useEffect, useMemo, useState } from 'react'
import { CircleCheck, CircleX, Play, RotateCcw } from 'lucide-react'
import { Badge, HttpStatusBadge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Field, Input, Kbd, Select } from '@/components/ui/field'
import { PanelHeader } from '@/components/ui/panel'
import { useScenarioRunner, type StepResult } from '@/hooks/useScenarioRunner'
import { request } from '@/lib/api'
import { cn } from '@/lib/utils'
import { useTraceStore } from '@/stores/traceStore'
import type { LaboratoryDefinition, Scenario } from '@/types/laboratory'

const KIND_COLOR: Record<Scenario['kind'], string> = {
  HAPPY: 'var(--ok)',
  BREAK: 'var(--err)',
  FIX: 'var(--accent-2)',
  COMPARE: 'var(--sim)',
}

const KIND_LABEL: Record<Scenario['kind'], string> = {
  HAPPY: 'happy path',
  BREAK: 'kır',
  FIX: 'düzelt',
  COMPARE: 'karşılaştır',
}

function defaults(scenario: Scenario | undefined): Record<string, string> {
  return Object.fromEntries((scenario?.parameters ?? []).map((p) => [p.name, p.defaultValue ?? '']))
}

export function ScenarioPanel({
  lab,
  sessionId,
  scenarioId,
  onScenarioChange,
}: {
  lab: LaboratoryDefinition
  sessionId: string
  scenarioId: string
  onScenarioChange: (id: string) => void
}) {
  const scenario = useMemo(() => lab.scenarios.find((s) => s.id === scenarioId) ?? lab.scenarios[0], [lab, scenarioId])
  const [params, setParams] = useState<Record<string, string>>(() => defaults(scenario))
  const [resetMessage, setResetMessage] = useState<string | null>(null)
  const { run, reset, results, state } = useScenarioRunner(sessionId, lab.id)
  const setMode = useTraceStore((s) => s.setMode)

  useEffect(() => {
    setParams(defaults(scenario))
    reset()
  }, [scenario, reset])

  const start = () => {
    setMode('live')
    void run(scenario, params)
  }

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.ctrlKey && event.key === 'Enter' && state !== 'running') {
        event.preventDefault()
        start()
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  })

  const resetLab = async () => {
    setResetMessage(null)
    try {
      const login = await request('/api/v1/auth/demo-login', { method: 'POST', body: { username: 'admin' } })
      const token = (login.body as { accessToken?: string } | null)?.accessToken
      const response = await request(`/api/v1/laboratories/${lab.id}/reset`, { method: 'POST', token })
      setResetMessage(response.ok ? 'Lab verisi başlangıç durumuna döndü.' : `Reset başarısız: HTTP ${response.status}`)
    } catch (error) {
      setResetMessage(`Reset başarısız: ${error instanceof Error ? error.message : String(error)}`)
    }
  }

  return (
    <div className="flex h-full min-h-0 flex-col bg-surface">
      <div className="shrink-0 space-y-1 border-b border-border p-3">
        <h1 className="text-base font-semibold">{lab.title}</h1>
        <p className="text-xs leading-relaxed text-muted">{lab.description}</p>
        <div className="flex flex-wrap gap-1 pt-1">
          <Badge>{lab.difficulty}</Badge>
          <Badge>{lab.estimatedDuration}</Badge>
          <Badge>{lab.scenarios.length} senaryo</Badge>
        </div>
      </div>

      <PanelHeader
        title="Senaryolar"
        actions={
          lab.resettable && (
            <Button size="sm" variant="ghost" onClick={resetLab} title="Lab verisini sentetik başlangıç verisine döndür (admin)">
              <RotateCcw /> Reset
            </Button>
          )
        }
      />
      {resetMessage && <p className="shrink-0 border-b border-border px-3 py-1 text-[11px] text-muted">{resetMessage}</p>}

      <div className="min-h-0 flex-1 overflow-y-auto scrollbar-thin">
        <ul className="p-1" aria-label="Senaryo listesi">
          {lab.scenarios.map((s) => (
            <li key={s.id}>
              <button
                type="button"
                onClick={() => onScenarioChange(s.id)}
                aria-current={s.id === scenario.id}
                className={cn(
                  'flex w-full items-center gap-2 rounded-md px-2 py-1.5 text-left text-[13px]',
                  s.id === scenario.id ? 'bg-surface-2 text-text' : 'text-muted hover:bg-surface-2/60 hover:text-text',
                )}
              >
                <span className="size-1.5 shrink-0 rounded-full" style={{ background: KIND_COLOR[s.kind] }} aria-hidden />
                <span className="truncate">{s.title}</span>
              </button>
            </li>
          ))}
        </ul>

        <div className="space-y-3 border-t border-border p-3">
          <div className="flex items-center gap-1.5">
            <Badge color={KIND_COLOR[scenario.kind]}>{KIND_LABEL[scenario.kind]}</Badge>
            <Badge>{scenario.teachingStep}</Badge>
          </div>
          <p className="text-xs leading-relaxed">{scenario.description}</p>

          {scenario.parameters.length > 0 && (
            <div className="space-y-2">
              {scenario.parameters.map((p) => {
                const id = `param-${p.name}`
                const value = params[p.name] ?? ''
                const onChange = (v: string) => setParams((prev) => ({ ...prev, [p.name]: v }))
                return (
                  <Field key={p.name} label={p.label} hint={p.description} htmlFor={id}>
                    {p.type === 'select' ? (
                      <Select id={id} value={value} onChange={(e) => onChange(e.target.value)}>
                        {(p.options ?? []).map((o) => (
                          <option key={o} value={o}>
                            {o}
                          </option>
                        ))}
                      </Select>
                    ) : (
                      <Input
                        id={id}
                        type={p.type === 'password' ? 'password' : p.type === 'number' ? 'number' : 'text'}
                        autoComplete={p.type === 'password' ? 'off' : undefined}
                        value={value}
                        onChange={(e) => onChange(e.target.value)}
                      />
                    )}
                  </Field>
                )
              })}
            </div>
          )}

          <ol className="space-y-1 font-mono text-[11px]" aria-label="Adımlar">
            {scenario.steps.map((step, i) => (
              <li key={i} className="flex items-center gap-1.5 text-muted">
                <span className="w-4 text-right">{i + 1}.</span>
                <Badge>{step.actor}</Badge>
                <span className="font-semibold text-text">{step.method}</span>
                <span className="truncate">{step.path.replace('/api/v1', '')}</span>
                {step.expectStatus && <span className="ml-auto">→ {step.expectStatus}</span>}
              </li>
            ))}
          </ol>

          <Button variant="primary" className="w-full" onClick={start} disabled={state === 'running'}>
            <Play /> {state === 'running' ? 'Çalışıyor…' : 'Senaryoyu çalıştır'} <Kbd>Ctrl ↵</Kbd>
          </Button>

          {results.length > 0 && <StepResults results={results} />}
        </div>
      </div>
    </div>
  )
}

function StepResults({ results }: { results: StepResult[] }) {
  const selectTrace = useTraceStore((s) => s.selectTrace)
  return (
    <ol className="space-y-1.5" aria-label="Sonuçlar" aria-live="polite">
      {results.map((r) => (
        <li
          key={r.index}
          className={cn('rounded-md border bg-bg text-xs', r.matched === false ? 'border-err/50' : 'border-border')}
        >
          <div className="flex items-center gap-1.5 px-2 py-1">
            {r.matched === false ? (
              <CircleX className="size-4 text-err" aria-label="Beklenen sonuç değil" />
            ) : (
              <CircleCheck className="size-4 text-ok" aria-label="Beklenen sonuç" />
            )}
            <span className="truncate">{r.label}</span>
            <span className="ml-auto flex items-center gap-1">
              <HttpStatusBadge status={r.status} />
              {r.expectStatus && r.status !== r.expectStatus && (
                <span className="text-[10px] text-err">beklenen {r.expectStatus}</span>
              )}
            </span>
          </div>
          {r.error && <p className="border-t border-border px-2 py-1 text-err">{r.error}</p>}
          {!r.error && (
            <details className="border-t border-border">
              <summary className="cursor-pointer px-2 py-1 font-mono text-[11px] text-muted">
                {r.method} {r.path} · {r.durationMs} ms
              </summary>
              {r.requestBody != null && (
                <pre className="max-h-40 overflow-auto border-t border-border px-2 py-1 font-mono text-[11px]">
                  → {JSON.stringify(r.requestBody, null, 2)}
                </pre>
              )}
              <pre className="max-h-56 overflow-auto border-t border-border px-2 py-1 font-mono text-[11px]">
                ← {JSON.stringify(r.body, null, 2)}
              </pre>
            </details>
          )}
          {r.traceId && (
            <button
              type="button"
              onClick={() => selectTrace(r.traceId)}
              className="w-full border-t border-border px-2 py-1 text-left font-mono text-[11px] text-accent-2 hover:underline"
            >
              trace {r.traceId.slice(0, 12)}… göster
            </button>
          )}
        </li>
      ))}
    </ol>
  )
}
