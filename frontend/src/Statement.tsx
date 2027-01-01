import ReportExportButton from './ReportExportButton'
import { useEffect, useState } from 'react'
import { api, ApiError, formatMoney, type Company, type CustomerStatement } from './api'

const displayStatus = (s: string) => s.replaceAll('_', ' ')
const dateTime = (s: string) => new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Africa/Dar_es_Salaam', dateStyle: 'medium', timeStyle: 'short',
}).format(new Date(s))

export default function Statement({ company, customerId, onExpired, onBack }: {
  company: Company; customerId: string; onExpired: () => void; onBack: () => void
}) {
  const [invoicePage, setInvoicePage] = useState(0), [paymentPage, setPaymentPage] = useState(0)
  const [data, setData] = useState<CustomerStatement | null>(null)
  const [error, setError] = useState(''), [retry, setRetry] = useState(0)
  useEffect(() => {
    const controller = new AbortController(); let active = true
    setData(null); setError('')
    api.customerStatement(company.id, customerId, invoicePage, paymentPage, controller.signal)
      .then(r => { if (active) setData(r) })
      .catch(e => {
        if (!active) return
        if (e instanceof ApiError && e.status === 401) onExpired()
        else setError(e instanceof ApiError && e.status === 403 ? 'You do not have permission to view this statement.' : 'Unable to load this customer statement.')
      })
    return () => { active = false; controller.abort() }
  }, [company.id, customerId, invoicePage, paymentPage, retry])
  return <>
    <div className="heading"><div><p className="eyebrow">{company.code} / REPORTS</p><h1>Customer statement</h1><p>{company.displayName}</p></div>
      <button className="secondary" onClick={onBack}>Back to reports</button></div>
    {error ? <section className="panel"><p role="alert">{error}</p><button onClick={() => setRetry(n => n + 1)}>Try again</button></section>
      : !data ? <p role="status">Loading statement…</p>
      : <><section className="panel">
        <h2>{data.customer.customerName}</h2><p>{data.customer.customerCode || 'No customer code'} · {data.customer.customerStatus}</p>
        <p>Current balances, observed {dateTime(data.basis.observedAt)} Tanzania. Not a historical as-of statement. Gross debt and unapplied verified credit are separate.</p>
        <dl className="customer-details"><dt>Outstanding debt</dt><dd>{formatMoney(data.customer.outstandingAmount)}</dd>
          <dt>Overdue debt</dt><dd>{formatMoney(data.customer.overdueAmount)}</dd>
          <dt>Verified unallocated credit</dt><dd>{formatMoney(data.customer.unallocatedCredit)}</dd></dl>
        <ReportExportButton company={company} kind="statement" filters={{customerId}} onExpired={onExpired} />
      </section>
      <section className="panel"><h2>Invoice history</h2><p>All states; draft and voided invoices do not carry debt.</p>
        {data.invoices.items.length === 0 ? <p>No invoices found.</p> : <div className="table-wrap"><table><caption>Invoice history</caption><thead><tr><th>Invoice</th><th>Issue date</th><th>Due date</th><th>State</th><th>Total</th><th>Outstanding</th></tr></thead>
          <tbody>{data.invoices.items.map(i => <tr key={i.id}><td>{i.invoiceNumber}</td><td>{i.issueDate}</td><td>{i.dueDate}</td><td>{displayStatus(i.derivedStatus)}</td><td>{formatMoney(i.totalAmount)}</td><td>{formatMoney(i.outstandingAmount)}</td></tr>)}</tbody></table></div>}
        <div className="pagination"><span>{data.invoices.totalElements} invoices</span><div className="actions"><button className="secondary" disabled={invoicePage === 0} onClick={() => setInvoicePage(p => p - 1)}>Previous invoices</button><button className="secondary" disabled={invoicePage + 1 >= Number(data.invoices.totalPages)} onClick={() => setInvoicePage(p => p + 1)}>Next invoices</button></div></div>
      </section>
      <section className="panel"><h2>Payment history</h2><p>All payment states, including rejected and reversed. Only active allocations from verified payments settle debt.</p>
        {data.payments.items.length === 0 ? <p>No payments found.</p> : <div className="table-wrap"><table><caption>Payment history</caption><thead><tr><th>Payment</th><th>Received (Tanzania)</th><th>Method</th><th>State</th><th>Amount</th><th>Allocated</th><th>Available credit</th></tr></thead>
          <tbody>{data.payments.items.map(p => <tr key={p.id}><td>{p.paymentNumber}</td><td>{dateTime(p.receivedAt)}</td><td>{displayStatus(p.method)}</td><td>{displayStatus(p.status)}</td><td>{formatMoney(p.amount)}</td><td>{formatMoney(p.allocatedAmount)}</td><td>{formatMoney(p.availableCredit)}</td></tr>)}</tbody></table></div>}
        <div className="pagination"><span>{data.payments.totalElements} payments</span><div className="actions"><button className="secondary" disabled={paymentPage === 0} onClick={() => setPaymentPage(p => p - 1)}>Previous payments</button><button className="secondary" disabled={paymentPage + 1 >= Number(data.payments.totalPages)} onClick={() => setPaymentPage(p => p + 1)}>Next payments</button></div></div>
      </section></>}
  </>
}
