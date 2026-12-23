import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { TraceEvent } from '@/types/trace'
import { MemoryView, memoryAt } from './MemoryView'

const swapExit = {
  id: 3,
  title: 'swap(x, y) returns',
  explanation: 'x and y were exchanged; a and b were not.',
  data: {
    memory: {
      frames: [
        {
          name: 'caller',
          variables: [
            { name: 'a', ref: 'aa' },
            { name: 'b', ref: 'bb' },
          ],
        },
        {
          name: 'swap(x, y)',
          variables: [
            { name: 'x', ref: 'bb' },
            { name: 'y', ref: 'aa' },
          ],
        },
      ],
      objects: [
        { ref: 'aa', type: 'Box', value: 'Ada' },
        { ref: 'bb', type: 'Box', value: 'Linus' },
      ],
    },
  },
} as unknown as TraceEvent
const response = { id: 4, title: 'HTTP 200', data: null } as unknown as TraceEvent

describe('MemoryView', () => {
  it('keeps the last snapshot while later events without memory are selected', () => {
    expect(memoryAt([swapExit, response], 1)?.event.id).toBe(3)
    expect(memoryAt([response], 0)).toBeNull()
  })

  it('shows the swapped copies pointing at the caller objects, by letter not colour alone', () => {
    render(<MemoryView events={[swapExit, response]} index={1} />)
    const caller = within(screen.getByTestId('frame-caller'))
    const swap = within(screen.getByTestId('frame-swap(x, y)'))
    expect(caller.getByText('a').parentElement).toHaveTextContent('a→points toA')
    expect(swap.getByText('x').parentElement).toHaveTextContent('x→points toB')
    expect(screen.getByText('"Linus"')).toBeInTheDocument()
  })

  it('shows the == and equals answers when the event carries a comparison', () => {
    const compared = {
      ...swapExit,
      data: { ...swapExit.data, comparison: { sameReference: false, equal: true } },
    } as unknown as TraceEvent
    render(<MemoryView events={[compared]} index={0} />)
    const results = screen.getByLabelText('Comparison results')
    expect(within(results).getByText('left == right').nextSibling).toHaveTextContent('false')
    expect(within(results).getByText('left.equals(right)').nextSibling).toHaveTextContent('true')
  })

  it('shows no comparison for an event without one', () => {
    render(<MemoryView events={[swapExit]} index={0} />)
    expect(screen.queryByLabelText('Comparison results')).toBeNull()
  })

  it('explains itself when the trace has no memory snapshot', () => {
    render(<MemoryView events={[response]} index={0} />)
    expect(screen.getByText('No memory snapshot yet')).toBeInTheDocument()
  })
})
