/** Thin fetch wrapper. All calls are same-origin (/api) — Vite proxies them to Spring Boot in development. */
import { i18n } from '@/i18n'

export interface ProblemDetail {
  type?: string
  title?: string
  status?: number
  detail?: string
  errorCode?: string
  traceId?: string
  fieldErrors?: { field: string; message: string; rejectedValue?: unknown }[]
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly problem: ProblemDetail | null,
  ) {
    super(problem?.detail ?? problem?.title ?? `HTTP ${status}`)
  }
}

export interface RawResponse {
  status: number
  ok: boolean
  traceId: string | null
  body: unknown
  durationMs: number
}

export interface RequestOptions {
  method?: string
  token?: string | null
  body?: unknown
  headers?: Record<string, string>
  signal?: AbortSignal
}

/** Never throws for HTTP errors: lab steps WANT to see 4xx responses. Network failures still throw. */
export async function request(path: string, options: RequestOptions = {}): Promise<RawResponse> {
  // Accept-Language tells the backend which language to serve content and error messages in (issue #34).
  const headers: Record<string, string> = {
    Accept: 'application/json, application/problem+json',
    'Accept-Language': i18n.language,
    ...options.headers,
  }
  if (options.token) headers.Authorization = `Bearer ${options.token}`
  let payload: string | undefined
  if (options.body !== undefined && options.body !== null) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(options.body)
  }
  const started = performance.now()
  const response = await fetch(path, { method: options.method ?? 'GET', headers, body: payload, signal: options.signal })
  const text = await response.text()
  let body: unknown = null
  if (text) {
    try {
      body = JSON.parse(text)
    } catch {
      body = text
    }
  }
  return {
    status: response.status,
    ok: response.ok,
    traceId: response.headers.get('X-Trace-Id'),
    body,
    durationMs: Math.round(performance.now() - started),
  }
}

/** For application data (catalog, lab definitions): throws ApiError on non-2xx. */
export async function getJson<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const result = await request(path, options)
  if (!result.ok) {
    throw new ApiError(result.status, (result.body as ProblemDetail) ?? null)
  }
  return result.body as T
}
