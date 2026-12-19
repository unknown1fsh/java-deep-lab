import { lazy, Suspense, useState, type ReactNode } from 'react'
import { useOutletContext, useParams, useSearchParams } from 'react-router'
import { Group, Panel as ResizablePanel, Separator } from 'react-resizable-panels'
import { BookOpen, Database, FileCode, GraduationCap, Lightbulb, MousePointerClick } from 'lucide-react'
import { ErrorBoundary } from '@/components/ui/error-boundary'
import { EmptyState } from '@/components/ui/panel'
import { Tabs } from '@/components/ui/tabs'
import { useLaboratory } from '@/hooks/queries'
import { EventInspector } from './EventInspector'
import { ExecutionGraph } from './ExecutionGraph'
import { MentorPanel } from './MentorPanel'
import { PlayerControls } from './PlayerControls'
import { ScenarioPanel } from './ScenarioPanel'
import { SqlConsole } from './SqlConsole'
import { InterviewPanel, TheoryPanel } from './TheoryPanel'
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
  const { labId } = useParams()
  const { sessionId } = useOutletContext<{ sessionId: string }>()
  const [searchParams, setSearchParams] = useSearchParams()
  const { data: lab, isLoading, isError, error } = useLaboratory(labId)
  const [tab, setTab] = useState('inspector')
  const { traces, trace, visible, index, current } = useSelectedTrace()

  if (isLoading) return <EmptyState title="Laboratuvar yükleniyor…" />
  if (isError || !lab) {
    return (
      <EmptyState title="Laboratuvar yüklenemedi">
        {error instanceof Error ? error.message : 'Backend çalışıyor mu? (http://localhost:8080)'}
      </EmptyState>
    )
  }

  const scenarioId = searchParams.get('scenario') ?? lab.scenarios[0]?.id ?? ''
  const scenario = lab.scenarios.find((s) => s.id === scenarioId) ?? lab.scenarios[0] ?? null
  const allEvents = trace?.events ?? []
  // A failed panel retries by itself when the user picks another trace or event.
  const resetKeys = [trace?.traceId, current?.id] as const
  const context = { labId, scenarioId: scenario?.id, traceId: trace?.traceId, eventId: current?.id }
  const guard = (name: string, node: ReactNode) => (
    <ErrorBoundary name={name} resetKeys={resetKeys} context={context}>
      {node}
    </ErrorBoundary>
  )

  return (
    <Group orientation="horizontal" className="h-full">
      <ResizablePanel defaultSize="24%" minSize="240px" maxSize="40%">
        {guard(
          'Senaryolar',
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
          {guard('Trace şeridi', <TraceStrip traces={traces} selectedId={trace?.traceId ?? null} />)}
          <Group orientation="vertical" className="min-h-0 flex-1">
            <ResizablePanel defaultSize="52%" minSize="120px">
              <div className="h-full bg-bg">
                {guard('Execution graph', <ExecutionGraph events={allEvents} current={current} />)}
              </div>
            </ResizablePanel>
            <Handle vertical />
            <ResizablePanel defaultSize="48%" minSize="120px">
              <div className="flex h-full min-h-0 flex-col bg-surface">
                {guard('Player', <PlayerControls total={visible.length} index={index} traceId={trace?.traceId ?? null} />)}
                <div className="min-h-0 flex-1 overflow-y-auto scrollbar-thin">
                  {guard('Timeline', <Timeline events={visible} index={index} />)}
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
            value={tab}
            onChange={setTab}
            items={[
              {
                id: 'inspector',
                label: (
                  <>
                    <MousePointerClick /> Inspector
                  </>
                ),
                content: guard('Inspector', <EventInspector event={current} traceEvents={allEvents} />),
              },
              {
                id: 'sql',
                label: (
                  <>
                    <Database /> SQL
                  </>
                ),
                content: guard('SQL', <SqlConsole events={allEvents} visibleEvents={visible} />),
              },
              {
                id: 'source',
                label: (
                  <>
                    <FileCode /> Kaynak
                  </>
                ),
                content: guard(
                  'Kaynak',
                  <Suspense fallback={<EmptyState title="Editör yükleniyor…" />}>
                    <SourcePanel event={current} />
                  </Suspense>,
                ),
              },
              {
                id: 'mentor',
                label: (
                  <>
                    <GraduationCap /> Mentor
                  </>
                ),
                content: guard('Mentor', <MentorPanel scenario={scenario} event={current} />),
              },
              {
                id: 'theory',
                label: (
                  <>
                    <BookOpen /> Teori
                  </>
                ),
                content: guard('Teori', <TheoryPanel lab={lab} />),
              },
              {
                id: 'interview',
                label: (
                  <>
                    <Lightbulb /> Mülakat
                  </>
                ),
                content: guard('Mülakat', <InterviewPanel lab={lab} />),
              },
            ]}
          />
        </div>
      </ResizablePanel>
    </Group>
  )
}
