# CPDTS controlled release readiness

**Status:** Development branch; not production approval. No deployment or live financial-data migration has occurred.

## 1. Scope and invariants

The intended first deployment serves JEIMAX (JMX) and KAMWERUKA (KAM) using the existing Spring Boot, React/TypeScript and PostgreSQL stack. Do not change the financial rules without approval: one company scope per business record; manually verified payments only; a recorder never verifies their own payment; only valid verified allocations reduce debt; full-payment reversal preserves history; TZS fixed-precision decimal amounts.

## 2. Release gates

| Gate | Required evidence | Status |
|---|---|---|
| Functional features | Core customer/invoice/payment and report workflows, statements and exports | Local tests passed; further policy-dependent features below |
| Company isolation and financial correctness | Fresh database migrations and full endpoint/transaction/concurrency tests; restricted-role SQL and guarded browser checks | 185 backend tests; 7 HTTP browser tests with restricted runtime; least-privilege and direct denial checks passed locally |
| Security | No secrets in repository or build; inspect direct/transitive dependencies; audit privileged reads; verify session lifecycle, login throttling and evidence handling | Production npm audit: 0 known vulnerabilities; backend dependency review and remaining policies pending |
| Operations | Separate migration and runtime roles; real HTTPS, secure sessions, private API/DB, monitoring, encrypted backups, restoration and rollback | Host-dependent, not verified |
| UAT | Accountant, verifier/manager, director sign off on synthetic or expressly approved data | Pending |
| Production launch | Approved environment, audited migration, verified recovery plan, approved UAT, release sign-off | Not authorized |

## 3. Open business decisions

- **Payment evidence**: recommend PDF, PNG and JPEG only; ≤5 MB each with a maximum number per payment. Store private immutable files or database blobs, never public URLs; check file signatures, scan content, log metadata only, and restrict access to authorized company staff. Decide storage backend, retention/deletion policy, maximum count and whether cash requires evidence. Evidence is not itself payment verification.
- **Duplicate references**: current advisory warning keeps legitimate repeats possible. Decide whether bank/mobile references should become strictly unique within a company/method, and how to handle historic duplicates and correction records. Do not enable a unique constraint until data is reviewed.
- **User account recovery**: recommend platform-admin mediated one-time password reset, forced password change and session invalidation; company administrators only administer their company memberships. Decide recovery channels and how a one-time credential is handed over securely. Do not grant company administrators global account control.
- **Company settings**: recommend company admins change display information within their company only; platform admin approves legal names, activation/deactivation and new company creation. Company codes remain immutable. Decide required fields and permissions before weakening the current database grant restrictions.
- **Audit access**: current audit screen is limited to USER_MANAGE + REPORT_VIEW. Decide whether a dedicated audit-view permission should be granted to auditor/director roles and what individual privileged reads must be retained. No raw evidence or credentials should be logged.
- **Hosting and sessions**: choose one initial deployment instance using server-side sessions; define idle/absolute timeout, revocation and recovery. A multi-instance deployment needs shared session and login-throttle state. Choose real host, domain, backup retention, RPO/RTO, offsite encryption and operational owner.

## 4. Operator runbook before launch

1. Review the release branch/PR and run CI, the guarded browser suite and dependency/security checks. Record exact commit and results. Avoid owner-based tests against any retained data.
2. On the intended host, create least-privilege separate migration/runtime DB credentials; restrict network reachability. Store credentials in a secret store or root-protected runtime environment; never commit secrets or put passwords on command lines. Follow the repository's migration and grant procedure in README. Validate Flyway checksums and independently review effective grants.
3. Obtain an approved, encrypted backup and demonstrate restore into a separate isolated environment. Reconcile counts **and financial balances** and review restoration time against RPO/RTO. Never restore over a live database as a rehearsal.
4. Build the backend jar and SPA from the approved commit. Deploy the existing nginx template with the target trusted TLS certificate, certificate renewal, private loopback API, same-origin routes and a private proxy token. Run using the proxy profile; confirm `__Host-CPDTS_SESSION`, Secure/HttpOnly/SameSite, CSRF and proxy-header rejection. Verify public requests cannot reach the database or backend directly.
5. Verify health endpoints, access/error logging without financial information, monitoring and alert ownership. Keep single-instance login-throttle semantics until shared state is designed and tested.
6. Complete UAT below with approved synthetic fixtures. Record defects, rerun affected tests, and obtain accountable sign-off before launch.
7. Stage backups and release artifacts; document previous known-good version and restore instructions. For rollback, prefer application rollback when schema compatibility is proven. Otherwise stop writes, restore only via the approved recovery plan, and reconcile any lost or later financial events. Never perform blind down-migrations.

## 5. UAT: one realistic walkthrough

Use company JMX and three distinct users with agreed permissions (Finance Officer, Payment Verifier, VIEWER/director). Confirm no other company's records can be reached. Use a sample 100,000 TZS issued invoice with due date before today's business date.

| Step | Expected result | Pass / fail | Defect / evidence |
|---|---|---|---|
| Accountant creates customer and 100,000 TZS invoice, then issues it | Invoice is collectable; outstanding equals 100,000 TZS | | |
| Accountant records 40,000 TZS payment | Pending; debt remains 100,000 TZS | | |
| Accountant attempts to verify own payment | Denied, no balance changed | | |
| Manager verifies payment as a separate user | Verified credit 40,000 TZS; no debt reduction until allocation | | |
| Accountant allocates 40,000 TZS to invoice | Outstanding 60,000 TZS; zero unallocated credit | | |
| Director opens customer statement and reports | Invoice, payment, overdue balance and amount reconcile | | |
| Export PDF, XLSX and CSV | Correct company, current figures, records and audit event | | |
| Admin reviews audit log | Financial events are traceable; other roles denied | | |
| Try accessing another company's URL and IDs | Forbidden or not found; no data disclosure | | |
| Admin reverses verified payment with reason | Debt restored to 100,000 TZS; history retained | | |

Sign-off: Accountant ______ Verifier ______ Director ______ Technical owner ______ Date ______

## 6. Verification evidence (2027-01-01)

- Fresh disposable PostgreSQL 18.4, Java 21 and Node 24 development environment. No retained databases or production records were connected.
- Full backend suite: **185 passed, 0 failed, 0 errors**; Flyway V1–V9 migrated and validated in the disposable database.
- Frontend: **66 passed**, TypeScript typecheck and production build passed. Production npm dependency audit reported 0 known vulnerabilities at the time checked. This is not a full dependency or penetration-test review.
- Backend executable jar package succeeded.
- A separate disposable restricted-runtime cluster was provisioned, actual grant script and both SQL privilege suites executed, and the guarded application started. **7 HTTP browser tests passed**, including new statement, three download formats and audited export flow, legacy payment and user workflows, login throttle, and mobile layout. The Linux test run used the existing Playwright tests with Chrome for Testing and an equivalent isolated runner. The HTTPS suite was not rerun in this environment.
- Added a pull-request/manual CI workflow; it has not been run by GitHub yet. User approval and review of the public-branch publication is still required.

## 7. Release explicitly not approved yet

No claim of production readiness until business policies, real-host checks, backup restore, security review and representative UAT have been completed. A successful local test suite alone does not establish a secure or operational deployment.
