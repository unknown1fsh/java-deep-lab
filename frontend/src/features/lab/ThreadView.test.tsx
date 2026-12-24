import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { TraceEvent } from '@/types/trace'
import { ThreadView, threadsAt } from './ThreadView'

const raceConditionEvent = {
  id: 2,
  title: 'Unsynchronized counter++ lost an update',
  explanation: 'Both worker threads read 0 before either wrote 1, so the second write overwrote the first.',
  data: {
    threads: {
      lanes: [{ name: 'worker-A' }, { name: 'worker-B' }],
      // Deliberately out of seq order to verify the table sorts rows by seq.
      steps: [
        { seq: 4, lane: 'worker-B', action: 'WRITE', value: '1', note: 'overwrote worker-A' },
        { seq: 1, lane: 'worker-A', action: 'READ', value: '0', note: 'stale read' },
        { seq: 3, lane: 'worker-A', action: 'WRITE', value: '1', note: null },
        { seq: 2, lane: 'worker-B', action: 'READ', value: '0', note: 'same value before write' },
        { seq: 5, lane: 'worker-A', action: 'WAIT', value: null, note: 'yielded CPU' },
      ],
      expected: '2',
      actual: '1',
      lostUpdates: 1,
    },
  },
} as unknown as TraceEvent

const synchronizedEvent = {
  id: 4,
  title: 'Synchronized block serialized both increments',
  explanation: 'Only one thread entered the critical section at a time, so no update was lost.',
  data: {
    threads: {
      lanes: [{ name: 'worker-A' }, { name: 'worker-B' }],
      steps: [
        { seq: 1, lane: 'worker-A', action: 'START', value: null, note: null },
        { seq: 2, lane: 'worker-A', action: 'LOCK', value: 'monitor', note: 'acquired' },
        { seq: 3, lane: 'worker-A', action: 'READ', value: '0', note: null },
        { seq: 4, lane: 'worker-A', action: 'WRITE', value: '1', note: null },
        { seq: 5, lane: 'worker-A', action: 'UNLOCK', value: 'monitor', note: null },
        { seq: 6, lane: 'worker-B', action: 'CAS', value: '1 -> 2', note: 'atomic increment' },
        { seq: 7, lane: 'worker-B', action: 'END', value: null, note: null },
      ],
      expected: '2',
      actual: '2',
      lostUpdates: 0,
    },
  },
} as unknown as TraceEvent

const invalidThreadsEvent = {
  id: 5,
  title: 'Malformed threads payload',
  data: {
    threads: {
      lanes: [{ name: 'worker-A' }],
      steps: [{ seq: 1, lane: 'worker-A', action: 'UNKNOWN' }],
      expected: '1',
      actual: '1',
      lostUpdates: 0,
    },
  },
} as unknown as TraceEvent

const response = { id: 6, title: 'HTTP 200', data: null } as unknown as TraceEvent

describe('ThreadView', () => {
  it('picks the last valid threads event at or before the selected index', () => {
    expect(threadsAt([raceConditionEvent, synchronizedEvent, invalidThreadsEvent, response], 3)?.event.id).toBe(4)
    expect(threadsAt([raceConditionEvent, synchronizedEvent, response], 0)?.event.id).toBe(2)
    expect(threadsAt([invalidThreadsEvent, response], 1)).toBeNull()
    expect(threadsAt([response], 0)).toBeNull()
  })

  it('shows an empty state when no event carries threads data', () => {
    render(<ThreadView events={[response]} index={0} />)
    expect(screen.getByText('No thread timeline yet')).toBeInTheDocument()
  })

  it('renders lanes and steps in seq order, highlights the lost update, and shows the race banner', () => {
    render(<ThreadView events={[raceConditionEvent, response]} index={1} />)

    const table = screen.getByRole('table', { name: 'Thread interleaving timeline by sequence and lane' })
    const headers = within(table).getAllByRole('columnheader')
    expect(headers.map((h) => h.textContent)).toEqual(['Step', 'worker-A', 'worker-B'])

    const rowHeaders = within(table).getAllByRole('rowheader')
    expect(rowHeaders.map((h) => h.textContent)).toEqual(['1', '2', '3', '4', '5'])

    // Verify steps sit in their own lane column and the other lane cell is empty.
    const rows = within(table).getAllByRole('row').slice(1)
    const row1Cells = within(rows[0]).getAllByRole('cell')
    expect(row1Cells[0]).toHaveAttribute('data-testid', 'thread-step-1')
    expect(row1Cells[1]).toBeEmptyDOMElement()

    const row2Cells = within(rows[1]).getAllByRole('cell')
    expect(row2Cells[0]).toBeEmptyDOMElement()
    expect(row2Cells[1]).toHaveAttribute('data-testid', 'thread-step-2')

    const step1 = screen.getByTestId('thread-step-1')
    expect(step1).toHaveTextContent('read')
    expect(step1).toHaveTextContent('0')
    expect(step1).toHaveTextContent('stale read')

    // First WRITE of "1" by worker-A is not a lost update.
    const step3 = screen.getByTestId('thread-step-3')
    expect(step3).toHaveTextContent('write')
    expect(step3).toHaveTextContent('1')
    expect(screen.queryByTestId('thread-lost-3')).toBeNull()

    // Second WRITE of "1" by worker-B overwrites worker-A's write -> marked as lost update.
    const step4 = screen.getByTestId('thread-step-4')
    expect(step4).toHaveTextContent('write')
    expect(step4).toHaveTextContent('1')
    expect(step4).toHaveTextContent('overwrote worker-A')
    expect(screen.getByTestId('thread-lost-4')).toHaveTextContent('lost update')

    expect(screen.getByTestId('threads-expected')).toHaveTextContent('2')
    expect(screen.getByTestId('threads-actual')).toHaveTextContent('1')
    expect(screen.getByTestId('threads-lost')).toHaveTextContent('1')

    const banner = screen.getByTestId('threads-race-banner')
    expect(banner).toHaveAttribute('role', 'status')
    expect(banner).toHaveTextContent('Race condition detected')
  })

  it('hides the race banner and lost update badges when lostUpdates is 0', () => {
    render(<ThreadView events={[synchronizedEvent]} index={0} />)

    expect(screen.getByTestId('threads-expected')).toHaveTextContent('2')
    expect(screen.getByTestId('threads-actual')).toHaveTextContent('2')
    expect(screen.getByTestId('threads-lost')).toHaveTextContent('0')
    expect(screen.queryByTestId('threads-race-banner')).toBeNull()
    expect(screen.queryByTestId('thread-lost-4')).toBeNull()

    expect(screen.getByTestId('thread-step-2')).toHaveTextContent('lock')
    expect(screen.getByTestId('thread-step-5')).toHaveTextContent('unlock')
    expect(screen.getByTestId('thread-step-6')).toHaveTextContent('CAS')
    expect(screen.getByTestId('thread-step-6')).toHaveTextContent('1 -> 2')
  })

  it('does not mark repeated writes from the same lane as a lost update', () => {
    const sameLaneWrites = {
      id: 7,
      title: 'Same lane writes the same value twice',
      data: {
        threads: {
          lanes: [{ name: 'worker-A' }, { name: 'worker-B' }],
          steps: [
            { seq: 1, lane: 'worker-A', action: 'WRITE', value: '1', note: null },
            { seq: 2, lane: 'worker-A', action: 'WRITE', value: '1', note: null },
          ],
          expected: '1',
          actual: '1',
          lostUpdates: 0,
        },
      },
    } as unknown as TraceEvent

    render(<ThreadView events={[sameLaneWrites]} index={0} />)
    expect(screen.queryByTestId('thread-lost-1')).toBeNull()
    expect(screen.queryByTestId('thread-lost-2')).toBeNull()
  })
})
