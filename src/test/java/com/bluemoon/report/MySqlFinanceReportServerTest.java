package com.bluemoon.report;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.ExpenseRepository;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.AuthService;
import com.bluemoon.service.CollectionService;
import com.bluemoon.service.MonthlyFinanceReportService;
import com.bluemoon.ui.AnnualReportSigner;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.text.PDFTextStripper;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mindrot.jbcrypt.BCrypt;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;
import javax.security.auth.x500.X500Principal;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlFinanceReportServerTest {
    private static final URI ORIGIN = URI.create("https://reports.example.test");
    private static final String PASSWORD = "Synthetic-Report-Password-1";

    @Test
    void servesMonthlyTotalsOnlyToCurrentFinanceSessions(@TempDir Path dir) throws Exception {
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
        String otherResident = tag + "-other";
        String hash = BCrypt.hashpw(PASSWORD, BCrypt.gensalt(4));
        long apartment = 0;
        long otherApartment = 0;
        long period = 0;
        long fee = 0;
        long charge = 0;
        long payment = 0;
        long expense = 0;
        long statementPeriod = 0;
        long statementCharge = 0;
        long statementPayment = 0;
        int statementYear = java.time.Year.now().getValue();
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
                otherApartment = insert(db, """
                        INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date)
                        VALUES (?, ?, 48, 'QA hộ khác', '0900000000', '2020-01-01')
                        """, tag + "-other", tag + "-other");
                accounts.createUser(otherResident, hash, "QA cư dân hộ khác", Role.RESIDENT, otherApartment);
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
                statementPeriod = insert(db, """
                        INSERT INTO billing_periods(period_year, period_month, issue_date, due_date, created_by)
                        VALUES (?, 6, ?, ?, ?)
                        """, statementYear, statementYear + "-06-01", statementYear + "-06-15", adminUser.id());
                statementCharge = insert(db, """
                        INSERT INTO charges(billing_period_id, apartment_id, fee_type_id, calculation_basis_snapshot,
                                            quantity_snapshot, unit_price_snapshot, amount)
                        VALUES (?, ?, ?, 'FIXED', 1, 120000, 120000)
                        """, statementPeriod, apartment, fee);
                statementPayment = insert(db, """
                        INSERT INTO payments(charge_id, paid_at, payer_name, amount, applied_amount, method, recorded_by)
                        VALUES (?, ?, 'QA', 90000, 90000, 'CASH', ?)
                        """, statementCharge, statementYear + "-06-10 09:00:00", accountantId);

                Signing signing = signingKey(dir);
                try (var server = new FinanceReportServer(0, ORIGIN, new AuthService(accounts),
                        new MonthlyFinanceReportService(accounts, expenses), new CollectionService(accounts),
                        AnnualReportSigner.load(signing.keyFile(), "synthetic-qa-password".toCharArray(), "qa-signing"));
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

                    String statementUrl = "/statement?year=" + statementYear;
                    assertEquals(303, document(client, base, statementUrl, "").statusCode());
                    String residentCookie = sessionCookie(login(client, base, resident, PASSWORD));
                    String outsiderCookie = sessionCookie(login(client, base, otherResident, PASSWORD));
                    var residentHome = get(client, base, "/", residentCookie);
                    assertEquals(200, residentHome.statusCode());
                    assertTrue(residentHome.body().contains("Tải PDF ký số"));
                    assertFalse(residentHome.body().contains("Báo cáo thu – chi</h1>"));
                    assertEquals(404, get(client, base, "/?month=2032-02", residentCookie).statusCode());
                    var ownStatement = document(client, base, statementUrl, residentCookie);
                    assertEquals(200, ownStatement.statusCode());
                    assertEquals("application/pdf", ownStatement.headers().firstValue("content-type").orElseThrow());
                    assertEquals("no-store", ownStatement.headers().firstValue("cache-control").orElseThrow());
                    assertEquals("attachment; filename=\"sao-ke-phi-" + statementYear + ".pdf\"",
                            ownStatement.headers().firstValue("content-disposition").orElseThrow());
                    byte[] pdf = ownStatement.body();
                    try (var document = Loader.loadPDF(pdf)) {
                        PDSignature signature = document.getSignatureDictionaries().getFirst();
                        byte[] content = signature.getSignedContent(pdf);
                        var cms = new CMSSignedData(new CMSProcessableByteArray(content), signature.getContents(pdf));
                        assertTrue(cms.getSignerInfos().getSigners().iterator().next()
                                .verify(new JcaSimpleSignerInfoVerifierBuilder().build(signing.certificate())));
                        String text = new PDFTextStripper().getText(document);
                        assertTrue(text.contains("SAO KÊ PHÍ ĐÃ NỘP NĂM " + statementYear));
                        assertTrue(text.contains("PT-" + statementPayment));
                        assertTrue(text.contains("90.000 VND"));
                        assertTrue(text.contains("Sao kê có chữ ký số của đơn vị"));
                        assertFalse(text.contains("Bản sao kê chưa ký số"));
                    }
                    var outsider = get(client, base, statementUrl, outsiderCookie);
                    assertEquals(404, outsider.statusCode());
                    assertTrue(outsider.body().contains("Năm đã chọn chưa có giao dịch phí."));
                    assertEquals(400, document(client, base, "/statement?year=" + (statementYear + 1),
                            residentCookie).statusCode());
                    assertEquals(400, document(client, base, "/statement?year=" + statementYear + "&month=6",
                            residentCookie).statusCode());
                    assertEquals(404, document(client, base, "/statement?year=2001", residentCookie).statusCode());
                    assertEquals(400, document(client, base, "/statement", residentCookie).statusCode());
                    assertEquals(405, post(client, base, "/statement?year=" + statementYear, "", ORIGIN.toString(),
                            residentCookie).statusCode());
                    assertEquals(303, get(client, base, statementUrl, adminCookie).statusCode());
                    assertEquals(303, get(client, base, statementUrl, accountantCookie).statusCode());
                    accounts.setUserActive(adminUser, accounts.findLoginCredential(resident).user().id(), false);
                    assertEquals(303, document(client, base, statementUrl, residentCookie).statusCode());
                    assertEquals(303, get(client, base, "/", residentCookie).statusCode());

                    assertEquals(303, post(client, base, "/logout", "", ORIGIN.toString(), adminCookie).statusCode());
                    assertEquals(303, get(client, base, february, adminCookie).statusCode());
                    accounts.setUserActive(adminUser, accountantId, false);
                    assertEquals(303, get(client, base, february, accountantCookie).statusCode());
                    assertEquals(401, login(client, base, accountant, PASSWORD).statusCode());
                }
            } finally {
                execute(db, "DELETE FROM payments WHERE id IN (?, ?)", payment, statementPayment);
                execute(db, "DELETE FROM expenses WHERE id = ?", expense);
                execute(db, "DELETE FROM charges WHERE id IN (?, ?)", charge, statementCharge);
                execute(db, "DELETE FROM billing_periods WHERE id = ?", statementPeriod);
                execute(db, "DELETE FROM billing_periods WHERE id = ?", period);
                execute(db, "DELETE FROM fee_types WHERE id = ?", fee);
                execute(db, "DELETE FROM app_users WHERE username IN (?, ?, ?, ?)", admin, accountant, resident,
                        otherResident);
                execute(db, "DELETE FROM apartments WHERE id IN (?, ?)", apartment, otherApartment);
            }
        }
    }

    private record Signing(Path keyFile, java.security.cert.X509Certificate certificate) {}

    private static Signing signingKey(Path dir) throws Exception {
        var keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        var subject = new X500Principal("CN=BlueMoon QA Web Statement");
        var now = Instant.now();
        var certificate = new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(subject, BigInteger.TWO, Date.from(now.minus(1, ChronoUnit.DAYS)),
                        Date.from(now.plus(1, ChronoUnit.DAYS)), subject, keys.getPublic())
                        .build(new JcaContentSignerBuilder("SHA256withRSA").build(keys.getPrivate())));
        var keystore = KeyStore.getInstance("PKCS12");
        char[] password = "synthetic-qa-password".toCharArray();
        keystore.load(null, null);
        keystore.setKeyEntry("qa-signing", keys.getPrivate(), password, new Certificate[]{certificate});
        Path keyFile = dir.resolve("qa-web-statement.p12");
        try (var output = Files.newOutputStream(keyFile)) {
            keystore.store(output, password);
        }
        return new Signing(keyFile, certificate);
    }

    private static HttpResponse<byte[]> document(HttpClient client, URI base, String path, String cookie)
            throws Exception {
        return client.send(request(base, path, cookie).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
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
