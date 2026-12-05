# SE05 Sprint Completion Implementation Plan

> **For agentic workers:** Execute and verify each increment independently. Do not commit the existing local diagram work.

**Goal:** Complete the SE05 backlog and additional CCCD/phone/OTP account recovery, with traceable acceptance evidence for each story.

**Architecture:** Keep JavaFX and MySQL conventions. Put provider credentials and OTP validation in a separate loopback recovery service behind HTTPS. Keep resident-submitted transfers out of the payment ledger until confirmation. Use isolated financial transactions and stable identifiers for retries.

**Tech Stack:** Java 25, JavaFX, MySQL, Maven, JUnit.

**Spec:** `RV.md` (workspace root), `docs/srs/REQUIREMENTS.md`, `docs/qa/SPRINT1_COVERAGE_REVIEW.md`; reconcile missing workbook criteria when the SE05 files are available.

## Global Constraints

- Use only synthetic recipients and local substitutes during testing; no real SMS or financial transfers in tests.
- Do not re-seed, wipe volumes, or overwrite existing records to validate demo fixtures.
- Preserve every unrelated diagram edit. Commit and push each independently verified feature branch increment.
- Evidence must distinguish implemented, automated-test verified, manually verified and blocked by missing provider configuration or criteria.

## Review Focus

- One household has multiple people: require an explicit account-to-person link and the verified phone still matching the assigned account.
- Missing/mismatched identity or repeated OTP submissions: no account-existence disclosure in HTTP responses; expiry, cooldown and attempt limits must survive restart.
- Multiple confirmations of one transfer: only one ledger entry and one balance change.
- Billing after edits: preserve previous statements and do not backfill values as if they were known at issuance.
- Report totals: count posted money and credit applications without counting the same value twice.

## Increments

- [x] **Verified recovery:** Write MySQL tests for mismatched CCCD, valid one-use OTP and attempt exhaustion. Implement administrator-confirmed enrollment, database challenge state, recovery API/SMS adapter, JavaFX flow, and deployment instructions. Rerun local service and MySQL tests.
- [x] **US-028-031:** Prove plate uniqueness and active vehicle counts; verify electrical/water/internet charges at issuance. Implement resident transfer submissions, accountant confirmation/rejection and scoped status. Test duplicate/concurrent confirmation and unchanged debt while pending.
- [x] **US-002:** Add account lifecycle, session revocation and password reset history. Verify active and temporary locks, role changes and administrator/OTP resets on MySQL.
- [x] **R-04:** Preserve apartment identity on issued charges and verify resident scoping after code reuse.
- [x] **Billing corrections:** Keep historical debt scoped by apartment ID, separate the apartment contact from the head of household, show zero-value rows as no charge, and require confirmation before saving an overpayment.
- [x] **RAW-011 / PB-009:** The Client wish list (row 12), Product Backlog (row 10), and Traceability Matrix (row 12) confirm daily proration of the service fee for a household that moves in mid-month. `BillingRulesTest` covers the calculation and rounding. The rule and the treatment of existing records are documented in `docs/guides/NGHIEP_VU.md`.
- [x] **US-015:** Generate VietQR for an individual unpaid utility charge, with a stable transfer description and the configured beneficiary.
- [x] **US-016-017:** Import incoming bank transactions from CSV, link unambiguous references to charges and existing receipts, and let accountants resolve unmatched transactions. Verify re-imports, pending transfer conflicts and balance checks on MySQL.
- [x] **US-013 (in-app), US-019-020:** Send fee notices and overdue reminders to selected households, show delivery history, and schedule recurring in-app reminders. Verify apartment scoping, due dates, cadence, and duplicate prevention.
- [ ] **US-013 (email/Zalo):** UserStory row 14 makes the choice of channel deployment-dependent. The Traceability Matrix links email/Zalo to RAW-004. Live delivery requires the selected provider and its configuration.
- [x] **US-018 / PB-018:** UserStory and Product Backlog row 19 require billed, paid, and outstanding amounts by period and apartment, a status filter, updated balances after new payments, and settled households excluded from outstanding debt. PB-018 adds the filter for debt more than three months overdue. `MySqlSprint2BillingTest` covers the cutoff, household scoping, and settlement.
- [x] **US-014 (receipt output):** Export one payment as PDF and print selected payments as a batch. Verify the receipt contents and page order.
- [x] **US-014 (payment notifications):** Show one confirmation per new posted payment in the household inbox, linked by the receipt code. Verify household scoping and duplicate prevention.
- [x] **US-014 (corrections):** Record refunds, voids and allocation adjustments with an audit trail. Verify balances, monthly totals and concurrent retries on MySQL. Verify correction history and saving an adjustment in both JavaFX themes.
- [x] **US-025-026 (desktop):** Expense ledger and monthly income, expense and debt report. Verify cash and recovered amounts against independent fixtures.
- [ ] **RAW-013 / PB-026 (phone access):** The Client wish list (row 14) requires monthly income, expense, and debt recovery charts on a phone. This requires a mobile or web delivery surface beyond the JavaFX desktop design handoff.
- [x] **US-027 (exports):** Monthly Excel and PDF, plus annual PDF. Verify the exported totals by reopening each file.
- [x] **US-027 / RAW-028 (PDF signing):** Sign annual exports using a configured PKCS#12 certificate. Verify CMS integrity with a generated test certificate and confirm that changes to the signed content invalidate the signature.
- [ ] **US-027 / RAW-028 (electronic seal acceptance):** Verify the issued PDF and signer trust with the organization's approved certificate.
- [x] **R-06 (financial screens):** Load the overview, charges, debt and payment history off the JavaFX thread. Verify navigation and repeated search during a delayed MySQL query, followed by loaded and empty states.
- [x] **R-06 (startup and sign-in):** Verify failed startup, retry and login with slow MySQL. Prevent duplicate attempts while keeping the UI responsive.
- [x] **R-06 (finance reports):** Load report periods and monthly and annual figures in the background. Verify delayed loads, timeout and retry, and navigation during annual report preparation.
- [x] **R-06 (remaining database operations):** Move remaining screen loads and writes off the JavaFX thread. Cover delayed requests, retries and duplicate-submit protection in JavaFX smoke checks.
- [x] **R-06 (batch printing):** Lay out one fee notice at a time and spool from a background thread. Verify 24 pages on Microsoft Print to PDF and confirm that the JavaFX animation timer keeps firing. Physical printer output is pending.
- [ ] **Acceptance and polish:** Map all available User Story criteria to code and evidence. Close remaining gaps, exercise desktop journeys at supported widths, and check diagrams/docs against the released app.
