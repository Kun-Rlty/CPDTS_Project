import { expect, test } from '@playwright/test'
import { randomUUID } from 'node:crypto'
const email=process.env.CPDTS_E2E_B,password=process.env.CPDTS_E2E_PASSWORD,nonce=process.env.CPDTS_E2E_NONCE
if(!email||!password||!nonce)throw new Error('Use the guarded browser test runner.')

test('statement exports use restricted runtime and produce audit events',async({page})=>{
  expect((await page.request.get('/api/v1/auth/csrf')).headers()['x-cpdts-browser-test']).toBe(nonce)
  page.on('dialog',d=>d.accept())
  await page.goto('/login')
  await page.getByLabel('Email address').fill(email!)
  await page.getByLabel('Password').fill(password!)
  await page.getByRole('button',{name:'Sign in'}).click()
  await expect(page.getByRole('button',{name:'Sign out'})).toBeVisible()
  const name='Statement Test '+randomUUID()
  const created=await page.evaluate(async name=>{
    const companies=await (await fetch('/api/v1/auth/companies')).json()
    const company=companies.find((c:{code:string})=>c.code==='JMX')
    const {token}=await(await fetch('/api/v1/auth/csrf')).json()
    const result=await fetch('/api/v1/companies/'+company.id+'/customers',{
      method:'POST',headers:{'Content-Type':'application/json','X-XSRF-TOKEN':token},body:JSON.stringify({displayName:name}),
    })
    return result.status
  },name)
  expect(created).toBe(201)
  await page.getByRole('link',{name:'Reports'}).click()
  await page.getByLabel('Search',{exact:true}).fill(name)
  await page.getByRole('button',{name:'Apply filters'}).click()
  await page.getByRole('button',{name,exact:true}).click()
  await expect(page.getByRole('heading',{name:'Customer statement'})).toBeVisible()
  await expect(page.getByRole('heading',{name:'Invoice history'})).toBeVisible()
  for(const format of ['CSV','XLSX','PDF']){
    const pending=page.waitForEvent('download')
    await page.getByRole('button',{name:'Export '+format}).click()
    const download=await pending
    expect(download.suggestedFilename()).toBe('cpdts-report.'+format.toLowerCase())
    expect(await download.failure()).toBeNull()
  }
  await page.getByRole('link',{name:'Audit log'}).click()
  await page.getByLabel('Action code').fill('REPORT_EXPORTED')
  await page.getByRole('button',{name:'Filter'}).click()
  await expect(page.getByRole('row').filter({hasText:'REPORT_EXPORTED'})).not.toHaveCount(0)
})
