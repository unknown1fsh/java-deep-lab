import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { getJson } from '@/lib/api'
import type { LaboratoryCatalog, LaboratoryDefinition, SourceFile } from '@/types/laboratory'
import type { TraceLinks } from '@/types/trace'
import type { RuntimeInfo } from '@/types/runtime'

export function useCatalog() {
  const { i18n } = useTranslation()
  const language = i18n.language
  return useQuery({
    queryKey: ['catalog', language],
    queryFn: () => getJson<LaboratoryCatalog>('/api/v1/laboratories/catalog', { headers: { 'Accept-Language': language } }),
    staleTime: 5 * 60_000,
  })
}

export function useLaboratory(id: string | undefined) {
  const { i18n } = useTranslation()
  const language = i18n.language
  return useQuery({
    queryKey: ['laboratory', id, language],
    queryFn: () =>
      getJson<LaboratoryDefinition>(`/api/v1/laboratories/${encodeURIComponent(id ?? '')}`, {
        headers: { 'Accept-Language': language },
      }),
    enabled: Boolean(id),
    staleTime: 5 * 60_000,
  })
}

/** Only classes of this project have packaged sources; framework classes are intentionally not served. */
export function useSource(className: string | null) {
  const projectClass = className?.startsWith('com.javadeeplab.') ? className : null
  return useQuery({
    queryKey: ['source', projectClass],
    queryFn: () => getJson<SourceFile>(`/api/v1/sources?className=${encodeURIComponent(projectClass ?? '')}`),
    enabled: Boolean(projectClass),
    staleTime: Infinity,
    retry: false,
  })
}

/** Links from a trace to external tools; jaegerTraceUrl is null unless the backend runs with the otel profile (TE-04). */
export function useTraceLinks() {
  return useQuery({
    queryKey: ['trace-links'],
    queryFn: () => getJson<TraceLinks>('/api/v1/traces/links'),
    staleTime: Infinity,
    retry: false,
  })
}

/** How the server runs (#38): in the public demo lab data resets on a schedule and the reset button is hidden. */
export function useRuntimeInfo() {
  return useQuery({
    queryKey: ['runtime'],
    queryFn: () => getJson<RuntimeInfo>('/api/v1/runtime'),
    staleTime: Infinity,
    retry: false,
  })
}

/** Fills the {traceId} placeholder of a link template. */
export function traceLink(template: string | null | undefined, traceId: string): string | null {
  return template ? template.replace('{traceId}', encodeURIComponent(traceId)) : null
}
