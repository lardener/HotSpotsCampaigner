/*
 * HotSpots Campaigner - Battletech Mercenaries campaign management SaaS.
 * Copyright (C) 2026 Jose Ferrer
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
import { render, screen, fireEvent } from '@testing-library/react'
import { describe, it, expect, vi } from 'vitest'
import { ImportNotification, ImportPhaseInfo } from '../components/ImportNotification'

describe('ImportNotification', () => {
  const samplePhases: ImportPhaseInfo[] = [
    {
      id: 'phase1_technical',
      label: 'PHASE 1: CORE TECHNICAL SPECIFICATIONS',
      description: 'Model, Variant, Technology, Tonnage, Battle Value (BV)',
      status: 'in_progress',
    },
    {
      id: 'phase2_alpha_strike',
      label: 'PHASE 2: ALPHA STRIKE COMBAT DATA',
      description: 'Point Value (PV), Unit Type, Alpha Strike Size',
      status: 'pending',
    },
  ]

  it('does not render when isOpen is false', () => {
    const { container } = render(
      <ImportNotification
        isOpen={false}
        status="in_progress"
        phases={samplePhases}
        onClose={vi.fn()}
      />,
    )
    expect(container.firstChild).toBeNull()
  })

  it('renders in-progress notification with phases and data source URL', () => {
    render(
      <ImportNotification
        isOpen={true}
        status="in_progress"
        phases={samplePhases}
        url="https://masterunitlist.info/Unit/Details/123"
        onClose={vi.fn()}
      />,
    )

    expect(screen.getByTestId('import-notification')).toBeInTheDocument()
    expect(screen.getByText(/IMPORT IN PROGRESS/i)).toBeInTheDocument()
    expect(
      screen.getByText(/https:\/\/masterunitlist.info\/Unit\/Details\/123/i),
    ).toBeInTheDocument()
    expect(screen.getByText(/PHASE 1: CORE TECHNICAL SPECIFICATIONS/i)).toBeInTheDocument()
    expect(screen.getByText(/PHASE 2: ALPHA STRIKE COMBAT DATA/i)).toBeInTheDocument()
    expect(screen.getByText(/SYNCING.../i)).toBeInTheDocument()
    expect(screen.getByText(/PENDING/i)).toBeInTheDocument()
  })

  it('displays phase details when provided', () => {
    const completedPhases: ImportPhaseInfo[] = [
      {
        id: 'phase1_technical',
        label: 'PHASE 1: CORE TECHNICAL SPECIFICATIONS',
        description: 'Model, Variant, Technology, Tonnage, Battle Value (BV)',
        status: 'completed',
        details: 'MODEL: Marauder | VARIANT: MAD-9M2 | TONNAGE: 75T | BV: 2042',
      },
      {
        id: 'phase2_alpha_strike',
        label: 'PHASE 2: ALPHA STRIKE COMBAT DATA',
        description: 'Point Value (PV), Unit Type, Alpha Strike Size',
        status: 'completed',
        details: 'TYPE: BattleMech | SIZE: 3 | PV: 48',
      },
    ]

    render(
      <ImportNotification
        isOpen={true}
        status="completed"
        phases={completedPhases}
        importedUnitSummary="Marauder MAD-9M2"
        onClose={vi.fn()}
      />,
    )

    expect(screen.getByText(/IMPORT COMPLETE/i)).toBeInTheDocument()
    expect(screen.getByText(/MODEL: Marauder/i)).toBeInTheDocument()
    expect(screen.getByText(/TYPE: BattleMech/i)).toBeInTheDocument()
    expect(screen.getByText(/Marauder MAD-9M2/i)).toBeInTheDocument()
    expect(screen.getAllByText(/COMPLETED/i)).toHaveLength(2)
  })

  it('calls onClose when clicking the dismiss button on completed status', () => {
    const onClose = vi.fn()
    render(
      <ImportNotification
        isOpen={true}
        status="completed"
        phases={samplePhases}
        onClose={onClose}
      />,
    )

    const dismissBtn = screen.getByTestId('dismiss-import-notification')
    fireEvent.click(dismissBtn)
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('renders error banner and allows closing when status is failed', () => {
    const onClose = vi.fn()
    const failedPhases: ImportPhaseInfo[] = [
      {
        id: 'phase1_technical',
        label: 'PHASE 1: CORE TECHNICAL SPECIFICATIONS',
        description: 'Model, Variant, Technology, Tonnage, Battle Value (BV)',
        status: 'failed',
      },
      {
        id: 'phase2_alpha_strike',
        label: 'PHASE 2: ALPHA STRIKE COMBAT DATA',
        description: 'Point Value (PV), Unit Type, Alpha Strike Size',
        status: 'pending',
      },
    ]

    render(
      <ImportNotification
        isOpen={true}
        status="failed"
        phases={failedPhases}
        error="LINK FORMAT NOT RECOGNIZED OR SITE UNREACHABLE."
        onClose={onClose}
      />,
    )

    expect(screen.getByText(/IMPORT FAILED/i)).toBeInTheDocument()
    expect(screen.getByTestId('import-error-banner')).toHaveTextContent(
      'LINK FORMAT NOT RECOGNIZED OR SITE UNREACHABLE.',
    )
    const closeBtn = screen.getByTestId('close-import-notification')
    fireEvent.click(closeBtn)
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('calls onClose when clicking header close button', () => {
    const onClose = vi.fn()
    render(
      <ImportNotification
        isOpen={true}
        status="in_progress"
        phases={samplePhases}
        onClose={onClose}
      />,
    )

    const headerCloseBtn = screen.getByRole('button', { name: /close notification/i })
    fireEvent.click(headerCloseBtn)
    expect(onClose).toHaveBeenCalledTimes(1)
  })
})
