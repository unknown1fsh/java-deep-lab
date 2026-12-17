import { createBrowserRouter, RouterProvider } from 'react-router'
import { AppShell } from '@/components/layout/AppShell'
import { EmptyState } from '@/components/ui/panel'
import { HomePage } from '@/features/home/HomePage'
import { LabPage } from '@/features/lab/LabPage'
import { ModulePage } from '@/features/module/ModulePage'

const router = createBrowserRouter([
  {
    element: <AppShell />,
    children: [
      { path: '/', element: <HomePage /> },
      { path: '/labs/:labId', element: <LabPage /> },
      { path: '/modules/:moduleId', element: <ModulePage /> },
      { path: '*', element: <EmptyState title="Sayfa bulunamadı" /> },
    ],
  },
])

export function App() {
  return <RouterProvider router={router} />
}
