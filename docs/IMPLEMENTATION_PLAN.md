# Implementation Plan
## Customer Payment & Debt Tracking System (CPDTS)

- **Status:** Proposed plan; begin only after documentation review
- **Version:** 1.0
- **Last updated:** 27 October 2026
- **Working mode:** OpenCode coding agent with human review at each checkpoint

## 1. Guiding principles

- Audit the existing repository before making changes.
- Build from approved requirements, not guesses.
- Implement in small, testable phases.
- Preserve existing work and Git history.
- Treat company isolation and financial correctness as core requirements, not final polish.
- Never claim a test, migration, or deployment succeeded unless it was actually run and its result checked.
- Do not begin the next phase until its exit criteria pass.

## 2. Phase 0 — Requirements and repository audit

### Tasks
1. Inspect repository root, nested projects, README, package/build files, configuration, existing database migrations, and Git status.
2. Determine whether a frontend/backend already exists and record its actual stack/version.
3. Check PostgreSQL installation/connectivity separately from whether the CPDTS database exists.
4. Review the six documentation files together.
5. Resolve open decisions in PRD and backend schema.
6. Create an architecture decision record for important stack/schema decisions if useful.

### Deliverables
- Repository audit report.
- Approved documentation.
- List of open risks/decisions.

### Exit criteria
- No critical business rule remains guessed.
- Actual project state is known.
- Existing work is protected by Git and/or backup.

## 3. Phase 1 — Development environment and project skeleton

### Tasks
1. Install/configure only missing approved tools.
2. Confirm supported Java, Node.js/package manager, and PostgreSQL versions.
3. Configure environment variables and a safe `.env.example`.
4. Set up or verify frontend/backend structure according to repository findings.
5. Configure formatting, linting, test commands, and basic CI where practical.
6. Establish local run instructions.

### Tests/checks
- Frontend starts.
- Backend starts.
- Backend can connect to the intended local PostgreSQL instance.
- Secrets are not tracked by Git.
- Existing tests still pass.

### Exit criteria
A developer can reproduce the setup from the documented instructions without guessing.

## 4. Phase 2 — Finalize ERD and PostgreSQL migrations

### Tasks
1. Confirm entity names, IDs, relationships, constraints, and company-scoped keys.
2. Review ERD with the business rules in the PRD.
3. Write Flyway migrations in dependency order.
4. Add only safe reference seed data (`JMX`, `KAM`, approved roles/permissions).
5. Run migrations against a new empty test database.
6. Run migrations against the local development database.
7. Test constraints and document reset/backup procedures for development.

### Tests/checks
- Clean database migration succeeds.
- Foreign keys and unique/check constraints behave as expected.
- Cross-company relationships are rejected.
- Money values use fixed precision.
- No plaintext/default administrator credential is seeded.

### Exit criteria
ERD and migrations match; all schema tests pass; changes are committed.

## 5. Phase 3 — Authentication, permissions, and company isolation

### Tasks
1. Implement sign-in and secure password hashing.
2. Implement users, roles/permissions, and active company memberships.
3. Implement trusted company context on the server.
4. Add authorization checks to every protected endpoint.
5. Add platform-admin access rules for both companies.
6. Add audit events for membership/permission changes.
7. Add secure bootstrap for the initial administrator.

### Tests/checks
- Unauthenticated requests are rejected.
- User without membership cannot access a company.
- User assigned to `JMX` cannot access `KAM` data by changing IDs/parameters.
- Platform administrator can access both only under approved rules.
- Permission changes take effect as designed.

### Exit criteria
Authorization tests pass before financial modules are opened to users.

### Status note (2026-10-28 — authentication foundation delivered)

Implemented and covered by automated tests:
- Task 1 (sign-in + hashing): session-based login/logout, BCrypt (cost 10), passwords limited to 12–72 UTF-8 bytes (bcrypt's byte limit, no silent truncation), session-ID rotation on login, session invalidation on logout, deactivation ends live sessions.
- Task 2 (data model): users/roles/permissions/memberships from migration V1; role/permission catalogue and matrix seeded by V6 (7 permissions, 5 roles); one role per company membership enforced by the database. *User/membership management APIs are now implemented — see the 2026-10-29 status note below.*
- Task 3 (trusted company context): `AccessControlService` resolves permissions per request from active memberships in active companies; unknown users/companies fail closed.
- Task 4 (authorization checks): the permission-checking infrastructure is in place and tested; it applies to the authentication endpoints themselves today. Business endpoints that must call it arrive in Phases 4–8.
- Task 5 (platform-admin rules): `users.is_platform_admin` grants every permission in both companies without memberships; the flag is written only by the one-time bootstrap and cannot be obtained through any API.
- Task 7 (secure bootstrap): one-time `PlatformAdminBootstrap` command; password read only via a no-echo console (refuses otherwise unless explicitly overridden); schema-version guard; advisory lock; second-admin refusal; admin record and `PLATFORM_ADMIN_BOOTSTRAPPED` audit event committed atomically in one transaction.

### Status note (2026-10-29 — user and membership management delivered)

Users & Access frontend: `USER_MANAGE` gates company member listing, new-user creation, membership roles and activation; platform administrators alone are offered existing-account attachment. Account and membership status remain separate. Password input is transient and cleared on submission or exit. Self-membership changes refresh access immediately; other companies' state is discarded on switching. Guarded browser tests exercise role/status changes, self-access loss, platform attachment and cross-company denial without resetting test data.

Task 2 remainder and Task 6 are implemented and covered by automated tests (23 new tests; 66 total against the real `cpdts_test` database):
- `GET /api/v1/companies/{companyId}/users` — list a company's members (role + membership status + global user status; password hashes never returned).
- `POST /api/v1/companies/{companyId}/users` — create a new ACTIVE user (password validated by `PasswordPolicy`, stored as BCrypt, `is_platform_admin` always written FALSE) with an ACTIVE membership; or attach an EXISTING user to the company — the platform administrator only, with no password accepted (no credential resets) and no profile rewrite.
- `PATCH /api/v1/companies/{companyId}/users/{userId}/membership` — change the membership role and/or activate/deactivate it; changes take effect immediately (permissions are resolved from the database per request).
- Every operation requires `USER_MANAGE` in the TARGET company (platform admin: both; company admin: own company only — cross-company calls fail with 403). `PLATFORM_ADMIN` role assignment is refused with 403; `is_platform_admin` is not writable through any endpoint.
- Audit events `USER_CREATED`, `MEMBERSHIP_CREATED`, `MEMBERSHIP_ROLE_CHANGED`, `MEMBERSHIP_STATUS_CHANGED` are written in the SAME transaction as the change (rollback verified by test), with the acting session's user as actor and minimized JSON data (never passwords/hashes). Duplicate membership → 409; membership outside the addressed company → 404 (no cross-company disclosure); unknown company → 403 (fail closed).
- Concurrency: racing duplicate membership inserts are converted to 409 by the V1 unique constraint (`company_id, user_id`) within the transaction.

### Status note (2026-10-29 — reported issues fixed before commit)

- **Email normalization is now consistent everywhere.** Login (`AuthService`, `CpdtsUserDetailsService`), the one-time bootstrap and user creation all normalize through one shared `EmailNormalizer` (trimmed, lowercased with `Locale.ROOT` — the bootstrap previously used the default-locale `toLowerCase()`, a latent bug in e.g. Turkish locales). Before enforcing this, both live databases were inspected read-only: every stored email was already trimmed and lowercase and no case-insensitive collisions existed, so NO migration and no account rewrite/merge was required.
- **Creation conflicts no longer disclose outside accounts.** A company admin creating (or "attaching") a user whose email is already registered anywhere receives the SAME generic 409 `{"error":"conflict","message":"a user with this email already exists"}` as an in-company duplicate — byte-identical responses, so the endpoint cannot be used to probe for registered emails outside their company (previously a 403 naming the platform-admin attach flow). The platform-admin attach flow is unchanged (201 in another company, 409 for an in-company duplicate, 400 if a password is supplied). A concurrent-create unique-violation race is mapped to the same generic 409 instead of a 500.
- **405 instead of 500 for unsupported methods on known endpoints.** `ApiExceptionHandler` now maps `HttpRequestMethodNotSupportedException` to `405 {"error":"method_not_allowed"}` with an `Allow` header. Security ordering is unchanged and tested: authentication (protected routes) and CSRF (unsafe methods) still reject requests before MVC method routing.
- Regression tests: case/whitespace-insensitive login; bootstrap email normalization; byte-identical conflict equivalence (own-company vs outside account, incl. a mixed-case probe); cross-case attach resolves to one identity; 405 + `Allow` on login and management routes plus CSRF/authentication ordering. Test count: 66 → 72, all green.

Intentionally OUT of scope for these APIs (approved decision — global user data must not be reachable by company admins):
- No global user directory (listing is company-scoped only); no global user status change, profile edit or password change/reset for EXISTING users; no account recovery. Adding an existing user to a second company requires the platform administrator.

Remaining for later phases:
- ~~Task 4 remainder: recorder ≠ verifier service-layer check in the payments phase~~ — delivered with the payment-management phase (2026-11-03): the service rejects it before the V3 trigger backstop, for every actor including platform admins.

## 6. Phase 4 — Customer management

### Tasks
1. Create customer backend APIs and validation.
2. Implement list/search/detail/create/update/deactivate operations.
3. Add company scope to all queries and writes.
4. Implement audit events.
5. Build frontend screens and error/empty/loading states.

### Tests/checks
- Required fields and duplicate rules work.
- Cross-company customer access is denied.
- Audit trail captures important changes.

### Exit criteria
Customer workflow works end-to-end for both companies without data leakage.

### Status note (2026-10-29 — customer management backend delivered)

Customer frontend phase: company-scoped search, status filters, pagination and details use the existing API. Users with `CUSTOMER_MANAGE` can create, edit, activate and deactivate customers; `RECORD_VIEW` gates reads. Forms warn before discarding edits, and company-scoped state is reset on company switch. Frontend component tests use mocked responses rather than a live backend.

Tasks 1–4 are implemented and covered by automated tests (13 new tests; 85 total against the real `cpdts_test` database). Task 5 (frontend) remains:
- `GET /api/v1/companies/{companyId}/customers` — bounded pagination (`page` ≥ 0, 1 ≤ `size` ≤ 100, default 20) plus optional `status` filter and `q` search over display name / customer code / email / phone, ILIKE-escaped (`%`, `_`, `\` match literally) and always scoped to the authorized company.
- `POST /api/v1/companies/{companyId}/customers` — server-generated customer code (`JMX-CUST-00001` style, derived from the approved `JMX-INV-00001` convention in V3/V5 with a `CUST` segment); the counter row (`number_sequences`, kind `CUSTOMER`) is locked and incremented inside the creation transaction, so concurrent creates receive distinct contiguous numbers and a company's counter is never touched by the other company. Client-supplied code/company/id fields are never read.
- `GET`/`PATCH /api/v1/companies/{companyId}/customers/{customerId}` — detail and update; PATCH changes only the provided fields (null = unchanged, empty string clears a nullable field) and doubles as activate/deactivate via `status`. A customer of another company is indistinguishable from a nonexistent one (404); unknown company → 403 (fail closed).
- Permissions: `RECORD_VIEW` for reads, `CUSTOMER_MANAGE` for mutations, resolved per request by `AccessControlService` (platform admin: both companies; company admin/others: own company only). No hard delete anywhere: no DELETE endpoint exists and the V2 database trigger blocks deletes; deactivation is a status change.
- Audit: `CUSTOMER_CREATED` (code/name/status summary) and `CUSTOMER_UPDATED` (changed-fields-only diff; `notes` deliberately excluded as unbounded TEXT) are written in the SAME transaction as the change with the acting session user as actor; a simulated audit-write failure rolls back the customer insert AND the sequence increment (test-verified).
- Two PRD section 9 questions were resolved by the applied schema rather than invented: customers are separate company-scoped records (V2 `company_id NOT NULL` + composite FKs), and the code format follows the V3/V5 numbering convention. Validation mirrors the V2 column bounds (display name required ≤255, phone ≤50, email ≤320 with a sanity check, address ≤500, notes ≤10,000 as an engineering bound on TEXT, status ∈ {ACTIVE, INACTIVE}).
- Test-database note: customer tests clean up with `TRUNCATE ... RESTART IDENTITY CASCADE` (the only legal path around the V2 no-delete trigger; CASCADE is required because V2/V3 composite FKs reference `customers`). Number-sequence counters and append-only audit rows are intentionally never reset, so all test assertions on them are relative.

## 7. Phase 5 — Invoice and debt management

### Tasks
1. Implement invoice and invoice-item schema/API behavior.
2. Implement backend total calculation and invoice-number generation.
3. Implement draft/issue/void/correction workflow as approved.
4. Implement invoice details, balances, search, and filters.
5. Add audit history for issuance and corrections.

### Tests/checks
- Totals are calculated server-side.
- Invoice number is unique within company.
- Customer and invoice company scopes match.
- Voided/corrected invoices follow approved rules.
- Balances cannot be edited directly.

### Exit criteria
Invoice lifecycle and totals are correct and tested.

### Status note (2026-10-30 — invoice management backend delivered)

Invoice frontend: company-scoped list/details and draft/issue/void actions use the existing API and permissions. The current company's active customer list supplies new invoices. Decimal previews round each item HALF_UP using integer arithmetic; server totals remain authoritative. Date-only fields are preserved without timezone conversion. Frontend tests mock API responses; they are not live browser integration tests.

Tasks 1–5 are implemented and covered by automated tests (20 new tests; 105 total against the real `cpdts_test` database):
- Lifecycle exactly as approved in the phase instruction: `DRAFT` (editable; may be issued or voided) → `ISSUED` (financial fields and items immutable) → `VOIDED` (terminal, mandatory reason, excluded from collectible debt). There is no hard delete anywhere: no DELETE endpoint exists and the V2 no-delete trigger remains. `PAID` / `PARTIALLY_PAID` / `OVERDUE` / `UNPAID` are DERIVED on read (stored server-calculated total minus ACTIVE allocations of VERIFIED payments; only ISSUED invoices carry outstanding debt) and are never stored.
- `GET|POST /api/v1/companies/{companyId}/invoices`, `GET|PATCH .../{invoiceId}`, `POST .../{invoiceId}/issue`, `POST .../{invoiceId}/void` — `RECORD_VIEW` for reads, `INVOICE_MANAGE` for mutations, resolved per request by `AccessControlService`; every lookup and write is company-scoped (foreign invoice/customer → 404, unknown company → 403 fail-closed, client-supplied id/number/total/currency/status/company never read).
- Creation requires an ACTIVE customer of the same company and issuance re-checks that requirement; invoices of since-deactivated customers stay fully accessible (list, detail, draft edits where applicable, void).
- Invoice numbers come from the company's `number_sequences` row (kind `INVOICE`), locked and incremented inside the creation transaction (`JMX-INV-00001` style; concurrent creations get distinct contiguous numbers — test-verified). Totals are BigDecimal with per-line HALF_UP rounding to 2 decimals before summing, proven equal to the V2 generated `line_total` column including fixtures where HALF_UP differs from banker's rounding (0.125 → 0.13). Currency is always TZS; issuing requires a positive total; validation mirrors the V2 column bounds and adds date-range/order checks and a 1–1000 item bound.
- Edit/issue/void lock the invoice row `FOR UPDATE` and re-check the lifecycle status after acquiring the lock; concurrent issue attempts elect exactly one winner (test-verified). Void rejects invoices carrying ACTIVE allocations (409); the future allocation phase must take the same row lock and re-check `status = 'ISSUED'`, and migration V7 (`fn_check_allocation_invoice_issued` trigger in the V3 style) is the database-level backstop — tested on `cpdts_test` first, then applied to `cpdts_dev`.
- Audit events `INVOICE_CREATED`, `INVOICE_UPDATED` (changed-fields diff; item lists excluded as unbounded), `INVOICE_ISSUED` and `INVOICE_VOIDED` (reason in `audit_logs.reason`) are written in the SAME transaction with the acting session user as actor; simulated audit-write failures roll back the invoice insert, ALL line items AND the sequence increment (no number is burned), and roll back an already-applied void status update — both test-verified.
- Bounded company-scoped pagination (1 ≤ size ≤ 100, default 20) with `status`/`customerId` filters and ILIKE-escaped `q` search over invoice number/description.
- The `PlatformAdminBootstrapper.EXPECTED_SCHEMA_VERSION` guard was bumped 6 → 7 with this migration (the guard fails closed on purpose).

## 8. Phase 6 — Payment recording and verification

Payment frontend: company-scoped list/details, recording, manual verification/rejection, explicit allocations and whole-payment reversal use the existing APIs and permissions. Create/allocation payloads and idempotency keys are retained in tab-scoped session storage for explicit retry after uncertain outcomes; closing the tab loses them. UI tests mock responses and do not replace live cross-user browser verification.

Guarded live-browser verification now covers the two-user payment lifecycle, uncertain allocation replay, company switching and mobile navigation against local `cpdts_test` without resetting data. An exposed defect was fixed: idempotency replays now require the original actor as well as the existing company, scope, key and payload match. See README for the isolated runner and retained test-data behavior.

### Tasks
1. Implement payment recording for cash, bank transfer, and mobile money.
2. Validate amounts, method-specific fields, company, and references.
3. Implement pending verification queue.
4. Implement manual verification/rejection with history and reasons.
5. Enforce that recorder and verifier differ.
6. Add evidence handling only after its storage/retention policy is approved.
7. Add audit events for every sensitive transition.

### Tests/checks
- Pending/rejected payment does not reduce balances.
- Self-verification is blocked at the backend.
- Verification decisions are traceable.
- Invalid amounts and unauthorized requests fail safely.

### Exit criteria
Payment lifecycle is correct before allocations are enabled.

### Status note (2026-11-03 — payment recording and verification backend delivered)

Tasks 1–5 and 7 are implemented and covered by automated tests (task 6 — evidence handling — is deliberately untouched until its storage/retention policy is approved; no gateway, evidence upload or invented API exists). Tests: 16 endpoint + 4 transaction = 20 of the 27 new payment tests; 132 total against the real `cpdts_test` database.
- `POST|GET /api/v1/companies/{companyId}/payments`, `GET .../{paymentId}`, `POST .../{paymentId}/verify`, `POST .../{paymentId}/reject` — `RECORD_VIEW` for reads, `PAYMENT_RECORD` for recording, `PAYMENT_VERIFY` for decisions, resolved per request by `AccessControlService`; every lookup is company-scoped (foreign payment → 404 with no disclosure, unknown company → 403 fail-closed, client-supplied number/status/currency/recorder/allocated amounts never read).
- Methods CASH / BANK_TRANSFER / MOBILE_MONEY; amounts must be positive with at most 2 decimals inside `NUMERIC(14,2)` (extra precision is REJECTED, never rounded); `receivedAt` accepts `yyyy-MM-dd` (start of day in Africa/Dar_es_Salaam) or an ISO-8601 instant, years 2000–2100; reference ≤100, notes ≤1000, reasons ≤10,000. Historical timestamps are not rewritten.
- Recording does NOT require an ACTIVE customer (documented decision: collecting from a since-deactivated customer stays legal); duplicate references are permitted (V3 index non-unique — the duplicate-reference POLICY remains OPEN).
- Decisions are atomic: only `PENDING_VERIFICATION` may receive a decision (otherwise 409), rejection reason is mandatory, and status + `payment_verifications` history + audit event commit in ONE transaction. **The recorder can never decide their own payment — including platform admins** (service check first; the V3 trigger `tg_payment_verifications_verifier` is the database backstop and is asserted directly by a test).
- `VERIFIED` and `REJECTED` are terminal; no PUT/PATCH/DELETE route exists on any payment path (asserted, including `Allow` headers).
- Payment numbers come from the company's `number_sequences` row (kind `PAYMENT`), locked and incremented inside the creation transaction (`JMX-PAY-00001` style; concurrent creations get distinct contiguous numbers — test-verified). Audit events `PAYMENT_RECORDED`, `PAYMENT_VERIFIED`, `PAYMENT_REJECTED` are written with the session actor in the SAME transaction; a simulated audit-write failure rolls back the payment insert AND the sequence increment (no number burned) and rolls back an already-executed status/history change — test-verified.
- **Idempotency contract:** the `Idempotency-Key` header is REQUIRED on `POST /payments` (1–64 chars of `[A-Za-z0-9._-]`); the key row is written in the SAME transaction as the payment, so a retry replays the original entity with 200, the same key with a different canonical payload (SHA-256 over money-normalized/trimmed/uppercased input) is 409, and a failed attempt leaves no key row (the same key still works afterwards).

## 9. Phase 7 — Allocations, balances, and reversals

### Tasks
1. Implement allocation of verified payments to one or more eligible invoices.
2. Support partial payments.
3. Add transactional locking/rechecks for concurrent operations.
4. Calculate invoice outstanding and payment unallocated amounts.
5. Implement approved reversal/correction workflow.
6. Ensure report queries apply the same eligibility rules as balance queries.

### Tests/checks
- Payment cannot be over-allocated.
- Invoice cannot be over-allocated unless the approved credit model permits it.
- Cross-company allocations fail.
- Concurrent allocation attempts preserve consistent balances.
- Reversal restores/recalculates financial effects correctly without deleting history.

### Exit criteria
Core financial invariants pass integration tests against PostgreSQL.

### Status note (2026-11-03 — allocation, balances and whole-payment reversal backend delivered)

Tasks 1–5 are implemented and covered by automated tests (task 6 — report queries — belongs to the reporting phase). Tests: 16 endpoint + 4 transaction + 7 concurrency = 27 new payment tests; 132 total against the real `cpdts_test` database.
- `POST .../{paymentId}/allocations` (`PAYMENT_RECORD`, `Idempotency-Key` REQUIRED — replay 200 / key reuse with different input 409) and `POST .../{paymentId}/reverse` (`PAYMENT_REVERSE`, admin only, mandatory reason). There is **no** standalone allocation-reversal API, **no** automatic allocation and **no** refund processing — unallocated VERIFIED funds are simply the customer's `availableCredit`.
- Allocation preconditions, re-checked inside the transaction: payment `VERIFIED`, invoice `ISSUED`, same customer AND company (foreign/unknown invoice → 404, never a composite-FK 500; wrong invoice state → 409). Partial and multi-invoice are supported (1–100 lines, each invoice at most once per request); an allocation can never exceed the payment's available credit nor the invoice's outstanding balance. Pending/rejected/reversed payments contribute nothing to either side.
- Whole-payment reversal is limited to `PLATFORM_ADMIN` / `COMPANY_ADMIN`. Because V6 also grants `PAYMENT_VERIFY` to `PAYMENT_VERIFIER`, that rule cannot reuse `PAYMENT_VERIFY` and the architecture authorizes by permission, never by role name — so **migration V8 adds the eighth permission `PAYMENT_REVERSE`, granted only to those two admin roles** (platform admins additionally hold it through `Permissions.ALL`, and `AccessControlServiceTest` asserts the Java set matches the database catalogue exactly). Reversal flips the payment and ALL of its ACTIVE allocations to `REVERSED` in ONE transaction, restores the invoice balances, and preserves payment, decision history, allocation rows and audit trail (no deletes, no financial-field edits).
- **Documented row-lock ordering:** the payment row is locked `FOR UPDATE` FIRST, then invoice rows in ascending-id order; the invoice void locks only the invoice; no operation locks an invoice before the payment; every status/total/credit/outstanding value is re-checked AFTER acquiring the locks.
- Migration V8 also adds the `idempotency_keys` table (`UNIQUE (company_id, scope, idempotency_key)` + SHA-256 `request_hash`). Tested on `cpdts_test` first, then applied to `cpdts_dev`; `PlatformAdminBootstrapper.EXPECTED_SCHEMA_VERSION` was bumped 7 → 8 (fail-closed by design) and Flyway validates 8 migrations on both databases.
- Concurrency tests prove: same-key creations elect exactly one payment with exactly one non-replay (losers roll back their sequence increment); distinct keys yield contiguous payment numbers; verify-vs-reject elects exactly one decision; **two payments can never overpay one invoice** and **one payment can never be over-allocated** (losers get 400s and roll back completely); reversal-vs-allocation and void-vs-allocation each end in exactly one consistent state with no ACTIVE allocation surviving a reversal and no allocation surviving a void.
- Transaction tests prove the audit event is in the SAME transaction as the change for allocation and reversal too (a simulated audit-write failure rolls back allocation rows + key row — the SAME key then succeeds — and rolls back allocation reversals + payment status).

## 10. Phase 8 — Dashboard, reports, and exports

Reporting backend: company-scoped dashboard, customer debt, outstanding invoices and payment register require `REPORT_VIEW`. The README documents filters and metric date bases. Debt and verified credit are separate current balances, not historical as-of balances; payment date filters describe received-at activity and do not reconstruct historical statuses. Read-only repeatable-read transactions keep page counts and rows consistent. Business dates use Africa/Dar_es_Salaam. Duplicate references remain permitted and idempotency cannot detect independently entered duplicates with different keys. Exports remain deferred.

Reports frontend: company-scoped, permission-gated customer debt, outstanding/overdue invoice and payment register views use the existing server filters and pagination. Current gross debt and verified unallocated credit are presented separately from received-date payment activity; no historical balances or statuses are implied. Exports remain deferred.

Frontend phase: React/TypeScript sign-in, session restoration, company selection and dashboard only. The auth company DTO exposes server-resolved permissions so the UI can avoid unauthorized report requests; backend checks remain authoritative. Current balances and date-filtered received-payment activity are distinct, and only the first ten activity rows are shown. Other business screens and exports remain deferred.

### Tasks
1. Implement dashboard summaries.
2. Implement customer statements and invoice/payment history.
3. Implement overdue and pending-verification reports.
4. Add filters, pagination, and approved exports.
5. Audit sensitive exports where required.

### Tests/checks
- Figures reconcile with source records.
- Report scopes never cross company boundaries.
- Payment recorded, verified, allocated, reversed, and outstanding amounts are not confused.
- Date boundaries and timezone rules are tested.

### Exit criteria
Reports reconcile with known test scenarios and are access-controlled.

## 11. Phase 9 — Hardening, UAT, and production readiness

### Bounded prototype review (2026-11-04)

Local prototype workflows were exercised by the guarded browser suite (5 passed), frontend checks (59 tests, typecheck and build), and non-destructive backend regressions (9 passed). An isolated copy of the backend with its test datasource and base guard pointed exclusively to a newly created disposable database ran 138 broader tests, including the existing report permission-denial test, without truncating the retained databases. A logical backup and restore with synthetic financial data was demonstrated in disposable databases; see README for limitations and procedure. This is not production or online-pilot approval. HTTPS and same-origin routing were subsequently verified locally, but actual hosting, login abuse protection, audit/logging review, operational monitoring, backup policy and representative UAT remain open. Customer statements, company settings and audit-log UI in the broader draft remain incomplete; exports, uploads and recovery remain deferred.

Database least-privilege work: V9 adds locking draft-only invoice-item enforcement and forward-only invoice lifecycle, and normal user creation relies on the non-platform-admin default. Normal runtime no longer runs Flyway; migration credentials and the runtime grant script are separate. Disposable PostgreSQL checks and a runtime-role API workflow succeeded; local dev/test credentials and ownership were not changed. Focused backend regressions passed 37 tests in an isolated disposable database; a broader run timed out before completion, so it is not a full-suite pass. Effective grants and setup must still be independently reviewed for the intended environment; see README. Other pilot controls remain open.

Follow-up: the runtime now checks Flyway history read-only and rejects superuser and object-owner/owner-member connections. Migration, checksum validation and runtime grants remain separate operator steps. Disposable restricted-role startup, denied-owner/member cases, unsuccessful V9, privilege checks and a live API workflow passed. The previously timed-out payment endpoint suite passed in a bounded disposable rerun; the cause of the prior timestamp gap remains unknown. Legacy integration tests use owner credentials for fixture setup and replace the startup guard in test context; guard behavior is tested separately.

Disposable least-privilege browser verification (2026-11-05): a temporary PostgreSQL 18.4 cluster was provisioned with separate one-time administrator, migration-owner and restricted `NOINHERIT` runtime logins. Flyway V1–V9 migrated and validated, `scripts/grant_runtime.sql` applied the runtime grants, and both `tests/database/least_privilege_checks.sql` and the new `tests/database/runtime_denial_checks.sql` passed. The backend started with the runtime login and its normal `RuntimeDatabaseGuard`; Playwright passed 5/5 tests, including customer edit, draft-invoice edit, separate-user verification, allocation/reversal, reports and cross-company denials. Database-independent backend tests passed 14/14; frontend typecheck, 59 unit tests and the production build passed. An initial runner attempt stopped on a seed-guard SQL syntax typo before application startup; it was corrected and the full checks rerun.

Verification limitations: the browser run used a temporary cluster, not a conversion of `cpdts_dev` or retained `cpdts_test`; owner-based backend suites hard-coded to `cpdts_test` were not run; and the checks are not a complete effective-grant audit. Read-only inspection found `cpdts_dev` at V9 using `cpdts_app`; the retained `cpdts_test` database, its data and its roles were not modified. An existing platform admin in `cpdts_dev` must be preserved; do not rerun bootstrap. Existing object ownership still requires an explicitly authorized migration plan.

HTTPS and same-origin routing foundation (2026-11-05, local proof only): `application-proxy.properties` binds the backend to loopback, enables forwarded-header handling only for loopback proxies, requires `CPDTS_PROXY_TOKEN` and sets the `__Host-CPDTS_SESSION` cookie with `Secure`, `HttpOnly`, `SameSite=Lax`, `Path=/` and no `Domain`. `TrustedProxyHeadersFilter` rejects forwarded headers that do not carry the proxy token. `deploy/nginx/cpdts.conf` is the production template: HTTPS-only origin, SPA build plus `/api` on one origin, API/asset 404 isolation, SPA fallback for deep links, forwarded-header overwrite and only `/actuator/health` proxied. `scripts/https_proxy.mjs` mirrors the contract locally, `scripts/create_local_https_cert.ps1` generates a short-lived local CA/server certificate outside the repository, and the guarded runner executes an HTTPS Playwright suite after the HTTP suite. The HTTPS suite passed 2/2 (login, refresh/session restore, logout, company switching, valid-CSRF mutation, missing-CSRF rejection with no record, cookie flags, SPA deep-link refresh, API/asset 404 isolation, HSTS, forwarded-header spoof rejection) and selected backend regressions passed 23/23. The run exposed and fixed an unknown-API-path 500, now a JSON 404. nginx was not installed locally, so the template was reviewed but not executed; local proof does not configure or validate hosting, DNS, firewalls or certificate renewal. No deployment was performed.

Configurable login-abuse throttling (2026-11-11): `LoginThrottle` counts failed sign-ins against a normalized account key (the shared trimmed/lowercase email identity) and a trusted client-address key (the connection's remote address only — `RemoteIpValve` rewrites it solely for the loopback proxy and `TrustedProxyHeadersFilter` rejects forwarded headers without the proxy token, so clients cannot forge either key). Prototype defaults are 5 account failures / 20 address failures / 300 s cooldown / 10 000 bounded keys, configurable via `cpdts.login-throttle.*` (`SPRING_APPLICATION_JSON` or `-D`; no guessed relaxed-binding env names). The check runs BEFORE any account or credential lookup, so the throttled response is byte-identical for unknown and existing accounts and the existing identical `401 invalid_credentials` below the threshold is unchanged (no enumeration signal). An attempt rejected during a cooldown is not recorded (hammering cannot extend it), failures age out and a successful sign-in clears both keys — a temporary cooldown only, never a permanent lockout. `LoginThrottledException` → `ApiExceptionHandler` → HTTP 429 + `Retry-After` (rounded up, minimum 1 s) with a static JSON body; the sign-in screen shows a countdown from `Retry-After`, disables retry until it expires, clears the password and never resubmits it automatically. Logging is minimal (rate-limited WARN on cooldown start with a 12-hex SHA-256 account fingerprint + client address + cooldown; DEBUG for failures/rejects; rate-limited WARN on storage-cap pressure which fails open; no passwords, tokens, session IDs or bodies). LIMITATION: counters are in-memory and per JVM instance — not shared between replicas, reset on restart; a multi-instance deployment needs a shared store (out of scope for the prototype). Tests: 24 new backend throttle tests (thresholds, controllable-clock expiry, normalized emails, unknown/existing parity, independent account/address limits, concurrency, bounded storage, trusted-proxy handling, successful login) plus 5 frontend tests and a guarded end-to-end browser test; database-independent backend regressions 46/46, frontend typecheck/64 unit tests/build, and the guarded suite HTTP 6/6 + HTTPS 2/2 all passed against a fresh disposable least-privilege database. Test-classpath thresholds are raised so shared-IP `cpdts_test` suites cannot trip the limiter, while `BrowserTestServer` sets the documented prototype defaults. `PlatformAdminBootstrapperTest` fails identically at baseline `e807324` in this environment (runtime credential lacks Flyway permissions) — pre-existing, not a regression; owner-based `cpdts_test` suites were not run. No account recovery, password-policy change, deployment or new module was added.

Least-privilege browser re-verification (2026-11-16): the guarded runner provisioned a fresh temporary PostgreSQL 18.4 cluster with separate administrator, migration-owner and restricted runtime logins; Flyway V1–V9 migrated and validated, `scripts/grant_runtime.sql` was applied by the owner, and both SQL privilege suites passed, including all 22 direct denials (platform-admin writes, audit/history mutation, DDL, role creation and application-table `TRUNCATE`). The HTTP and proxy-profile backends started with only the runtime role and with the normal `RuntimeDatabaseGuard` active, without trusting or seeding owner credentials into the application process. Playwright passed 6 HTTP and 2 HTTPS tests covering login, user creation and membership changes, customer create/edit, draft edit/issue, separate-user verification, allocation replay, reversal, reports, and cross-company denial. The documented database-independent backend set passed 46/46; frontend typecheck, 64 unit tests and the production build passed. Read-only inspection confirmed `cpdts_dev` remained at V9 with `cpdts_app` and one existing platform administrator; neither existing database, its data, roles nor `.env.backend` was modified. Limitations remain: the browser proof uses a temporary cluster rather than converting an existing database, owner-based suites hard-coded to retained `cpdts_test` were not run, and these checks do not replace a complete effective-grant audit.

### Tasks
1. Run full automated test suite and critical manual test journeys.
2. Review security configuration, dependency risks, file uploads, logs, and secrets.
3. Test backups and database restoration.
4. Deploy the supplied HTTPS/proxy template and production environment; review monitoring and least-privilege credentials.
5. Create initial admin bootstrap procedure.
6. Prepare user guide and operational runbook.
7. Conduct user acceptance testing (UAT) with representative users.
8. Fix release-blocking issues and document known limitations.

### Exit criteria
- Critical authorization and financial tests pass.
- Backup restoration is demonstrated.
- Production configuration is reviewed.
- Users approve core workflows.
- Release/rollback plan is documented.

## 12. Phase 10 — Controlled launch and maintenance

### Tasks
1. Deploy the approved build.
2. Run migrations through the controlled release process.
3. Verify health checks and critical workflows.
4. Monitor errors and financial reconciliation.
5. Train users and provide support instructions.
6. Schedule backup verification, dependency updates, and periodic access reviews.

### Exit criteria
The system is in operational use with an owner for support, backups, and incident response.

## 13. Suggested Git workflow

- Keep the main branch in a deployable state where practical.
- Use short feature branches with clear names.
- Make focused commits after tests pass.
- Review diffs before merging.
- Do not commit secrets, local database dumps, real payment evidence, or personal customer data.
- Back up uncommitted work before risky refactors.
- Never run destructive database resets against a database containing real data.

## 14. Definition of done for each task

A task is complete only when:
- requirements are met;
- code is readable and follows the existing architecture;
- relevant tests have actually run and passed;
- company authorization and financial side effects have been checked;
- errors and edge cases are handled;
- documentation is updated if behavior/schema changed;
- the diff has been reviewed;
- no unrelated files or existing work were accidentally changed.

## 15. OpenCode execution prompt

Use this as the baseline instruction for every implementation task:

> Read `docs/PRD.md`, `docs/TECHNICAL_REQUIREMENTS.md`, `docs/APP_FLOW.md`, `docs/DESIGN_BRIEF.md`, `docs/BACKEND_SCHEMA.md`, and `docs/IMPLEMENTATION_PLAN.md` before changing code.
>
> First inspect the current repository, Git status, and relevant files. Do not assume a framework, database, configuration, or feature exists until verified. Do not overwrite or delete existing work. Implement only the current approved phase/task. Before editing, summarize the intended changes and identify any conflict with the documents. Preserve company isolation, payment-verification separation, transaction safety, and audit requirements. Run the relevant tests and report the exact commands and actual outcomes. Do not claim tests passed if they were not run. If an unresolved business decision or document conflict blocks safe implementation, stop and ask for clarification. Update documentation when an approved decision changes.

### Production-readiness branch: customer statements and CSV exports (2027-01-01)

- Added a permission-checked, company-scoped customer statement endpoint with separately paginated invoice and payment histories. Current gross debt, overdue debt and verified unallocated credit are calculated in one repeatable-read transaction using the existing eligibility rules. All invoice and payment states are visible; the statement is not historical as-of accounting.
- Added permission-checked POST CSV exports for the three reports and individual customer statements, using the active filters, 2,000-row bound, exact decimal strings, escaped spreadsheet-formula cells and an append-only audit event. Exports use a single database snapshot; no user-entered notes/search values are logged in the export audit event. CSV is compatible with spreadsheet applications. Native XLSX uses text cells for exact decimal and formula safety; PDF uses a bundled licensed font and wraps rather than truncates. PDF is limited to 500 rows. All formats are audited.
- Added a customer statement view reached from the customer debt report and export controls. Cross-company denial, CSRF, accounting reconciliation, CSV escaping and audit generation are covered by tests.
- No changes to V1–V9 migrations, payment lifecycle, existing company data or deployment. Production host controls, operational recovery, evidence policy and other outstanding work remain open.

### Production-readiness branch: additional export formats and administration read controls (2027-01-01)

- Added native XLSX and PDF output using Apache POI and PDFBox. XLSX stores text cells, preserving exact decimal and identifier text and preventing spreadsheet formula execution. PDF wraps cells, uses a bundled OFL Noto Sans font, and rejects unrenderable characters rather than silently replacing them. The CSV/XLSX row limit is 2,000; PDF is 500. The same company permissions, CSRF, snapshot and audit rules apply to every format.
- Payment reference check is advisory: compare trimmed case-insensitive references within the addressed company, require PAYMENT_RECORD, never expose another company's records, and warn the recorder before creating a second payment. Blank cash references remain permitted. The warning is not a transactional uniqueness guarantee; idempotency remains the authoritative retry safeguard. No change to payment lifecycle or financial invariants.
- Company audit log is read-only and deliberately minimized: action, actor, date, entity type and identifier. Access requires both USER_MANAGE and REPORT_VIEW. No raw snapshots, reasons, request bodies or global audit events are exposed. No new permission grants; granting other roles access or logging all privileged reads remains a separate policy decision.
- Full 185 backend tests passed against new disposable PostgreSQL 18.4 with Java 21; 66 frontend tests, typecheck and production build passed. The production npm dependency audit reported zero known vulnerabilities at check time (not a broader security certification).
