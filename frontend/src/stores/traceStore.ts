import { create } from 'zustand'
import type { TraceEvent } from '@/types/trace'
import { EMPTY_FILTERS, type TraceFilters } from '@/lib/trace'

export type StreamStatus = 'connecting' | 'live' | 'reconnecting' | 'offline'
export type PlayerMode = 'live' | 'replay'

const MAX_EVENTS = 5000

interface TraceState {
  events: TraceEvent[]
  seenIds: Set<number>
  streamStatus: StreamStatus
  selectedTraceId: string | null
  /** Index into the FILTERED event list of the selected trace. */
  cursor: number
  mode: PlayerMode
  playing: boolean
  speed: number
  filters: TraceFilters
  /** TE-01 compare mode: when on, clicking a trace chip picks it for comparison instead of replay. */
  compareMode: boolean
  /** The two trace ids picked for comparison; slot 0 renders on the left, slot 1 on the right. */
  compareIds: [string | null, string | null]
  addEvents: (events: TraceEvent[]) => void
  clear: () => void
  setStreamStatus: (status: StreamStatus) => void
  selectTrace: (traceId: string | null) => void
  setCursor: (cursor: number) => void
  setMode: (mode: PlayerMode) => void
  setPlaying: (playing: boolean) => void
  setSpeed: (speed: number) => void
  setFilters: (patch: Partial<TraceFilters>) => void
  toggleCompareMode: () => void
  toggleCompareId: (traceId: string) => void
}

export const useTraceStore = create<TraceState>((set) => ({
  events: [],
  seenIds: new Set(),
  streamStatus: 'connecting',
  selectedTraceId: null,
  cursor: 0,
  mode: 'live',
  playing: false,
  speed: 1,
  filters: EMPTY_FILTERS,
  compareMode: false,
  compareIds: [null, null],
  addEvents: (incoming) =>
    set((state) => {
      // SSE replays on reconnect (Last-Event-ID); de-duplicate by server event id.
      const fresh = incoming.filter((event) => !state.seenIds.has(event.id))
      if (!fresh.length) return state
      const seenIds = new Set(state.seenIds)
      fresh.forEach((event) => seenIds.add(event.id))
      const events = [...state.events, ...fresh].slice(-MAX_EVENTS)
      const latestTrace = fresh[fresh.length - 1].traceId
      // In live mode the newest trace becomes the selected one (the player follows the action).
      const selectedTraceId = state.mode === 'live' ? latestTrace : (state.selectedTraceId ?? latestTrace)
      return { events, seenIds, selectedTraceId }
    }),
  clear: () => set({ events: [], seenIds: new Set(), selectedTraceId: null, cursor: 0, compareIds: [null, null] }),
  setStreamStatus: (streamStatus) => set({ streamStatus }),
  selectTrace: (selectedTraceId) => set({ selectedTraceId, cursor: 0, mode: 'replay', playing: false }),
  setCursor: (cursor) => set({ cursor: Math.max(0, cursor) }),
  setMode: (mode) => set({ mode, playing: false }),
  setPlaying: (playing) => set({ playing }),
  setSpeed: (speed) => set({ speed }),
  setFilters: (patch) => set((state) => ({ filters: { ...state.filters, ...patch }, cursor: 0 })),
  toggleCompareMode: () => set((state) => ({ compareMode: !state.compareMode })),
  toggleCompareId: (traceId) =>
    set((state) => {
      const [a, b] = state.compareIds
      // Picking a trace that is already in a slot removes it; otherwise the first free slot fills up,
      // and when both are taken the right slot is replaced with the newest pick.
      if (a === traceId) return { compareIds: [null, b] }
      if (b === traceId) return { compareIds: [a, null] }
      return { compareIds: [a ?? traceId, a == null ? b : traceId] }
    }),
}))
