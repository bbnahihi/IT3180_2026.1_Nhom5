package com.bluemoon.web;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.BankTransactionRepository;
import com.bluemoon.dao.ResidentNoticeRepository;
import com.bluemoon.model.BankTransaction;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.Role;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.mindrot.jbcrypt.BCrypt;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MySqlBillingWebTest {
    private static final String PASSWORD = java.util.UUID.randomUUID().toString();
    private static final LocalDate DATE = LocalDate.of(2025, 1, 2);
    private Database db;
    private WebApp app;
    private Browser resident, staff, manager;
    private int appPort;
    private long period, februaryPeriod, first, second, other, paid, oversized;

    @BeforeAll
    void setUp() throws Exception {
        String url = System.getenv("BLUEMOON_IT_BILLINGWEB_DB_URL");
        assumeTrue(url != null && url.endsWith("/billingweb_qa"));
        db = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(db).initialize();
        var repo = new AppRepository(db);
        assertFalse(repo.hasUsers(), "Requires an empty billingweb_qa schema");
        try (var connection = db.openConnection(); var sql = connection.createStatement()) {
            sql.executeUpdate("""
                    INSERT INTO apartments(code,household_code,area_m2,household_name,contact_phone,move_in_date)
                    WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM seq WHERE n<14)
                    SELECT CONCAT('A',n+100),CONCAT('H',n),50,'QA','0900000000','2020-01-01' FROM seq ORDER BY n
                    """);
        }
        String hash = BCrypt.hashpw(PASSWORD, BCrypt.gensalt(4));
        repo.createUser("staff", hash, "QA Staff", Role.ACCOUNTANT, null, "staff@example.test", null);
        repo.createUser("resident", hash, "QA Resident", Role.RESIDENT, 1L, "resident@example.test", null);
        try (var connection = db.openConnection(); var sql = connection.createStatement()) {
            sql.executeUpdate("""
                    INSERT INTO fee_types(code,name,required,calculation_basis)
                    VALUES ('F','Fee <one>',TRUE,'FIXED'),('G','Other fee',TRUE,'PER_M2')
                    """);
            sql.executeUpdate("""
                    INSERT INTO fee_rates(fee_type_id,unit_price,effective_from,created_by)
                    VALUES (1,100,'2025-01-01',1),(2,2,'2025-01-01',1),(2,200000000000,'2025-02-01',1)
                    """);
        }
        period = repo.issuePeriod(2025, 1, DATE, DATE.plusDays(10), 1).id();
        var own = repo.listCharges(period, "", 1L);
        first = own.getFirst().id();
        second = own.getLast().id();
        other = repo.listCharges(period, "", 2L).getFirst().id();
        repo.recordPayment(first, BigDecimal.TEN, "QA", DATE, PaymentMethod.CASH, "OWN-A", "", 1, null);
        repo.recordPayment(second, BigDecimal.TEN, "QA", DATE, PaymentMethod.CASH, "OWN-B", "", 1, null);
        repo.recordPayment(other, BigDecimal.TEN, "QA", DATE, PaymentMethod.CASH, "OUTSIDE", "", 1, null);
        var feb = repo.issuePeriod(2025, 2, DATE.plusMonths(1), DATE.plusMonths(1).plusDays(10), 1);
        februaryPeriod = feb.id();
        var february = repo.listCharges(februaryPeriod, "", 1L);
        paid = february.getFirst().id();
        oversized = february.getLast().id();
        repo.recordPayment(paid, BigDecimal.valueOf(100), "QA", DATE.plusMonths(1), PaymentMethod.CASH, "PAID", "", 1, null);
        repo.createUser("manager", hash, "QA Manager", Role.ADMIN, null, "manager@example.test", null);
        app = new WebApp(db, 0, true);
        appPort = app.start();
        staff = new Browser(appPort, "staff");
        resident = new Browser(appPort, "resident");
        manager = new Browser(appPort, "manager");
    }

    @AfterAll
    void close() {
        if (app != null) app.close();
    }

    @Test
    void dashboardSeparatesDailyReceiptsFromPeriodDebtAndIncludesCreditForAdmin() throws Exception {
        var repo = new AppRepository(db);
        var charges = repo.listCharges(period, "", 3L);
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        for (int i = 0; i < 5; i++) {
            repo.recordPayment(charges.getFirst().id(), BigDecimal.valueOf(20), "QA", today,
                    PaymentMethod.CASH, "DAILY-" + i, "", 1, null);
        }
        repo.recordPayment(charges.getLast().id(), BigDecimal.valueOf(120), "QA", today,
                PaymentMethod.BANK_TRANSFER, "DAILY-BANK", "", 1, null);
        String dashboard = "/dashboard?periodId=" + period;
        String daily = staff.page(dashboard);
        assertTrue(daily.contains("6 phiếu thu · 1 chuyển khoản"));
        assertTrue(daily.replace(' ', ' ').contains("220 ₫"));
        assertEquals(4, daily.split("class=\"entry\"", -1).length - 1);
        assertFalse(daily.substring(0, daily.indexOf("</table>")).contains("A103"));
        String admin = manager.page(dashboard);
        assertTrue(admin.contains("A103") && admin.contains("Nộp thừa"));
        assertFalse(admin.contains("Thu hôm nay"));
    }

    @Test
    void staffCanOpenAllChargesOrFollowAPeriodWithoutMixingInLedgerActions() throws Exception {
        assertEquals(403, resident.get("/charges?format=csv").statusCode());
        String path = "/charges?periodId=" + period;
        for (Browser user : List.of(manager, staff)) {
            String periods = user.page("/billing");
            assertTrue(periods.contains("href=\"" + path + "\""));
            assertTrue(periods.contains("href=\"/billing?periodId=" + period + "\""));
            String all = user.page("/charges");
            assertTrue(all.contains("BM" + paid + " · "));
            assertFalse(all.contains("/billing/print?"));
            assertFalse(all.contains("/billing/preview"));
            String charges = user.page(path + "&q=A101");
            assertTrue(charges.contains("action=\"/charges\""));
            assertTrue(charges.contains("href=\"/billing/print?periodId=" + period + "\""));
            assertTrue(charges.contains("/billing/invoice?periodId=" + period + "&amp;apartmentId=1\""));
            assertTrue(charges.contains("Tổng trên trang") && charges.contains("180 đ"));
            assertFalse(charges.contains("BM" + paid + " · "));
            assertEquals(user == staff, charges.contains("/payments?chargeId=" + first + "\""));
        }
        var due = LocalDate.now(com.bluemoon.model.Domain.VIETNAM).plusMonths(1).withDayOfMonth(15);
        assertTrue(staff.page("/billing").contains("name=\"dueDate\" type=\"date\" value=\"" + due + "\""));
        assertEquals(58, staff.page("/charges?format=csv").lines().count());
        String csv = staff.page(path + "&q=A101&page=2&format=csv");
        assertEquals(4, csv.lines().count());
        assertTrue(csv.contains("\"BM" + first + "\"") && csv.contains("\"BM" + second + "\""));
    }

    @Test
    void collectionFiltersOpenBalancesBeforePagingAndKeepsThePaymentTarget() throws Exception {
        assertEquals(403, manager.get("/collection").statusCode());
        String path = "/collection?periodId=" + februaryPeriod + "&q=A1";
        String page = staff.page(path);
        assertTrue(page.contains("<h1>Thu nợ</h1>"));
        assertTrue(page.contains("27 kết quả"));
        assertTrue(page.contains("periodId=" + februaryPeriod + "&amp;q=A1&amp;page=2"));
        assertFalse(page.contains("BM" + paid + " · "));
        assertTrue(page.contains("/payments?chargeId=" + oversized + "\""));
        assertFalse(page.contains("/transfers?chargeId="));
        assertTrue(page.contains("Trang 1/2, 27 kết quả") && page.contains("Trang sau"));
        assertTrue(page.contains(">A113<"));
        assertFalse(page.contains(">A114<"));
        String last = staff.page(path + "&page=2");
        assertTrue(last.contains(">A114<") && !last.contains(">A113<"));
        assertTrue(last.contains("Trang 2/2, 27 kết quả") && last.contains("Trang trước"));
        assertFalse(last.contains("Trang sau"));
        String descending = staff.page(path + "&sort=apartment&desc=on");
        assertTrue(descending.indexOf(">A114<") >= 0 && descending.indexOf(">A114<") < descending.indexOf(">A113<"));
        assertTrue(descending.contains("name=\"sort\" value=\"apartment\""));
        assertTrue(descending.contains("name=\"desc\" value=\"on\""));
        String end = staff.page(path + "&sort=apartment&desc=on&page=2");
        assertTrue(end.contains(">A101<") && !end.contains(">A114<"));
        assertEquals(400, staff.get(path + "&sort=unknown").statusCode());
        String payment = staff.page("/payments?chargeId=" + first);
        assertTrue(payment.contains("action=\"/payments/record\""));
        assertTrue(payment.contains("name=\"chargeId\" value=\"" + first + "\""));
        assertTrue(payment.contains("name=\"reference\" type=\"text\" value=\"BM-"));
    }

    @Test
    void residentCanReportOnlyOwnOutstandingChargesAndStillSeePaidStatements() throws Exception {
        String page = resident.page("/collection");
        assertTrue(page.contains("<h1>Phí &amp; công nợ</h1>"));
        assertTrue(page.contains("href=\"/collection\" aria-current=\"page\">Thanh toán</a>"));
        assertTrue(page.contains("action=\"/collection\""));
        assertTrue(page.contains("/transfers?chargeId=" + first + "\""));
        assertTrue(page.contains("/transfers?chargeId=" + oversized + "\""));
        assertFalse(page.contains("BM" + paid + " · "));
        assertFalse(page.contains(">A102<"));
        assertFalse(page.contains("/payments?chargeId="));
        assertFalse(page.contains("/billing/print?"));
        assertFalse(resident.page("/collection?q=BM" + other).contains("/transfers?chargeId="));
        assertTrue(resident.page("/collection?periodId=" + period).contains("Tổng còn nợ trên trang 180 đ"));
        String statement = resident.page("/billing");
        assertTrue(statement.contains("/payments?chargeId=" + paid + "\""));
        assertFalse(statement.contains("/transfers?chargeId=" + paid + "\""));
    }

    @Test
    void receiptHistoryRetainsFilteredSelectionAndSingleReceiptActions() throws Exception {
        String detail = resident.page("/payments?chargeId=" + first);
        assertTrue(detail.contains("Thu trực tiếp"));
        assertTrue(detail.contains(">" + DATE + "<"));
        assertFalse(detail.contains("T00:00"), "Direct receipts store an accounting date only");
        String page = resident.page("/payments?q=OWN-A");
        assertTrue(page.contains("name=\"receipt_1\""));
        assertFalse(page.contains("name=\"receipt_2\""));
        assertTrue(page.contains("/payments/receipt?paymentId=1&amp;format=pdf"));
        assertTrue(page.contains("Lịch sử xử lý PT-1"));
        assertTrue(staff.page("/payments?q=OWN-A").contains("Xử lý phiếu thu PT-1"));
        assertFalse(resident.page("/payments/receipt?paymentId=1").contains("action=\"/payments/correct\""));
        assertTrue(page.contains(">Nộp dư</th>") && page.contains(">Người ghi nhận</th>"));
        String csv = resident.page("/payments?q=OWN-A&format=csv");
        assertEquals(3, csv.lines().count());
        assertTrue(csv.contains("OWN-A"));
        assertFalse(csv.contains("OWN-B"));
    }

    @Test
    void periodPrintIncludesEveryHouseholdOnceAndIgnoresListPagination() throws Exception {
        String path = "/billing/print?periodId=" + period;
        assertEquals(403, resident.get(path).statusCode());
        assertEquals(400, staff.get("/billing/print").statusCode());
        assertTrue(staff.page("/billing?periodId=" + period).contains(path));
        String print = staff.page(path);
        assertEquals(14, print.split("class=\"invoice\"", -1).length - 1);
        assertTrue(print.contains("A114"));
        assertFalse(print.contains("02/2025"));
        assertTrue(print.contains("Fee &lt;one&gt;"));
        String invoice = resident.page("/billing/invoice?periodId=" + period + "&apartmentId=1");
        for (String html : List.of(print, invoice)) {
            assertTrue(html.contains("BM" + first + " · "));
            assertTrue(html.contains("BM" + second + " · "));
            assertTrue(html.contains("DEMO: Không chuyển tiền thật."));
            assertTrue(html.contains("Ban Quản lý Chung cư BlueMoon"));
            assertTrue(html.contains("Chuyển riêng"));
        }
        assertFalse(invoice.contains("A102"));
    }

    @Test
    void qrEncodesOnlySelectedOpenBalanceAndItsManualTransferReference() throws Exception {
        String html = resident.page("/transfers?chargeId=" + first);
        assertTrue(html.contains("Nội dung chuyển khoản: BM" + first));
        assertTrue(html.contains("name=\"amount\" type=\"text\" value=\"90\""));
        assertTrue(html.contains("<strong id=\"transfer-demo\">DEMO: Không chuyển tiền thật."));
        assertTrue(html.contains("0000000001 · Ban Quản lý Chung cư BlueMoon"));
        assertTrue(html.contains("alt=\"VietQR chuyển khoản BM" + first + "\""));
        assertTrue(html.contains("aria-describedby=\"transfer-demo\""));
        assertFalse(html.contains("Chuyển riêng từng khoản"));
        var data = Pattern.compile("src=\"data:image/png;base64,([^\"]+)\"").matcher(html);
        assertTrue(data.find());
        var image = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(data.group(1))));
        int w = image.getWidth(), h = image.getHeight();
        var source = new RGBLuminanceSource(w, h, image.getRGB(0, 0, w, h, null, 0, w));
        String payload = new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
        assertTrue(payload.contains("000600000001100000000001"));
        assertTrue(payload.contains("5402905802VN"));
        assertTrue(payload.contains("BM" + first + "6304"));
        assertEquals(400, resident.get("/transfers?chargeId=" + other).statusCode());
        assertEquals(400, resident.get("/transfers?chargeId=" + paid).statusCode());
        assertFalse(staff.page("/transfers").contains("data:image/png"));
    }

    @Test
    void amountAboveVietQrLimitKeepsManualInstructionsAndReporting() throws Exception {
        String page = resident.page("/transfers?chargeId=" + oversized);
        assertFalse(page.contains("data:image/png"));
        assertTrue(page.contains("DEMO: Không chuyển tiền thật."));
        assertFalse(page.contains("chuyển thủ công"));
        assertTrue(page.contains("Nội dung chuyển khoản: BM" + oversized));
        assertTrue(page.contains("action=\"/transfers/submit\""));
        assertTrue(page.contains("name=\"chargeId\" value=\"" + oversized + "\""));
    }

    @Test
    void electronicNoticeIdentifiesEachFeeAndCombinedReferencesStayManual() throws Exception {
        var notices = new ResidentNoticeRepository(db);
        notices.queueFeeEmails(period, Set.of(1L), DATE, 1, true);
        String email = notices.emailHistory().getFirst().body();
        String inbox = resident.page("/notices");
        var bank = new BankTransactionRepository(db);
        bank.importRows(List.of(new BankTransaction.Input("COMBINED", DATE, BigDecimal.TEN, "QA", "BM" + first + " BM" + second)), 1);
        assertNull(bank.list().getFirst().paymentId());
        assertTrue(email.contains("BM" + first + " · "));
        assertTrue(email.contains("BM" + second + " · "));
        assertTrue(inbox.contains("BM" + first + ", "));
        assertTrue(inbox.contains("BM" + second + ", "));
        for (String body : List.of(email, inbox)) {
            assertTrue(body.contains("Chuyển riêng"));
            assertTrue(body.contains("đối soát thủ công"));
        }
    }

    @Test
    void pdfBatchRejectsTheEntireRequestIfAnyReceiptIsOutsideScope() throws Exception {
        String single = "/payments/receipt?paymentId=1&format=pdf";
        assertPdf(resident.get(single), "OWN-A");
        String path = "/payments/receipts?receipt_1=on&receipt_2=on";
        assertEquals(403, resident.get(path + "&receipt_3=on").statusCode());
        assertEquals(400, resident.get("/payments/receipts").statusCode());
        assertEquals(400, resident.get(path + "&receipt_1=on").statusCode());
        String html = resident.page("/payments");
        assertTrue(html.contains("action=\"/payments/receipts\""));
        assertTrue(html.contains("name=\"receipt_1\""));
        assertFalse(html.contains("name=\"receipt_3\""));
        assertPdf(resident.get(path), "OWN-A", "OWN-B");
        assertPdf(staff.get(path + "&receipt_3=on"), "OWN-A", "OWN-B", "OUTSIDE");
    }

    private static void assertPdf(HttpResponse<byte[]> response, String... references) throws Exception {
        assertEquals(200, response.statusCode());
        assertEquals("application/pdf", response.headers().firstValue("Content-Type").orElseThrow());
        try (var document = Loader.loadPDF(response.body())) {
            assertEquals(references.length, document.getNumberOfPages());
            String text = new PDFTextStripper().getText(document);
            for (String reference : references) assertTrue(text.contains(reference));
        }
    }

    private static final class Browser {
        private final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        private final URI origin;

        Browser(int port, String user) throws Exception {
            origin = URI.create("http://127.0.0.1:" + port);
            var csrf = Pattern.compile("name=\"csrf\" value=\"([^\"]+)\"").matcher(page("/login"));
            assertTrue(csrf.find());
            String fields = "csrf=" + csrf.group(1) + "&identifier=" + user + "%40example.test&password=" + PASSWORD;
            var login = HttpRequest.newBuilder(origin.resolve("/login")).timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(fields));
            assertEquals(303, client.send(login.build(), HttpResponse.BodyHandlers.discarding()).statusCode());
        }

        HttpResponse<byte[]> get(String path) throws Exception {
            return client.send(HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(20)).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray());
        }

        String page(String path) throws Exception {
            var response = get(path);
            assertEquals(200, response.statusCode(), path);
            return new String(response.body(), StandardCharsets.UTF_8);
        }
    }
}
