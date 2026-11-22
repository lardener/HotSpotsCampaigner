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
import React from 'react'

export type ImportPhaseId = 'phase1_technical' | 'phase2_alpha_strike'

export type PhaseStatus = 'pending' | 'in_progress' | 'completed' | 'failed'

export interface ImportPhaseInfo {
  id: ImportPhaseId
  label: string
  description: string
  status: PhaseStatus
  details?: string
}

export interface ImportNotificationProps {
  isOpen: boolean
  status: 'in_progress' | 'completed' | 'failed'
  phases: ImportPhaseInfo[]
  url?: string
  error?: string
  importedUnitSummary?: string
  onClose: () => void
}

export const ImportNotification: React.FC<ImportNotificationProps> = ({
  isOpen,
  status,
  phases,
  url,
  error,
  importedUnitSummary,
  onClose,
}) => {
  if (!isOpen) return null

  const getBorderColor = () => {
    switch (status) {
      case 'failed':
        return 'var(--terminal-alert)'
      case 'completed':
        return 'var(--terminal-green)'
      case 'in_progress':
      default:
        return 'var(--terminal-amber)'
    }
  }

  const getPhaseBorderColor = (pStatus: PhaseStatus) => {
    switch (pStatus) {
      case 'completed':
        return 'var(--terminal-green)'
      case 'failed':
        return 'var(--terminal-alert)'
      case 'in_progress':
        return 'var(--terminal-amber)'
      case 'pending':
      default:
        return 'var(--terminal-border)'
    }
  }

  const getPhaseBgColor = (pStatus: PhaseStatus) => {
    switch (pStatus) {
      case 'completed':
        return 'rgba(51, 255, 51, 0.06)'
      case 'failed':
        return 'rgba(255, 51, 51, 0.08)'
      case 'in_progress':
        return 'rgba(255, 176, 0, 0.08)'
      case 'pending':
      default:
        return 'rgba(0, 0, 0, 0.3)'
    }
  }

  return (
    <div
      role="status"
      aria-live="polite"
      className="terminal-overlay-backdrop theme-amber"
      style={{
        position: 'fixed',
        top: 0,
        left: 0,
        width: '100vw',
        height: '100vh',
        zIndex: 10004,
        display: 'grid',
        placeItems: 'center',
        backgroundColor: 'rgba(0, 0, 0, 0.75)',
      }}
    >
      <div
        data-testid="import-notification"
        className="terminal-overlay-panel"
        style={{
          width: '90%',
          maxWidth: '540px',
          backgroundColor: 'rgba(5, 7, 5, 0.98)',
          border: `1px solid ${getBorderColor()}`,
          boxShadow:
            status === 'completed'
              ? '0 0 25px rgba(51, 255, 51, 0.3)'
              : status === 'failed'
                ? '0 0 25px rgba(255, 51, 51, 0.3)'
                : '0 0 25px rgba(255, 176, 0, 0.35)',
        }}
      >
        <div className="overlay-header">
          <div className="flex-between w-100">
            <span style={{ fontWeight: 'bold', letterSpacing: '1px' }}>
              {status === 'in_progress' && (
                <>
                  <span className="blink-fast" style={{ marginRight: '8px' }}>
                    ▶
                  </span>
                  IMPORT IN PROGRESS
                </>
              )}
              {status === 'completed' && (
                <>
                  <span className="theme-green" style={{ marginRight: '8px' }}>
                    ✓
                  </span>
                  IMPORT COMPLETE
                </>
              )}
              {status === 'failed' && (
                <>
                  <span className="theme-red" style={{ marginRight: '8px' }}>
                    ✕
                  </span>
                  IMPORT FAILED
                </>
              )}
            </span>
            <button
              type="button"
              className="mode-btn"
              onClick={onClose}
              style={{ fontSize: '0.65rem', padding: '1px 6px', height: '18px' }}
              aria-label="Close notification"
            >
              ✕
            </button>
          </div>
        </div>

        <div
          style={{
            margin: '0 10px 10px 10px',
            padding: '12px 15px',
            backgroundColor: 'rgba(0, 0, 0, 0.5)',
            border: '1px solid var(--terminal-border)',
          }}
        >
          {url && (
            <div
              className="status-bar theme-amber mb-10 w-100"
              style={{
                fontSize: '0.7rem',
                overflow: 'hidden',
                textOverflow: 'ellipsis',
                whiteSpace: 'nowrap',
                display: 'block',
                padding: '4px 8px',
              }}
              title={url}
            >
              <span className="restricted-text" style={{ opacity: 0.8 }}>
                SOURCE UPLINK ::{' '}
              </span>
              <span>{url}</span>
            </div>
          )}

          <div className="flex flex-col flex-gap-10 mb-10">
            {phases.map((phase) => (
              <div
                key={phase.id}
                data-testid={`import-phase-${phase.id}`}
                style={{
                  padding: '8px 12px',
                  border: `1px solid ${getPhaseBorderColor(phase.status)}`,
                  backgroundColor: getPhaseBgColor(phase.status),
                  transition: 'border-color 0.2s, background-color 0.2s',
                }}
              >
                <div className="flex-between w-100">
                  <span
                    style={{
                      fontSize: '0.78rem',
                      fontWeight: 'bold',
                      color:
                        phase.status === 'completed'
                          ? 'var(--terminal-green)'
                          : phase.status === 'failed'
                            ? 'var(--terminal-alert)'
                            : phase.status === 'in_progress'
                              ? 'var(--terminal-amber)'
                              : 'var(--text-main)',
                      opacity: phase.status === 'pending' ? 0.6 : 1,
                    }}
                  >
                    {phase.label}
                  </span>
                  <span
                    data-testid={`status-${phase.id}`}
                    style={{
                      fontSize: '0.7rem',
                      fontWeight: 'bold',
                    }}
                  >
                    {phase.status === 'completed' && (
                      <span className="theme-green">✓ COMPLETED</span>
                    )}
                    {phase.status === 'in_progress' && (
                      <span className="theme-amber blink-fast">▶ SYNCING...</span>
                    )}
                    {phase.status === 'pending' && (
                      <span style={{ opacity: 0.5 }}>○ PENDING</span>
                    )}
                    {phase.status === 'failed' && (
                      <span className="theme-red">✕ FAILED</span>
                    )}
                  </span>
                </div>

                <div
                  className="restricted-text xs-text mt-5"
                  style={{ opacity: phase.status === 'pending' ? 0.4 : 0.7 }}
                >
                  {phase.description}
                </div>

                {phase.details && (
                  <div
                    data-testid={`details-${phase.id}`}
                    className="sm-text mt-5"
                    style={{
                      color: 'var(--text-main)',
                      backgroundColor: 'rgba(0, 0, 0, 0.4)',
                      padding: '3px 6px',
                      borderLeft: '2px solid var(--terminal-green)',
                      wordBreak: 'break-all',
                    }}
                  >
                    {phase.details}
                  </div>
                )}
              </div>
            ))}
          </div>

          {error && (
            <div
              data-testid="import-error-banner"
              className="p-10 mb-10"
              style={{
                border: '1px solid var(--terminal-alert)',
                backgroundColor: 'rgba(255, 51, 51, 0.1)',
                color: 'var(--terminal-alert)',
                fontSize: '0.75rem',
              }}
            >
              <span className="blink-fast" style={{ marginRight: '6px', fontWeight: 'bold' }}>
                !
              </span>
              {error}
            </div>
          )}

          {status === 'completed' && (
            <div
              data-testid="import-success-banner"
              className="p-10 mb-10"
              style={{
                border: '1px solid var(--terminal-green)',
                backgroundColor: 'rgba(51, 255, 51, 0.08)',
                color: 'var(--terminal-green)',
                fontSize: '0.75rem',
              }}
            >
              ✓ ASSET SPECIFICATIONS SYNCHRONIZED
              {importedUnitSummary && (
                <div style={{ marginTop: '4px', fontWeight: 'bold' }}>
                  {importedUnitSummary}
                </div>
              )}
            </div>
          )}

          <div className="overlay-footer" style={{ marginTop: '10px' }}>
            {status === 'in_progress' && (
              <div
                className="restricted-text xs-text pulse w-100 text-center"
                style={{ color: 'var(--terminal-amber)', padding: '5px 0' }}
              >
                [ SYNCHRONIZING WITH BATTLE VALUE DATABASE... ]
              </div>
            )}
            {status === 'completed' && (
              <button
                type="button"
                data-testid="dismiss-import-notification"
                className="mode-btn theme-green"
                onClick={onClose}
                style={{ padding: '3px 12px', fontSize: '0.75rem' }}
              >
                ✓ DISMISS
              </button>
            )}
            {status === 'failed' && (
              <button
                type="button"
                data-testid="close-import-notification"
                className="mode-btn theme-red"
                onClick={onClose}
                style={{ padding: '3px 12px', fontSize: '0.75rem' }}
              >
                ✕ CLOSE
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  )
}

