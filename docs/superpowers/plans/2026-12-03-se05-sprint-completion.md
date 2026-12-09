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
- [x] **US-013 / RAW-004 (email):** Send fee notices through a server-side SMTP service. Queue email for active resident accounts of selected apartments, record the outcome and time per attempt, and keep the original in-app notice if SMTP fails. The source requirements allow email or Zalo according to deployment scope.
- [ ] **US-013 (live email acceptance):** Verify delivery with the deployment's approved SMTP provider and sender address.
- [x] **US-018 / PB-018:** UserStory and Product Backlog row 19 require billed, paid, and outstanding amounts by period and apartment, a status filter, updated balances after new payments, and settled households excluded from outstanding debt. PB-018 adds the filter for debt more than three months overdue. `MySqlSprint2BillingTest` covers the cutoff, household scoping, and settlement.
- [x] **US-014 (receipt output):** Export one payment as PDF and print selected payments as a batch. Verify the receipt contents and page order.
- [x] **US-014 (payment notifications):** Show one confirmation per new posted payment in the household inbox, linked by the receipt code. Verify household scoping and duplicate prevention.
- [x] **US-014 (corrections):** Record refunds, voids and allocation adjustments with an audit trail. Verify balances, monthly totals and concurrent retries on MySQL. Verify correction history and saving an adjustment in both JavaFX themes.
- [x] **US-025-026 (desktop):** Expense ledger and monthly income, expense and debt report. Verify cash and recovered amounts against independent fixtures.
- [x] **RAW-013 / PB-026 (phone access):** The responsive HTTPS report shows monthly cash receipts, expenses, and billing-period debt recovery. Administrators and accountants use their BlueMoon accounts. `MySqlFinanceReportServerTest` checks totals and access. A local HTTPS browser smoke test verifies sign-in, month changes, and sign-out at mobile and desktop widths. Phone access in the deployment uses the HTTPS origin configured by operations.
- [x] **US-027 (exports):** Monthly Excel and PDF, plus annual PDF. Verify the exported totals by reopening each file.
- [x] **US-027 / RAW-028 (PDF signing):** Residents can download their household's detailed annual fee statement as a PDF signed by the HTTPS service using a configured PKCS#12 certificate. `MySqlFinanceReportServerTest` checks household scoping, session revocation, staff access boundaries and CMS integrity with a generated test certificate. A local HTTPS browser smoke test verifies sign-in, an empty year, PDF download, and sign-out at 320 px. The desktop annual financial report retains its optional signing path.
- [ ] **US-027 / RAW-028 (electronic seal acceptance):** Download the resident statement from the deployment with the organization's approved certificate and verify the signer and chain of trust in a PDF reader.
- [x] **R-06 (financial screens):** Load the overview, charges, debt and payment history off the JavaFX thread. Verify navigation and repeated search during a delayed MySQL query, followed by loaded and empty states.
- [x] **R-06 (startup and sign-in):** Verify failed startup, retry and login with slow MySQL. Prevent duplicate attempts while keeping the UI responsive.
- [x] **R-06 (finance reports):** Load report periods and monthly and annual figures in the background. Verify delayed loads, timeout and retry, and navigation during annual report preparation.
- [x] **R-06 (remaining database operations):** Move remaining screen loads and writes off the JavaFX thread. Cover delayed requests, retries and duplicate-submit protection in JavaFX smoke checks.
- [x] **R-06 (batch printing):** Lay out one fee notice at a time and spool from a background thread. Verify 24 pages on Microsoft Print to PDF and confirm that the JavaFX animation timer keeps firing. Physical printer output is pending.
- [x] **Desktop acceptance and polish:** Map US-001-031 to the desktop screens and verification evidence below. Exercise navigation at 1366×768 and 1080×700. Update the user guide and record diagram discrepancies. Deployment acceptance remains tracked in the individual increments above.

## Desktop acceptance evidence

The source is `SE_05-W02-UserStory.xlsx`, rows 2-32, from the SE05 workbook set. The JavaFX smoke check opened the main pages for all three roles against local QA fixtures. It checked permission-based navigation, the accountant's payment shortcut with the selected period, resident tabs and the new-request dialog. At 1080×700 the staff dashboard groups its figures into two columns and stacks the debt and payment panels so amounts and actions stay readable. At 1366×768 the staff and resident dashboards and sidebars fit the viewport.

On 2026-12-04, `mvnw.cmd test` passed all 115 tests with no skips against the isolated local MySQL QA container. The billing migration and payment correction tests used fresh fixture schemas in that container. The six-class handoff suite passed all 34 tests. The app also launched through `mvnw.cmd javafx:run`.

| Story | Desktop entry point and criteria | Verification |
| --- | --- | --- |
| US-001 | **Đăng nhập** opens the correct role. Incorrect credentials and locked accounts are rejected. | Three-role JavaFX sign-in and menu checks, `MySqlAccountLifecycleTest`, `MySqlBillingFlowTest`. |
| US-002 | **Tài khoản & phân quyền** creates unique logins, assigns roles and locks or unlocks access. Existing sessions expire on lock or role change. | `AuthorizationTest`, `MySqlAccountLifecycleTest`, account checks in `MySqlBillingFlowTest`. |
| US-003 | **Căn hộ** stores and edits a unique apartment code, location, area and household contact. | Apartment checks in the disposable-schema `MySqlBillingFlowTest`, snapshot and contact checks in `MySqlSprint2BillingTest`. |
| US-004 | **Nhân khẩu** stores identity and household membership. Moving out records a date and preserves the prior household record. | `ResidentDirectoryTest` and resident checks in the disposable-schema `MySqlBillingFlowTest`. |
| US-005 | **Biến động cư trú** records a valid residence status and effective dates. **Nhân khẩu** filters on the status in effect today. | `ResidenceChangeServiceTest`, `ResidentDirectoryTest`. |
| US-006 | **Nhân khẩu** searches by apartment or name and filters by status. **Xóa lọc** restores the current list. | `ResidentDirectoryTest` checks query results and cleared filters. JavaFX smoke check opens the page. |
| US-007 | **Nhân khẩu → Xuất Excel** writes the filtered roster with Vietnamese names and intact identity fields. | `ResidentRosterExporterTest` reopens the workbook and checks content and permission. |
| US-008 | **Khoản thu** lets administrators and accountants configure mandatory or voluntary fees, update effective nonnegative rates and retire fee types while keeping history. | `AuthorizationTest`, `FeeRateTest`, `MySqlBillingFlowTest`. |
| US-009 | **Kỳ thu** issues one period per month using rates effective at opening. **Bảng kê** shows the calculated charges before a notice is sent. | `BillingRulesTest`, `MySqlBillingFlowTest`, `MySqlSprint2BillingTest`. |
| US-010 | **Đóng góp → Tạo đợt đóng góp** sets a name and dates for a voluntary campaign without raising mandatory debt. | Campaign and billing assertions in the disposable-schema `MySqlBillingFlowTest`. |
| US-011 | **Đóng góp → Ghi nhận đóng góp** captures actual contributions and dates by apartment. Households can skip payment and the fund total sums posted receipts. | Campaign amount, date and aggregate assertions in the disposable-schema `MySqlBillingFlowTest`. |
| US-012 | **Bảng kê phải thu → Xem bảng kê / In thông báo** shows lines, total, period, due date and apartment. Voluntary funds use a separate ledger. | `FeeNoticePrinterTest`, virtual print, billing and contribution assertions in `MySqlBillingFlowTest`. |
| US-013 | **Thông báo thu phí** sends selected notices to the household inbox. **Mô phỏng email** records a simulated delivery, and **Lịch sử email** shows **Gửi giả lập** with its completion time. | `MySqlResidentNoticeTest` covers permissions, apartment scoping, changed contacts, retries, duplicate prevention and exclusion of simulated rows from the SMTP queue. |
| US-014 | **Thu nợ → Ghi nhận thanh toán** records date, amount and cash or transfer. **Lịch sử thu** finds the receipt and the charge balance updates. | `MySqlBillingFlowTest`, `MySqlSprint2BillingTest`, `MySqlTransferSubmissionTest`, `ReceiptExporterTest`. Corrections have their own disposable-schema `MySqlPaymentCorrectionTest`. |
| US-015 | **Phí & công nợ → Thanh toán → Chuyển khoản** opens VietQR for the selected open charge when bank details are configured. The amount and `BM` reference identify the charge. | `PaymentQrTest` decodes the generated QR. JavaFX smoke check verifies the fallback for missing bank details. |
| US-016 | **Sao kê ngân hàng → Nhập sao kê CSV** matches a stable reference and an eligible amount. Ambiguous rows wait for review. | `BankStatementTest` covers input parsing and references. The existing bank reconciliation increment records MySQL matching and duplicate checks. |
| US-017 | **Sao kê ngân hàng → Ghép khoản thu** links a pending transaction to a chosen charge. The pending filter excludes confirmed rows. | Existing bank reconciliation increment and `MySqlBankVarianceTest` for linked-receipt discrepancies. |
| US-018 | **Công nợ theo hộ** filters by period, apartment and status and shows billed, paid and remaining balances. Settled items leave the overdue list. | `MySqlSprint2BillingTest` checks apartment/period filters, settlement and the aging cutoff. |
| US-019 | **Thông báo thu phí → Gửi thông báo** sends batch reminders for unpaid overdue amounts with period, amount, sender and time. | `MySqlResidentNoticeTest` verifies selection eligibility, scoping and history. |
| US-020 | **Thông báo thu phí → Lịch nhắc nợ** sets the cadence. On a running app, the schedule skips settled balances and guards against duplicate reminders. | `MySqlResidentNoticeTest` exercises cadence, settlements and same-day repeats. |
| US-021 | **Tổng quan** shows current charges and debt for the signed-in household from the same ledger used by accounting. | Resident dashboard smoke check, apartment scoping in `MySqlSprint2BillingTest` and `MySqlTransferSubmissionTest`. |
| US-022 | **Phí & công nợ → Bảng kê phải thu** filters by period, shows status and opens linked payments. **Lịch sử nộp tiền** shows posted transactions. | JavaFX tab and navigation checks, ledger and history cases in `MySqlSprint2BillingTest`, `MySqlTransferSubmissionTest` and `ReceiptExporterTest`. |
| US-023 | **Tổng quan → Gửi yêu cầu mới** or **Yêu cầu của tôi** opens the form. Submitted requests belong to the signed-in account and household and display their status. | JavaFX form and action checks. The disposable-schema `MySqlBillingFlowTest` submits a request and verifies ownership. |
| US-024 | **Yêu cầu - phản ánh** lets administrators update the status and add a response visible in the resident's request list. | Role guard in `AuthorizationTest` and request update, readback and visibility checks in the disposable-schema `MySqlBillingFlowTest`. |
| US-025 | **Sổ chi phí** records and corrects an expense with date, description, category and amount. The report uses the corresponding month. | `ExpenseServiceTest`, `MySqlExpenseCorrectionTest`, `MonthlyFinanceReportTest`. |
| US-026 | **Báo cáo thu-chi** selects a month and shows collected, spent and outstanding amounts and details by category. | `MonthlyFinanceReportTest` checks totals against fixtures. JavaFX smoke check opens the page for both staff roles. The web report reuses the same calculation and month list. `MySqlFinanceReportServerTest` exercises both staff roles. |
| US-027 | **Báo cáo thu-chi** exports monthly Excel or PDF and an annual PDF. **Lịch sử nộp tiền → Sao kê phí cả năm** opens the local export dialog or the HTTPS download page for the signed household statement. | `MonthlyReportExportTest` reopens exports and verifies totals, detail and test-certificate signatures. `MySqlFinanceReportServerTest` verifies the signed download and household scoping. |
| US-028 | **Phương tiện** registers a plate, type, apartment and status. An equivalent active plate is rejected and a deactivated plate can be registered again. | `MySqlSprint2BillingTest` verifies normalized uniqueness and deactivation. |
| US-029 | **Kỳ thu** bills the correct dwelling for active vehicles using separate rates for motorbikes and cars. Issued snapshots stay fixed. | `MySqlSprint2BillingTest` checks both rates and changes in active registrations. |
| US-030 | **Hóa đơn dịch vụ** records electricity, water and internet by dwelling and period. There is one bill per service and the issued statement includes it in debt. | `MySqlSprint2BillingTest` covers unique bill updates, issuance and editing restrictions on published bills. |
| US-031 | **Phí & công nợ → Thanh toán** shows outstanding utilities. A transfer submission remains pending until the accountant confirms it, then the status and debt reflect the payment. | `MySqlTransferSubmissionTest` exercises household visibility, rejected and pending transfers, and exactly one receipt on concurrent confirmation. |

The local use-case diagrams still show **Phát hành kỳ thu** and **Nhập hóa đơn tiện ích** under Ban quản trị. Both operations belong to Kế toán in `MainShell` and the service permission checks. Use the [BlueMoon design guide](../../guides/BLUEMOON_DESIGN.md) and [user guide](../../user-guide/USER_GUIDE.md) for the current role and menu names. The local diagram edits are outside these changes.
