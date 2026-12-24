import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { TraceEvent } from '@/types/trace'
import { PipelineView, pipelineAt } from './PipelineView'

const verticalPipeline = {
  id: 2,
  title: 'Stream filter + map + findFirst short-circuited',
  explanation: 'Elements flow vertically through stages; once 2 matched, 3 and 4 were never touched.',
  data: {
    pipeline: {
      stages: ['source', 'filter(n % 2 == 0)', 'map(n * 10)', 'findFirst()'],
      elements: [
        { index: 0, value: '1' },
        { index: 1, value: '2' },
        { index: 2, value: '3' },
      ],
      calls: [
        { seq: 1, stageIndex: 1, elementIndex: 0, value: '1', outcome: 'DROPPED' },
        { seq: 2, stageIndex: 1, elementIndex: 1, value: '2', outcome: 'PASSED' },
        { seq: 3, stageIndex: 2, elementIndex: 1, value: '20', outcome: 'MAPPED' },
        { seq: 4, stageIndex: 3, elementIndex: 1, value: '20', outcome: 'EMITTED' },
      ],
      result: 'Optional[20]',
      totalCalls: 4,
      untouchedElements: 1,
    },
  },
} as unknown as TraceEvent

const sortedPipeline = {
  id: 4,
  title: 'sorted() buffered all elements before downstream ran',
  explanation: 'A stateful intermediate operation must see every element before emitting the smallest.',
  data: {
    pipeline: {
      stages: ['source', 'sorted()', 'toList()'],
      elements: [
        { index: 0, value: '3' },
        { index: 1, value: '1' },
      ],
      calls: [
        { seq: 1, stageIndex: 1, elementIndex: 0, value: '3', outcome: 'BUFFERED' },
        { seq: 2, stageIndex: 1, elementIndex: 1, value: '1', outcome: 'BUFFERED' },
        { seq: 3, stageIndex: 2, elementIndex: 1, value: '1', outcome: 'EMITTED' },
        { seq: 4, stageIndex: 2, elementIndex: 0, value: '3', outcome: 'EMITTED' },
      ],
      result: '[1, 3]',
      totalCalls: 4,
      untouchedElements: 0,
    },
  },
} as unknown as TraceEvent

const lazyPipeline = {
  id: 5,
  title: 'No terminal operation: pipeline stayed lazy',
  explanation: 'Calling filter and map only builds the pipeline descriptor.',
  data: {
    pipeline: {
      stages: ['source', 'filter(n % 2 == 0)', 'map(n * 10)'],
      elements: [
        { index: 0, value: '1' },
        { index: 1, value: '2' },
      ],
      calls: [],
      result: 'Stream (not consumed)',
      totalCalls: 0,
      untouchedElements: 2,
    },
  },
} as unknown as TraceEvent

const response = { id: 6, title: 'HTTP 200', data: null } as unknown as TraceEvent

describe('PipelineView', () => {
  it('picks the last pipeline event at or before the selected index', () => {
    expect(pipelineAt([verticalPipeline, sortedPipeline, response], 2)?.event.id).toBe(4)
    expect(pipelineAt([verticalPipeline, sortedPipeline, response], 0)?.event.id).toBe(2)
    expect(pipelineAt([response], 0)).toBeNull()
  })

  it('shows an empty state when no event carries pipeline data', () => {
    render(<PipelineView events={[response]} index={0} />)
    expect(screen.getByText('No stream pipeline yet')).toBeInTheDocument()
  })

  it('renders the stage/element table, call badges, dashes for unreached cells, and summary stats', () => {
    render(<PipelineView events={[verticalPipeline, response]} index={1} />)

    const table = screen.getByRole('table', { name: 'Stream pipeline execution by element and stage' })
    const headers = within(table).getAllByRole('columnheader')
    expect(headers.map((h) => h.textContent)).toEqual(['Element', 'filter(n % 2 == 0)', 'map(n * 10)', 'findFirst()'])

    const rowHeaders = within(table).getAllByRole('rowheader')
    expect(rowHeaders.map((h) => h.textContent)).toEqual(['1', '2', '3'])

    const droppedCell = screen.getByTestId('pipeline-cell-0-1')
    expect(droppedCell).toHaveTextContent('#1')
    expect(droppedCell).toHaveTextContent('dropped')

    // Element 0 was dropped at stage 1 so it never reached stages 2 or 3.
    expect(screen.getByTestId('pipeline-cell-0-2')).toHaveTextContent('—')
    expect(screen.getByTestId('pipeline-cell-0-3')).toHaveTextContent('—')

    // Element 1 passed, mapped to 20, and emitted.
    expect(screen.getByTestId('pipeline-cell-1-1')).toHaveTextContent('#2')
    expect(screen.getByTestId('pipeline-cell-1-1')).toHaveTextContent('passed')
    expect(screen.getByTestId('pipeline-cell-1-2')).toHaveTextContent('#3')
    expect(screen.getByTestId('pipeline-cell-1-2')).toHaveTextContent('mapped')
    expect(screen.getByTestId('pipeline-cell-1-2')).toHaveTextContent('20')
    expect(screen.getByTestId('pipeline-cell-1-3')).toHaveTextContent('#4')
    expect(screen.getByTestId('pipeline-cell-1-3')).toHaveTextContent('emitted')

    // Element 2 was untouched after short-circuit.
    expect(screen.getByTestId('pipeline-cell-2-1')).toHaveTextContent('—')
    expect(screen.getByTestId('pipeline-cell-2-2')).toHaveTextContent('—')
    expect(screen.getByTestId('pipeline-cell-2-3')).toHaveTextContent('—')

    expect(screen.getByTestId('pipeline-total-calls')).toHaveTextContent('4')
    expect(screen.getByTestId('pipeline-untouched')).toHaveTextContent('1')
    expect(screen.getByTestId('pipeline-result')).toHaveTextContent('Optional[20]')
    expect(screen.queryByTestId('pipeline-lazy')).toBeNull()
  })

  it('renders buffered calls cleanly for stateful operations', () => {
    render(<PipelineView events={[sortedPipeline]} index={0} />)
    expect(screen.getByTestId('pipeline-cell-0-1')).toHaveTextContent('#1')
    expect(screen.getByTestId('pipeline-cell-0-1')).toHaveTextContent('buffered')
    expect(screen.getByTestId('pipeline-cell-1-2')).toHaveTextContent('#3')
    expect(screen.getByTestId('pipeline-cell-1-2')).toHaveTextContent('emitted')
  })

  it('shows the lazy notice when totalCalls is 0', () => {
    render(<PipelineView events={[lazyPipeline]} index={0} />)

    const lazyNotice = screen.getByTestId('pipeline-lazy')
    expect(lazyNotice).toHaveTextContent('Nothing ran')
    expect(screen.getByTestId('pipeline-total-calls')).toHaveTextContent('0')
    expect(screen.getByTestId('pipeline-untouched')).toHaveTextContent('2')
    expect(screen.getByTestId('pipeline-result')).toHaveTextContent('Stream (not consumed)')
    expect(screen.getByTestId('pipeline-cell-0-1')).toHaveTextContent('—')
    expect(screen.getByTestId('pipeline-cell-1-2')).toHaveTextContent('—')
  })
})
