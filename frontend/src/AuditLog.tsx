import { useEffect, useState } from 'react'
import { api, ApiError, type AuditPage, type Company } from './api'

export default function AuditLog({company,onExpired}:{company:Company;onExpired:()=>void}) {
  const [page,setPage]=useState(0),[draft,setDraft]=useState(''),[action,setAction]=useState(''),[retry,setRetry]=useState(0)
  const [data,setData]=useState<AuditPage|null>(null),[error,setError]=useState('')
  useEffect(()=>{
    let active=true;const controller=new AbortController();setData(null);setError('')
    api.auditLog(company.id,page,action,controller.signal).then(r=>{if(active)setData(r)}).catch(e=>{
      if(!active)return
      if(e instanceof ApiError&&e.status===401)onExpired()
      else setError(e instanceof ApiError&&e.status===403?'Audit log access denied.':'Unable to load audit history.')
    })
    return ()=>{active=false;controller.abort()}
  },[company.id,page,action,retry])
  const date=(v:string)=>new Intl.DateTimeFormat('en-GB',{timeZone:'Africa/Dar_es_Salaam',dateStyle:'medium',timeStyle:'short'}).format(new Date(v))
  return <><div className="heading"><div><p className="eyebrow">{company.code} / ADMINISTRATION</p><h1>Audit log</h1><p>{company.displayName}</p></div></div>
    <section className="panel"><p>Read-only company event history. Raw change snapshots and sensitive reasons are not exposed.</p>
    <form className="customer-filters" onSubmit={e=>{e.preventDefault();setPage(0);setAction(draft.trim())}}><label>Action code<input maxLength={64} pattern="[A-Za-z0-9_]*" value={draft} onChange={e=>setDraft(e.target.value)} placeholder="PAYMENT_VERIFIED"/></label><button>Filter</button></form>
    {error?<><p role="alert">{error}</p><button onClick={()=>setRetry(n=>n+1)}>Try again</button></>:!data?<p role="status">Loading audit history…</p>:<>{data.items.length===0?<p>No audit events found.</p>:<div className="table-wrap"><table><caption>Company audit events</caption><thead><tr><th>Time (Tanzania)</th><th>Actor</th><th>Action</th><th>Entity</th><th>ID</th></tr></thead><tbody>
    {data.items.map(e=><tr key={e.id}><td>{date(e.occurredAt)}</td><td>{e.actorName??e.actorId??'System'}</td><td>{e.action}</td><td>{e.entityType}</td><td>{e.entityId??'—'}</td></tr>)}</tbody></table></div>}
    <div className="pagination"><span>{data.totalElements} events</span><div className="actions"><button className="secondary" disabled={page===0} onClick={()=>setPage(p=>p-1)}>Previous</button><button className="secondary" disabled={page+1>=Number(data.totalPages)} onClick={()=>setPage(p=>p+1)}>Next</button></div></div></>}</section></>
}
