import { describe, expect, it } from 'vitest'
import { LabControlClient, labControlUrl, type ControlSocket, type LabControlMessage } from './labControl'

class FakeSocket implements ControlSocket {
  readyState = 0
  sent: string[] = []
  closed = false
  onopen: ((event: Event) => void) | null = null
  onmessage: ((event: MessageEvent) => void) | null = null
  onclose: ((event: CloseEvent) => void) | null = null

  send(data: string) {
    this.sent.push(data)
  }

  close() {
    this.closed = true
    this.onclose?.(new CloseEvent('close'))
  }

  open() {
    this.readyState = 1
    this.onopen?.(new Event('open'))
  }

  receive(message: unknown) {
    this.onmessage?.(new MessageEvent('message', { data: JSON.stringify(message) }))
  }
}

function client() {
  const socket = new FakeSocket()
  const received: LabControlMessage[] = []
  let closed = false
  const control = new LabControlClient((message) => received.push(message), {
    connect: () => socket,
    url: 'ws://test/api/v1/lab-control',
    onClose: () => (closed = true),
  })
  return { socket, received, control, isClosed: () => closed }
}

describe('labControl', () => {
  it('builds the channel URL on the page origin', () => {
    expect(labControlUrl({ protocol: 'http:', host: 'localhost:5173' })).toBe('ws://localhost:5173/api/v1/lab-control')
    expect(labControlUrl({ protocol: 'https:', host: 'lab.example' })).toBe('wss://lab.example/api/v1/lab-control')
  })

  it('queues commands until the socket opens, then sends them in order', () => {
    const { socket, control } = client()
    control.start('lost-update')
    expect(socket.sent).toEqual([])

    socket.open()
    control.step('run-1', 'A')
    control.cancel('run-1')

    expect(socket.sent.map((frame) => JSON.parse(frame))).toEqual([
      { type: 'start', scenario: 'lost-update' },
      { type: 'step', runId: 'run-1', thread: 'A' },
      { type: 'cancel', runId: 'run-1' },
    ])
  })

  it('hands parsed server messages to the listener and reports the close', () => {
    const { socket, received, control, isClosed } = client()
    socket.open()
    socket.receive({ type: 'expired', runId: 'run-1' })
    socket.receive({ type: 'error', code: 'RUN_NOT_FOUND', message: 'No such run', runId: 'run-1' })

    control.close()

    expect(received).toEqual([
      { type: 'expired', runId: 'run-1' },
      { type: 'error', code: 'RUN_NOT_FOUND', message: 'No such run', runId: 'run-1' },
    ])
    expect(socket.closed).toBe(true)
    expect(isClosed()).toBe(true)
  })
})
