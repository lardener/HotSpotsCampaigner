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
import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import { ApolloClient, InMemoryCache } from '@apollo/client'
import { ApolloProvider } from '@apollo/client/react'
import { MockLink } from '@apollo/client/testing'
import { CombatUnitEditor } from '../components/CombatUnitEditor'
import {
  GetCampaignMetadataDocument,
  ImportAssetsDocument,
} from '../types/operations'

const metadataMock = {
  request: {
    query: GetCampaignMetadataDocument,
  },
  result: {
    data: {
      publicCampaignMetadata: {
        __typename: 'PublicCampaignMetadata',
        missions: { __typename: 'Missions', primary: [], opponent: [] },
        trackTypes: [],
        factions: [],
        employerTypes: [],
        unitStatuses: ['OPERATIONAL', 'MAINTENANCE'],
        unitTypes: ['BM', 'CV', 'BA'],
        techBases: ['Inner Sphere', 'Clan', 'Mixed'],
        resolvedSteps: [],
      },
    },
  },
}

describe('CombatUnitEditor - Unit Procurement & Import Notification', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('renders Unit Procurement title when mode is create', async () => {
    const client = new ApolloClient({
      link: new MockLink([metadataMock]),
      cache: new InMemoryCache(),
    })

    render(
      <ApolloProvider client={client}>
        <CombatUnitEditor
          mode="create"
          commandId="cmd-1"
          detachmentId="det-1"
          unitTypes={['BM', 'CV']}
          unitStatuses={['OPERATIONAL']}
          techBases={['Inner Sphere']}
          onSave={vi.fn()}
          onCancel={vi.fn()}
        />
      </ApolloProvider>,
    )

    expect(screen.getByText(/UNIT PROCUREMENT/i)).toBeInTheDocument()
    expect(screen.getByText(/IMPORT DATA SOURCE/i)).toBeInTheDocument()
    expect(screen.getByPlaceholderText(/PASTE UNIT LINK/i)).toBeInTheDocument()
  })

  it('shows validation error when attempting import with empty link', async () => {
    const client = new ApolloClient({
      link: new MockLink([metadataMock]),
      cache: new InMemoryCache(),
    })

    render(
      <ApolloProvider client={client}>
        <CombatUnitEditor
          mode="create"
          commandId="cmd-1"
          detachmentId="det-1"
          unitTypes={['BM', 'CV']}
          unitStatuses={['OPERATIONAL']}
          techBases={['Inner Sphere']}
          onSave={vi.fn()}
          onCancel={vi.fn()}
        />
      </ApolloProvider>,
    )

    const importInput = screen.getByPlaceholderText(/PASTE UNIT LINK/i) as HTMLInputElement
    const importBtn = screen.getByRole('button', { name: /import/i })

    // Button is disabled when input is empty
    expect(importBtn).toBeDisabled()

    // Type whitespace only
    fireEvent.change(importInput, { target: { value: '   ' } })
    expect(importBtn).toBeDisabled()
  })

  it('pops up notification on import and updates state as Phase 1 and Phase 2 complete', async () => {
    const importMock = {
      request: {
        query: ImportAssetsDocument,
        variables: {
          commandId: 'cmd-1',
          detachmentId: 'det-1',
          link: 'https://masterunitlist.info/Unit/Details/999',
        },
      },
      result: {
        data: {
          importCombatUnitsFromLink: [
            {
              __typename: 'CombatUnit',
              id: 'unit-999',
              model: 'Marauder',
              variant: 'MAD-9M2',
              type: 'BM',
              techBase: 'Inner Sphere',
              tonnage: 75,
              asSize: 3,
              bv: 2042,
              pv: 48,
              status: 'OPERATIONAL',
              detachmentId: 'det-1',
            },
          ],
        },
      },
    }

    const client = new ApolloClient({
      link: new MockLink([metadataMock, importMock]),
      cache: new InMemoryCache(),
    })

    render(
      <ApolloProvider client={client}>
        <CombatUnitEditor
          mode="create"
          commandId="cmd-1"
          detachmentId="det-1"
          unitTypes={['BM', 'CV']}
          unitStatuses={['OPERATIONAL']}
          techBases={['Inner Sphere']}
          onSave={vi.fn()}
          onCancel={vi.fn()}
        />
      </ApolloProvider>,
    )

    const importInput = screen.getByPlaceholderText(/PASTE UNIT LINK/i)
    fireEvent.change(importInput, {
      target: { value: 'https://masterunitlist.info/Unit/Details/999' },
    })

    const importBtn = screen.getByRole('button', { name: /import/i })
    expect(importBtn).not.toBeDisabled()

    fireEvent.click(importBtn)

    // Notification pops up with status "IMPORT IN PROGRESS"
    expect(await screen.findByTestId('import-notification')).toBeInTheDocument()
    expect(screen.getByText(/IMPORT IN PROGRESS/i)).toBeInTheDocument()

    // Phase 1 completes: Technical specifications updated in state and notification
    await waitFor(() => {
      expect(screen.getByTestId('status-phase1_technical')).toHaveTextContent(/COMPLETED/i)
    })
    expect(screen.getByTestId('details-phase1_technical')).toHaveTextContent(/Marauder/i)
    expect(screen.getByTestId('details-phase1_technical')).toHaveTextContent(/MAD-9M2/i)
    expect(screen.getByTestId('details-phase1_technical')).toHaveTextContent(/75T/i)

    // Form inputs updated with Phase 1 fields
    const modelInput = screen.getByPlaceholderText(/UNIT MODEL DESIGNATION/i) as HTMLInputElement
    const variantInput = screen.getByPlaceholderText(/VARIANT/i) as HTMLInputElement
    const tonnageInput = document.getElementById('mech-tonnage') as HTMLInputElement
    const bvInput = document.getElementById('mech-bv') as HTMLInputElement

    expect(modelInput.value).toBe('Marauder')
    expect(variantInput.value).toBe('MAD-9M2')
    expect(tonnageInput.value).toBe('75')
    expect(bvInput.value).toBe('2042')

    // Phase 2 completes: Alpha strike combat profile updated in state and notification
    await waitFor(
      () => {
        expect(screen.getByTestId('status-phase2_alpha_strike')).toHaveTextContent(/COMPLETED/i)
      },
      { timeout: 3000 },
    )
    expect(screen.getByTestId('details-phase2_alpha_strike')).toHaveTextContent(/PV: 48/i)

    // Form inputs updated with Phase 2 fields
    const pvInput = document.getElementById('mech-pv') as HTMLInputElement
    const sizeInput = document.getElementById('mech-assize') as HTMLInputElement
    expect(pvInput.value).toBe('48')
    expect(sizeInput.value).toBe('3')

    // Full import completed status banner shown
    await waitFor(() => {
      expect(screen.getByText(/IMPORT COMPLETE/i)).toBeInTheDocument()
    })
    expect(screen.getByTestId('import-success-banner')).toBeInTheDocument()

    // Dismiss notification closes the popup
    const dismissBtn = screen.getByTestId('dismiss-import-notification')
    fireEvent.click(dismissBtn)

    expect(screen.queryByTestId('import-notification')).not.toBeInTheDocument()

    // Form retains imported state
    expect(modelInput.value).toBe('Marauder')
    expect(variantInput.value).toBe('MAD-9M2')
    expect(pvInput.value).toBe('48')
  })

  it('handles scraping failure by updating notification to failed state', async () => {
    const failedImportMock = {
      request: {
        query: ImportAssetsDocument,
        variables: {
          commandId: 'cmd-1',
          detachmentId: 'det-1',
          link: 'https://unknown-site.com/invalid-unit',
        },
      },
      error: new Error('Network error: host unreachable'),
    }

    const client = new ApolloClient({
      link: new MockLink([metadataMock, failedImportMock]),
      cache: new InMemoryCache(),
    })

    render(
      <ApolloProvider client={client}>
        <CombatUnitEditor
          mode="create"
          commandId="cmd-1"
          detachmentId="det-1"
          unitTypes={['BM', 'CV']}
          unitStatuses={['OPERATIONAL']}
          techBases={['Inner Sphere']}
          onSave={vi.fn()}
          onCancel={vi.fn()}
        />
      </ApolloProvider>,
    )

    const importInput = screen.getByPlaceholderText(/PASTE UNIT LINK/i)
    fireEvent.change(importInput, {
      target: { value: 'https://unknown-site.com/invalid-unit' },
    })

    const importBtn = screen.getByRole('button', { name: /import/i })
    fireEvent.click(importBtn)

    // Notification pops up
    expect(await screen.findByTestId('import-notification')).toBeInTheDocument()

    // State updates to failed
    await waitFor(() => {
      expect(screen.getByText(/IMPORT FAILED/i)).toBeInTheDocument()
    })
    expect(screen.getByTestId('import-error-banner')).toBeInTheDocument()

    // Close button dismisses failed notification
    const closeBtn = screen.getByTestId('close-import-notification')
    fireEvent.click(closeBtn)

    expect(screen.queryByTestId('import-notification')).not.toBeInTheDocument()
  })
})
