import { useCallback, useEffect, useState } from 'react'
import { authHeaders } from '../../utils/adminAuth'
import styles from './Admin.module.css'

// ── Types ────────────────────────────────────────────────────────────────────

type Status = 'NEW' | 'REVIEWED' | 'ACTION_REQUIRED' | 'IN_PROGRESS' | 'RESOLVED'

type IncidentSummary = {
  id: number
  fingerprint: string
  status: Status
  errorKind: string
  severity: string
  summary: string
  errorName: string
  errorMessage: string
  occurrenceCount: number
  firstSeen: string
  lastSeen: string
  url: string
  browserName: string
  os: string
  deviceType: string
  appVersion: string
  gitCommit: string
  isLikelyBot: boolean
}

type StatusHistoryEntry = {
  id: number
  oldStatus: string | null
  newStatus: string
  changedBy: string | null
  changedAt: string
  note: string | null
}

type IncidentDetail = IncidentSummary & {
  possibleCause: string
  action: string
  sourceFile: string
  stackTrace: string | null
  appEnv: string
  browserVersion: string
  language: string
  timezone: string
  botConfidence: string
  sessionId: string
  authState: string
  breadcrumbsJson: string | null
  notes: string | null
  createdAt: string
  updatedAt: string
  history: StatusHistoryEntry[]
}

type Counts = { NEW: number; REVIEWED: number; ACTION_REQUIRED: number; IN_PROGRESS: number; RESOLVED: number; total: number }

// ── Helpers ──────────────────────────────────────────────────────────────────

function fmtTime(iso: string): string {
  return new Date(iso).toLocaleString('sv-SE', { timeZone: 'Europe/Berlin' }).replace('T', ' ')
}

function fmtRelative(iso: string): string {
  const diffMs = Date.now() - new Date(iso).getTime()
  const s = Math.floor(diffMs / 1000)
  if (s < 60) return `${s}s ago`
  const m = Math.floor(s / 60)
  if (m < 60) return `${m}m ago`
  const h = Math.floor(m / 60)
  if (h < 24) return `${h}h ago`
  return `${Math.floor(h / 24)}d ago`
}

const SEVERITY_COLORS: Record<string, string> = {
  Critical: '#ff3b3b',
  High: '#ff8c00',
  Medium: '#f0c040',
  Low: '#4caf80',
}

const STATUS_LABELS: Record<Status, string> = {
  NEW: 'New',
  REVIEWED: 'Reviewed',
  ACTION_REQUIRED: 'Action Required',
  IN_PROGRESS: 'In Progress',
  RESOLVED: 'Resolved',
}

const STATUS_COLORS: Record<Status, string> = {
  NEW: '#4dabf7',
  REVIEWED: '#868e96',
  ACTION_REQUIRED: '#ff8c00',
  IN_PROGRESS: '#a855f7',
  RESOLVED: '#4caf80',
}

function SeverityBadge({ severity }: { severity: string }) {
  const color = SEVERITY_COLORS[severity] ?? '#888'
  return (
    <span style={{
      display: 'inline-block',
      padding: '1px 7px',
      borderRadius: 3,
      fontSize: '0.68rem',
      fontWeight: 700,
      letterSpacing: '0.06em',
      textTransform: 'uppercase',
      color,
      border: `1px solid ${color}44`,
      background: `${color}18`,
    }}>
      {severity || '—'}
    </span>
  )
}

function StatusBadge({ status }: { status: Status }) {
  const color = STATUS_COLORS[status] ?? '#888'
  return (
    <span style={{
      display: 'inline-block',
      padding: '1px 7px',
      borderRadius: 3,
      fontSize: '0.68rem',
      fontWeight: 700,
      letterSpacing: '0.06em',
      textTransform: 'uppercase',
      color,
      border: `1px solid ${color}44`,
      background: `${color}18`,
    }}>
      {STATUS_LABELS[status] ?? status}
    </span>
  )
}

// ── Detail Panel ─────────────────────────────────────────────────────────────

function DetailPanel({
  incidentId,
  onClose,
  onStatusChanged,
}: {
  incidentId: number
  onClose: () => void
  onStatusChanged: () => void
}) {
  const [detail, setDetail] = useState<IncidentDetail | null>(null)
  const [loading, setLoading] = useState(true)
  const [notes, setNotes] = useState('')
  const [notesSaved, setNotesSaved] = useState(false)
  const [notesSaving, setNotesSaving] = useState(false)
  const [statusNote, setStatusNote] = useState('')
  const [changingStatus, setChangingStatus] = useState<Status | null>(null)
  const [deleting, setDeleting] = useState(false)

  const load = useCallback(() => {
    setLoading(true)
    fetch(`/api/admin/incidents/${incidentId}`, { headers: authHeaders() })
      .then(r => r.ok ? r.json() : null)
      .then(d => {
        if (d) {
          setDetail(d)
          setNotes(d.notes ?? '')
        }
      })
      .finally(() => setLoading(false))
  }, [incidentId])

  useEffect(() => { load() }, [load])

  const changeStatus = (newStatus: Status) => {
    if (!detail) return
    setChangingStatus(newStatus)
    fetch(`/api/admin/incidents/${incidentId}/status`, {
      method: 'PATCH',
      headers: authHeaders(),
      body: JSON.stringify({ status: newStatus, note: statusNote.trim() || undefined }),
    }).then(r => {
      if (r.ok) { setStatusNote(''); load(); onStatusChanged() }
    }).finally(() => setChangingStatus(null))
  }

  const saveNotes = () => {
    setNotesSaving(true)
    fetch(`/api/admin/incidents/${incidentId}/notes`, {
      method: 'PATCH',
      headers: authHeaders(),
      body: JSON.stringify({ notes }),
    }).then(r => {
      if (r.ok) { setNotesSaved(true); setTimeout(() => setNotesSaved(false), 2000) }
    }).finally(() => setNotesSaving(false))
  }

  const deleteIncident = () => {
    if (!window.confirm('Delete this incident? This cannot be undone.')) return
    setDeleting(true)
    fetch(`/api/admin/incidents/${incidentId}`, { method: 'DELETE', headers: authHeaders() })
      .then(r => { if (r.ok) { onStatusChanged(); onClose() } })
      .finally(() => setDeleting(false))
  }

  if (loading) return (
    <aside style={panelStyle}>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '16px 20px', borderBottom: '1px solid #1e1e1e' }}>
        <span style={{ color: 'var(--color-text-muted)', fontSize: '0.8rem' }}>Loading…</span>
        <button onClick={onClose} style={closeBtnStyle}>✕</button>
      </div>
    </aside>
  )

  if (!detail) return (
    <aside style={panelStyle}>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '16px 20px', borderBottom: '1px solid #1e1e1e' }}>
        <span style={{ color: 'var(--color-text-muted)' }}>Not found.</span>
        <button onClick={onClose} style={closeBtnStyle}>✕</button>
      </div>
    </aside>
  )

  const nextStatuses: Status[] = (['NEW', 'REVIEWED', 'ACTION_REQUIRED', 'IN_PROGRESS', 'RESOLVED'] as Status[])
    .filter(s => s !== detail.status)

  let breadcrumbs: any[] = []
  if (detail.breadcrumbsJson) {
    try { breadcrumbs = JSON.parse(detail.breadcrumbsJson) } catch {}
  }

  return (
    <aside style={panelStyle}>
      {/* Header */}
      <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', padding: '16px 20px', borderBottom: '1px solid #1e1e1e', gap: 12 }}>
        <div style={{ flex: 1, minWidth: 0 }}>
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginBottom: 6 }}>
            <SeverityBadge severity={detail.severity} />
            <StatusBadge status={detail.status} />
            {detail.isLikelyBot && <span style={{ fontSize: '0.68rem', color: '#888', border: '1px solid #333', padding: '1px 6px', borderRadius: 3 }}>🤖 Bot</span>}
          </div>
          <div style={{ fontSize: '0.78rem', color: 'var(--color-text-muted)', fontFamily: 'monospace' }}>{detail.errorKind || detail.errorName}</div>
        </div>
        <button onClick={onClose} style={closeBtnStyle}>✕</button>
      </div>

      <div style={{ overflowY: 'auto', flex: 1, padding: '0 20px 24px' }}>

        {/* Summary */}
        {detail.summary && (
          <section style={sectionStyle}>
            <p style={{ margin: 0, fontSize: '0.82rem', lineHeight: 1.5 }}>{detail.summary}</p>
          </section>
        )}

        {/* Error identity */}
        <section style={sectionStyle}>
          <h3 style={sectionTitle}>Error</h3>
          <Row label="Name"><code style={codeStyle}>{detail.errorName || '—'}</code></Row>
          <Row label="Message"><span style={{ wordBreak: 'break-all', fontSize: '0.78rem' }}>{detail.errorMessage}</span></Row>
          {detail.sourceFile && <Row label="Source"><code style={{ ...codeStyle, wordBreak: 'break-all' }}>{detail.sourceFile}</code></Row>}
        </section>

        {/* Occurrences */}
        <section style={sectionStyle}>
          <h3 style={sectionTitle}>Occurrences</h3>
          <Row label="Count"><strong>{detail.occurrenceCount}</strong></Row>
          <Row label="First seen">{fmtTime(detail.firstSeen)}</Row>
          <Row label="Last seen">{fmtTime(detail.lastSeen)}</Row>
        </section>

        {/* Cause + action */}
        {(detail.possibleCause || detail.action) && (
          <section style={sectionStyle}>
            <h3 style={sectionTitle}>Diagnosis</h3>
            {detail.possibleCause && <Row label="Cause"><span style={{ fontSize: '0.78rem', lineHeight: 1.5 }}>{detail.possibleCause}</span></Row>}
            {detail.action && <Row label="Action"><span style={{ fontSize: '0.78rem' }}>{detail.action}</span></Row>}
          </section>
        )}

        {/* Environment */}
        <section style={sectionStyle}>
          <h3 style={sectionTitle}>Environment</h3>
          <Row label="URL"><span style={{ wordBreak: 'break-all', fontSize: '0.75rem' }}>{detail.url || '—'}</span></Row>
          <Row label="Browser">{[detail.browserName, detail.browserVersion].filter(Boolean).join(' ') || '—'}</Row>
          <Row label="OS">{detail.os || '—'}</Row>
          <Row label="Device">{detail.deviceType || '—'}</Row>
          <Row label="Language">{[detail.language, detail.timezone].filter(Boolean).join(' / ') || '—'}</Row>
          {detail.appVersion && detail.appVersion !== 'unknown' && <Row label="Version"><code style={codeStyle}>{detail.appVersion}</code></Row>}
          {detail.gitCommit && detail.gitCommit !== 'unknown' && <Row label="Commit"><code style={codeStyle}>{detail.gitCommit.slice(0, 12)}</code></Row>}
          {detail.appEnv && <Row label="Env">{detail.appEnv}</Row>}
          {detail.authState && <Row label="Auth">{detail.authState}</Row>}
          {detail.sessionId && <Row label="Session"><code style={{ ...codeStyle, wordBreak: 'break-all' }}>{detail.sessionId}</code></Row>}
        </section>

        {/* Stack trace */}
        {detail.stackTrace && (
          <section style={sectionStyle}>
            <h3 style={sectionTitle}>Stack Trace</h3>
            <pre style={preStyle}>{detail.stackTrace}</pre>
          </section>
        )}

        {/* Breadcrumbs */}
        {breadcrumbs.length > 0 && (
          <section style={sectionStyle}>
            <h3 style={sectionTitle}>Breadcrumbs ({breadcrumbs.length})</h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
              {breadcrumbs.slice(-20).map((c: any, i: number) => {
                const kind = c.kind ?? '?'
                const msg = c.message ?? ''
                const icon = kind === 'click' ? '🖱' : kind === 'fetch' ? '🌐' : kind === 'fetch_error' ? '💥' : kind === 'route' || kind === 'navigation' ? '🔀' : '•'
                return (
                  <div key={i} style={{ display: 'flex', gap: 6, fontSize: '0.72rem', lineHeight: 1.4, color: 'var(--color-text-muted)' }}>
                    <span>{icon}</span>
                    <span style={{ flex: 1, wordBreak: 'break-all' }}>{msg.slice(0, 120) || kind}</span>
                  </div>
                )
              })}
            </div>
          </section>
        )}

        {/* Status change */}
        <section style={sectionStyle}>
          <h3 style={sectionTitle}>Change Status</h3>
          <input
            placeholder="Optional note…"
            value={statusNote}
            onChange={e => setStatusNote(e.target.value)}
            style={{ ...inputStyle, marginBottom: 8 }}
          />
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
            {nextStatuses.map(s => (
              <button
                key={s}
                onClick={() => changeStatus(s)}
                disabled={changingStatus !== null}
                style={{
                  ...actionBtnStyle,
                  borderColor: STATUS_COLORS[s] + '55',
                  color: STATUS_COLORS[s],
                }}
              >
                {changingStatus === s ? '…' : STATUS_LABELS[s]}
              </button>
            ))}
          </div>
        </section>

        {/* Status history */}
        {detail.history.length > 0 && (
          <section style={sectionStyle}>
            <h3 style={sectionTitle}>Status History</h3>
            {detail.history.map(h => (
              <div key={h.id} style={{ fontSize: '0.72rem', marginBottom: 6, color: 'var(--color-text-muted)' }}>
                <span style={{ color: STATUS_COLORS[h.newStatus as Status] ?? '#aaa', fontWeight: 600 }}>{h.newStatus}</span>
                {h.oldStatus && <span> ← {h.oldStatus}</span>}
                {h.changedBy && <span style={{ marginLeft: 6, opacity: 0.5 }}>by {h.changedBy}</span>}
                <span style={{ marginLeft: 8, opacity: 0.6 }}>{fmtTime(h.changedAt)}</span>
                {h.note && <div style={{ marginTop: 2, fontStyle: 'italic' }}>{h.note}</div>}
              </div>
            ))}
          </section>
        )}

        {/* Admin notes */}
        <section style={sectionStyle}>
          <h3 style={sectionTitle}>Notes</h3>
          <textarea
            value={notes}
            onChange={e => { setNotes(e.target.value); setNotesSaved(false) }}
            rows={4}
            placeholder="Investigation notes…"
            style={{ ...inputStyle, resize: 'vertical', fontFamily: 'monospace', fontSize: '0.78rem' }}
          />
          <button onClick={saveNotes} disabled={notesSaving} style={{ ...actionBtnStyle, marginTop: 6 }}>
            {notesSaved ? '✓ Saved' : notesSaving ? 'Saving…' : 'Save Notes'}
          </button>
        </section>

        {/* Delete */}
        <section style={{ ...sectionStyle, borderTop: '1px solid #2a0000', paddingTop: 16 }}>
          <button
            onClick={deleteIncident}
            disabled={deleting}
            style={{ ...actionBtnStyle, color: '#ff4444', borderColor: '#ff444433' }}
          >
            {deleting ? 'Deleting…' : 'Delete Incident'}
          </button>
        </section>
      </div>
    </aside>
  )
}

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div style={{ display: 'flex', gap: 8, marginBottom: 5, alignItems: 'flex-start' }}>
      <span style={{ flex: '0 0 80px', fontSize: '0.68rem', color: 'var(--color-text-muted)', textTransform: 'uppercase', letterSpacing: '0.05em', paddingTop: 1 }}>{label}</span>
      <span style={{ flex: 1, fontSize: '0.78rem', lineHeight: 1.4 }}>{children}</span>
    </div>
  )
}

// ── Styles ───────────────────────────────────────────────────────────────────

const panelStyle: React.CSSProperties = {
  position: 'fixed',
  top: 0,
  right: 0,
  width: 'min(500px, 100vw)',
  height: '100vh',
  background: '#0a0a0a',
  borderLeft: '1px solid #1e1e1e',
  display: 'flex',
  flexDirection: 'column',
  zIndex: 100,
  boxShadow: '-8px 0 32px rgba(0,0,0,0.6)',
}

const closeBtnStyle: React.CSSProperties = {
  background: 'none',
  border: 'none',
  color: 'var(--color-text-muted)',
  cursor: 'pointer',
  fontSize: '1rem',
  lineHeight: 1,
  padding: 4,
  flexShrink: 0,
}

const sectionStyle: React.CSSProperties = {
  marginTop: 20,
}

const sectionTitle: React.CSSProperties = {
  fontSize: '0.65rem',
  fontWeight: 700,
  letterSpacing: '0.1em',
  textTransform: 'uppercase',
  color: 'var(--color-text-muted)',
  margin: '0 0 10px 0',
}

const codeStyle: React.CSSProperties = {
  fontFamily: 'monospace',
  fontSize: '0.75rem',
  color: 'var(--color-accent)',
}

const preStyle: React.CSSProperties = {
  margin: 0,
  whiteSpace: 'pre-wrap',
  wordBreak: 'break-all',
  fontSize: '0.68rem',
  lineHeight: 1.5,
  color: 'var(--color-text-muted)',
  maxHeight: 240,
  overflowY: 'auto',
  background: '#0d0d0d',
  padding: 10,
  borderRadius: 4,
}

const inputStyle: React.CSSProperties = {
  width: '100%',
  boxSizing: 'border-box',
  background: '#111',
  border: '1px solid #2a2a2a',
  borderRadius: 4,
  color: 'var(--color-text)',
  padding: '6px 10px',
  fontSize: '0.78rem',
}

const actionBtnStyle: React.CSSProperties = {
  background: 'transparent',
  border: '1px solid #333',
  borderRadius: 4,
  color: 'var(--color-text-muted)',
  cursor: 'pointer',
  fontSize: '0.72rem',
  letterSpacing: '0.05em',
  padding: '5px 12px',
  textTransform: 'uppercase',
}

// ── Main Page ─────────────────────────────────────────────────────────────────

const TABS: { label: string; value: string | null }[] = [
  { label: 'All', value: null },
  { label: 'New', value: 'NEW' },
  { label: 'Action Required', value: 'ACTION_REQUIRED' },
  { label: 'In Progress', value: 'IN_PROGRESS' },
  { label: 'Reviewed', value: 'REVIEWED' },
  { label: 'Resolved', value: 'RESOLVED' },
]

export default function AdminIncidents() {
  const [items, setItems] = useState<IncidentSummary[]>([])
  const [counts, setCounts] = useState<Counts | null>(null)
  const [loading, setLoading] = useState(true)
  const [activeStatus, setActiveStatus] = useState<string | null>(null)
  const [selectedId, setSelectedId] = useState<number | null>(null)

  const loadCounts = () => {
    fetch('/api/admin/incidents/counts', { headers: authHeaders() })
      .then(r => r.ok ? r.json() : null)
      .then(d => { if (d) setCounts(d) })
  }

  const loadList = useCallback((status: string | null) => {
    setLoading(true)
    const qs = status ? `?status=${status}&size=200` : '?size=200'
    fetch(`/api/admin/incidents${qs}`, { headers: authHeaders() })
      .then(r => r.ok ? r.json() : null)
      .then(d => { if (d) setItems(d.items ?? []) })
      .finally(() => setLoading(false))
  }, [])

  useEffect(() => { loadCounts(); loadList(activeStatus) }, [activeStatus, loadList])

  const handleStatusChanged = () => { loadCounts(); loadList(activeStatus) }

  const countFor = (value: string | null): number | undefined => {
    if (!counts) return undefined
    if (!value) return counts.total
    return counts[value as keyof Counts] as number
  }

  return (
    <div style={{ position: 'relative' }}>
      <div className={styles.panelHeader}>
        <h1 className={styles.panelTitle}>Error Inbox</h1>
        <span style={{ fontSize: '0.8rem', color: 'var(--color-text-muted)' }}>
          Frontend incidents · persistent across restarts
        </span>
      </div>

      {/* Status tabs */}
      <div style={{ display: 'flex', gap: 4, flexWrap: 'wrap', marginBottom: 20, padding: '0 0 12px', borderBottom: '1px solid #1a1a1a' }}>
        {TABS.map(tab => {
          const count = countFor(tab.value)
          const isActive = activeStatus === tab.value
          return (
            <button
              key={tab.label}
              onClick={() => { setActiveStatus(tab.value); setSelectedId(null) }}
              style={{
                background: isActive ? 'rgba(255,255,255,0.08)' : 'transparent',
                border: `1px solid ${isActive ? '#444' : '#222'}`,
                borderRadius: 4,
                color: isActive ? 'var(--color-text)' : 'var(--color-text-muted)',
                cursor: 'pointer',
                fontSize: '0.72rem',
                letterSpacing: '0.06em',
                padding: '5px 12px',
                textTransform: 'uppercase',
                display: 'flex',
                alignItems: 'center',
                gap: 6,
              }}
            >
              {tab.label}
              {count !== undefined && (
                <span style={{
                  background: isActive ? 'var(--color-accent)' : '#2a2a2a',
                  color: isActive ? '#fff' : 'var(--color-text-muted)',
                  borderRadius: 99,
                  fontSize: '0.62rem',
                  padding: '0 5px',
                  minWidth: 16,
                  textAlign: 'center',
                  lineHeight: '16px',
                }}>
                  {count}
                </span>
              )}
            </button>
          )
        })}
      </div>

      {loading && <div className={styles.loadingRow}><span className={styles.spinner} /></div>}

      {!loading && items.length === 0 && (
        <div className={styles.analyticsEmpty}>
          {activeStatus ? `No ${STATUS_LABELS[activeStatus as Status] ?? activeStatus} incidents.` : 'No incidents recorded yet.'}
        </div>
      )}

      {!loading && items.length > 0 && (
        <div className={styles.tableWrap}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th>Severity</th>
                <th>Kind</th>
                <th>Message</th>
                <th style={{ whiteSpace: 'nowrap' }}>Count</th>
                <th style={{ whiteSpace: 'nowrap' }}>Last seen</th>
                <th>Status</th>
              </tr>
            </thead>
            <tbody>
              {items.map(item => (
                <tr
                  key={item.id}
                  style={{ cursor: 'pointer', background: selectedId === item.id ? 'rgba(255,255,255,0.04)' : undefined }}
                  onClick={() => setSelectedId(item.id === selectedId ? null : item.id)}
                >
                  <td style={{ whiteSpace: 'nowrap' }}>
                    <SeverityBadge severity={item.severity} />
                  </td>
                  <td>
                    <code style={{ fontSize: '0.72rem', color: 'var(--color-text-muted)' }}>
                      {item.errorKind || item.errorName || '—'}
                    </code>
                    {item.isLikelyBot && <span title="Likely bot" style={{ marginLeft: 4, opacity: 0.5 }}>🤖</span>}
                  </td>
                  <td style={{ maxWidth: 320, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                    <span title={item.errorMessage} style={{ fontSize: '0.78rem' }}>{item.errorMessage || item.summary || '—'}</span>
                  </td>
                  <td style={{ fontVariantNumeric: 'tabular-nums', textAlign: 'right', paddingRight: 16 }}>
                    <strong>{item.occurrenceCount}</strong>
                  </td>
                  <td style={{ whiteSpace: 'nowrap', fontSize: '0.75rem', color: 'var(--color-text-muted)' }}>
                    <span title={fmtTime(item.lastSeen)}>{fmtRelative(item.lastSeen)}</span>
                  </td>
                  <td style={{ whiteSpace: 'nowrap' }}>
                    <StatusBadge status={item.status} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {selectedId !== null && (
        <DetailPanel
          incidentId={selectedId}
          onClose={() => setSelectedId(null)}
          onStatusChanged={handleStatusChanged}
        />
      )}
    </div>
  )
}
