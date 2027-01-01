import { useEffect, useRef, useState } from 'react'
import { api, ApiError, type Company, type ReportFilters, type ReportKind } from './api'

export default function ReportExportButton({ company, kind, filters, onExpired }: {
  company: Company; kind: ReportKind | 'statement'; filters: Partial<ReportFilters>; onExpired: () => void
}) {
  const [error, setError] = useState(''), [busy, setBusy] = useState(false)
  const active = useRef<AbortController | null>(null)
  useEffect(() => () => { active.current?.abort(); active.current = null }, [])
  async function download() {
    if (active.current) return
    if (!window.confirm(`Export ${company.displayName} financial data? Keep the downloaded file private.`)) return
    const controller = new AbortController(); active.current = controller
    setBusy(true); setError('')
    try {
      const blob = await api.exportReportCsv(company.id, kind, filters, controller.signal)
      if (controller.signal.aborted || active.current !== controller) return
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url; link.download = 'cpdts-report.csv'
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
  return <div><button type="button" className="secondary" disabled={busy} onClick={download}>{busy ? 'Preparing CSV…' : 'Export CSV'}</button>
    <p>Exports all matching rows (maximum 2,000), not just this page. CSV opens in spreadsheet applications.</p>
    {error && <p role="alert">{error}</p>}</div>
}
