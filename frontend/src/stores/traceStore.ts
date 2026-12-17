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
  addEvents: (events: TraceEvent[]) => void
  clear: () => void
  setStreamStatus: (status: StreamStatus) => void
  selectTrace: (traceId: string | null) => void
  setCursor: (cursor: number) => void
  setMode: (mode: PlayerMode) => void
  setPlaying: (playing: boolean) => void
  setSpeed: (speed: number) => void
  setFilters: (patch: Partial<TraceFilters>) => void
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
  clear: () => set({ events: [], seenIds: new Set(), selectedTraceId: null, cursor: 0 }),
  setStreamStatus: (streamStatus) => set({ streamStatus }),
  selectTrace: (selectedTraceId) => set({ selectedTraceId, cursor: 0, mode: 'replay', playing: false }),
  setCursor: (cursor) => set({ cursor: Math.max(0, cursor) }),
  setMode: (mode) => set({ mode, playing: false }),
  setPlaying: (playing) => set({ playing }),
  setSpeed: (speed) => set({ speed }),
  setFilters: (patch) => set((state) => ({ filters: { ...state.filters, ...patch }, cursor: 0 })),
}))
