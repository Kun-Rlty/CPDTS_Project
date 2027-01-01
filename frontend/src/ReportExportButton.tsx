import { useEffect, useRef, useState } from 'react'
import { api, ApiError, type Company, type ReportFilters, type ReportKind } from './api'

export default function ReportExportButton({ company, kind, filters, onExpired }: {
  company: Company; kind: ReportKind | 'statement'; filters: Partial<ReportFilters>; onExpired: () => void
}) {
  const [error, setError] = useState(''), [busy, setBusy] = useState(false)
  const active = useRef<AbortController | null>(null)
  useEffect(() => () => { active.current?.abort(); active.current = null }, [])
  async function download(format: 'csv' | 'xlsx' | 'pdf') {
    if (active.current) return
    if (!window.confirm(`Export ${company.displayName} financial data? Keep the downloaded file private.`)) return
    const controller = new AbortController(); active.current = controller
    setBusy(true); setError('')
    try {
      const blob = await api.exportReport(company.id, format, kind, filters, controller.signal)
      if (controller.signal.aborted || active.current !== controller) return
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url; link.download = 'cpdts-report.' + format
      document.body.append(link); link.click(); link.remove()
      setTimeout(() => URL.revokeObjectURL(url), 1000)
    } catch (e) {
      if (controller.signal.aborted) return
      if (e instanceof ApiError && e.status === 401) onExpired()
      else setError(e instanceof ApiError ? e.message : 'Unable to export report.')
    } finally {
      if (active.current === controller) { active.current = null; setBusy(false) }
    }
  }
  return <div><div className="actions">{(['csv','xlsx','pdf'] as const).map(format => <button type="button" key={format} className="secondary" disabled={busy} onClick={() => download(format)}>Export {format.toUpperCase()}</button>)}</div>
    {busy && <p role="status">Preparing report…</p>}
    <p>Exports all matching rows, not just this page. CSV/XLSX maximum 2,000 rows; PDF maximum 500.</p>
    {error && <p role="alert">{error}</p>}</div>
}
