/// <reference lib="dom" />
import { expect, test } from '@playwright/test'

/** A server message of the lab control channel, as far as this test reads it. */
interface Message {
  type: string
  code?: string
  scenarios?: string[]
  run?: { runId: string; finished: boolean; verdict: string | null; shared: Record<string, unknown>; history: string[] }
}

/**
 * The lab control channel (TE-05) from a real browser page, through the Vite proxy to Spring Boot: the race
 * condition lab (CC-01) will drive exactly this protocol. The learner interleaves two `counter++` and loses an update.
 */
test('Lab control channel: interleaved steps lose an update and a second tab cannot steer the run', async ({ page }) => {
  await page.goto('/')

  const result = await page.evaluate(async () => {
    const url = `${location.protocol === 'https:' ? 'wss:' : 'ws:'}//${location.host}/api/v1/lab-control`

    function open(): Promise<{ socket: WebSocket; next: () => Promise<Message> }> {
      return new Promise((resolve, reject) => {
        const socket = new WebSocket(url)
        const inbox: Message[] = []
        const waiting: ((message: Message) => void)[] = []
        socket.onmessage = (event) => {
          const message = JSON.parse(event.data as string)
          const waiter = waiting.shift()
          if (waiter) waiter(message)
          else inbox.push(message)
        }
        socket.onerror = () => reject(new Error('WebSocket failed'))
        const next = () =>
          new Promise<Message>((done) => {
            const queued = inbox.shift()
            if (queued) done(queued)
            else waiting.push(done)
          })
        socket.onopen = () => resolve({ socket, next })
      })
    }

    const owner = await open()
    const other = await open()
    const ready = await owner.next()
    await other.next()

    owner.socket.send(JSON.stringify({ type: 'start', scenario: 'lost-update' }))
    const runId = (await owner.next()).run?.runId ?? ''

    other.socket.send(JSON.stringify({ type: 'step', runId, thread: 'A' }))
    const refused = await other.next()

    let last: Message = { type: 'none' }
    for (const thread of ['A', 'B', 'A', 'A', 'B', 'B']) {
      owner.socket.send(JSON.stringify({ type: 'step', runId, thread }))
      last = await owner.next()
    }
    owner.socket.close()
    other.socket.close()
    return { ready, refused, run: last.run }
  })

  expect(result.ready).toMatchObject({ type: 'ready', scenarios: ['lost-update'] })
  expect(result.refused).toMatchObject({ type: 'error', code: 'RUN_NOT_FOUND' })
  expect(result.run).toMatchObject({
    finished: true,
    verdict: 'LOST_UPDATE',
    shared: { counter: 1, expected: 2 },
    history: ['A:read', 'B:read', 'A:increment', 'A:write', 'B:increment', 'B:write'],
  })
})
