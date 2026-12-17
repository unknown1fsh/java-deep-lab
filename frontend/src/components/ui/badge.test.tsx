import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { HttpStatusBadge, ObservationBadge } from './badge'

describe('ObservationBadge', () => {
  it('never relies on colour alone: shows symbol and text', () => {
    render(<ObservationBadge type="INFERRED" />)
    expect(screen.getByText('Çıkarım')).toBeInTheDocument()
    expect(screen.getByText('○')).toBeInTheDocument()
    expect(screen.getByTitle(/INFERRED/)).toBeInTheDocument()
  })

  it('keeps an accessible label in compact mode', () => {
    render(<ObservationBadge type="SIMULATED" compact />)
    expect(screen.getByText('Simülasyon')).toHaveClass('sr-only')
  })
})

describe('HttpStatusBadge', () => {
  it('renders the status code and a placeholder while pending', () => {
    const { rerender } = render(<HttpStatusBadge status={409} />)
    expect(screen.getByText('409')).toBeInTheDocument()
    rerender(<HttpStatusBadge status={null} />)
    expect(screen.getByText('…')).toBeInTheDocument()
  })
})
