import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import Statement from './Statement'
import { api, type CustomerStatement } from './api'

vi.mock('./api', async original => ({ ...(await original<typeof import('./api')>()), api: { customerStatement: vi.fn(), exportReportCsv: vi.fn() } }))
const company = { id: '1', code: 'JMX', displayName: 'Jeimax', role: 'VIEWER', permissions: ['REPORT_VIEW'] }
const basis = { businessDate: '2026-11-04', observedAt: '2026-11-04T08:00:00Z', zone: 'Africa/Dar_es_Salaam', kind: 'CURRENT_BALANCE', currency: 'TZS', from: null, to: null }
const pagination = {basis, page: '0', size: '20', totalElements: '21', totalPages: '2'}
const result: CustomerStatement = {
  basis, customer: {customerId:'1', customerCode:'JMX-1', customerName:'Customer A', customerStatus:'ACTIVE', outstandingAmount:'70.00', overdueAmount:'20.00', unallocatedCredit:'10.00'},
  invoices: {...pagination, items:[{id:'1',invoiceNumber:'INV-1',customerId:'1',customerName:'Customer A',issueDate:'2026-01-01',dueDate:'2026-02-01',status:'ISSUED',derivedStatus:'PARTIALLY_PAID',totalAmount:'100.00',outstandingAmount:'70.00',description:null}]},
  payments: {...pagination, items:[{id:'1',paymentNumber:'PAY-1',customerName:'Customer A',amount:'40.00',status:'VERIFIED',method:'CASH',receivedAt:'2026-01-02T00:00:00Z',customerId:'1',customerCode:'JMX-1',recordedBy:'2',recordedByName:'Staff',referenceNumber:null,notes:null,allocatedAmount:'30.00',availableCredit:'10.00',reversedAt:null,reversedBy:null,reversalReason:null}]},
}
beforeEach(() => {vi.resetAllMocks(); vi.mocked(api.customerStatement).mockResolvedValue(result)})
afterEach(cleanup)
it('renders current statement and separate invoice/payment pages', async () => {
  render(<Statement company={company} customerId="1" onExpired={vi.fn()} onBack={vi.fn()} />)
  expect(await screen.findByText('INV-1')).toBeInTheDocument()
  expect(screen.getByText('PAY-1')).toBeInTheDocument()
  expect(screen.getByText(/not a historical as-of statement/i)).toBeInTheDocument()
  fireEvent.click(screen.getByRole('button',{name:'Next invoices'}))
  await waitFor(() => expect(api.customerStatement).toHaveBeenLastCalledWith('1','1',1,0,expect.anything()))
  fireEvent.click(await screen.findByRole('button',{name:'Next payments'}))
  await waitFor(() => expect(api.customerStatement).toHaveBeenLastCalledWith('1','1',1,1,expect.anything()))
})
