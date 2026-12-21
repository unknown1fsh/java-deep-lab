import type { TraceGroup } from '@/lib/trace'
import type { TraceEvent } from '@/types/trace'

/**
 * TE-01 Compare Executions: aligns two traces of the same operation (e.g. PUT vs PATCH of a product)
 * step by step and extracts the facts that differ — query count, duration, transaction outcome and the
 * columns touched by UPDATE statements.
 */

/** One aligned step: an event on the left trace, the right trace, or both when the work matches. */
export interface AlignedRow {
  left: TraceEvent | null
  right: TraceEvent | null
}

/** Columns touched by a trace's UPDATE statements, in first-appearance order. */
export interface UpdateFacts {
  columns: string[]
  statementCount: number
}

export interface TraceStats {
  eventCount: number
  sqlCount: number
  durationMicros: number | null
  httpStatus: number | null
  committed: boolean
  rolledBack: boolean
  updateColumns: string[]
  updateStatementCount: number
}

export interface TraceComparison {
  rows: AlignedRow[]
  left: TraceStats
  right: TraceStats
  /** Steps that produced the same key in both executions. */
  matchedCount: number
}

/**
 * A stable identity for alignment: the same work in two executions must produce the same key. SQL is matched by
 * its normalized statement (parameters live in `queryParameters`, so the statement text is comparable as-is);
 * method calls by class + method; everything else by type + title. Deliberately NOT keyed by span id, duration
 * or timestamp — those differ between executions even when the work is identical.
 */
export function eventKey(event: TraceEvent): string {
  if (event.sqlStatement) return `SQL|${event.sqlStatement.replace(/\s+/g, ' ').trim()}`
  if (event.className && event.methodName) {
    return `${event.eventType}|${event.className}|${event.methodName}`
  }
  return `${event.eventType}|${event.title.replace(/\s+/g, ' ').trim()}`
}

/**
 * Longest-common-subsequence alignment over the event keys. Shared work pairs up into one row; work that only
 * one execution did stays on its side, in the order it really happened. Traces are bounded (≤ a few hundred
 * events), so the O(n·m) table is fine.
 */
export function alignTraces(left: TraceEvent[], right: TraceEvent[]): AlignedRow[] {
  const leftKeys = left.map(eventKey)
  const rightKeys = right.map(eventKey)
  // lcs[i][j] = LCS length of leftKeys.slice(i) and rightKeys.slice(j)
  const lcs: number[][] = Array.from({ length: left.length + 1 }, () => new Array<number>(right.length + 1).fill(0))
  for (let i = left.length - 1; i >= 0; i--) {
    for (let j = right.length - 1; j >= 0; j--) {
      lcs[i][j] = leftKeys[i] === rightKeys[j] ? lcs[i + 1][j + 1] + 1 : Math.max(lcs[i + 1][j], lcs[i][j + 1])
    }
  }
  const rows: AlignedRow[] = []
  let i = 0
  let j = 0
  while (i < left.length && j < right.length) {
    if (leftKeys[i] === rightKeys[j]) {
      rows.push({ left: left[i], right: right[j] })
      i += 1
      j += 1
    } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
      rows.push({ left: left[i], right: null })
      i += 1
    } else {
      rows.push({ left: null, right: right[j] })
      j += 1
    }
  }
  for (; i < left.length; i++) rows.push({ left: left[i], right: null })
  for (; j < right.length; j++) rows.push({ left: null, right: right[j] })
  return rows
}

/** `"update product set price=?, name=? where (id)=?"` → `["price", "name"]`. */
export function updateColumns(statement: string): string[] {
  const setClause = /\bset\s+(.*?)(?:\s+where\b|\s+returning\b|$)/is.exec(statement)
  if (!setClause) return []
  return setClause[1]
    .split(',')
    .map((assignment) => assignment.split('=')[0].trim())
    .filter((column) => /^[a-z_][a-z0-9_]*$/i.test(column))
}

/** Columns touched by UPDATE statements (selects, inserts and deletes are ignored). */
export function updateFacts(events: TraceEvent[]): UpdateFacts {
  const columns: string[] = []
  let statementCount = 0
  for (const event of events) {
    const statement = event.sqlStatement
    if (!statement || !/^\s*update\s/i.test(statement)) continue
    statementCount += 1
    for (const column of updateColumns(statement)) {
      if (!columns.includes(column)) columns.push(column)
    }
  }
  return { columns, statementCount }
}

/** The facts the comparison highlights, taken from one trace. */
export function traceStats(trace: TraceGroup): TraceStats {
  const response = trace.events.find((event) => event.eventType === 'HTTP_RESPONSE')
  const updates = updateFacts(trace.events)
  return {
    eventCount: trace.events.length,
    sqlCount: trace.sqlCount,
    durationMicros: response?.durationMicros ?? null,
    httpStatus: trace.httpStatus,
    committed: trace.events.some((event) => event.eventType === 'TX_COMMIT'),
    rolledBack: trace.hasRollback,
    updateColumns: updates.columns,
    updateStatementCount: updates.statementCount,
  }
}

export function compareTraces(left: TraceGroup, right: TraceGroup): TraceComparison {
  const rows = alignTraces(left.events, right.events)
  return {
    rows,
    left: traceStats(left),
    right: traceStats(right),
    matchedCount: rows.filter((row) => row.left && row.right).length,
  }
}

/** `987 µs` below 1000, otherwise `12,3 ms` — formatted for the selected locale (issue #33 rule). */
export function formatMicros(micros: number | null, locale = 'en'): string {
  if (micros == null) return '—'
  if (micros < 1000) return `${new Intl.NumberFormat(locale).format(micros)} µs`
  const millis = new Intl.NumberFormat(locale, {
    minimumFractionDigits: 1,
    maximumFractionDigits: 1,
  }).format(micros / 1000)
  return `${millis} ms`
}
