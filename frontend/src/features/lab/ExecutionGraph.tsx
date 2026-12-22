import { memo, useMemo } from 'react'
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
import { Workflow } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { EmptyState } from '@/components/ui/panel'
import { LAYER_META, layerObservation, layerPath } from '@/lib/trace'
import { cn } from '@/lib/utils'
import { LAYERS, type Layer, type ObservationType, type TraceEvent } from '@/types/trace'

interface LayerNodeData extends Record<string, unknown> {
  layer: Layer
  count: number
  visited: boolean
  active: boolean
  failed: boolean
  observation: ObservationType | null
}

const COLUMNS = 5
const X_GAP = 190
const Y_GAP = 130

/** Snake layout in request depth order: even rows run left→right, odd rows right→left, so neighbours stay adjacent. */
function position(layer: Layer) {
  const index = LAYERS.indexOf(layer)
  const row = Math.floor(index / COLUMNS)
  const offset = index % COLUMNS
  const column = row % 2 === 0 ? offset : COLUMNS - 1 - offset
  return { x: column * X_GAP, y: row * Y_GAP }
}

const LayerNode = memo(function LayerNode({ data }: NodeProps<Node<LayerNodeData>>) {
  const { t } = useTranslation('lab')
  const meta = LAYER_META[data.layer]
  const simulated = data.observation === 'SIMULATED'
  return (
    <div
      key={data.active ? `active-${data.count}` : 'idle'}
      data-testid={`layer-${data.layer}`}
      data-visited={data.visited}
      data-failed={data.failed}
      data-observation={data.observation ?? undefined}
      className={cn(
        'w-40 rounded-lg border-2 bg-surface px-3 py-2 text-left shadow-sm transition-opacity',
        !data.visited && 'text-muted',
        data.active && 'node-active',
        data.observation === 'INFERRED' && 'border-dashed',
        simulated && 'border-dotted bg-sim/10',
      )}
      style={{
        borderColor: data.failed ? 'var(--err)' : simulated ? 'var(--sim)' : data.visited ? meta.color : 'var(--border)',
      }}
      title={t(`layers.${data.layer}.description`)}
    >
      {(['Top', 'Bottom', 'Left', 'Right'] as const).flatMap((side) => [
        <Handle key={`t${side}`} id={`t${side}`} type="target" position={Position[side]} className="!opacity-0" />,
        <Handle key={`s${side}`} id={`s${side}`} type="source" position={Position[side]} className="!opacity-0" />,
      ])}
      <div className="flex items-center gap-1.5">
        <span className="size-2 shrink-0 rounded-full" style={{ background: meta.color }} aria-hidden />
        <span className="truncate text-xs font-semibold">{t(`layers.${data.layer}.label`)}</span>
        {simulated && (
          <span
            data-testid={`layer-${data.layer}-simulated`}
            className="ml-auto shrink-0 rounded border border-dotted border-sim px-1 text-[9px] font-semibold uppercase text-sim"
          >
            {t('observations.SIMULATED.label')}
          </span>
        )}
      </div>
      <p className="mt-0.5 font-mono text-[10px] text-muted">
        {data.visited
          ? data.failed
            ? t('graph.nodeEventsFailed', { count: data.count })
            : simulated
              ? t('graph.nodeEventsSimulated', { count: data.count })
              : data.observation === 'INFERRED'
                ? t('graph.nodeEventsInferred', { count: data.count })
                : t('graph.nodeEvents', { count: data.count })
          : t('graph.notVisited')}
      </p>
    </div>
  )
})

const nodeTypes = { layer: LayerNode }

function handles(from: Layer, to: Layer): { sourceHandle: string; targetHandle: string } {
  const a = position(from)
  const b = position(to)
  if (a.y === b.y) {
    return a.x < b.x ? { sourceHandle: 'sRight', targetHandle: 'tLeft' } : { sourceHandle: 'sLeft', targetHandle: 'tRight' }
  }
  return a.y < b.y ? { sourceHandle: 'sBottom', targetHandle: 'tTop' } : { sourceHandle: 'sTop', targetHandle: 'tBottom' }
}

/**
 * Real execution path of the selected trace up to the player cursor. Only layers that actually emitted events
 * light up — a 403 visibly never reaches the service layer.
 */
export function ExecutionGraph({ events, current }: { events: TraceEvent[]; current: TraceEvent | null }) {
  const { t } = useTranslation('lab')
  const { nodes, edges } = useMemo(() => {
    const upTo = current ? events.filter((e) => e.sequence <= current.sequence) : events
    const { transitions } = layerPath(upTo)
    const nodes: Node<LayerNodeData>[] = LAYERS.map((layer) => {
      const inLayer = upTo.filter((e) => e.layer === layer)
      const observation = layerObservation(inLayer)
      return {
        id: layer,
        type: 'layer',
        position: position(layer),
        draggable: false,
        ariaLabel: `${t(`layers.${layer}.label`)}. ${t(
          inLayer.length === 0
            ? 'graph.notVisited'
            : inLayer.some((event) => event.status === 'FAILED')
              ? 'graph.nodeEventsFailed'
              : observation === 'SIMULATED'
                ? 'graph.nodeEventsSimulated'
                : 'graph.nodeEvents',
          { count: inLayer.length },
        )}`,
        data: {
          layer,
          count: inLayer.length,
          visited: inLayer.length > 0,
          active: current?.layer === layer,
          failed: inLayer.some((e) => e.status === 'FAILED'),
          observation,
        },
      }
    })
    // Merge A→B and B→A into one edge with arrows on both ends (call + return).
    const merged = new Map<string, { from: Layer; to: Layer; both: boolean; count: number; inferred: boolean }>()
    for (const t of transitions) {
      const key = [t.from, t.to].sort().join('|')
      const existing = merged.get(key)
      if (existing) {
        existing.both = existing.both || existing.from !== t.from
        existing.count += t.count
        existing.inferred = existing.inferred && t.observationType !== 'OBSERVED'
      } else {
        merged.set(key, { from: t.from, to: t.to, both: false, count: t.count, inferred: t.observationType !== 'OBSERVED' })
      }
    }
    const last = transitions.length ? [...upTo].reverse() : []
    const lastLayers = last.length >= 2 ? [last[1].layer, last[0].layer].sort().join('|') : ''
    const edges: Edge[] = [...merged.entries()].map(([key, e]) => {
      const color = e.inferred ? 'var(--warn)' : 'var(--muted)'
      return {
        id: key,
        source: e.from,
        target: e.to,
        ...handles(e.from, e.to),
        type: 'smoothstep',
        animated: key === lastLayers,
        label: e.count > 1 ? `×${e.count}` : undefined,
        labelStyle: { fill: 'var(--muted)', fontSize: 10 },
        labelBgStyle: { fill: 'var(--surface)' },
        style: { stroke: color, strokeWidth: 1.5, strokeDasharray: e.inferred ? '6 4' : undefined },
        markerEnd: { type: MarkerType.ArrowClosed, color },
        markerStart: e.both ? { type: MarkerType.ArrowClosed, color } : undefined,
      }
    })
    return { nodes, edges }
  }, [events, current, t])

  if (events.length === 0) {
    return (
      <EmptyState icon={<Workflow />} title={t('graph.emptyTitle')}>
        {t('graph.emptyBody')}
      </EmptyState>
    )
  }

  return (
    <ReactFlow
      nodes={nodes}
      edges={edges}
      nodeTypes={nodeTypes}
      fitView
      fitViewOptions={{ padding: 0.15 }}
      nodesConnectable={false}
      elementsSelectable={false}
      edgesFocusable={false}
      proOptions={{ hideAttribution: true }}
      minZoom={0.3}
    >
      <Background gap={24} size={1} color="var(--border)" />
      <Controls showInteractive={false} position="bottom-right" />
    </ReactFlow>
  )
}
