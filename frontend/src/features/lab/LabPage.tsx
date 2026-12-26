import { lazy, Suspense, useState, type ReactNode } from 'react'
import { useOutletContext, useParams, useSearchParams } from 'react-router'
import { Group, Panel as ResizablePanel, Separator } from 'react-resizable-panels'
import {
  BookOpen,
  Calculator,
  Database,
  FileCode,
  GitCompareArrows,
  GitFork,
  GraduationCap,
  LayoutGrid,
  Lightbulb,
  MemoryStick,
  MousePointerClick,
  Network,
  Table2,
  Workflow,
} from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { ErrorBoundary } from '@/components/ui/error-boundary'
import { EmptyState } from '@/components/ui/panel'
import { Tabs } from '@/components/ui/tabs'
import { useLaboratory } from '@/hooks/queries'
import { BeanGraphView } from './BeanGraphView'
import { BucketView } from './BucketView'
import { CalculationView } from './CalculationView'
import { ComparePanel } from './ComparePanel'
import { DroppedEventsNotice } from './DroppedEventsNotice'
import { EventInspector } from './EventInspector'
import { ExecutionGraph } from './ExecutionGraph'
import { LifecycleView } from './LifecycleView'
import { MatrixView } from './MatrixView'
import { MemoryView } from './MemoryView'
import { MentorPanel } from './MentorPanel'
import { PipelineView } from './PipelineView'
import { PlayerControls } from './PlayerControls'
import { ScenarioPanel } from './ScenarioPanel'
import { SqlConsole } from './SqlConsole'
import { InterviewPanel, TheoryPanel } from './TheoryPanel'
import { ThreadView } from './ThreadView'
import { Timeline } from './Timeline'
import { TraceStrip } from './TraceStrip'
import { useSelectedTrace } from './useSelectedTrace'

// Monaco is large: loaded only when the "Kaynak" tab is opened.
const SourcePanel = lazy(() => import('./SourcePanel'))

function Handle({ vertical = false }: { vertical?: boolean }) {
  return (
    <Separator
      className={
        vertical
          ? 'h-1 bg-border transition-colors hover:bg-accent-2 data-[separator=active]:bg-accent'
          : 'w-1 bg-border transition-colors hover:bg-accent-2 data-[separator=active]:bg-accent'
      }
    />
  )
}

export function LabPage() {
  const { t } = useTranslation('lab')
  const { labId } = useParams()
  const { sessionId } = useOutletContext<{ sessionId: string }>()
  const [searchParams, setSearchParams] = useSearchParams()
  const { data: lab, isLoading, isError, error } = useLaboratory(labId)
  // null until the user picks a tab: labs with a bucket, pipeline, threads, bean graph, lifecycle, memory, matrix, or calculation view open on it, the rest on the inspector.
  const [tab, setTab] = useState<string | null>(null)
  const { traces, trace, visible, index, current } = useSelectedTrace()

  if (isLoading) return <EmptyState title={t('lab.loading')} />
  if (isError || !lab) {
    return <EmptyState title={t('lab.loadFailed')}>{error instanceof Error ? error.message : t('lab.backendCheck')}</EmptyState>
  }

  const scenarioId = searchParams.get('scenario') ?? lab.scenarios[0]?.id ?? ''
  const scenario = lab.scenarios.find((s) => s.id === scenarioId) ?? lab.scenarios[0] ?? null
  const allEvents = trace?.events ?? []
  const hasBuckets = lab.visualizations?.includes('bucket-view') ?? false
  const hasPipeline = lab.visualizations?.includes('pipeline-view') ?? false
  const hasThreads = lab.visualizations?.includes('thread-view') ?? false
  const hasBeanGraph = lab.visualizations?.includes('bean-graph') ?? false
  const hasLifecycle = lab.visualizations?.includes('lifecycle-view') ?? false
  const hasMemory = lab.visualizations?.includes('memory-view') ?? false
  const hasCalc = lab.visualizations?.includes('calculation-view') ?? false
  const hasMatrix = lab.visualizations?.includes('matrix-view') ?? false
  // A failed panel retries by itself when the user picks another trace or event.
  const resetKeys = [trace?.traceId, current?.id] as const
  const context = { labId, scenarioId: scenario?.id, traceId: trace?.traceId, eventId: current?.id }
  const guard = (name: string, node: ReactNode) => (
    <ErrorBoundary name={name} resetKeys={resetKeys} context={context}>
      {node}
    </ErrorBoundary>
  )
  const p = (
    key:
      | 'scenarios'
      | 'traceStrip'
      | 'graph'
      | 'player'
      | 'timeline'
      | 'buckets'
      | 'pipeline'
      | 'threads'
      | 'beans'
      | 'lifecycle'
      | 'memory'
      | 'calc'
      | 'matrix'
      | 'inspector'
      | 'sql'
      | 'source'
      | 'mentor'
      | 'theory'
      | 'interview'
      | 'compare',
  ) => t(`lab.panels.${key}`)

  return (
    <Group orientation="horizontal" className="h-full">
      <ResizablePanel defaultSize="24%" minSize="240px" maxSize="40%">
        {guard(
          p('scenarios'),
          <ScenarioPanel
            lab={lab}
            sessionId={sessionId}
            scenarioId={scenario?.id ?? ''}
            onScenarioChange={(id) => setSearchParams({ scenario: id }, { replace: true })}
          />,
        )}
      </ResizablePanel>
      <Handle />
      <ResizablePanel defaultSize="46%" minSize="320px">
        <div className="flex h-full min-h-0 flex-col">
          <DroppedEventsNotice />
          {guard(p('traceStrip'), <TraceStrip traces={traces} selectedId={trace?.traceId ?? null} />)}
          <Group orientation="vertical" className="min-h-0 flex-1">
            <ResizablePanel defaultSize="52%" minSize="120px">
              <div className="h-full bg-bg">{guard(p('graph'), <ExecutionGraph events={allEvents} current={current} />)}</div>
            </ResizablePanel>
            <Handle vertical />
            <ResizablePanel defaultSize="48%" minSize="120px">
              <div className="flex h-full min-h-0 flex-col bg-surface">
                {guard(p('player'), <PlayerControls total={visible.length} index={index} traceId={trace?.traceId ?? null} />)}
                <div className="min-h-0 flex-1 overflow-y-auto scrollbar-thin">
                  {guard(p('timeline'), <Timeline events={visible} index={index} />)}
                </div>
              </div>
            </ResizablePanel>
          </Group>
        </div>
      </ResizablePanel>
      <Handle />
      <ResizablePanel defaultSize="30%" minSize="280px">
        <div className="h-full bg-surface">
          <Tabs
            value={
              tab ??
              (hasBuckets
                ? 'buckets'
                : hasPipeline
                  ? 'pipeline'
                  : hasThreads
                    ? 'threads'
                    : hasBeanGraph
                      ? 'beans'
                      : hasLifecycle
                        ? 'lifecycle'
                        : hasMemory
                          ? 'memory'
                          : hasMatrix
                            ? 'matrix'
                            : hasCalc
                              ? 'calc'
                              : 'inspector')
            }
            onChange={setTab}
            items={[
              ...(hasBuckets
                ? [
                    {
                      id: 'buckets',
                      label: (
                        <>
                          <LayoutGrid /> {t('lab.tabs.buckets')}
                        </>
                      ),
                      content: guard(p('buckets'), <BucketView events={visible} index={index} />),
                    },
                  ]
                : []),
              ...(hasPipeline
                ? [
                    {
                      id: 'pipeline',
                      label: (
                        <>
                          <Workflow /> {t('lab.tabs.pipeline')}
                        </>
                      ),
                      content: guard(p('pipeline'), <PipelineView events={visible} index={index} />),
                    },
                  ]
                : []),
              ...(hasThreads
                ? [
                    {
                      id: 'threads',
                      label: (
                        <>
                          <GitFork /> {t('lab.tabs.threads')}
                        </>
                      ),
                      content: guard(p('threads'), <ThreadView events={visible} index={index} />),
                    },
                  ]
                : []),
              ...(hasBeanGraph
                ? [
                    {
                      id: 'beans',
                      label: (
                        <>
                          <Network /> {t('lab.tabs.beans')}
                        </>
                      ),
                      content: guard(p('beans'), <BeanGraphView events={visible} index={index} />),
                    },
                  ]
                : []),
              ...(hasLifecycle
                ? [
                    {
                      id: 'lifecycle',
                      label: (
                        <>
                          <Workflow /> {t('lab.tabs.lifecycle')}
                        </>
                      ),
                      content: guard(p('lifecycle'), <LifecycleView events={visible} index={index} />),
                    },
                  ]
                : []),
              ...(hasMemory
                ? [
                    {
                      id: 'memory',
                      label: (
                        <>
                          <MemoryStick /> {t('lab.tabs.memory')}
                        </>
                      ),
                      content: guard(p('memory'), <MemoryView events={visible} index={index} />),
                    },
                  ]
                : []),
              ...(hasCalc
                ? [
                    {
                      id: 'calc',
                      label: (
                        <>
                          <Calculator /> {t('lab.tabs.calc')}
                        </>
                      ),
                      content: guard(p('calc'), <CalculationView events={visible} index={index} />),
                    },
                  ]
                : []),
              ...(hasMatrix
                ? [
                    {
                      id: 'matrix',
                      label: (
                        <>
                          <Table2 /> {t('lab.tabs.matrix')}
                        </>
                      ),
                      content: guard(p('matrix'), <MatrixView events={visible} index={index} />),
                    },
                  ]
                : []),
              {
                id: 'inspector',
                label: (
                  <>
                    <MousePointerClick /> {t('lab.tabs.inspector')}
                  </>
                ),
                content: guard(p('inspector'), <EventInspector event={current} traceEvents={allEvents} />),
              },
              {
                id: 'sql',
                label: (
                  <>
                    <Database /> {t('lab.tabs.sql')}
                  </>
                ),
                content: guard(p('sql'), <SqlConsole events={allEvents} visibleEvents={visible} />),
              },
              {
                id: 'source',
                label: (
                  <>
                    <FileCode /> {t('lab.tabs.source')}
                  </>
                ),
                content: guard(
                  p('source'),
                  <Suspense fallback={<EmptyState title={t('lab.editorLoading')} />}>
                    <SourcePanel event={current} />
                  </Suspense>,
                ),
              },
              {
                id: 'mentor',
                label: (
                  <>
                    <GraduationCap /> {t('lab.tabs.mentor')}
                  </>
                ),
                content: guard(p('mentor'), <MentorPanel scenario={scenario} event={current} />),
              },
              {
                id: 'theory',
                label: (
                  <>
                    <BookOpen /> {t('lab.tabs.theory')}
                  </>
                ),
                content: guard(p('theory'), <TheoryPanel lab={lab} />),
              },
              {
                id: 'interview',
                label: (
                  <>
                    <Lightbulb /> {t('lab.tabs.interview')}
                  </>
                ),
                content: guard(p('interview'), <InterviewPanel lab={lab} />),
              },
              {
                id: 'compare',
                label: (
                  <>
                    <GitCompareArrows /> {t('lab.tabs.compare')}
                  </>
                ),
                content: guard(p('compare'), <ComparePanel traces={traces} />),
              },
            ]}
          />
        </div>
      </ResizablePanel>
    </Group>
  )
}
