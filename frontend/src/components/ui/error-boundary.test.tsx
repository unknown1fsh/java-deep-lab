import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi, type MockInstance } from 'vitest'
import { ErrorBoundary } from './error-boundary'

let shouldThrow = true

function Bomb() {
  if (shouldThrow) throw new Error('event.queryParameters.join is not a function')
  return <p>SQL içeriği</p>
}

let consoleError: MockInstance

beforeEach(() => {
  shouldThrow = true
  // React reports caught render errors to console.error; keep test output clean.
  consoleError = vi.spyOn(console, 'error').mockImplementation(() => {})
})

afterEach(() => consoleError.mockRestore())

function boundaryLogs() {
  return consoleError.mock.calls.filter(([first]) => String(first).startsWith('[ErrorBoundary:'))
}

describe('ErrorBoundary', () => {
  it('contains the error to its own panel while siblings keep rendering', () => {
    render(
      <>
        <ErrorBoundary name="SQL">
          <Bomb />
        </ErrorBoundary>
        <ErrorBoundary name="Inspector">
          <p>Inspector içeriği</p>
        </ErrorBoundary>
      </>,
    )
    expect(screen.getByRole('alert')).toHaveTextContent('The SQL panel could not be rendered')
    expect(screen.getByText('Inspector içeriği')).toBeInTheDocument()
  })

  it('retries when the user clicks "Try again"', async () => {
    render(
      <ErrorBoundary name="SQL">
        <Bomb />
      </ErrorBoundary>,
    )
    shouldThrow = false
    await userEvent.click(screen.getByRole('button', { name: /Try again/ }))
    expect(screen.getByText('SQL içeriği')).toBeInTheDocument()
  })

  it('retries automatically when a reset key changes (e.g. another event is selected)', () => {
    const { rerender } = render(
      <ErrorBoundary name="SQL" resetKeys={[1]}>
        <Bomb />
      </ErrorBoundary>,
    )
    expect(screen.getByRole('alert')).toBeInTheDocument()
    shouldThrow = false
    rerender(
      <ErrorBoundary name="SQL" resetKeys={[1]}>
        <Bomb />
      </ErrorBoundary>,
    )
    expect(screen.getByRole('alert')).toBeInTheDocument() // same key: stays in fallback
    rerender(
      <ErrorBoundary name="SQL" resetKeys={[2]}>
        <Bomb />
      </ErrorBoundary>,
    )
    expect(screen.getByText('SQL içeriği')).toBeInTheDocument()
  })

  it('logs the error once, with panel name and context', () => {
    render(
      <ErrorBoundary name="SQL" context={{ eventId: 42 }}>
        <Bomb />
      </ErrorBoundary>,
    )
    const logs = boundaryLogs()
    expect(logs).toHaveLength(1)
    expect(logs[0][0]).toBe('[ErrorBoundary:SQL]')
    expect(logs[0][1]).toMatchObject({ eventId: 42 })
  })

  it('shows the raw error message only when details are enabled', () => {
    const { unmount } = render(
      <ErrorBoundary name="SQL" showDetails={false}>
        <Bomb />
      </ErrorBoundary>,
    )
    expect(screen.queryByText(/queryParameters/)).not.toBeInTheDocument()
    unmount()
    render(
      <ErrorBoundary name="SQL" showDetails>
        <Bomb />
      </ErrorBoundary>,
    )
    expect(screen.getByText(/queryParameters\.join is not a function/)).toBeInTheDocument()
  })
})
