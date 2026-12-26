import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { TraceEvent } from '@/types/trace'
import { MatrixView, isMatrix, matrixAt } from './MatrixView'

const rolesPermissionsEvent = {
  id: 2,
  title: 'Role-to-permission matrix evaluated',
  explanation: 'ADMIN holds every permission; CUSTOMER can only read products.',
  data: {
    matrix: {
      title: 'Roles × Permissions',
      rowHeader: 'Role',
      columns: ['product:read', 'product:write', 'product:delete'],
      rows: [
        { label: 'ADMIN', cells: [true, true, true] },
        { label: 'CUSTOMER', cells: [true, false, false] },
      ],
    },
  },
} as unknown as TraceEvent

const rolesEndpointsEvent = {
  id: 5,
  title: 'Endpoint authorization matrix evaluated',
  explanation: 'DELETE /api/v1/products/{id} requires ADMIN authority.',
  data: {
    matrix: {
      title: 'Roles × Endpoints',
      rowHeader: 'Role',
      columns: ['GET /api/v1/products', 'DELETE /api/v1/products/{id}'],
      rows: [
        { label: 'ADMIN', cells: [true, true] },
        { label: 'AUDITOR', cells: [true, false] },
      ],
    },
  },
} as unknown as TraceEvent

const response = { id: 6, title: 'HTTP 200', data: null } as unknown as TraceEvent

describe('MatrixView', () => {
  it('keeps the latest matrix snapshot at or before the selected index', () => {
    expect(matrixAt([rolesPermissionsEvent, rolesEndpointsEvent, response], 2)?.event.id).toBe(5)
    expect(matrixAt([rolesPermissionsEvent, rolesEndpointsEvent, response], 0)?.event.id).toBe(2)
    expect(matrixAt([response], 0)).toBeNull()

    render(<MatrixView events={[rolesPermissionsEvent, rolesEndpointsEvent, response]} index={2} />)
    expect(screen.getByRole('table', { name: 'Roles × Endpoints' })).toBeInTheDocument()
    expect(screen.getByText('Endpoint authorization matrix evaluated')).toBeInTheDocument()
  })

  it('shows an empty state when no event carries a matrix', () => {
    render(<MatrixView events={[response]} index={0} />)
    expect(screen.getByText('No permission matrix yet')).toBeInTheDocument()
    expect(screen.queryByRole('table')).toBeNull()
  })

  it('renders accessible caption, column headers, row headers, and cells', () => {
    render(<MatrixView events={[rolesEndpointsEvent, response]} index={1} />)

    const table = screen.getByRole('table', { name: 'Roles × Endpoints' })
    expect(within(table).getByText('Roles × Endpoints').tagName).toBe('CAPTION')

    const columnHeaders = within(table).getAllByRole('columnheader')
    expect(columnHeaders.map((h) => h.textContent)).toEqual(['Role', 'GET /api/v1/products', 'DELETE /api/v1/products/{id}'])
    for (const header of columnHeaders) {
      expect(header).toHaveAttribute('scope', 'col')
    }

    const rowHeaders = within(table).getAllByRole('rowheader')
    expect(rowHeaders.map((h) => h.textContent)).toEqual(['ADMIN', 'AUDITOR'])
    for (const header of rowHeaders) {
      expect(header).toHaveAttribute('scope', 'row')
    }

    expect(within(table).getAllByRole('cell')).toHaveLength(4)
  })

  it('renders both an icon and accessible allowed/denied text in every cell', () => {
    render(<MatrixView events={[rolesPermissionsEvent]} index={0} />)

    const allowedCell = screen.getByTestId('matrix-cell-0-0')
    expect(within(allowedCell).getByText('Allowed')).toBeInTheDocument()
    const allowedIcon = allowedCell.querySelector('svg')
    expect(allowedIcon).not.toBeNull()
    expect(allowedIcon).toHaveAttribute('aria-hidden', 'true')

    const deniedCell = screen.getByTestId('matrix-cell-1-2')
    expect(within(deniedCell).getByText('Denied')).toBeInTheDocument()
    const deniedIcon = deniedCell.querySelector('svg')
    expect(deniedIcon).not.toBeNull()
    expect(deniedIcon).toHaveAttribute('aria-hidden', 'true')

    const table = screen.getByRole('table', { name: 'Roles × Permissions' })
    expect(within(table).getAllByText('Allowed')).toHaveLength(4)
    expect(within(table).getAllByText('Denied')).toHaveLength(2)
  })

  it('ignores malformed matrix payloads', () => {
    const mismatchedCells = {
      id: 7,
      title: 'Mismatched cells length',
      data: {
        matrix: {
          title: 'Broken',
          rowHeader: 'Role',
          columns: ['read', 'write'],
          rows: [{ label: 'ADMIN', cells: [true] }],
        },
      },
    } as unknown as TraceEvent

    const nonBooleanCell = {
      id: 8,
      title: 'Non-boolean cell',
      data: {
        matrix: {
          title: 'Broken',
          rowHeader: 'Role',
          columns: ['read'],
          rows: [{ label: 'ADMIN', cells: ['yes'] }],
        },
      },
    } as unknown as TraceEvent

    const missingFields = {
      id: 9,
      title: 'Missing rowHeader',
      data: {
        matrix: {
          title: 'Broken',
          columns: ['read'],
          rows: [],
        },
      },
    } as unknown as TraceEvent

    expect(isMatrix(null)).toBe(false)
    expect(isMatrix('matrix')).toBe(false)
    expect(isMatrix(mismatchedCells.data?.matrix)).toBe(false)
    expect(isMatrix(nonBooleanCell.data?.matrix)).toBe(false)
    expect(isMatrix(missingFields.data?.matrix)).toBe(false)

    // Falls back to the previous valid snapshot when a later event has malformed data.
    expect(matrixAt([rolesPermissionsEvent, mismatchedCells, nonBooleanCell, missingFields], 3)?.event.id).toBe(2)

    // Renders empty state when all matrix payloads are malformed.
    render(<MatrixView events={[mismatchedCells, nonBooleanCell, missingFields]} index={2} />)
    expect(screen.getByText('No permission matrix yet')).toBeInTheDocument()
  })
})
