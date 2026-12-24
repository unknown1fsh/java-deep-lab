import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { TraceEvent } from '@/types/trace'
import { BucketView, bucketsAt } from './BucketView'

const initialPut = {
  id: 2,
  title: 'put("0") placed in bucket 0',
  explanation: 'First put into the default capacity-16 table.',
  data: {
    hashTable: {
      capacity: 16,
      threshold: 12,
      loadFactor: 0.75,
      size: 1,
      resized: false,
      previousCapacity: null,
      highlight: 0,
      buckets: [{ index: 0, entries: [{ key: '0', hashCode: 0, spread: 0, moved: false }] }],
    },
  },
} as unknown as TraceEvent

const resizedPut = {
  id: 5,
  title: 'put("8") triggered resize 16 → 32',
  explanation: 'Size crossed threshold 12, doubling the table to 32 slots.',
  data: {
    hashTable: {
      capacity: 32,
      threshold: 24,
      loadFactor: 0.75,
      size: 13,
      resized: true,
      previousCapacity: 16,
      highlight: 8,
      buckets: [
        {
          index: 0,
          entries: [
            { key: '0', hashCode: 0, spread: 0, moved: false },
            { key: '32', hashCode: 32, spread: 32, moved: false },
          ],
        },
        { index: 24, entries: [{ key: '24', hashCode: 24, spread: 24, moved: true }] },
      ],
    },
  },
} as unknown as TraceEvent

const response = { id: 6, title: 'HTTP 200', data: null } as unknown as TraceEvent

describe('BucketView', () => {
  it('picks the last hashTable event at or before the selected index', () => {
    expect(bucketsAt([initialPut, resizedPut, response], 2)?.event.id).toBe(5)
    expect(bucketsAt([initialPut, resizedPut, response], 0)?.event.id).toBe(2)
    expect(bucketsAt([response], 0)).toBeNull()
  })

  it('shows an empty state when no event carries a hashTable', () => {
    render(<BucketView events={[response]} index={0} />)
    expect(screen.getByText('No bucket table yet')).toBeInTheDocument()
  })

  it('renders all capacity slots including empty ones and marks the highlighted slot with aria-current', () => {
    render(<BucketView events={[initialPut, response]} index={1} />)

    const list = screen.getByRole('list', { name: 'Buckets of the modelled HashMap' })
    expect(within(list).getAllByRole('listitem')).toHaveLength(16)
    expect(screen.getByTestId('bucket-0')).toHaveAttribute('aria-current', 'true')
    expect(screen.getByTestId('bucket-1')).not.toHaveAttribute('aria-current')
    expect(screen.queryByTestId('resize-banner')).toBeNull()
    expect(screen.getByText('1 / 12')).toBeInTheDocument()
    expect(screen.getByText('16')).toBeInTheDocument()
    expect(screen.getByText('0.75')).toBeInTheDocument()
  })

  it('shows the resize banner, moved marker, and chained entries when resized', () => {
    render(<BucketView events={[initialPut, resizedPut, response]} index={2} />)

    const list = screen.getByRole('list', { name: 'Buckets of the modelled HashMap' })
    expect(within(list).getAllByRole('listitem')).toHaveLength(32)
    expect(screen.getByTestId('bucket-8')).toHaveAttribute('aria-current', 'true')
    expect(screen.getByTestId('bucket-0')).not.toHaveAttribute('aria-current')

    const banner = screen.getByTestId('resize-banner')
    expect(banner).toHaveTextContent('Resized 16 → 32')

    const movedEntry = screen.getByTestId('entry-24')
    expect(within(movedEntry).getByText('moved')).toBeInTheDocument()
    expect(within(movedEntry).getByText('hashCode')).toBeInTheDocument()
    expect(within(movedEntry).getByText('spread')).toBeInTheDocument()

    const stayedEntry = screen.getByTestId('entry-0')
    expect(within(stayedEntry).queryByText('moved')).toBeNull()
    expect(within(screen.getByTestId('bucket-0')).getByTestId('entry-32')).toBeInTheDocument()
  })
})
