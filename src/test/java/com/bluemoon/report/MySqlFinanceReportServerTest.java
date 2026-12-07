package com.bluemoon.report;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.ExpenseRepository;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.AuthService;
import com.bluemoon.service.MonthlyFinanceReportService;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlFinanceReportServerTest {
    private static final URI ORIGIN = URI.create("https://reports.example.test");
    private static final String PASSWORD = "Synthetic-Report-Password-1";

    @Test
    void servesMonthlyTotalsOnlyToCurrentFinanceSessions() throws Exception {
        String url = System.getenv("BLUEMOON_IT_DB_URL");
        assumeTrue(url != null && "true".equals(System.getenv("BLUEMOON_IT_EXISTING_DB")));
        var database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(database).initialize();
        var accounts = new AppRepository(database);
        var expenses = new ExpenseRepository(database);
        String tag = "QR-" + UUID.randomUUID().toString().substring(0, 8);
        String admin = tag + "-admin";
        String accountant = tag + "-accountant";
        String resident = tag + "-resident";
        String hash = BCrypt.hashpw(PASSWORD, BCrypt.gensalt(4));
        long apartment = 0;
        long period = 0;
        long fee = 0;
        long charge = 0;
        long payment = 0;
        long expense = 0;
        try (var db = database.openConnection()) {
            try {
                accounts.createUser(admin, hash, "QA quản trị", Role.ADMIN);
                accounts.createUser(accountant, hash, "QA kế toán", Role.ACCOUNTANT);
                var adminUser = accounts.findLoginCredential(admin).user();
                long accountantId = accounts.findLoginCredential(accountant).user().id();
                apartment = insert(db, """
                        INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date)
                        VALUES (?, ?, 48, 'QA', '0900000000', '2020-01-01')
                        """, tag, tag);
                accounts.createUser(resident, hash, "QA cư dân", Role.RESIDENT, apartment);
                period = insert(db, """
                        INSERT INTO billing_periods(period_year, period_month, issue_date, due_date, created_by)
                        VALUES (2032, 2, '2032-02-01', '2032-02-15', ?)
                        """, adminUser.id());
                fee = insert(db, """
                        INSERT INTO fee_types(code, name, required, calculation_basis, active)
                        VALUES (?, 'QA fee', TRUE, 'FIXED', FALSE)
                        """, tag);
                charge = insert(db, """
                        INSERT INTO charges(billing_period_id, apartment_id, fee_type_id, calculation_basis_snapshot,
                                            quantity_snapshot, unit_price_snapshot, amount)
                        VALUES (?, ?, ?, 'FIXED', 1, 80000, 80000)
                        """, period, apartment, fee);
                payment = insert(db, """
                        INSERT INTO payments(charge_id, paid_at, payer_name, amount, applied_amount, method, recorded_by)
                        VALUES (?, '2032-02-12 12:00:00', 'QA', 60000, 60000, 'CASH', ?)
                        """, charge, accountantId);
                expense = insert(db, """
                        INSERT INTO expenses(expense_date, category, description, amount, recorded_by)
                        VALUES ('2032-02-03', 'QA <điện> & nước', 'QA', 25000, ?)
                        """, accountantId);

                try (var server = new FinanceReportServer(0, ORIGIN, new AuthService(accounts),
                        new MonthlyFinanceReportService(accounts, expenses));
                     var client = HttpClient.newHttpClient()) {
                    URI base = URI.create("http://127.0.0.1:" + server.start());
                    String february = "/?month=2032-02";
                    var anonymous = get(client, base, february, "");
                    assertEquals(303, anonymous.statusCode());
                    assertEquals("/login", anonymous.headers().firstValue("location").orElseThrow());
                    assertEquals("no-store", anonymous.headers().firstValue("cache-control").orElseThrow());
                    assertEquals(200, get(client, base, "/login", "").statusCode());
                    assertEquals(200, get(client, base, "/report.css", "").statusCode());
                    assertEquals(403, post(client, base, "/login", "username=" + admin + "&password=" + PASSWORD,
                            "https://other.example.test", "").statusCode());
                    assertEquals(401, login(client, base, admin, "wrong-password").statusCode());
                    var denied = login(client, base, resident, PASSWORD);
                    assertEquals(401, denied.statusCode());
                    assertTrue(denied.headers().firstValue("set-cookie").isEmpty());

                    String adminCookie = sessionCookie(login(client, base, admin, PASSWORD));
                    String accountantCookie = sessionCookie(login(client, base, accountant, PASSWORD));
                    for (String cookie : new String[]{adminCookie, accountantCookie}) {
                        var februaryReport = get(client, base, february, cookie);
                        assertEquals(200, februaryReport.statusCode());
                        assertTrue(februaryReport.body().contains("60.000"));
                        assertTrue(februaryReport.body().contains("25.000"));
                        assertTrue(februaryReport.body().contains("35.000"));
                        assertTrue(februaryReport.body().contains("20.000"));
                        assertTrue(februaryReport.body().contains("75,00%"));
                        assertTrue(februaryReport.body().contains("QA &lt;điện&gt; &amp; nước"));
                        assertFalse(februaryReport.body().contains("QA <điện> & nước"));
                        assertEquals(400, get(client, base, "/?month=2032-13", cookie).statusCode());
                        var januaryReport = get(client, base, "/?month=2032-01", cookie);
                        assertEquals(200, januaryReport.statusCode());
                        assertTrue(januaryReport.body().contains("Kỳ chưa có khoản phải thu."));
                        assertFalse(januaryReport.body().contains("60.000"));
                    }
                    assertEquals(403, post(client, base, "/logout", "", "https://other.example.test", adminCookie)
                            .statusCode());
                    assertEquals(303, post(client, base, "/logout", "", ORIGIN.toString(), adminCookie).statusCode());
                    assertEquals(303, get(client, base, february, adminCookie).statusCode());
                    accounts.setUserActive(adminUser, accountantId, false);
                    assertEquals(303, get(client, base, february, accountantCookie).statusCode());
                    assertEquals(401, login(client, base, accountant, PASSWORD).statusCode());
                }
            } finally {
                execute(db, "DELETE FROM payments WHERE id = ?", payment);
                execute(db, "DELETE FROM expenses WHERE id = ?", expense);
                execute(db, "DELETE FROM charges WHERE id = ?", charge);
                execute(db, "DELETE FROM billing_periods WHERE id = ?", period);
                execute(db, "DELETE FROM fee_types WHERE id = ?", fee);
                execute(db, "DELETE FROM app_users WHERE username IN (?, ?, ?)", admin, accountant, resident);
                execute(db, "DELETE FROM apartments WHERE id = ?", apartment);
            }
        }
    }

    private static HttpResponse<String> login(HttpClient client, URI base, String username, String password)
            throws Exception {
        return post(client, base, "/login", "username=" + username + "&password=" + password, ORIGIN.toString(), "");
    }

    private static String sessionCookie(HttpResponse<String> login) {
        assertEquals(303, login.statusCode());
        String cookie = login.headers().firstValue("set-cookie").orElseThrow();
        assertTrue(cookie.contains("Secure; HttpOnly; SameSite=Strict"));
        return cookie.split(";", 2)[0];
    }

    private static HttpResponse<String> get(HttpClient client, URI base, String path, String cookie) throws Exception {
        return client.send(request(base, path, cookie).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> post(HttpClient client, URI base, String path, String body, String origin,
                                              String cookie) throws Exception {
        return client.send(request(base, path, cookie).header("Origin", origin)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpRequest.Builder request(URI base, String path, String cookie) {
        var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(10));
        if (!cookie.isEmpty()) request.header("Cookie", cookie);
        return request;
    }

    private static long insert(Connection db, String sql, Object... values) throws SQLException {
        try (var statement = db.prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            for (int index = 0; index < values.length; index++) statement.setObject(index + 1, values[index]);
            statement.executeUpdate();
            try (var ids = statement.getGeneratedKeys()) {
                assertTrue(ids.next());
                return ids.getLong(1);
            }
        }
    }

    private static void execute(Connection db, String sql, Object... values) throws SQLException {
        try (var statement = db.prepareStatement(sql)) {
            for (int index = 0; index < values.length; index++) statement.setObject(index + 1, values[index]);
            statement.executeUpdate();
        }
    }
}
