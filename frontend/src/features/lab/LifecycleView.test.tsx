import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { TraceEvent } from '@/types/trace'
import { LifecycleView, lifecycleAt, type LifecycleData } from './LifecycleView'

const managedLifecycle: LifecycleData = {
  entity: 'Product',
  current: 'MANAGED',
  // Deliberately out of seq order to verify steps render in seq order.
  steps: [
    { seq: 2, operation: 'persist', state: 'MANAGED', contains: true, id: '42', note: 'attached to persistence context' },
    { seq: 1, operation: 'new', state: 'TRANSIENT', contains: false, id: null, note: 'instantiated in memory' },
  ],
}

const detachedLifecycle: LifecycleData = {
  entity: 'Product',
  current: 'DETACHED',
  steps: [
    { seq: 1, operation: 'new', state: 'TRANSIENT', contains: false, id: null },
    { seq: 2, operation: 'persist', state: 'MANAGED', contains: true, id: '42' },
    { seq: 3, operation: 'detach', state: 'DETACHED', contains: false, id: '42', note: 'evicted from persistence context' },
  ],
}

const managedEvent = {
  id: 1,
  title: 'EntityManager.persist() attached Product',
  explanation: 'Calling persist() moves the entity from TRANSIENT to MANAGED.',
  data: { lifecycle: managedLifecycle },
} as unknown as TraceEvent

const detachedEvent = {
  id: 2,
  title: 'EntityManager.detach() detached Product',
  data: { lifecycle: detachedLifecycle },
} as unknown as TraceEvent

const malformedStateEvent = {
  id: 3,
  title: 'Malformed lifecycle state',
  data: {
    lifecycle: {
      entity: 'Product',
      current: 'UNKNOWN',
      steps: [],
    },
  },
} as unknown as TraceEvent

const malformedStepEvent = {
  id: 4,
  title: 'Malformed lifecycle step',
  data: {
    lifecycle: {
      entity: 'Product',
      current: 'MANAGED',
      steps: [{ seq: 1, operation: 'invalidOp', state: 'MANAGED', contains: true, id: '1' }],
    },
  },
} as unknown as TraceEvent

const plainEvent = { id: 5, title: 'HTTP 200', data: null } as unknown as TraceEvent

describe('LifecycleView', () => {
  it('lifecycleAt picks the last valid lifecycle event at or before index and ignores malformed payloads', () => {
    expect(lifecycleAt([managedEvent, detachedEvent, malformedStateEvent, plainEvent], 3)?.event.id).toBe(2)
    expect(lifecycleAt([managedEvent, detachedEvent, plainEvent], 0)?.event.id).toBe(1)
    expect(lifecycleAt([malformedStateEvent, malformedStepEvent, plainEvent], 2)).toBeNull()
    expect(lifecycleAt([plainEvent], 0)).toBeNull()
    expect(lifecycleAt([], 0)).toBeNull()
  })

  it('shows an empty state when no event carries lifecycle data', () => {
    render(<LifecycleView events={[plainEvent]} index={0} />)
    expect(screen.getByText('No lifecycle trace yet')).toBeInTheDocument()
  })

  it('highlights the current state node and renders all four states with accessible diagram role', () => {
    render(<LifecycleView events={[managedEvent, plainEvent]} index={1} />)

    const diagram = screen.getByRole('img', {
      name: 'JPA entity lifecycle state diagram for Product, current state MANAGED',
    })
    expect(diagram).toBeInTheDocument()

    expect(screen.getByTestId('lifecycle-state-TRANSIENT')).toHaveAttribute('data-current', 'false')
    expect(screen.getByTestId('lifecycle-state-MANAGED')).toHaveAttribute('data-current', 'true')
    expect(screen.getByTestId('lifecycle-state-DETACHED')).toHaveAttribute('data-current', 'false')
    expect(screen.getByTestId('lifecycle-state-REMOVED')).toHaveAttribute('data-current', 'false')

    expect(diagram).toHaveTextContent('persist')
    expect(diagram).toHaveTextContent('detach/clear')
    expect(diagram).toHaveTextContent('merge')
    expect(diagram).toHaveTextContent('remove')
  })

  it('renders lifecycle steps in seq order with operation, state, em.contains, id, and note', () => {
    render(<LifecycleView events={[managedEvent, plainEvent]} index={1} />)

    const list = screen.getByRole('list', { name: 'Lifecycle steps' })
    const items = within(list).getAllByRole('listitem')
    expect(items).toHaveLength(2)
    expect(items[0]).toHaveAttribute('data-testid', 'lifecycle-step-1')
    expect(items[1]).toHaveAttribute('data-testid', 'lifecycle-step-2')

    const step1 = screen.getByTestId('lifecycle-step-1')
    expect(step1).toHaveTextContent('new')
    expect(step1).toHaveTextContent('TRANSIENT')
    expect(step1).toHaveTextContent('em.contains: false')
    expect(step1).toHaveTextContent('ID: null')
    expect(step1).toHaveTextContent('instantiated in memory')

    const step2 = screen.getByTestId('lifecycle-step-2')
    expect(step2).toHaveTextContent('persist')
    expect(step2).toHaveTextContent('MANAGED')
    expect(step2).toHaveTextContent('em.contains: true')
    expect(step2).toHaveTextContent('ID: 42')
    expect(step2).toHaveTextContent('attached to persistence context')
  })

  it('updates the highlighted state when stepping to a later lifecycle event', () => {
    render(<LifecycleView events={[managedEvent, detachedEvent, plainEvent]} index={2} />)

    expect(screen.getByTestId('lifecycle-state-MANAGED')).toHaveAttribute('data-current', 'false')
    expect(screen.getByTestId('lifecycle-state-DETACHED')).toHaveAttribute('data-current', 'true')

    const step3 = screen.getByTestId('lifecycle-step-3')
    expect(step3).toHaveTextContent('detach')
    expect(step3).toHaveTextContent('DETACHED')
    expect(step3).toHaveTextContent('em.contains: false')
    expect(step3).toHaveTextContent('ID: 42')
  })
})
