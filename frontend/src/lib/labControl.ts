/**
 * Client of the lab control channel (TE-05): a WebSocket on which the learner moves the threads of a concurrency
 * scenario forward one step at a time. The protocol is documented in docs/LEARNING_TRACE_ENGINE.md.
 *
 * A run belongs to the connection that started it: after a reconnect the old run is gone (the server stopped it when
 * the connection closed) and a new one has to be started.
 */

export const LAB_CONTROL_PATH = '/api/v1/lab-control'

export interface ThreadSnapshot {
  name: string
  /** Step the thread waits to run; null once it finished. */
  nextStep: string | null
  finished: boolean
  /** Real java.lang.Thread.State of the worker, e.g. WAITING while it is parked. */
  jvmState: string
  local: Record<string, unknown>
}

export interface RunSnapshot {
  runId: string
  scenario: string
  threads: ThreadSnapshot[]
  shared: Record<string, unknown>
  /** Steps carried out so far, as "thread:step". */
  history: string[]
  finished: boolean
  verdict: string | null
}

export type LabControlErrorCode =
  | 'INVALID_COMMAND'
  | 'MESSAGE_TOO_LARGE'
  | 'UNKNOWN_SCENARIO'
  | 'RUN_NOT_FOUND'
  | 'UNKNOWN_THREAD'
  | 'THREAD_FINISHED'
  | 'STEP_TIMEOUT'
  | 'RUN_LIMIT'
  | 'RATE_LIMITED'
  | 'CAPACITY'

export type LabControlMessage =
  | { type: 'ready'; scenarios: string[]; idleTimeoutSeconds: number }
  | { type: 'state'; run: RunSnapshot }
  | { type: 'cancelled' | 'expired'; runId: string }
  | { type: 'error'; code: LabControlErrorCode; message: string; runId: string | null }

type Command =
  { type: 'start'; scenario: string } | { type: 'step'; runId: string; thread: string } | { type: 'cancel'; runId: string }

/** The part of WebSocket the client uses, so tests can pass a fake. */
export interface ControlSocket {
  readonly readyState: number
  send(data: string): void
  close(): void
  onopen: ((event: Event) => void) | null
  onmessage: ((event: MessageEvent) => void) | null
  onclose: ((event: CloseEvent) => void) | null
}

const OPEN = 1

/** ws:// or wss:// URL of the channel on the page's own origin (Vite proxies it in development). */
export function labControlUrl(location: Pick<Location, 'protocol' | 'host'> = window.location): string {
  const scheme = location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${scheme}//${location.host}${LAB_CONTROL_PATH}`
}

export class LabControlClient {
  private readonly socket: ControlSocket
  private readonly pending: string[] = []

  constructor(
    onMessage: (message: LabControlMessage) => void,
    options: { onClose?: () => void; connect?: (url: string) => ControlSocket; url?: string } = {},
  ) {
    const connect = options.connect ?? ((url: string) => new WebSocket(url))
    this.socket = connect(options.url ?? labControlUrl())
    this.socket.onopen = () => this.pending.splice(0).forEach((frame) => this.socket.send(frame))
    this.socket.onmessage = (event) => onMessage(JSON.parse(String(event.data)) as LabControlMessage)
    this.socket.onclose = () => options.onClose?.()
  }

  start(scenario: string): void {
    this.send({ type: 'start', scenario })
  }

  step(runId: string, thread: string): void {
    this.send({ type: 'step', runId, thread })
  }

  cancel(runId: string): void {
    this.send({ type: 'cancel', runId })
  }

  /** Closing the connection also stops every run it started. */
  close(): void {
    this.socket.close()
  }

  private send(command: Command): void {
    const frame = JSON.stringify(command)
    if (this.socket.readyState === OPEN) {
      this.socket.send(frame)
    } else {
      this.pending.push(frame)
    }
  }
}
