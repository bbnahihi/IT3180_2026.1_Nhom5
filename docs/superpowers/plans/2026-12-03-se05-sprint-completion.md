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
- [ ] **RAW-011:** Reconcile the requested daily proration with the missing workbook criteria for eligible fees, move-in and move-out dates, and temporary absence.
- [x] **US-015:** Generate VietQR for an individual unpaid utility charge, with a stable transfer description and the configured beneficiary.
- [x] **US-016-017:** Import incoming bank transactions from CSV, link unambiguous references to charges and existing receipts, and let accountants resolve unmatched transactions. Verify re-imports, pending transfer conflicts and balance checks on MySQL.
- [ ] **US-013, US-018-020 and US-014 extensions:** Delivery history and reminders, receipts and corrective transactions. Verify side effects and retry behavior and identify external-provider dependencies.
- [x] **US-025-026:** Expense ledger and monthly income, expense and debt report. Verify cash and recovered amounts against independent fixtures.
- [x] **US-027 (exports):** Monthly Excel and PDF, plus annual PDF. Verify the exported totals by reopening each file.
- [ ] **US-027 (electronic seal):** Verify annual PDF signing with an approved certificate configuration.
- [ ] **Acceptance and polish:** Map all available User Story criteria to code and evidence. Close remaining gaps, exercise desktop journeys at supported widths, and check diagrams/docs against the released app.
