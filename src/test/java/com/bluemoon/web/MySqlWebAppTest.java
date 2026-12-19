package com.bluemoon.web;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.recovery.RecoveryClient;
import com.bluemoon.recovery.RecoveryServer;
import com.bluemoon.recovery.RecoveryService;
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
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlWebAppTest {
    private static final Pattern CSRF = Pattern.compile("name=\"csrf\" value=\"([^\"]+)\"");
    private static final String INITIAL_PASSWORD = "LocalQaExample123";
    private static final String RESET_PASSWORD = "LocalQaReset456";

    private static Database database() throws Exception {
        String url = System.getenv("BLUEMOON_IT_DB_URL");
        assumeTrue("true".equals(System.getenv("BLUEMOON_IT_EXISTING_DB")) && url != null);
        var database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(database).initialize();
        return database;
    }

    @Test
    void nonDemoLoginOffersRecoveryAndRejectsMalformedRequestsBeforeDelivery() throws Exception {
        try (var app = new WebApp(database(), 0, false)) {
            var guest = new Browser(app.start());
            String login = guest.get("/login").body();
            assertTrue(login.contains("href=\"/forgot\""));
            assertTrue(login.contains("Hiện mật khẩu"));
            String form = guest.get("/forgot").body();
            assertTrue(form.contains("action=\"/forgot/request\""));
            assertTrue(form.contains("Gửi mã OTP"));
            assertFalse(form.contains("111111"));
            assertEquals(403, guest.send("/forgot/request", "nationalId=invalid").statusCode());
            assertRedirect("/forgot", guest.post("/forgot/request", "/forgot", Map.of("nationalId", "invalid")));
            assertTrue(guest.get("/forgot").body().contains("9 hoặc 12 chữ số"));
            assertRedirect("/forgot", guest.post("/forgot/request", "/forgot", Map.of("nationalId", "123456789", "phone", "invalid")));
            assertTrue(guest.get("/forgot").body().contains("Số điện thoại chưa đúng định dạng"));
        }
    }

    @Test
    void unavailableRecoveryStaysOnTheIdentityStepWithoutADemoFallback() throws Exception {
        try (var app = new WebApp(database(), 0, null, new WebOrigin(""), "127.0.0.1")) {
            var guest = new Browser(app.start());
            assertRedirect("/forgot", guest.post("/forgot/request", "/forgot",
                    Map.of("nationalId", "123456789", "phone", "0900000000")));
            String page = guest.get("/forgot").body();
            assertTrue(page.contains("Dịch vụ gửi mã xác minh chưa sẵn sàng"));
            assertTrue(page.contains("action=\"/forgot/request\""));
            assertFalse(page.contains("111111"));
        }
    }

    @Test
    void remoteRecoveryKeepsTheChallengeInTheRequestingSessionAndResetsThePassword() throws Exception {
        var database = database();
        var repository = new AppRepository(database);
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        long suffix = Long.parseLong(tag, 16);
        String nationalId = Long.toString(100_000_000_000L + suffix % 900_000_000_000L);
        String phone = String.format(java.util.Locale.ROOT, "099%07d", suffix % 10_000_000);
        String username = "remote-" + tag;
        long home = repository.listApartments().getFirst().id();
        var delivered = new java.util.concurrent.CompletableFuture<String>();
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        try (var service = new RecoveryService(database, key, (recipient, otp) -> delivered.complete(otp));
             var server = new RecoveryServer(0, service);
             var app = new WebApp(database, 0, new RecoveryClient(URI.create("http://127.0.0.1:" + server.start())),
                     new WebOrigin(""), "127.0.0.1")) {
            repository.createUser(username, BCrypt.hashpw(INITIAL_PASSWORD, BCrypt.gensalt(4)), "QA Web Recovery",
                    Role.RESIDENT, home, null, phone);
            execute(database, """
                    INSERT INTO residents(apartment_id, full_name, date_of_birth, gender, national_id, relationship, move_in_date)
                    VALUES (?, 'QA Web Recovery', '1980-01-01', 'FEMALE', ?, 'OTHER', '2025-01-01')
                    """, home, nationalId);
            repository.verifyRecoveryPhone(repository.findLoginCredential(username).user().id(), nationalId, phone);
            int port = app.start();
            var guest = new Browser(port);
            assertRedirect("/forgot", guest.post("/forgot/request", "/forgot",
                    Map.of("nationalId", nationalId, "phone", "+84" + phone.substring(1))));
            String verify = guest.get("/forgot").body();
            assertTrue(verify.contains("Xác minh mã OTP"));
            assertTrue(verify.contains("autocomplete=\"one-time-code\""));
            assertFalse(verify.contains("111111") || verify.contains(nationalId) || verify.contains("challengeId"));
            String code = delivered.get(5, java.util.concurrent.TimeUnit.SECONDS);
            var reset = Map.of("otp", code, "password", RESET_PASSWORD, "confirmation", RESET_PASSWORD);
            assertRedirect("/forgot", new Browser(port).post("/forgot/complete", "/forgot", reset));
            assertRedirect("/forgot", guest.post("/forgot/complete", "/forgot",
                    Map.of("otp", code, "password", RESET_PASSWORD, "confirmation", INITIAL_PASSWORD)));
            assertTrue(guest.get("/forgot").body().contains("Mật khẩu xác nhận chưa khớp"));
            assertRedirect("/login", guest.post("/forgot/complete", "/forgot", reset));
            assertRedirect("/dashboard", guest.login(username, RESET_PASSWORD));
            assertRedirect("/profile", guest.get("/forgot"));
        } finally {
            execute(database, "DELETE FROM app_users WHERE username = ?", username);
            execute(database, "DELETE FROM residents WHERE national_id = ? AND full_name = 'QA Web Recovery'", nationalId);
        }
    }

    @Test
    void browserRoutesEnforceRolesAndResetAResidentThroughTheDemoCode() throws Exception {
        var database = database();
        var repository = new AppRepository(database);
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String adminEmail = "admin-" + tag + "@example.test";
        String staffEmail = "staff-" + tag + "@example.test";
        String residentEmail = "resident-" + tag + "@example.test";
        long suffix = Long.parseLong(tag, 16);
        String nationalId = Long.toString(100_000_000_000L + suffix % 900_000_000_000L);
        String phone = String.format(java.util.Locale.ROOT, "099%07d", suffix % 10_000_000);
        String hash = BCrypt.hashpw(INITIAL_PASSWORD, BCrypt.gensalt(4));
        var homes = repository.listApartments();
        var home = homes.getFirst();
        var otherHome = homes.get(1);
        try (var app = new WebApp(database, 0, true)) {
            int port = app.start();
            repository.createUser("wa-" + tag, hash, "QA Web Admin", Role.ADMIN, null, adminEmail, null);
            repository.createUser("ws-" + tag, hash, "QA Web Staff", Role.ACCOUNTANT, null, staffEmail, null);
            repository.createUser("wr-" + tag, hash, "QA Web Resident", Role.RESIDENT, home.id(), residentEmail, phone);
            execute(database, """
                    INSERT INTO residents(apartment_id, full_name, date_of_birth, gender, national_id, relationship, move_in_date)
                    VALUES (?, 'QA Web Resident', '1980-01-01', 'FEMALE', ?, 'OTHER', '2025-01-01')
                    """, home.id(), nationalId);
            long residentId = repository.listUserAccounts().stream().filter(row -> residentEmail.equals(row.email()))
                    .findFirst().orElseThrow().id();

            var guest = new Browser(port);
            var health = guest.get("/healthz");
            assertEquals(200, health.statusCode());
            assertEquals("ok", health.body());
            assertTrue(health.headers().firstValue("Set-Cookie").isEmpty());
            var loginPage = guest.get("/login");
            assertTrue(loginPage.body().contains("Tên đăng nhập, email hoặc số điện thoại"));
            assertEquals("no-store", loginPage.headers().firstValue("Cache-Control").orElseThrow());
            for (String path : java.util.List.of("/bluemoon.js", "/bluemoon.css")) {
                var script = guest.get(path);
                String version = Integer.toHexString(java.util.Arrays.hashCode(script.body().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                assertTrue(loginPage.body().contains(path + "?v=" + version));
                assertEquals(script.body(), guest.get(path + "?v=" + version).body());
            }
            assertEquals("same-origin", loginPage.headers().firstValue("Referrer-Policy").orElseThrow());
            assertTrue(loginPage.headers().firstValue("Content-Security-Policy").orElseThrow().contains("connect-src 'self'"));
            assertEquals(200, guest.get("/favicon.svg").statusCode());
            assertRedirect("/login", guest.get("/accounts"));
            var admin = new Browser(port);
            var staff = new Browser(port);
            var resident = new Browser(port);
            assertRedirect("/dashboard", admin.login(adminEmail, INITIAL_PASSWORD));
            assertRedirect("/dashboard", staff.login(staffEmail, INITIAL_PASSWORD));
            assertRedirect("/dashboard", resident.login(residentEmail, INITIAL_PASSWORD));
            for (var browser : List.of(admin, staff, resident)) {
                assertPages(browser, 200, "/dashboard", "/profile", "/apartments", "/residents", "/billing",
                        "/debts", "/payments", "/contributions", "/notices");
            }
            assertPages(admin, 200, "/accounts", "/account?id=" + residentId, "/residence", "/vehicles", "/requests", "/fees", "/reports");
            assertPages(admin, 403, "/bank", "/expenses", "/statement", "/utilities", "/transfers");
            assertPages(staff, 200, "/bank", "/expenses", "/residence", "/fees", "/reports", "/utilities", "/transfers");
            assertPages(staff, 403, "/accounts", "/vehicles", "/statement", "/requests");
            assertPages(admin, 200, "/household", "/community", "/cards", "/facilities", "/late-fees");
            assertPages(staff, 200, "/facilities", "/late-fees");
            assertPages(staff, 403, "/household", "/community", "/cards");
            assertPages(resident, 200, "/statement", "/requests", "/transfers", "/community", "/household");
            assertPages(resident, 403, "/cards", "/facilities", "/late-fees");
            assertPages(resident, 403, "/accounts", "/residence", "/vehicles", "/fees", "/reports", "/bank", "/expenses", "/utilities");
            String residentHome = resident.get("/apartments").body();
            assertTrue(residentHome.contains(">" + home.code() + "<"));
            assertFalse(residentHome.contains(">" + otherHome.code() + "<"));
            assertFalse(residentHome.contains("href=\"/accounts\""));
            assertFalse(residentHome.contains("href=\"/billing/invoice\""));
            assertFalse(residentHome.contains("href=\"/payments/receipt\""));
            for (String path : List.of("/billing", "/debts", "/payments")) {
                var csv = resident.get(path + "?format=csv&q=" + otherHome.code());
                assertEquals(200, csv.statusCode(), path);
                assertTrue(csv.headers().firstValue("Content-Type").orElseThrow().startsWith("text/csv"));
                assertEquals(2, csv.body().lines().count(), path);
            }
            var pdf = staff.get("/reports?format=pdf");
            assertEquals(200, pdf.statusCode());
            assertTrue(pdf.body().startsWith("%PDF-"));
            assertEquals(403, resident.get("/reports?format=pdf").statusCode());
            var workbook = staff.get("/reports?format=xlsx");
            assertEquals(200, workbook.statusCode());
            assertTrue(workbook.body().startsWith("PK"));
            assertEquals(403, resident.post("/accounts/create", "/dashboard", Map.of()).statusCode());
            assertEquals(403, admin.post("/billing/issue", "/dashboard", Map.of()).statusCode());
            assertEquals(403, admin.send("/accounts/verify", "id=" + residentId).statusCode());

            assertRedirect("/account?id=" + residentId, admin.post("/accounts/verify", "/account?id=" + residentId,
                    Map.of("id", Long.toString(residentId), "nationalId", nationalId, "phone", phone, "current", INITIAL_PASSWORD)));
            assertRedirect("/forgot", guest.post("/forgot/request", "/forgot", Map.of("nationalId", "000000000", "phone", phone)));
            assertTrue(guest.get("/forgot").body().contains("action=\"/forgot/restart\""));
            assertRedirect("/forgot", guest.post("/forgot/restart", "/forgot", Map.of()));
            assertTrue(guest.get("/forgot").body().contains("action=\"/forgot/request\""));
            assertRedirect("/forgot", guest.post("/forgot/request", "/forgot", Map.of("nationalId", nationalId, "phone", phone)));
            assertTrue(guest.get("/forgot").body().contains("<strong>111111</strong>"));
            assertRedirect("/forgot", guest.post("/forgot/complete", "/forgot", Map.of("otp", "000000",
                    "password", RESET_PASSWORD, "confirmation", RESET_PASSWORD)));
            assertRedirect("/login", guest.post("/forgot/complete", "/forgot", Map.of("otp", "111111",
                    "password", RESET_PASSWORD, "confirmation", RESET_PASSWORD)));
            assertRedirect("/login", resident.get("/dashboard"));
            assertRedirect("/login", guest.login(residentEmail, INITIAL_PASSWORD));
            assertRedirect("/dashboard", guest.login(residentEmail, RESET_PASSWORD));
            assertRedirect("/login", guest.post("/logout", "/profile", Map.of()));
            assertRedirect("/login", guest.get("/profile"));
        } finally {
            execute(database, "DELETE FROM app_users WHERE email IN (?, ?, ?)", adminEmail, staffEmail, residentEmail);
            execute(database, "DELETE FROM residents WHERE national_id = ? AND full_name = 'QA Web Resident'", nationalId);
        }
    }

    private static void assertPages(Browser browser, int status, String... paths) throws Exception {
        for (String path : paths) assertEquals(status, browser.get(path).statusCode(), path);
    }

    private static void assertRedirect(String path, HttpResponse<String> response) {
        assertEquals(303, response.statusCode());
        assertEquals(path, response.headers().firstValue("Location").orElseThrow());
    }

    private static void execute(Database database, String sql, Object... values) throws Exception {
        try (var connection = database.openConnection(); var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            statement.executeUpdate();
        }
    }

    private record Browser(URI origin, HttpClient client) {
        Browser(int port) {
            this(URI.create("http://127.0.0.1:" + port), HttpClient.newBuilder().cookieHandler(new CookieManager()).build());
        }

        HttpResponse<String> get(String path) throws Exception {
            return client.send(HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(10)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> login(String email, String password) throws Exception {
            return post("/login", "/login", Map.of("identifier", email, "password", password));
        }

        HttpResponse<String> post(String path, String from, Map<String, String> fields) throws Exception {
            var matcher = CSRF.matcher(get(from).body());
            assertTrue(matcher.find(), from);
            String body = fields.entrySet().stream().map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
                    .collect(Collectors.joining("&"));
            return send(path, "csrf=" + matcher.group(1) + (body.isEmpty() ? "" : "&" + body));
        }

        HttpResponse<String> send(String path, String body) throws Exception {
            return client.send(HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        }

        private static String encode(String text) { return URLEncoder.encode(text, StandardCharsets.UTF_8); }
    }
}
