import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { TraceEvent } from '@/types/trace'
import { CalculationView, calculationsAt } from './CalculationView'

const note = {
  id: 3,
  title: 'The JVM computed 2 values; 1 differ from the expected amount',
  explanation: 'HALF_UP drifts, HALF_EVEN does not.',
  data: {
    calculations: [
      { expression: '0.125 + 0.135', type: 'BigDecimal', value: '0.260', expected: null, exact: null },
      { expression: 'HALF_UP sum', type: 'BigDecimal', value: '0.27', expected: '0.26', exact: false },
      { expression: 'HALF_EVEN sum', type: 'BigDecimal', value: '0.26', expected: '0.26', exact: true },
    ],
  },
} as unknown as TraceEvent
const response = { id: 4, title: 'HTTP 200', data: null } as unknown as TraceEvent

describe('CalculationView', () => {
  it('keeps the last calculations while later events without them are selected', () => {
    expect(calculationsAt([note, response], 1)?.event.id).toBe(3)
    expect(calculationsAt([response], 0)).toBeNull()
  })

  it('marks a result that differs from the expected amount and one that matches', () => {
    render(<CalculationView events={[note, response]} index={1} />)

    const list = screen.getByRole('list', { name: 'Values the JVM computed at the selected event' })
    expect(within(list).getAllByRole('listitem')).toHaveLength(3)
    expect(within(screen.getByTestId('calc-1')).getByText('✗ differs')).toBeInTheDocument()
    expect(within(screen.getByTestId('calc-2')).getByText('✓ matches')).toBeInTheDocument()
    expect(within(screen.getByTestId('calc-0')).queryByText('Expected')).toBeNull()
  })

  it('shows an empty state before any calculation', () => {
    render(<CalculationView events={[response]} index={0} />)
    expect(screen.getByText('No calculation yet')).toBeInTheDocument()
  })
})
