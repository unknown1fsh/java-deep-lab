import { isRouteErrorResponse, Link, useRouteError } from 'react-router'
import { AlertTriangle, Home, RotateCcw } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import type { TFunction } from 'i18next'
import { Button } from '@/components/ui/button'

function describe(error: unknown, t: TFunction): { title: string; message: string } {
  if (isRouteErrorResponse(error)) {
    return { title: `${error.status} ${error.statusText}`, message: typeof error.data === 'string' ? error.data : '' }
  }
  if (error instanceof Error) return { title: t('errors.unexpectedTitle'), message: error.message }
  return { title: t('errors.unexpectedTitle'), message: String(error) }
}

/** Replaces React Router's raw "Unexpected Application Error" page. */
export function RouteErrorPage({ showDetails = import.meta.env.DEV }: { showDetails?: boolean }) {
  const error = useRouteError()
  const { t } = useTranslation()
  const { title, message } = describe(error, t)

  return (
    <div role="alert" className="flex h-full min-h-[60vh] flex-col items-center justify-center gap-3 p-8 text-center">
      <AlertTriangle className="size-10 text-err opacity-80" aria-hidden="true" />
      <h1 className="text-lg font-semibold text-text">{title}</h1>
      <p className="max-w-md text-sm leading-relaxed text-muted">{t('errors.routeBody')}</p>
      {showDetails && message && (
        <pre className="max-w-2xl overflow-x-auto rounded-md border border-border bg-bg px-3 py-2 text-left font-mono text-xs text-err">
          {message}
        </pre>
      )}
      <div className="flex gap-2">
        <Button variant="primary" onClick={() => window.location.reload()}>
          <RotateCcw /> {t('actions.reload')}
        </Button>
        <Link
          to="/"
          className="inline-flex h-8 items-center gap-1.5 rounded-md border border-border bg-surface-2 px-3 text-sm font-medium text-text hover:border-muted [&_svg]:size-4"
        >
          <Home /> {t('actions.home')}
        </Link>
      </div>
    </div>
  )
}
