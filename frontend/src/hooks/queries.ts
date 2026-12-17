import { useQuery } from '@tanstack/react-query'
import { getJson } from '@/lib/api'
import type { LaboratoryCatalog, LaboratoryDefinition, SourceFile } from '@/types/laboratory'

export function useCatalog() {
  return useQuery({
    queryKey: ['catalog'],
    queryFn: () => getJson<LaboratoryCatalog>('/api/v1/laboratories/catalog'),
    staleTime: 5 * 60_000,
  })
}

export function useLaboratory(id: string | undefined) {
  return useQuery({
    queryKey: ['laboratory', id],
    queryFn: () => getJson<LaboratoryDefinition>(`/api/v1/laboratories/${encodeURIComponent(id ?? '')}`),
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
