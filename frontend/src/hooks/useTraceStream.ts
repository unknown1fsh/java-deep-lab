import { useEffect } from 'react'
import { useTraceStore } from '@/stores/traceStore'
import type { TraceEvent } from '@/types/trace'

/**
 * Subscribes to the backend SSE stream of this tab's lab session. The browser's EventSource reconnects on its own
 * and sends Last-Event-ID; the server replays what we missed and the store de-duplicates by event id.
 * Events are buffered per animation frame so a burst of 50 events causes one render, not 50.
 */
export function useTraceStream(sessionId: string): void {
  const addEvents = useTraceStore((s) => s.addEvents)
  const setStreamStatus = useTraceStore((s) => s.setStreamStatus)
  const setDroppedEvents = useTraceStore((s) => s.setDroppedEvents)

  useEffect(() => {
    const source = new EventSource(`/api/v1/traces/stream?session=${encodeURIComponent(sessionId)}`)
    let buffer: TraceEvent[] = []
    let frame: number | null = null

    const flush = () => {
      frame = null
      const batch = buffer
      buffer = []
      if (batch.length) addEvents(batch)
    }

    setStreamStatus('connecting')
    source.addEventListener('ready', () => setStreamStatus('live'))
    source.addEventListener('trace', (message) => {
      try {
        buffer.push(JSON.parse((message as MessageEvent<string>).data) as TraceEvent)
        frame ??= requestAnimationFrame(flush)
      } catch {
        // A malformed frame must not kill the stream.
      }
    })
    source.addEventListener('dropped', (message) => {
      try {
        setDroppedEvents((JSON.parse((message as MessageEvent<string>).data) as { total: number }).total)
      } catch {
        // Same as above: ignore the malformed frame.
      }
    })
    source.onerror = () => {
      setStreamStatus(source.readyState === EventSource.CLOSED ? 'offline' : 'reconnecting')
    }

    return () => {
      if (frame !== null) cancelAnimationFrame(frame)
      source.close()
      setStreamStatus('offline')
    }
  }, [sessionId, addEvents, setStreamStatus, setDroppedEvents])
}
