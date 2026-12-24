import { memo, useMemo, useState } from 'react'
import {
  Background,
  Controls,
  Handle,
  MarkerType,
  Position,
  ReactFlow,
  type Edge,
  type Node,
  type NodeProps,
} from '@xyflow/react'
import '@xyflow/react/dist/style.css'
import { Network } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/ui/panel'
import { cn } from '@/lib/utils'
import type { TraceEvent } from '@/types/trace'

export type BeanNodeType = 'CONTROLLER' | 'SERVICE' | 'REPOSITORY' | 'CONFIGURATION' | 'COMPONENT'

export interface BeanGraphNode {
  id: string
  label: string
  type: BeanNodeType
  module: string
  scope: string
}

export interface BeanGraphEdge {
  from: string
  to: string
}

/** The shape the backend puts in `event.data.beanGraph` for the bean-graph lab (issue #106). */
export interface BeanGraphData {
  nodes: BeanGraphNode[]
  edges: BeanGraphEdge[]
  nodeCount: number
  edgeCount: number
  truncated: boolean
}

const TYPE_ORDER: readonly BeanNodeType[] = ['CONTROLLER', 'SERVICE', 'REPOSITORY', 'COMPONENT', 'CONFIGURATION']

const TYPE_STYLE: Record<BeanNodeType, { card: string; dot: string; badge: string }> = {
  CONTROLLER: {
    card: 'border-accent bg-surface',
    dot: 'bg-accent',
    badge: 'border-accent/50 bg-accent/10 text-accent',
  },
  SERVICE: {
    card: 'border-accent-2 bg-surface',
    dot: 'bg-accent-2',
    badge: 'border-accent-2/50 bg-accent-2/10 text-accent-2',
  },
  REPOSITORY: {
    card: 'border-ok bg-surface',
    dot: 'bg-ok',
    badge: 'border-ok/50 bg-ok/10 text-ok',
  },
  COMPONENT: {
    card: 'border-warn bg-surface',
    dot: 'bg-warn',
    badge: 'border-warn/50 bg-warn/10 text-warn',
  },
  CONFIGURATION: {
    card: 'border-muted bg-surface',
    dot: 'bg-muted',
    badge: 'border-muted/50 bg-muted/10 text-muted',
  },
}

function isBeanNodeType(value: unknown): value is BeanNodeType {
  return typeof value === 'string' && Object.prototype.hasOwnProperty.call(TYPE_STYLE, value)
}

function isBeanGraphNode(value: unknown): value is BeanGraphNode {
  if (!value || typeof value !== 'object') return false
  const n = value as Record<string, unknown>
  return (
    typeof n.id === 'string' &&
    n.id.length > 0 &&
    typeof n.label === 'string' &&
    isBeanNodeType(n.type) &&
    typeof n.module === 'string' &&
    typeof n.scope === 'string'
  )
}

function isBeanGraphEdge(value: unknown): value is BeanGraphEdge {
  if (!value || typeof value !== 'object') return false
  const e = value as Record<string, unknown>
  return typeof e.from === 'string' && e.from.length > 0 && typeof e.to === 'string' && e.to.length > 0
}

function isBeanGraphData(value: unknown): value is BeanGraphData {
  if (!value || typeof value !== 'object') return false
  const v = value as Record<string, unknown>
  return (
    Array.isArray(v.nodes) &&
    v.nodes.every(isBeanGraphNode) &&
    Array.isArray(v.edges) &&
    v.edges.every(isBeanGraphEdge) &&
    typeof v.nodeCount === 'number' &&
    Number.isFinite(v.nodeCount) &&
    typeof v.edgeCount === 'number' &&
    Number.isFinite(v.edgeCount) &&
    typeof v.truncated === 'boolean'
  )
}

function beanGraphEventAt(events: TraceEvent[], index: number): { event: TraceEvent; beanGraph: BeanGraphData } | null {
  for (let i = Math.min(index, events.length - 1); i >= 0; i--) {
    const beanGraph = events[i]?.data?.beanGraph
    if (isBeanGraphData(beanGraph)) return { event: events[i], beanGraph }
  }
  return null
}

/** The bean graph snapshot at the current event: the last valid one at or before index, so stepping keeps it visible. */
export function beanGraphAt(events: TraceEvent[], index: number): BeanGraphData | null {
  return beanGraphEventAt(events, index)?.beanGraph ?? null
}

const COL_GAP = 220
const STACK_GAP = 84
const ROW_GAP = 36

interface LayoutResult {
  positions: Map<string, { x: number; y: number }>
  orderedNodes: BeanGraphNode[]
}

/** Deterministic grid layout: sorted module columns, fixed type rows, stacked vertically within each cell. */
function computeLayout(beanNodes: BeanGraphNode[]): LayoutResult {
  const modules = [...new Set(beanNodes.map((n) => n.module))].sort((a, b) => a.localeCompare(b))
  const cells = new Map<string, BeanGraphNode[]>()

  for (const node of beanNodes) {
    const key = `${node.module}\0${node.type}`
    const list = cells.get(key)
    if (list) list.push(node)
    else cells.set(key, [node])
  }
  for (const list of cells.values()) {
    list.sort((a, b) => a.label.localeCompare(b.label) || a.id.localeCompare(b.id))
  }

  const positions = new Map<string, { x: number; y: number }>()
  const orderedNodes: BeanGraphNode[] = []
  let rowY = 0

  for (const type of TYPE_ORDER) {
    let maxStack = 0
    for (const mod of modules) {
      const count = cells.get(`${mod}\0${type}`)?.length ?? 0
      if (count > maxStack) maxStack = count
    }
    if (maxStack === 0) continue

    for (let colIndex = 0; colIndex < modules.length; colIndex++) {
      const list = cells.get(`${modules[colIndex]}\0${type}`)
      if (!list) continue
      for (let stackIndex = 0; stackIndex < list.length; stackIndex++) {
        const node = list[stackIndex]
        positions.set(node.id, {
          x: colIndex * COL_GAP,
          y: rowY + stackIndex * STACK_GAP,
        })
        orderedNodes.push(node)
      }
    }

    rowY += maxStack * STACK_GAP + ROW_GAP
  }

  return { positions, orderedNodes }
}

function pickHandles(
  from: { x: number; y: number },
  to: { x: number; y: number },
): { sourceHandle: string; targetHandle: string } {
  const dx = to.x - from.x
  const dy = to.y - from.y
  if (Math.abs(dy) >= Math.abs(dx)) {
    return dy >= 0 ? { sourceHandle: 'sBottom', targetHandle: 'tTop' } : { sourceHandle: 'sTop', targetHandle: 'tBottom' }
  }
  return dx >= 0 ? { sourceHandle: 'sRight', targetHandle: 'tLeft' } : { sourceHandle: 'sLeft', targetHandle: 'tRight' }
}

interface BeanFlowNodeData extends Record<string, unknown> {
  beanId: string
  label: string
  type: BeanNodeType
  module: string
  scope: string
  active: boolean
  dimmed: boolean
}

const BeanNode = memo(function BeanNode({ data }: NodeProps<Node<BeanFlowNodeData>>) {
  const { t } = useTranslation('lab')
  const style = TYPE_STYLE[data.type]
  const typeLabel = t(`beanGraph.types.${data.type}`)

  return (
    <div
      data-testid={`bean-node-${data.beanId}`}
      data-type={data.type}
      className={cn(
        'w-44 rounded-lg border-2 px-2.5 py-2 text-left shadow-sm transition-opacity',
        style.card,
        data.active && 'ring-2 ring-accent/60',
        data.dimmed && 'opacity-35',
      )}
      title={`${data.label} (${typeLabel} · ${data.module} · ${data.scope})`}
    >
      {(['Top', 'Bottom', 'Left', 'Right'] as const).flatMap((side) => [
        <Handle key={`t${side}`} id={`t${side}`} type="target" position={Position[side]} className="!opacity-0" />,
        <Handle key={`s${side}`} id={`s${side}`} type="source" position={Position[side]} className="!opacity-0" />,
      ])}
      <div className="flex items-center gap-1.5">
        <span className={cn('size-2 shrink-0 rounded-full', style.dot)} aria-hidden />
        <span className="truncate font-mono text-[11px] font-semibold text-text">{data.label}</span>
      </div>
      <div className="mt-1 flex items-center justify-between gap-1">
        <span
          className={cn(
            'inline-flex items-center rounded border px-1 py-px font-mono text-[9px] leading-3.5 font-medium uppercase',
            style.badge,
          )}
        >
          {typeLabel}
        </span>
        <span className="truncate font-mono text-[10px] text-muted">
          {data.module} · {data.scope}
        </span>
      </div>
    </div>
  )
})

const nodeTypes = { bean: BeanNode }

export function BeanGraphView({ events, index }: { events: TraceEvent[]; index: number }) {
  const { t } = useTranslation('lab')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [hoveredId, setHoveredId] = useState<string | null>(null)

  const found = useMemo(() => beanGraphEventAt(events, index), [events, index])
  const beanGraph = found?.beanGraph ?? null

  const { positions, orderedNodes } = useMemo(
    () =>
      beanGraph ? computeLayout(beanGraph.nodes) : { positions: new Map<string, { x: number; y: number }>(), orderedNodes: [] },
    [beanGraph],
  )

  const activeId = useMemo(() => {
    if (hoveredId && positions.has(hoveredId)) return hoveredId
    if (selectedId && positions.has(selectedId)) return selectedId
    return null
  }, [hoveredId, selectedId, positions])

  const { flowNodes, flowEdges, dependenciesByNode } = useMemo(() => {
    if (!beanGraph) {
      return {
        flowNodes: [] as Node<BeanFlowNodeData>[],
        flowEdges: [] as Edge[],
        dependenciesByNode: new Map<string, string[]>(),
      }
    }

    const labelById = new Map(beanGraph.nodes.map((n) => [n.id, n.label]))
    const dependenciesByNode = new Map<string, string[]>()
    const connectedIds = new Set<string>()
    if (activeId) connectedIds.add(activeId)

    for (const edge of beanGraph.edges) {
      const targetLabel = labelById.get(edge.to) ?? edge.to
      const existing = dependenciesByNode.get(edge.from)
      if (existing) {
        if (!existing.includes(targetLabel)) existing.push(targetLabel)
      } else {
        dependenciesByNode.set(edge.from, [targetLabel])
      }
      if (activeId && (edge.from === activeId || edge.to === activeId)) {
        connectedIds.add(edge.from)
        connectedIds.add(edge.to)
      }
    }

    const flowNodes: Node<BeanFlowNodeData>[] = orderedNodes.map((node) => {
      const pos = positions.get(node.id) ?? { x: 0, y: 0 }
      const typeLabel = t(`beanGraph.types.${node.type}`)
      return {
        id: node.id,
        type: 'bean',
        position: pos,
        draggable: false,
        ariaLabel: `${node.label} (${typeLabel}, ${node.module})`,
        data: {
          beanId: node.id,
          label: node.label,
          type: node.type,
          module: node.module,
          scope: node.scope,
          active: activeId === node.id,
          dimmed: activeId !== null && !connectedIds.has(node.id),
        },
      }
    })

    const flowEdges: Edge[] = []
    beanGraph.edges.forEach((edge, idx) => {
      const fromPos = positions.get(edge.from)
      const toPos = positions.get(edge.to)
      if (!fromPos || !toPos) return
      const isOutgoing = activeId !== null && edge.from === activeId
      const isIncoming = activeId !== null && edge.to === activeId
      const isHighlighted = isOutgoing || isIncoming
      const color = isOutgoing ? 'var(--accent)' : isIncoming ? 'var(--accent-2)' : activeId ? 'var(--border)' : 'var(--muted)'

      flowEdges.push({
        id: `${edge.from}->${edge.to}-${idx}`,
        source: edge.from,
        target: edge.to,
        ...pickHandles(fromPos, toPos),
        type: 'smoothstep',
        animated: isHighlighted,
        style: {
          stroke: color,
          strokeWidth: isHighlighted ? 2.25 : 1.5,
          opacity: activeId && !isHighlighted ? 0.35 : 1,
        },
        markerEnd: { type: MarkerType.ArrowClosed, color },
      })
    })

    return { flowNodes, flowEdges, dependenciesByNode }
  }, [beanGraph, orderedNodes, positions, activeId, t])

  if (!found || !beanGraph) {
    return (
      <EmptyState icon={<Network />} title={t('beanGraph.emptyTitle')}>
        {t('beanGraph.empty')}
      </EmptyState>
    )
  }

  const { event } = found

  return (
    <div className="space-y-3 p-3 text-xs">
      <p className="font-semibold">{event.title || t('beanGraph.title')}</p>

      <dl className="grid grid-cols-2 gap-1.5 font-mono text-[11px]">
        <div className="rounded-md border border-border bg-surface-2 px-2 py-1">
          <dt className="font-sans text-[10px] text-muted">{t('beanGraph.nodes')}</dt>
          <dd data-testid="bean-graph-nodes" className="font-semibold">
            {beanGraph.nodeCount}
          </dd>
        </div>
        <div className="rounded-md border border-border bg-surface-2 px-2 py-1">
          <dt className="font-sans text-[10px] text-muted">{t('beanGraph.edges')}</dt>
          <dd data-testid="bean-graph-edges" className="font-semibold">
            {beanGraph.edgeCount}
          </dd>
        </div>
      </dl>

      {beanGraph.truncated && (
        <div
          data-testid="bean-graph-truncated"
          role="status"
          className="flex items-center gap-1.5 rounded-md border border-warn/60 bg-warn/10 px-2.5 py-1.5 text-[11px] leading-relaxed font-medium text-warn"
        >
          <span aria-hidden>⚠</span>
          <span>{t('beanGraph.truncated')}</span>
        </div>
      )}

      <div className="h-96 w-full overflow-hidden rounded-md border border-border bg-bg">
        <ReactFlow
          nodes={flowNodes}
          edges={flowEdges}
          nodeTypes={nodeTypes}
          fitView
          fitViewOptions={{ padding: 0.15 }}
          nodesConnectable={false}
          elementsSelectable={false}
          edgesFocusable={false}
          proOptions={{ hideAttribution: true }}
          minZoom={0.25}
          onNodeClick={(_, node) => setSelectedId((prev) => (prev === node.id ? null : node.id))}
          onNodeMouseEnter={(_, node) => setHoveredId(node.id)}
          onNodeMouseLeave={() => setHoveredId(null)}
          onPaneClick={() => setSelectedId(null)}
        >
          <Background gap={24} size={1} color="var(--border)" />
          <Controls showInteractive={false} position="bottom-right" />
        </ReactFlow>
      </div>

      <details open className="rounded-md border border-border bg-surface-2/40">
        <summary className="cursor-pointer select-none px-2.5 py-1.5 text-[11px] font-medium text-muted hover:text-text">
          {t('beanGraph.tableSummary', { count: beanGraph.nodes.length })}
        </summary>
        <div className="overflow-x-auto border-t border-border">
          <table className="w-full border-collapse text-left text-[11px]">
            <caption className="sr-only">{t('beanGraph.caption')}</caption>
            <thead>
              <tr className="border-b border-border bg-surface-2">
                <th scope="col" className="px-2 py-1 font-sans text-[10px] font-semibold text-muted uppercase">
                  {t('beanGraph.bean')}
                </th>
                <th
                  scope="col"
                  className="border-l border-border/60 px-2 py-1 font-sans text-[10px] font-semibold text-muted uppercase"
                >
                  {t('beanGraph.type')}
                </th>
                <th
                  scope="col"
                  className="border-l border-border/60 px-2 py-1 font-sans text-[10px] font-semibold text-muted uppercase"
                >
                  {t('beanGraph.module')}
                </th>
                <th
                  scope="col"
                  className="border-l border-border/60 px-2 py-1 font-sans text-[10px] font-semibold text-muted uppercase"
                >
                  {t('beanGraph.dependsOn')}
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border/60">
              {orderedNodes.map((node) => {
                const deps = dependenciesByNode.get(node.id) ?? []
                const style = TYPE_STYLE[node.type]
                return (
                  <tr key={node.id} className="bg-surface">
                    <th
                      scope="row"
                      className="bg-surface-2/60 px-2 py-1 font-mono text-[11px] font-semibold whitespace-nowrap text-text"
                    >
                      {node.label}
                    </th>
                    <td className="border-l border-border/60 px-2 py-1 whitespace-nowrap">
                      <span
                        className={cn(
                          'inline-flex items-center rounded border px-1 py-px font-mono text-[10px] leading-4 font-medium',
                          style.badge,
                        )}
                      >
                        {t(`beanGraph.types.${node.type}`)}
                      </span>
                    </td>
                    <td className="border-l border-border/60 px-2 py-1 font-mono text-[10px] whitespace-nowrap text-muted">
                      {node.module}
                    </td>
                    <td className="border-l border-border/60 px-2 py-1 font-mono text-[10px] text-text">
                      {deps.length > 0 ? deps.join(', ') : <span className="text-muted">{t('beanGraph.noDependencies')}</span>}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      </details>

      {event.explanation && <p className="leading-relaxed">{event.explanation}</p>}
      <p className="text-[11px] text-muted">{t('beanGraph.legend')}</p>
    </div>
  )
}
