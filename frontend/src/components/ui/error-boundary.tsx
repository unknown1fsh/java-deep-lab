import { Component, type ErrorInfo, type ReactNode } from 'react'
import { AlertTriangle, RotateCcw } from 'lucide-react'
import { Button } from '@/components/ui/button'

type ResetKey = string | number | boolean | null | undefined

interface ErrorBoundaryProps {
  /** Human-readable area name, shown to the user and used as log context (e.g. "SQL"). */
  name: string
  children: ReactNode
  /** When any key changes (e.g. the selected event), a failed boundary retries automatically. */
  resetKeys?: readonly ResetKey[]
  /** Extra log context such as the selected event id. */
  context?: Record<string, unknown>
  /** Show the raw error message. Defaults to dev builds only. */
  showDetails?: boolean
}

interface ErrorBoundaryState {
  error: Error | null
}

function keysChanged(prev: readonly ResetKey[] = [], next: readonly ResetKey[] = []) {
  return prev.length !== next.length || prev.some((key, i) => !Object.is(key, next[i]))
}

/**
 * Contains a render error to one area of the screen: the rest of the workspace
 * (other panels, the SSE trace stream) keeps working.
 */
export class ErrorBoundary extends Component<ErrorBoundaryProps, ErrorBoundaryState> {
  state: ErrorBoundaryState = { error: null }

  static getDerivedStateFromError(error: Error): ErrorBoundaryState {
    return { error }
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error(`[ErrorBoundary:${this.props.name}]`, { ...this.props.context, componentStack: info.componentStack }, error)
  }

  componentDidUpdate(prevProps: ErrorBoundaryProps) {
    if (this.state.error && keysChanged(prevProps.resetKeys, this.props.resetKeys)) {
      this.reset()
    }
  }

  reset = () => this.setState({ error: null })

  render() {
    const { error } = this.state
    if (!error) return this.props.children
    return (
      <PanelErrorFallback
        name={this.props.name}
        error={error}
        onRetry={this.reset}
        showDetails={this.props.showDetails ?? import.meta.env.DEV}
      />
    )
  }
}

export function PanelErrorFallback({
  name,
  error,
  onRetry,
  showDetails,
}: {
  name: string
  error: Error
  onRetry: () => void
  showDetails: boolean
}) {
  return (
    <div role="alert" className="flex h-full flex-col items-center justify-center gap-2 p-6 text-center text-muted">
      <AlertTriangle className="size-7 text-err opacity-80" aria-hidden="true" />
      <p className="text-sm font-medium text-text">{name} paneli görüntülenemedi</p>
      <p className="max-w-sm text-xs leading-relaxed">
        Diğer paneller ve canlı trace akışı çalışmaya devam ediyor. Başka bir event seçmek de paneli yeniden dener.
      </p>
      {showDetails && (
        <pre className="max-w-full overflow-x-auto rounded-md border border-border bg-bg px-2 py-1 text-left font-mono text-[11px] text-err">
          {error.message}
        </pre>
      )}
      <Button size="sm" onClick={onRetry}>
        <RotateCcw /> Tekrar dene
      </Button>
    </div>
  )
}
