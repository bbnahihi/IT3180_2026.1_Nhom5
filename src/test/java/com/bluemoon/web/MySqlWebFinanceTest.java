package com.bluemoon.web;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.BankTransactionRepository;
import com.bluemoon.dao.ResidentNoticeRepository;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.ResidentNotice;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlWebFinanceTest {
    private static final String PASSWORD = "FinanceQaExample123";

    @Test
    void scopedPagesAuditedPostingsAndSimulatedNotices() throws Exception {
        String url = System.getenv("BLUEMOON_IT_WEBFINANCE_DB_URL");
        assumeTrue(url != null && url.endsWith("/webfinance_qa"));
        var db = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        var repo = new AppRepository(db);
        new DatabaseBootstrap(db).initialize();
        assertFalse(repo.hasUsers(), "Requires an empty webfinance_qa schema");
        try (var connection = db.openConnection(); var sql = connection.createStatement()) {
            sql.executeUpdate("""
                    INSERT INTO apartments(code,household_code,area_m2,household_name,contact_phone,move_in_date)
                    WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM seq WHERE n<26)
                    SELECT CONCAT('A',n+100),CONCAT('H',n),50,'QA','0900000000','2020-01-01' FROM seq ORDER BY n
                    """);
        }
        String hash = BCrypt.hashpw(PASSWORD, BCrypt.gensalt(4));
        repo.createUser("staff", hash, "QA Staff", Role.ACCOUNTANT, null, "staff@example.test", null);
        repo.createUser("admin", hash, "QA Admin", Role.ADMIN, null, "admin@example.test", null);
        repo.createUser("resident", hash, "QA Resident", Role.RESIDENT, 1L, "resident@example.test", null);
        try (var connection = db.openConnection(); var sql = connection.createStatement()) {
            sql.executeUpdate("INSERT INTO fee_types(code,name,required,calculation_basis) VALUES ('F','Fee <qa>',TRUE,'FIXED'), ('G','Gift',FALSE,'VOLUNTARY')");
            sql.executeUpdate("INSERT INTO fee_rates(fee_type_id,unit_price,effective_from,created_by) VALUES (1,100,'2025-01-01',1)");
        }
        try (var app = new WebApp(db, 0, true)) {
            int port = app.start();
            var staff = new Browser(port, "staff");
            var admin = new Browser(port, "admin");
            var resident = new Browser(port, "resident");
            staff.issue(Map.of("period", "2025-01", "issueDate", "2025-01-01", "dueDate", "2025-01-15"));
            String period = String.valueOf(repo.listBillingPeriods().getFirst().id());
            String charge = String.valueOf(repo.listCharges(null, "A101").getFirst().id());
            String ledger = "/billing?periodId=" + period;
            assertFalse(staff.get(ledger).contains(">A126<"));
            assertTrue(staff.get(ledger + "&page=2").contains(">A126<"));
            assertTrue(staff.get("/debts?overdue=3&page=2").contains(">A126<"));
            assertEquals(28, staff.get("/debts?overdue=3&format=csv").lines().count());
            assertFalse(resident.get(ledger).contains(">A102<"));
            assertEquals(3, resident.get("/billing?format=csv").lines().count());
            assertEquals(403, resident.post("/billing/close", Map.of()));
            assertEquals(403, admin.post("/billing/close", Map.of()));
            assertEquals(403, staff.post("/billing/reopen", Map.of()));
            staff.save("/billing/close", Map.of("periodId", period, "scope", "year", "reason", "Incomplete"));
            assertFalse(repo.listBillingPeriods().getFirst().closed());
            staff.save("/billing/close", Map.of("periodId", period, "scope", "month", "reason", "Check <QA>"));
            assertTrue(repo.listBillingPeriods().getFirst().closed());
            assertTrue(admin.get(ledger).contains("Check &lt;QA&gt;"));
            assertFalse(resident.get(ledger).contains("Check &lt;QA&gt;"));
            var payment = Map.of("chargeId", charge, "expectedBalance", "100", "amount", "60", "payerName", "QA",
                    "paidOn", "2025-01-02", "method", "CASH", "reference", "TEST-PAY");
            staff.save("/payments/record", payment);
            assertTrue(repo.listPayments("").isEmpty());
            admin.save("/billing/reopen", Map.of("periodId", period, "reason", "Review"));
            assertEquals(2, repo.periodHistory(Long.parseLong(period)).size());
            var unconfirmed = new java.util.HashMap<>(payment);
            unconfirmed.put("amount", "110");
            staff.save("/payments/record", unconfirmed);
            assertTrue(repo.listPayments("").isEmpty());
            staff.save("/payments/record", payment);
            var stale = new java.util.HashMap<>(payment);
            stale.put("reference", "TEST-STALE");
            stale.put("amount", "10");
            staff.save("/payments/record", stale);
            assertEquals(1, repo.listPayments("").size());
            var notices = new ResidentNoticeRepository(db);
            staff.save("/notices/send", Map.of("period", period, "kind", "FEE_NOTICE", "apartment_1", "on", "email", "on"));
            var email = notices.emailHistory().getFirst();
            assertEquals(ResidentNotice.EmailStatus.SIMULATED, email.status());
            assertTrue(email.body().contains("Còn phải nộp lúc gửi 40 VND"));
            verifyNoticeTabs(staff, admin, resident, period);
            String report = staff.get("/reports?month=2025-01");
            assertTrue(report.contains("<progress") && report.contains("2,31%"));
            assertTrue(report.contains("/reports?month=2025-01&amp;format=xlsx"));
            assertTrue(report.contains("/reports?month=2025-01&amp;format=annual"));
            assertTrue(resident.get("/statement?year=2025&format=pdf").startsWith("%PDF-"));
            String receipt = String.valueOf(repo.listPayments("").getFirst().id());
            String path = "/payments/receipt?paymentId=" + receipt;
            var correction = Map.of("paymentId", receipt, "kind", "VOID", "reason", "Wrong account",
                    "idempotencyKey", field(staff.get(path), "idempotencyKey"));
            assertEquals(403, admin.post("/payments/correct", correction));
            staff.save("/payments/correct", correction);
            staff.save("/payments/correct", correction);
            assertFalse(staff.get(path).contains("action=\"/payments/correct\""));
            assertEquals(3, staff.get(path + "&format=csv").lines().count());
            assertTrue(admin.get("/reports?month=2025-01&format=annual").startsWith("%PDF-"));
            assertTrue(staff.get("/utilities?format=csv").contains("sep=,"));

            String csv = "reference,date,amount,payer,description\nGIFT-1,2025-01-03,10,QA,Gift";
            assertEquals(403, resident.upload(csv, resident.csrf));
            assertEquals(403, staff.upload(csv, "invalid"));
            assertEquals(422, staff.upload("invalid", staff.csrf));
            assertEquals(413, staff.upload("x".repeat(5 * 1024 * 1024 + 1), staff.csrf));
            assertEquals(403, admin.status("/notices/pending"));
            assertEquals(403, resident.status("/dashboard/today"));
            assertTrue(new BankTransactionRepository(db).list().isEmpty());
            staff.save("/bank/import", Map.of("csv", csv));
            var bank = new BankTransactionRepository(db);
            String transaction = String.valueOf(bank.list().getFirst().id());
            String candidates = staff.get("/bank?transaction=" + transaction + "&q=A126");
            assertTrue(candidates.contains("A126"));
            assertFalse(candidates.contains("A101"));
            staff.save("/contributions/record", Map.of("fundId", "2", "apartmentId", "1", "amount", "10",
                    "receivedOn", "2025-01-03", "method", "BANK_TRANSFER", "reference", "GIFT-1"));
            assertTrue(resident.get("/contributions?format=csv").contains("GIFT-1"));
            assertEquals(403, admin.post("/bank/contribution", Map.of("transaction", transaction)));
            staff.save("/bank/contribution", Map.of("transaction", transaction));
            assertNotNull(bank.list().getFirst().contributionId());
            assertEquals(1, repo.listPayments("").size());
            verifyBankTabs(staff);

            String history = resident.get("/notices");
            assertTrue(history.contains("id=\"emergency\""), "A resident already on the inbox must receive new emergency alerts");
            assertTrue(history.contains("Fee &lt;qa&gt;, Mức cố định"));
            assertTrue(history.contains("Còn phải nộp lúc gửi 40 VND"), "Voiding the payment must preserve the notice");
            assertEquals(email.body(), notices.emailHistory().getFirst().body());
            assertEquals(403, staff.post("/notices/emergency", Map.of()));
            admin.save("/notices/emergency", Map.of("message", "Alert <qa>"));
            String alerts = resident.get("/notices");
            assertTrue(alerts.contains("Alert &lt;qa&gt;"));
            resident.save("/notices/acknowledge", Map.of("noticeId", field(alerts, "noticeId")));
            assertTrue(resident.get("/notices").contains(">Đã đọc</td>"));
            assertTrue(notices.emergencies(3L, true).isEmpty());
            verifyCampaign(staff, admin, resident, repo);
            verifyOperations(staff, admin, resident, repo, notices, bank, charge);
            assertAll(() -> verifyCardLock(staff, admin, resident),
                    () -> verifyFloorMap(admin, resident),
                    () -> {
                        var campaign = repo.listContributionFunds().stream().filter(f -> !f.legacy()).findFirst().orElseThrow();
                        assertTrue(staff.get("/contributions?fundId=" + campaign.feeTypeId()).contains("70 đ"));
                        assertTrue(resident.get("/contributions").contains("80 đ"));
                    });
            verifyNoticePagination(db, staff);
        }
    }

    private void verifyNoticePagination(Database db, Browser staff) throws Exception {
        try (var connection = db.openConnection(); var sql = connection.createStatement()) {
            sql.executeUpdate("""
                    INSERT INTO apartments(code,household_code,area_m2,household_name,contact_phone,move_in_date)
                    WITH RECURSIVE seq(n) AS (SELECT 27 UNION ALL SELECT n+1 FROM seq WHERE n<126)
                    SELECT CONCAT('A',n+100),CONCAT('H',n),50,'QA','0900000000','2020-01-01' FROM seq
                    """);
        }
        staff.issue(Map.of("period", "2025-03", "issueDate", "2025-03-01", "dueDate", "2025-03-15"));
        String composer = staff.get("/notices?page=2");
        assertTrue(composer.contains("Trang 2/6, 126 kết quả"));
        assertFalse(composer.contains("aria-label=\"Căn hộ nhận thông báo\" data-paginate"));
        assertEquals(25, composer.split("Gửi đến A").length - 1);
    }

    private void verifyNoticeTabs(Browser staff, Browser admin, Browser resident, String period) throws Exception {
        String composer = staff.get("/notices");
        assertTrue(composer.contains("/notices?tab=email") && composer.contains("name=\"email\""));
        assertFalse(staff.get("/notices?period=" + period + "&kind=DEBT_REMINDER").contains("name=\"email\""));
        String emails = admin.get("/notices?tab=email");
        assertTrue(emails.contains("resident@example.test") && emails.contains("Gửi giả lập"));
        assertTrue(emails.contains("Còn phải nộp lúc gửi 40 VND") && emails.contains("Fee &lt;qa&gt;"));
        assertFalse(emails.contains("action=\"/notices/send\""));
        String sent = staff.get("/notices?tab=history");
        assertTrue(sent.contains("Còn phải nộp lúc gửi 40 VND"));
        assertFalse(sent.contains("resident@example.test"));
        assertFalse(resident.get("/notices").contains("/notices?tab=email"));
        assertEquals(403, resident.status("/notices?tab=email"));
        assertEquals(403, staff.status("/notices?tab=emergency"));
        assertTrue(admin.get("/notices?tab=emergency").contains("action=\"/notices/emergency\""));
    }

    private void verifyBankTabs(Browser staff) throws Exception {
        String pending = staff.get("/bank");
        var file = Pattern.compile("<input [^>]*id=\"bank-csv-file\"[^>]*>").matcher(pending);
        assertTrue(file.find());
        assertTrue(file.group().contains("type=\"file\"") && file.group().contains("accept=\".csv\""));
        assertFalse(file.group().contains("name="));
        assertTrue(pending.contains("id=\"bank-csv-status\"") && pending.contains("<textarea name=\"csv\""));
        assertTrue(pending.contains("/bank?tab=variance") && pending.contains("name=\"pending\" checked"));
        assertFalse(pending.contains("GIFT-1"));
        assertTrue(staff.get("/bank?filtered=on").contains("GIFT-1"));
        String check = staff.get("/bank?tab=variance");
        assertTrue(check.contains("name=\"month\""));
        assertFalse(check.contains("action=\"/bank/import\""));
        String compared = staff.get("/bank?tab=variance&month=2025-01");
        assertTrue(compared.contains("Hai tổng bằng nhau") && compared.contains("1 giao dịch · 10 ₫"));
        assertTrue(staff.get("/bank?month=2024-12").contains("Chưa có sao kê để so sánh"));
    }

    private void verifyCardLock(Browser staff, Browser admin, Browser resident) throws Exception {
        admin.save("/cards/issue", Map.of("apartment", "1", "code", "QA-CARD"));
        var lock = Map.of("card", "1", "original", "ACTIVE", "status", "LOCKED");
        assertEquals(403, staff.post("/cards/status", lock));
        assertEquals(403, resident.post("/cards/status", lock));
        admin.save("/cards/status", lock);
        assertTrue(admin.get("/cards").contains("Tạm khóa"));
        admin.save("/cards/status", Map.of("card", "1", "original", "LOCKED", "status", "ACTIVE"));
        assertFalse(admin.get("/cards").contains("Tạm khóa"));
    }

    private void verifyFloorMap(Browser admin, Browser resident) throws Exception {
        String floor = admin.get("/apartments?floor=1&q=A101");
        assertTrue(floor.contains("Sơ đồ theo tầng"));
        assertTrue(floor.contains("/apartments?edit=1\">A101"));
        assertFalse(floor.contains("A102"));
        assertFalse(resident.get("/apartments").contains("/apartments?edit="));
        assertFalse(admin.get("/apartments?floor=2").contains("/apartments?edit=1\""));
    }

    private void verifyCampaign(Browser staff, Browser admin, Browser resident, AppRepository repo) throws Exception {
        staff.save("/contributions/campaign", Map.of("code", "SPRING", "name", "Spring QA",
                "startDate", "2025-02-01", "endDate", "2025-02-28"));
        var fund = repo.listContributionFunds().stream().filter(f -> f.code().equals("SPRING")).findFirst().orElseThrow();
        String id = Long.toString(fund.feeTypeId());
        String action = "/contributions/active";
        assertTrue(staff.get("/contributions").contains("action=\"" + action + "\""));
        var stop = Map.of("fundId", id, "active", "false");
        assertEquals(403, resident.post(action, stop));
        assertEquals(403, admin.post(action, stop));
        var gift = Map.of("fundId", id, "apartmentId", "1", "amount", "35", "receivedOn", "2025-02-28", "method", "CASH");
        staff.save("/contributions/record", gift);
        staff.save(action, stop);
        staff.save("/contributions/record", gift);
        assertEquals(1, repo.listContributions(fund.feeTypeId(), null).size());
        staff.save(action, Map.of("fundId", "1", "active", "false"));
        assertTrue(repo.listFeeTypes().stream().anyMatch(f -> f.id() == 1 && f.active()));
        staff.save(action, Map.of("fundId", id, "active", "true"));
        assertTrue(repo.listContributionFunds().contains(fund));
        staff.save("/contributions/record", gift);
        assertEquals(2, repo.listContributions(fund.feeTypeId(), null).size());
    }

    private void verifyOperations(Browser staff, Browser admin, Browser resident, AppRepository repo,
                                  ResidentNoticeRepository notices, BankTransactionRepository bank, String charge) throws Exception {
        admin.save("/fees/create", Map.of("code", "PARK", "name", "Parking QA", "basis", "FIXED",
                "price", "10", "effectiveFrom", "2025-02-01"));
        var fee = repo.listFeeTypes().stream().filter(f -> f.code().equals("PARK")).findFirst().orElseThrow();
        String id = String.valueOf(fee.id());
        staff.save("/fees/rate", Map.of("feeId", id, "price", "10000,25", "effectiveFrom", "2025-02-15"));
        assertTrue(staff.get("/fees").contains("10.000,25 đ"));
        staff.save("/fees/rate", Map.of("feeId", id, "price", "20", "effectiveFrom", "2025-03-01"));
        admin.save("/fees/active", Map.of("feeId", id));
        assertTrue(repo.listFeeTypes().stream().anyMatch(f -> f.id() == fee.id() && !f.active() && f.unitPrice().intValueExact() == 20));
        staff.save("/utilities/save", Map.of("period", "2025-02", "apartmentId", "1", "amount", "150",
                "type", "WATER", "provider", "Test utility"));
        var bill = repo.listUtilityBills().getFirst();
        assertEquals(150, bill.amount().intValueExact());
        staff.save("/utilities/delete", Map.of("billId", Long.toString(bill.id())));
        assertTrue(repo.listUtilityBills().isEmpty());
        staff.save("/expenses/save", Map.of("date", "2025-02-03", "category", "Cleaning", "description", "QA hallway", "amount", "350"));
        assertTrue(staff.get("/expenses").contains("QA hallway"));
        String edit = "/expenses?edit=1";
        String initialVersion = field(staff.get(edit), "version");
        var form = new java.util.HashMap<>(Map.of("expense", "1", "version", initialVersion, "date", "2025-02-03",
                "category", "Cleaning", "description", "QA hallway", "amount", "400"));
        staff.save("/expenses/save", form);
        form.put("version", field(staff.get(edit), "version"));
        form.put("amount", "350");
        staff.save("/expenses/save", form);
        assertNotEquals(initialVersion, field(staff.get(edit), "version"));
        form.put("version", initialVersion);
        form.put("amount", "500");
        staff.save("/expenses/save", form);
        assertTrue(staff.get("/expenses").contains("Khoản chi đã thay đổi"));
        String oneDay = staff.get("/expenses?from=2025-02-03&to=2025-02-03");
        assertTrue(oneDay.contains("QA hallway") && oneDay.contains("350 ₫"));
        assertTrue(oneDay.contains("Tổng chi"));
        assertFalse(staff.get("/expenses?from=2025-02-04").contains("QA hallway"));
        assertFalse(staff.get("/expenses?to=2025-02-02").contains("QA hallway"));
        String changes = staff.get("/expenses?history=1");
        assertTrue(changes.contains("400 ₫") && changes.contains("350 ₫"));
        assertFalse(changes.contains("500 ₫"));
        String range = "from=2025-02-03&amp;to=2025-02-03";
        assertTrue(oneDay.contains("/expenses?edit=1&amp;" + range));
        assertTrue(staff.get("/expenses?history=1&from=2025-02-03&to=2025-02-03").contains("/expenses?" + range));
        staff.save("/expenses/save", Map.of("date", "2025-02-04", "category", "Cleaning", "description", "QA stairs", "amount", "1.200.000"));
        staff.save("/expenses/save", Map.of("date", "2025-02-04", "category", "Cleaning", "description", "Invalid grouping", "amount", "1.20.000"));
        String grouped = staff.get("/expenses?from=2025-02-04");
        assertTrue(grouped.contains("QA stairs") && grouped.contains("1.200.000 ₫"));
        assertFalse(grouped.contains("Invalid grouping"));
        String deficit = staff.get("/reports?month=2025-02");
        assertTrue(deficit.contains("-1.200.280 ₫") && !deficit.contains("<progress"));
        assertTrue(Pattern.compile("<rect x=\"-1200280(?:\\.0+)?\"[^>]*width=\"1200280(?:\\.0+)?\"").matcher(deficit).find(),
                "A net loss must extend to the left of the zero baseline");
        staff.save("/notices/schedule", Map.of("days", "14", "enabled", "on"));
        assertTrue(notices.schedule().enabled());
        assertNotNull(notices.schedule().lastRun(), "Saving an enabled schedule must check for due reminders immediately");
        assertTrue(staff.get("/notices?tab=schedule").contains("name=\"enabled\" checked"));
        assertEquals(14, notices.schedule().intervalDays());
        staff.save("/notices/schedule", Map.of("days", "7"));
        assertFalse(notices.schedule().enabled());
        staff.save("/bank/import", Map.of("csv", "reference,date,amount,payer,description\nMANUAL-1,2025-01-04,25,QA,Manual"));
        long tx = bank.list().stream().filter(t -> t.pending()).findFirst().orElseThrow().id();
        staff.save("/bank/match", Map.of("transaction", String.valueOf(tx), "charge", charge + ":100"));
        assertTrue(bank.list().stream().anyMatch(t -> t.id() == tx && t.paymentId() != null));
        for (String choice : java.util.List.of("reject", "confirm")) {
            resident.save("/transfers/submit", Map.of("chargeId", charge, "amount", "15", "payerName", "QA",
                    "transferredOn", "2025-01-05", "reference", "QA-" + choice));
            if (choice.equals("confirm")) {
                staff.save("/bank/import", Map.of("csv", "reference,date,amount,payer,description\nQA-confirm,2025-01-05,15,QA,BM" + charge));
                String hint = "Sao kê xác nhận báo chuyển khoản này";
                assertTrue(staff.get("/bank?pending=on").contains(hint));
                assertTrue(staff.get("/transfers").contains(hint));
                assertFalse(resident.get("/transfers").contains(hint));
                assertTrue(repo.listPayments("QA-confirm").isEmpty());
            }
            String submission = field(staff.get("/transfers"), "submissionId");
            assertEquals(403, resident.post("/transfers/" + choice, Map.of("submissionId", submission)));
            if (choice.equals("reject")) {
                staff.save("/transfers/reject", Map.of("submissionId", submission, "reason", "QA incorrect detail"));
                assertTrue(resident.get("/transfers").contains("QA incorrect detail"));
            } else {
                var statement = bank.list().stream().filter(t -> t.input().reference().equals("QA-confirm")).findFirst().orElseThrow();
                var confirm = Map.of("submissionId", submission, "transaction", String.valueOf(statement.id()));
                staff.save("/transfers/confirm", confirm);
                staff.save("/transfers/confirm", confirm);
                assertTrue(bank.list().stream().anyMatch(t -> t.id() == statement.id() && t.paymentId() != null));
                assertEquals(1, repo.listPayments("QA-confirm").size());
            }
        }
        resident.save("/transfers/submit", Map.of("chargeId", charge, "amount", "60", "payerName", "QA",
                "transferredOn", "2025-01-06", "reference", "QA-paid"));
        String paid = field(staff.get("/transfers"), "submissionId");
        staff.save("/transfers/confirm", Map.of("submissionId", paid));
        long receipt = repo.listPayments("QA-paid").getFirst().id();
        staff.save("/bank/import", Map.of("csv", "reference,date,amount,payer,description\nQA-bank,2025-01-06,60,QA,BM" + charge));
        String pending = staff.get("/bank?pending=on");
        assertTrue(pending.contains("Ghép với phiếu đã thu") && pending.contains("Đã thu theo phiếu #" + receipt));
        staff.save("/transfers/confirm", Map.of("submissionId", field(pending, "submissionId"), "transaction", field(pending, "transaction")));
        assertTrue(bank.list().stream().anyMatch(t -> t.input().reference().equals("QA-bank") && t.paymentId() == receipt));
        assertTrue(repo.listPayments("QA-bank").isEmpty());
        staff.save("/bank/import", Map.of("csv", "reference,date,amount,payer,description\nEXCESS,2025-01-07,150,QA,Manual"));
        long excess = bank.list().stream().filter(t -> t.input().reference().equals("EXCESS")).findFirst().orElseThrow().id();
        assertTrue(staff.get("/bank?transaction=" + excess + "&q=A102").contains("50 ₫ nộp trước"));
        assertTrue(staff.get("/bank?transaction=" + excess + "&q=A101").contains("chỉ ghép với phiếu đã ghi"));
        assertTrue(staff.get("/bank?month=2025-01").contains("Tiền vào trên sao kê cao hơn 150 ₫"));
    }

    @Test
    void approvedAutomaticInterestIsPostedOnceAtIssueExceptWaivedDebt() throws Exception {
        String url = System.getenv("BLUEMOON_IT_AUTOLATE_DB_URL");
        assumeTrue(url != null && url.endsWith("/autolate_qa"));
        var db = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(db).initialize();
        var repo = new AppRepository(db);
        String hash = BCrypt.hashpw(PASSWORD, BCrypt.gensalt(4));
        repo.createUser("admin", hash, "QA Admin", Role.ADMIN, null, "admin@example.test", null);
        repo.createUser("staff", hash, "QA Staff", Role.ACCOUNTANT, null, "staff@example.test", null);
        try (var conn = db.openConnection(); var sql = conn.createStatement()) {
            sql.executeUpdate("INSERT INTO apartments(code,household_code,area_m2,household_name,contact_phone,move_in_date) VALUES "
                    + "('A1','H1',50,'QA','0900000000','2020-01-01'),('A2','H2',50,'QB','0900000001','2020-01-01')");
        }
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var month = java.time.YearMonth.from(today);
        var old = month.minusMonths(1);
        try (var app = new WebApp(db, 0, true)) {
            int port = app.start();
            var admin = new Browser(port, "admin");
            var staff = new Browser(port, "staff");
            admin.save("/fees/create", Map.of("code", "SERVICE", "name", "Phí dịch vụ", "basis", "PER_M2",
                    "price", "20000", "effectiveFrom", "2020-01-01"));
            staff.issue(Map.of("period", old.toString(), "issueDate", old.atDay(1).toString(),
                    "dueDate", today.minusDays(12).toString()));
            var policy = Map.of("fee", "1", "start", today.minusDays(30).toString(), "rate", "3.65", "grace", "2",
                    "reference", "QA policy", "automatic", "on");
            assertEquals(403, staff.post("/late-fees/enable", policy));
            admin.save("/late-fees/enable", policy);
            String preview = staff.get("/late-fees");
            staff.save("/late-fees/waive", Map.of("source", field(preview, "source"), "token", field(preview, "token"), "reason", "QA waiver"));
            var issue = Map.of("period", month.toString(), "issueDate", today.toString(), "dueDate", month.atEndOfMonth().toString());
            var confirmed = staff.preview(issue);
            var forecast = repo.previewPeriod(today, month.atEndOfMonth());
            assertEquals(3, forecast.chargeCount());
            assertEquals(2001000, forecast.totalAmount().intValueExact());
            assertEquals(forecast.token(), confirmed.get("preview"));
            staff.save("/billing/issue", confirmed);
            var issued = repo.listBillingPeriods().getFirst();
            assertEquals(3, issued.chargeCount());
            assertEquals(2001000, issued.totalAmount().intValueExact());
            assertEquals(3, repo.listCharges(issued.id(), "").size());
            String projections = staff.get("/late-fees");
            assertTrue(projections.contains("href=\"/late-fees?tab=history\""));
            assertFalse(projections.contains("QA waiver"));
            String history = staff.get("/late-fees?tab=history");
            assertTrue(history.contains("QA waiver"));
            assertTrue(history.contains("Tự ghi khi phát hành BM"));
            assertFalse(staff.get("/fees").contains("BM_LATE_SERVICE_"), "Generated interest is not a recurring fee");
            assertTrue(admin.get("/late-fees").contains("name=\"automatic\""));
            var future = month.plusMonths(1);
            assertEquals(2, repo.issuePeriod(future.getYear(), future.getMonthValue(), future.atDay(1), future.atEndOfMonth(), 2).chargeCount());
        }
    }

    @Test
    void octoberAndNovemberAcceptanceScenarios() throws Exception {
        String url = System.getenv("BLUEMOON_IT_SCENARIO_DB_URL");
        assumeTrue(url != null && url.endsWith("/scenario_qa"));
        var db = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(db).initialize();
        var repo = new AppRepository(db);
        repo.createUser("staff", BCrypt.hashpw(PASSWORD, BCrypt.gensalt(4)), "QA Staff", Role.ACCOUNTANT, null, "staff@example.test", null);
        try (var conn = db.openConnection(); var sql = conn.prepareStatement("""
                INSERT INTO apartments(code,household_code,area_m2,household_name,contact_phone,move_in_date)
                VALUES (?,?,?,'QA','0900000000','2020-01-01')
                """)) {
            int index = 101;
            for (String area : java.util.List.of("48", "52.50", "65", "70", "78.50", "86.25", "92", "105.50")) {
                sql.setString(1, "A" + index);
                sql.setString(2, "HK-000" + index++);
                sql.setBigDecimal(3, new java.math.BigDecimal(area));
                sql.executeUpdate();
            }
        }
        try (var app = new WebApp(db, 0, true)) {
            var staff = new Browser(app.start(), "staff");
            for (String code : java.util.List.of("SERVICE", "MANAGEMENT")) {
                staff.save("/fees/create", Map.of("code", code, "name", code, "basis", "PER_M2",
                        "price", code.equals("SERVICE") ? "10000" : "7000", "effectiveFrom", "2026-01-01"));
            }
            var issue = Map.of("period", "2026-10", "issueDate", "2026-10-01", "dueDate", "2026-11-15");
            var confirmed = staff.preview(issue);
            assertTrue(repo.listBillingPeriods().isEmpty());
            staff.save("/billing/issue", confirmed);
            staff.save("/billing/issue", confirmed);
            assertTrue(staff.get("/billing").contains("Kỳ thu tháng 10/2026 đã được phát hành."));
            assertEquals(1, repo.listBillingPeriods().size());
            var october = repo.listBillingPeriods().getFirst();
            assertEquals(16, october.chargeCount());
            assertEquals(10161750, october.totalAmount().intValueExact());
            var first = repo.listCharges(october.id(), "A101");
            assertTrue(first.stream().anyMatch(c -> c.amount().intValueExact() == 336000));
            long a = first.stream().filter(c -> c.feeName().equals("SERVICE")).findFirst().orElseThrow().id();
            long b = repo.listCharges(october.id(), "A102").stream().filter(c -> c.feeName().equals("SERVICE")).findFirst().orElseThrow().id();
            collect(staff, a, "480000", "10.000", "CASH");
            assertTrue(repo.listPayments("QA-10.000").isEmpty());
            collect(staff, a, "480000", "100000", "CASH");
            assertTrue(repo.listCharges(october.id(), "A101").stream().anyMatch(c -> c.id() == a && c.balance().intValueExact() == 380000));
            collect(staff, a, "380000", "380000", "BANK_TRANSFER");
            collect(staff, b, "525000", "600000", "CASH");
            var debts = repo.listHouseholdDebts(october.id());
            assertEquals(9156750, debts.stream().mapToInt(d -> d.balance().intValueExact()).sum());
            assertTrue(debts.stream().anyMatch(d -> d.apartmentCode().equals("A102") && d.creditBalance().intValueExact() == 75000));
            assertTrue(staff.get("/billing/preview?periodId=" + october.id()).contains("quá hạn nộp"));
            staff.issue(Map.of("period", "2026-11", "issueDate", "2026-11-01", "dueDate", "2027-01-15"));
            var november = repo.listBillingPeriods().getFirst();
            assertEquals(11, november.month());
            assertTrue(repo.listHouseholdDebts(november.id()).stream().anyMatch(d -> d.apartmentCode().equals("A102")
                    && d.balance().intValueExact() == 817500 && d.creditBalance().signum() == 0));
            assertEquals(9156750, repo.listHouseholdDebts(october.id()).stream().mapToInt(d -> d.balance().intValueExact()).sum());
            var request = HttpRequest.newBuilder(staff.origin.resolve("/reports?month=2026-10&format=xlsx")).GET().build();
            var response = staff.client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var input = response.body(); var workbook = org.apache.poi.ss.usermodel.WorkbookFactory.create(input)) {
                var sheet = workbook.getSheet("Công nợ theo căn");
                assertNotNull(sheet);
                assertEquals(8, sheet.getLastRowNum());
                assertEquals("A101", sheet.getRow(1).getCell(0).getStringCellValue());
                assertEquals(336000, sheet.getRow(1).getCell(3).getNumericCellValue());
                assertEquals(367500, sheet.getRow(2).getCell(3).getNumericCellValue());
                double outstanding = 0;
                for (int i = 1; i <= 8; i++) outstanding += sheet.getRow(i).getCell(3).getNumericCellValue();
                assertEquals(9156750, outstanding);
            }
            repo.createUser("admin", BCrypt.hashpw(PASSWORD, BCrypt.gensalt(4)), "QA Admin", Role.ADMIN, null, "admin@example.test", null);
            var admin = new Browser(staff.origin.getPort(), "admin");
            verifyNewHousehold(admin, staff, repo);
            verifyDailyParking(admin, staff, repo, new ResidentNoticeRepository(db));
        }
    }

    private static void verifyDailyParking(Browser admin, Browser staff, AppRepository repo,
                                           ResidentNoticeRepository notices) throws Exception {
        staff.save("/fees/create", Map.of("code", "BIKE", "name", "Xe máy QA", "basis", "PER_MOTORCYCLE",
                "price", "70000", "effectiveFrom", "2026-01-01"));
        admin.save("/fees/create", Map.of("code", "CAR", "name", "Ô tô QA", "basis", "PER_CAR",
                "price", "1000000", "effectiveFrom", "2026-01-01"));
        var car = repo.listFeeTypes().stream().filter(f -> f.code().equals("CAR")).findFirst().orElseThrow();
        staff.save("/fees/rate", Map.of("feeId", String.valueOf(car.id()), "price", "1200000",
                "effectiveFrom", "2026-04-01"));
        staff.save("/fees/rate", Map.of("feeId", String.valueOf(car.id()), "price", "1500000",
                "effectiveFrom", "2026-04-15"));
        admin.save("/vehicles/register", Map.of("apartmentId", "1", "type", "MOTORCYCLE", "plate", "29B1-12345", "registeredFrom", "2026-03-31"));
        admin.save("/vehicles/register", Map.of("apartmentId", "1", "type", "MOTORCYCLE", "plate", "29B1-12346", "registeredFrom", "2026-04-30"));
        admin.save("/vehicles/register", Map.of("apartmentId", "1", "type", "CAR", "plate", "30A-11223", "registeredFrom", "2026-03-31"));
        var april = Map.of("period", "2026-04", "issueDate", "2026-04-01", "dueDate", "2026-05-15");
        var old = staff.preview(april);
        var vehicle = repo.listVehicles().stream().filter(v -> v.licensePlate().equals("30A-11223")).findFirst().orElseThrow();
        admin.save("/vehicles/deactivate", Map.of("id", String.valueOf(vehicle.id()), "stoppedOn", "2026-04-09"));
        admin.save("/vehicles/register", Map.of("apartmentId", "1", "type", "CAR", "plate", "30A-11223", "registeredFrom", "2026-04-20"));
        staff.save("/billing/issue", old);
        assertFalse(repo.listBillingPeriods().stream().anyMatch(p -> p.month() == 4), "Changed vehicle days invalidate the preview");
        staff.issue(april);
        var period = repo.listBillingPeriods().stream().filter(p -> p.month() == 4).findFirst().orElseThrow();
        var charges = repo.listCharges(period.id(), "", 1L);
        var bike = charges.stream().filter(c -> c.feeName().equals("Xe máy QA")).findFirst().orElseThrow();
        var auto = charges.stream().filter(c -> c.feeName().equals("Ô tô QA")).findFirst().orElseThrow();
        assertEquals(2, bike.quantity().intValueExact());
        assertEquals(72333, bike.amount().intValueExact()); // 30 + 1 days
        assertEquals(1, auto.quantity().intValueExact());
        assertEquals(760000, auto.amount().intValueExact()); // 8 + 11 days, one plate
        assertTrue(repo.listCharges(period.id(), "Xe máy QA", 2L).getFirst().amount().signum() == 0);
        var current = repo.listVehicles().stream().filter(v -> v.active() && v.licensePlate().equals("30A-11223")).findFirst().orElseThrow();
        admin.save("/vehicles/deactivate", Map.of("id", String.valueOf(current.id()), "stoppedOn", "2026-04-21"));
        String print = staff.get("/billing/print?periodId=" + period.id());
        assertTrue(print.contains("19 ngày gửi ô tô × 1.200.000 / 30 ngày"));
        assertTrue(print.contains("31 ngày gửi xe máy × 70.000 / 30 ngày"));
        assertTrue(staff.get("/billing/invoice?periodId=" + period.id() + "&apartmentId=1&format=csv").contains("19 ngày gửi ô tô"));
        notices.send(period.id(), java.util.Set.of(1L), ResidentNotice.Kind.FEE_NOTICE, java.time.LocalDate.of(2026, 4, 30), 1);
        assertTrue(notices.list(1L).stream().anyMatch(n -> n.body() != null && n.body().contains("19 ngày gửi ô tô × 1.200.000 / 30 ngày")));
        staff.issue(Map.of("period", "2026-03", "issueDate", "2026-03-01", "dueDate", "2026-04-15"));
        var march = repo.listBillingPeriods().stream().filter(p -> p.month() == 3).findFirst().orElseThrow();
        assertEquals(32258, repo.listCharges(march.id(), "Ô tô QA", 1L).getFirst().amount().intValueExact());
        assertEquals(2258, repo.listCharges(march.id(), "Xe máy QA", 1L).getFirst().amount().intValueExact());
        String invoice = "/billing/invoice?periodId=" + march.id() + "&apartmentId=1";
        for (String path : List.of(invoice, invoice + "&format=csv")) {
            String body = staff.get(path);
            assertTrue(body.contains("1 ngày gửi xe máy × 70.000 / 31 ngày = 2.258 VND"), path);
            assertTrue(body.contains("1 ngày gửi ô tô × 1.000.000 / 31 ngày = 32.258 VND"), path);
        }
    }

    private static void verifyNewHousehold(Browser admin, Browser staff, AppRepository repo) throws Exception {
        var home = Map.of("code", "P0508", "householdCode", "HK-P0508", "areaM2", "80,25", "householdName", "QA",
                "contactPhone", "0900000000", "moveInDate", "2020-01-01", "occupancyStatus", "OCCUPIED", "active", "on");
        assertEquals(403, staff.post("/apartments/save", home));
        var moved = new java.util.HashMap<>(home);
        moved.put("householdMoveInDate", "2026-11-05");
        admin.save("/apartments/save", moved);
        var november = repo.listBillingPeriods().getFirst();
        var fields = Map.of("periodId", Long.toString(november.id()));
        assertTrue(staff.get("/billing?periodId=" + november.id()).contains("Phát hành bổ sung"));
        var supplement = staff.preview(fields);
        assertTrue(repo.listCharges(november.id(), "P0508").isEmpty());
        staff.save("/billing/supplement", supplement);
        staff.save("/billing/supplement", supplement);
        assertEquals(java.util.List.of(486850, 695500), repo.listCharges(november.id(), "P0508").stream()
                .map(c -> c.amount().intValueExact()).sorted().toList());
        staff.save("/billing/delete", Map.of("periodId", fields.get("periodId"), "confirm", "on",
                "chargeCount", String.valueOf(november.chargeCount() + 2)));
        assertEquals(2, repo.listBillingPeriods().size(), "Applied credit prevents deletion");
        var apartment = repo.listApartments().stream().filter(a -> a.code().equals("P0508")).findFirst().orElseThrow();
        assertEquals(5, apartment.floor());
        var person = new java.util.HashMap<>(Map.of("apartmentId", apartment.id().toString(), "fullName", "Chủ hộ QA",
                "dateOfBirth", "1980-01-01", "gender", "FEMALE", "nationalId", "100000021",
                "relationship", "HEAD", "moveInDate", "2020-01-01"));
        admin.save("/residents/save", person);
        person.put("fullName", "Con QA");
        person.put("nationalId", "100000022");
        person.put("dateOfBirth", "2005-01-01");
        person.put("relationship", "CHILD");
        admin.save("/residents/save", person);
        person.put("nationalId", "100000023");
        person.put("relationship", "HEAD");
        admin.save("/residents/save", person);
        assertTrue(admin.get("/residents").contains("Hộ đã có chủ hộ"));
        var members = repo.listResidents(apartment.id());
        assertEquals(2, members.size());
        assertEquals(1, members.stream().filter(r -> r.relationship() == com.bluemoon.model.Domain.HouseholdRelationship.HEAD).count());
        var next = Map.of("period", "2027-01", "issueDate", "2027-01-01", "dueDate", "2027-01-31");
        assertEquals(403, admin.post("/billing/issue", next));
        assertEquals(403, admin.post("/billing/supplement", Map.of()));
        assertEquals(403, admin.post("/billing/delete", Map.of()));
        staff.save("/billing/issue", next);
        assertEquals(2, repo.listBillingPeriods().size());
        staff.issue(next);
        var charges = repo.listCharges(repo.listBillingPeriods().getFirst().id(), "P0508");
        assertEquals(java.util.List.of(561750, 802500), charges.stream().map(c -> c.amount().intValueExact()).sorted().toList());
        String january = Long.toString(repo.listBillingPeriods().getFirst().id());
        staff.save("/billing/delete", Map.of("periodId", january));
        assertEquals(3, repo.listBillingPeriods().size());
        staff.save("/billing/delete", Map.of("periodId", january, "chargeCount", "1", "confirm", "on"));
        assertEquals(3, repo.listBillingPeriods().size(), "An outdated confirmation cannot delete newly added charges");
        String count = field(staff.get("/billing?periodId=" + january), "chargeCount");
        staff.save("/billing/delete", Map.of("periodId", january, "chargeCount", count, "confirm", "on"));
        assertEquals(2, repo.listBillingPeriods().size());
        var oldPreview = staff.preview(next);
        var service = repo.listFeeTypes().stream().filter(f -> f.code().equals("SERVICE")).findFirst().orElseThrow();
        staff.save("/fees/rate", Map.of("feeId", String.valueOf(service.id()), "price", "10000,25",
                "effectiveFrom", "2027-01-01"));
        staff.save("/billing/issue", oldPreview);
        assertEquals(2, repo.listBillingPeriods().size(), "A rate change invalidates the confirmed preview");
        staff.issue(next);
        assertEquals(3, repo.listBillingPeriods().size());
        var reissued = repo.listBillingPeriods().getFirst();
        var updated = repo.listCharges(reissued.id(), "P0508").stream()
                .filter(c -> c.feeName().equals("SERVICE")).findFirst().orElseThrow();
        assertEquals("10000.25", updated.unitPrice().toPlainString());
        assertEquals(802520, updated.amount().intValueExact());
        assertTrue(staff.get("/billing/print?periodId=" + reissued.id()).contains("80,25 m² × 10.000,25"));
    }

    private static void collect(Browser staff, long id, String balance, String amount, String method) throws Exception {
        staff.save("/payments/record", Map.of("chargeId", String.valueOf(id), "expectedBalance", balance, "credit", "on",
                "amount", amount, "paidOn", "2026-10-14", "method", method, "reference", "QA-" + amount, "payerName", "QA"));
    }

    private static String field(String page, String name) {
        var match = Pattern.compile("name=\"" + name + "\" value=\"([^\"]+)\"").matcher(page);
        assertTrue(match.find(), name);
        return match.group(1);
    }

    private static final class Browser {
        private final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        private final URI origin;
        private String csrf;

        Browser(int port, String user) throws Exception {
            origin = URI.create("http://127.0.0.1:" + port);
            csrf = field(get("/login"), "csrf");
            save("/login", Map.of("identifier", user + "@example.test", "password", PASSWORD));
            csrf = field(get("/billing"), "csrf");
        }

        int status(String path) throws Exception {
            return client.send(HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(20)).GET().build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode();
        }

        String get(String path) throws Exception {
            var response = client.send(HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(20)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), path);
            return response.body();
        }

        Map<String, String> preview(Map<String, String> fields) throws Exception {
            String page = get("/billing/preview?" + fields.entrySet().stream()
                    .map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining("&")));
            assertTrue(page.contains("Sẽ tạo ") && page.contains("Tổng phải thu"));
            var confirmed = new java.util.HashMap<>(fields);
            confirmed.put("preview", field(page, "preview"));
            return confirmed;
        }

        void issue(Map<String, String> fields) throws Exception {
            save("/billing/issue", preview(fields));
        }

        void save(String path, Map<String, String> fields) throws Exception {
            assertEquals(303, post(path, fields), path);
        }

        int upload(String csv, String token) throws Exception {
            return client.send(HttpRequest.newBuilder(origin.resolve("/bank/import")).timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "text/csv").header("X-CSRF-Token", token)
                    .POST(HttpRequest.BodyPublishers.ofString(csv)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        }

        int post(String path, Map<String, String> fields) throws Exception {
            String body = fields.entrySet().stream().map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                    .collect(Collectors.joining("&", "csrf=" + csrf + (fields.isEmpty() ? "" : "&"), ""));
            return client.send(HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }
}
