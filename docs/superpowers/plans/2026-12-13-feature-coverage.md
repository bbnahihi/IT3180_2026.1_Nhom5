# BlueMoon feature coverage implementation plan

**Goal** — Close local JavaFX and web gaps from the 13 December comparison before deployment.

**Architecture** — Keep permissions, dates and ledger changes in the shared Java services. Use the existing server-rendered forms, JavaFX views and exporters. Keep external services simulated.

**Tech stack** — JDK 25, JavaFX 25, Maven, MySQL 8.4, JUnit, Chrome and Edge.

**Spec** — `docs/srs/REQUIREMENTS.md`, `../report/kiem-tra-2026-12-13.md`, `../report/report.md`.

## Global constraints

Use only disposable test databases with `powershell -File .\test-isolated.ps1`. Keep one primary action per screen and Vietnamese labels. No real payments, email or SMS. No deployment, replacement of demo data or mobile app.

## Review focus

A second head requires explicit replacement. A stale edit must leave no history row. A receipt batch must respect access to every payment. Reopening a campaign must retain its original date range and receipts. Automatic late fees require explicit configuration and idempotency.

## Independent changes

- [x] US-003–005, 023–024 and RAW-021. Reproduce `assertEquals(303, duplicate.statusCode())` in `MySqlRecordPagesTest`, verify one head remains. Handle `HouseholdHeadExistsException`, show deactivation effects in `RecordPages`, use the authenticated reporter, correct activation guidance in `HouseholdPages`. Verify the selected departed person and departure date in `ResidentView`.
- [x] US-012, 014–016. Exercise `FeeNoticePrinterTest` and HTTP billing tests with two outstanding charges, a configured QR and forbidden cross-account PDF selections. Use `PaymentQr.reference(long)` in each notice and `BillingPages`, support period print and multi-receipt PDF using existing exporters. Confirm ambiguous combined payments stay manual.
- [x] US-025. In `MySqlExpenseCorrectionTest` check `assertEquals(1, history.size())` after an accepted edit followed by a stale update. Persist before and after, actor and timestamp atomically in `ExpenseRepository`, add non-destructive schema support and scoped history in `FinancePages` and the expense view.
- [x] US-018, 026. Exercise credit CSV and an older month in JavaFX tests. Update `DebtView` export and monthly report selection. Compare totals with web.
- [x] US-010–011. Test a stopped campaign rejects payment, reopening preserves dates, prior payments and permission checks. Update shared contribution service, JavaFX view and web form. Run `MySqlBillingFlowTest` and `MySqlWebFinanceTest`.
- [x] RAW-018. Check documented policy and test default-off, preview, waiver, closed periods and repeated runs before changing late fee behavior. Preserve manual review and require separate opt-in for any automated posting.
- [x] Verify remaining financial HTTP actions against disposable data and update SRS and `docs/qa/QA_TEST_SCENARIO.md`. Run `test-isolated.ps1`, `test-web.ps1` and `node --test cloudflare/proxy.test.js`. Review diff and commit only tested changes to the feature branch.
