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
  /** TE-02: trace ids that came from an imported file rather than this session's stream. */
  importedTraceIds: string[]
  /** Next id for imported events; negative so it can never collide with the server's positive ids. */
  nextImportedId: number
  /** TE-08: events the server dropped for this session, as last reported by the stream. */
  droppedEvents: number
  /** The part of droppedEvents the user has already dismissed. */
  dismissedDrops: number
  addEvents: (events: TraceEvent[]) => void
  /** TE-02: loads a validated trace from a file and selects it for replay. */
  importTrace: (events: TraceEvent[]) => void
  clear: () => void
  setDroppedEvents: (total: number) => void
  dismissDrops: () => void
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
  importedTraceIds: [],
  nextImportedId: 0,
  droppedEvents: 0,
  dismissedDrops: 0,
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
  importTrace: (incoming) =>
    set((state) => {
      if (!incoming.length) return state
      const traceId = incoming[0].traceId
      // Imported events get fresh negative ids: the SSE de-duplication keyed on the server's
      // positive ids would otherwise silently drop an event that happens to share one.
      let nextId = state.nextImportedId
      const remapped = incoming.map((event) => ({ ...event, id: --nextId }))
      // Importing the same file again replaces the trace instead of doubling its events.
      const others = state.events.filter((event) => event.traceId !== traceId)
      return {
        events: [...others, ...remapped].slice(-MAX_EVENTS),
        importedTraceIds: [...new Set([...state.importedTraceIds, traceId])],
        nextImportedId: nextId,
        selectedTraceId: traceId,
        cursor: 0,
        mode: 'replay',
        playing: false,
      }
    }),
  clear: () =>
    set((state) => ({
      events: [],
      seenIds: new Set(),
      selectedTraceId: null,
      cursor: 0,
      compareIds: [null, null],
      importedTraceIds: [],
      nextImportedId: 0,
      dismissedDrops: state.droppedEvents,
    })),
  setDroppedEvents: (droppedEvents) => set({ droppedEvents }),
  dismissDrops: () => set((state) => ({ dismissedDrops: state.droppedEvents })),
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
