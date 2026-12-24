import { fireEvent, render, screen, within } from '@testing-library/react'
import { beforeAll, describe, expect, it } from 'vitest'
import type { TraceEvent } from '@/types/trace'
import { BeanGraphView, beanGraphAt, type BeanGraphData } from './BeanGraphView'

beforeAll(() => {
  if (typeof globalThis.ResizeObserver === 'undefined') {
    globalThis.ResizeObserver = class ResizeObserver {
      observe() {}
      unobserve() {}
      disconnect() {}
    }
  }
  if (typeof globalThis.DOMMatrixReadOnly === 'undefined') {
    globalThis.DOMMatrixReadOnly = class DOMMatrixReadOnly {
      m22 = 1
      constructor() {}
    } as unknown as typeof DOMMatrixReadOnly
  }
})

const fullGraph: BeanGraphData = {
  nodes: [
    { id: 'productController', label: 'ProductController', type: 'CONTROLLER', module: 'catalog', scope: 'singleton' },
    { id: 'productService', label: 'ProductService', type: 'SERVICE', module: 'catalog', scope: 'singleton' },
    { id: 'productRepository', label: 'ProductRepository', type: 'REPOSITORY', module: 'catalog', scope: 'singleton' },
    { id: 'pricingHelper', label: 'PricingHelper', type: 'COMPONENT', module: 'billing', scope: 'prototype' },
    { id: 'appConfig', label: 'AppConfig', type: 'CONFIGURATION', module: 'core', scope: 'singleton' },
  ],
  edges: [
    { from: 'productController', to: 'productService' },
    { from: 'productService', to: 'productRepository' },
    { from: 'productService', to: 'pricingHelper' },
  ],
  nodeCount: 5,
  edgeCount: 3,
  truncated: false,
}

const truncatedGraph: BeanGraphData = {
  nodes: [
    { id: 'orderController', label: 'OrderController', type: 'CONTROLLER', module: 'order', scope: 'singleton' },
    { id: 'orderService', label: 'OrderService', type: 'SERVICE', module: 'order', scope: 'singleton' },
  ],
  edges: [{ from: 'orderController', to: 'orderService' }],
  nodeCount: 120,
  edgeCount: 240,
  truncated: true,
}

const fullGraphEvent = {
  id: 1,
  title: 'Catalog bean dependency graph',
  explanation: 'Controllers depend on services, which depend on repositories and helper components.',
  data: { beanGraph: fullGraph },
} as unknown as TraceEvent

const truncatedGraphEvent = {
  id: 2,
  title: 'Truncated application bean graph',
  data: { beanGraph: truncatedGraph },
} as unknown as TraceEvent

const malformedTypeEvent = {
  id: 3,
  title: 'Malformed node type',
  data: {
    beanGraph: {
      nodes: [{ id: 'a', label: 'A', type: 'UNKNOWN', module: 'core', scope: 'singleton' }],
      edges: [],
      nodeCount: 1,
      edgeCount: 0,
      truncated: false,
    },
  },
} as unknown as TraceEvent

const malformedCountsEvent = {
  id: 4,
  title: 'Malformed counts',
  data: {
    beanGraph: {
      nodes: [],
      edges: [],
      nodeCount: '5',
      edgeCount: 0,
      truncated: false,
    },
  },
} as unknown as TraceEvent

const malformedEdgeEvent = {
  id: 5,
  title: 'Malformed edge',
  data: {
    beanGraph: {
      nodes: [],
      edges: [{ from: 'a' }],
      nodeCount: 0,
      edgeCount: 1,
      truncated: false,
    },
  },
} as unknown as TraceEvent

const plainEvent = { id: 6, title: 'HTTP 200', data: null } as unknown as TraceEvent

describe('BeanGraphView', () => {
  it('beanGraphAt picks the latest valid beanGraph at or before index and rejects malformed payloads', () => {
    expect(beanGraphAt([fullGraphEvent, truncatedGraphEvent, malformedTypeEvent, plainEvent], 3)).toEqual(truncatedGraph)
    expect(beanGraphAt([fullGraphEvent, truncatedGraphEvent, plainEvent], 0)).toEqual(fullGraph)
    expect(beanGraphAt([malformedTypeEvent, malformedCountsEvent, malformedEdgeEvent, plainEvent], 3)).toBeNull()
    expect(beanGraphAt([plainEvent], 0)).toBeNull()
    expect(beanGraphAt([], 0)).toBeNull()
  })

  it('shows an empty state when no event carries beanGraph data', () => {
    render(<BeanGraphView events={[plainEvent]} index={0} />)
    expect(screen.getByText('No bean graph yet')).toBeInTheDocument()
  })

  it('renders node test ids, data-type attributes, summary counts, and fallback table rows', () => {
    render(<BeanGraphView events={[fullGraphEvent, plainEvent]} index={1} />)

    expect(screen.getByTestId('bean-graph-nodes')).toHaveTextContent('5')
    expect(screen.getByTestId('bean-graph-edges')).toHaveTextContent('3')
    expect(screen.queryByTestId('bean-graph-truncated')).toBeNull()

    const controllerNode = screen.getByTestId('bean-node-productController')
    expect(controllerNode).toHaveAttribute('data-type', 'CONTROLLER')
    expect(screen.getByTestId('bean-node-productService')).toHaveAttribute('data-type', 'SERVICE')
    expect(screen.getByTestId('bean-node-productRepository')).toHaveAttribute('data-type', 'REPOSITORY')
    expect(screen.getByTestId('bean-node-pricingHelper')).toHaveAttribute('data-type', 'COMPONENT')
    expect(screen.getByTestId('bean-node-appConfig')).toHaveAttribute('data-type', 'CONFIGURATION')

    const table = screen.getByRole('table', { name: 'Bean dependencies by bean' })
    const rows = within(table).getAllByRole('row').slice(1)
    expect(rows).toHaveLength(5)

    // Deterministic order: CONTROLLER -> SERVICE -> REPOSITORY -> COMPONENT -> CONFIGURATION.
    expect(within(rows[0]).getByRole('rowheader')).toHaveTextContent('ProductController')
    expect(rows[0]).toHaveTextContent('ProductService')

    expect(within(rows[1]).getByRole('rowheader')).toHaveTextContent('ProductService')
    expect(rows[1]).toHaveTextContent('ProductRepository, PricingHelper')

    expect(within(rows[2]).getByRole('rowheader')).toHaveTextContent('ProductRepository')
    expect(rows[2]).toHaveTextContent('none')

    // Clicking a node highlights its connected neighborhood and dims unrelated beans.
    fireEvent.click(controllerNode)
    expect(screen.getByTestId('bean-node-appConfig').className).toContain('opacity-35')
    expect(screen.getByTestId('bean-node-productService').className).not.toContain('opacity-35')

    // Clicking the same node again clears selection.
    fireEvent.click(controllerNode)
    expect(screen.getByTestId('bean-node-appConfig').className).not.toContain('opacity-35')
  })

  it('shows the truncated notice only when truncated is true', () => {
    render(<BeanGraphView events={[truncatedGraphEvent]} index={0} />)

    expect(screen.getByTestId('bean-graph-nodes')).toHaveTextContent('120')
    expect(screen.getByTestId('bean-graph-edges')).toHaveTextContent('240')
    const notice = screen.getByTestId('bean-graph-truncated')
    expect(notice).toHaveAttribute('role', 'status')
    expect(notice).toHaveTextContent('Graph truncated')
  })
})
