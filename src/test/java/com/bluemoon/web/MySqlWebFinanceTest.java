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
            staff.save("/billing/issue", Map.of("period", "2025-01", "issueDate", "2025-01-01", "dueDate", "2025-01-15"));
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

            staff.save("/bank/import", Map.of("csv", "reference,date,amount,payer,description\nGIFT-1,2025-01-03,10,QA,Gift"));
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

            var notices = new ResidentNoticeRepository(db);
            staff.save("/notices/send", Map.of("period", period, "kind", "FEE_NOTICE", "apartment_1", "on", "email", "on"));
            assertEquals(ResidentNotice.EmailStatus.SIMULATED, notices.emailHistory().getFirst().status());
            assertTrue(resident.get("/notices").contains("Fee &lt;qa&gt; · Mức cố định"));
            assertEquals(403, staff.post("/notices/emergency", Map.of()));
            admin.save("/notices/emergency", Map.of("message", "Alert <qa>"));
            String alerts = resident.get("/notices");
            assertTrue(alerts.contains("Alert &lt;qa&gt;"));
            resident.save("/notices/acknowledge", Map.of("noticeId", field(alerts, "noticeId")));
            assertFalse(resident.get("/notices").contains("action=\"/notices/acknowledge\""));
            assertTrue(notices.emergencies(3L, true).isEmpty());
        }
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

        String get(String path) throws Exception {
            var response = client.send(HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(20)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), path);
            return response.body();
        }

        void save(String path, Map<String, String> fields) throws Exception {
            assertEquals(303, post(path, fields), path);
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
