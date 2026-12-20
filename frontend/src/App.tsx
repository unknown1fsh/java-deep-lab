import { lazy, Suspense } from 'react'
import { createBrowserRouter, RouterProvider, type RouteObject } from 'react-router'
import { useTranslation } from 'react-i18next'
import { AppShell } from '@/components/layout/AppShell'
import { RouteErrorPage } from '@/components/layout/RouteErrorPage'
import { EmptyState } from '@/components/ui/panel'
import { HomePage } from '@/features/home/HomePage'
import { ModulePage } from '@/features/module/ModulePage'

const LabPage = lazy(() => import('@/features/lab/LabPage').then((module) => ({ default: module.LabPage })))

function LabRoute() {
  const { t } = useTranslation('lab')
  return (
    <Suspense fallback={<EmptyState title={t('lab.loading')} />}>
      <LabPage />
    </Suspense>
  )
}

function NotFoundRoute() {
  const { t } = useTranslation()
  return <EmptyState title={t('pageNotFound')} />
}

const routes: RouteObject[] = [
  {
    element: <AppShell />,
    // Last resort: an error in the shell itself.
    errorElement: <RouteErrorPage />,
    children: [
      {
        // Page errors render inside the shell, so navigation and the trace stream stay usable.
        errorElement: <RouteErrorPage />,
        children: [
          { path: '/', element: <HomePage /> },
          { path: '/labs/:labId', element: <LabRoute /> },
          { path: '/modules/:moduleId', element: <ModulePage /> },
          { path: '*', element: <NotFoundRoute /> },
        ],
      },
    ],
  },
]

const router = createBrowserRouter(routes)

export function App() {
  return <RouterProvider router={router} />
}
