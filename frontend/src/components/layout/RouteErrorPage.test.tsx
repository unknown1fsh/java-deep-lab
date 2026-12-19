import { render, screen } from '@testing-library/react'
import { createMemoryRouter, Outlet, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi, type MockInstance } from 'vitest'
import { RouteErrorPage } from './RouteErrorPage'

function Crash(): never {
  throw new Error('render patladı')
}

let consoleError: MockInstance
beforeEach(() => {
  consoleError = vi.spyOn(console, 'error').mockImplementation(() => {})
  vi.spyOn(console, 'warn').mockImplementation(() => {})
})
afterEach(() => vi.restoreAllMocks())

function renderAt(path: string, showDetails?: boolean) {
  // Same nesting as App.tsx: page errors render inside the shell.
  const router = createMemoryRouter(
    [
      {
        element: (
          <div>
            <nav>Kenar çubuğu</nav>
            <Outlet />
          </div>
        ),
        errorElement: <RouteErrorPage showDetails={showDetails} />,
        children: [
          {
            errorElement: <RouteErrorPage showDetails={showDetails} />,
            children: [{ path: '/crash', element: <Crash /> }],
          },
        ],
      },
    ],
    { initialEntries: [path] },
  )
  return render(<RouterProvider router={router} />)
}

describe('RouteErrorPage', () => {
  it("replaces React Router's raw error screen and keeps the shell", () => {
    renderAt('/crash')
    expect(screen.getByRole('heading', { name: 'An unexpected error occurred' })).toBeInTheDocument()
    expect(screen.queryByText(/Unexpected Application Error/)).not.toBeInTheDocument()
    expect(screen.getByText('Kenar çubuğu')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Home/ })).toHaveAttribute('href', '/')
    expect(consoleError).toHaveBeenCalled()
  })

  it('renders in Turkish when the language is switched', async () => {
    const { i18n } = await import('@/i18n')
    await i18n.changeLanguage('tr')
    try {
      renderAt('/crash')
      expect(screen.getByRole('heading', { name: 'Beklenmeyen bir hata oluştu' })).toBeInTheDocument()
      expect(screen.getByRole('link', { name: /Ana sayfa/ })).toHaveAttribute('href', '/')
    } finally {
      await i18n.changeLanguage('en')
    }
  })

  it('hides error details unless enabled', () => {
    const { unmount } = renderAt('/crash', false)
    expect(screen.queryByText('render patladı')).not.toBeInTheDocument()
    unmount()
    renderAt('/crash', true)
    expect(screen.getByText('render patladı')).toBeInTheDocument()
  })
})
