import { useCallback, useRef, useState } from 'react'
import { i18n } from '@/i18n'
import { request } from '@/lib/api'
import { PlaceholderError, randomToken, resolvePath, resolveValue, type PlaceholderContext } from '@/lib/placeholders'
import { useAuthStore } from '@/stores/authStore'
import type { Actor, Scenario } from '@/types/laboratory'

export interface StepResult {
  index: number
  label: string
  actor: Actor
  method: string
  path: string
  requestBody: unknown
  status: number | null
  expectStatus: number | null
  matched: boolean | null
  body: unknown
  traceId: string | null
  durationMs: number | null
  error: string | null
}

export type RunState = 'idle' | 'running' | 'done' | 'failed'

interface TokenResponse {
  accessToken: string
  expiresInSeconds: number
}

async function tokenFor(actor: Actor): Promise<string | null> {
  if (actor === 'anonymous') return null
  const auth = useAuthStore.getState()
  const cached = auth.validToken(actor)
  if (cached) return cached
  // Deliberately WITHOUT X-Lab-Session: obtaining a token is plumbing, not part of the scenario's trace.
  const response = await request('/api/v1/auth/demo-login', { method: 'POST', body: { username: actor } })
  if (!response.ok) throw new Error(i18n.t('lab:runner.demoTokenFailed', { actor, status: response.status }))
  const token = response.body as TokenResponse
  auth.setToken(actor, token.accessToken, token.expiresInSeconds)
  return token.accessToken
}

/** Runs a scenario's HTTP steps sequentially against the REAL backend. Stops at the first step that cannot run. */
export function useScenarioRunner(sessionId: string, laboratoryId: string) {
  const [results, setResults] = useState<StepResult[]>([])
  const [state, setState] = useState<RunState>('idle')
  const abortRef = useRef<AbortController | null>(null)

  const run = useCallback(
    async (scenario: Scenario, params: Record<string, string>) => {
      abortRef.current?.abort()
      const controller = new AbortController()
      abortRef.current = controller
      setResults([])
      setState('running')
      const context: PlaceholderContext = {
        params,
        paramTypes: Object.fromEntries(scenario.parameters.map((p) => [p.name, p.type])),
        stepBodies: [],
        random: randomToken(),
      }
      let failed = false
      for (const [index, step] of scenario.steps.entries()) {
        const base: StepResult = {
          index,
          label: step.label,
          actor: step.actor,
          method: step.method,
          path: step.path,
          requestBody: null,
          status: null,
          expectStatus: step.expectStatus,
          matched: null,
          body: null,
          traceId: null,
          durationMs: null,
          error: null,
        }
        try {
          const path = resolvePath(step.path, context)
          const body = step.body == null ? undefined : resolveValue(step.body, context)
          const token = await tokenFor(step.actor)
          const response = await request(path, {
            method: step.method,
            token,
            body,
            signal: controller.signal,
            headers: { 'X-Lab-Session': sessionId, 'X-Lab-Id': laboratoryId, 'X-Lab-Scenario': scenario.id },
          })
          context.stepBodies.push(response.body)
          const result: StepResult = {
            ...base,
            path,
            requestBody: body ?? null,
            status: response.status,
            body: response.body,
            traceId: response.traceId,
            durationMs: response.durationMs,
            matched: step.expectStatus == null ? null : response.status === step.expectStatus,
          }
          setResults((previous) => [...previous, result])
        } catch (error) {
          if (controller.signal.aborted) return
          const message = error instanceof PlaceholderError || error instanceof Error ? error.message : String(error)
          setResults((previous) => [...previous, { ...base, error: message, matched: false }])
          failed = true
          break
        }
      }
      setState(failed ? 'failed' : 'done')
    },
    [sessionId, laboratoryId],
  )

  const reset = useCallback(() => {
    abortRef.current?.abort()
    setResults([])
    setState('idle')
  }, [])

  return { run, reset, results, state }
}
