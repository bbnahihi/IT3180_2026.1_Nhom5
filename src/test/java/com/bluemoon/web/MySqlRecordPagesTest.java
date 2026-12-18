package com.bluemoon.web;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.HouseholdRelationship;
import com.bluemoon.model.Domain.Resident;
import com.bluemoon.model.Domain.Role;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

import java.io.ByteArrayInputStream;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlRecordPagesTest {
    private static final String PASSWORD = "RecordQaExample123";

    @Test
    void apartmentLocationAndFilteredRosterAcrossPagesRespectRoles() throws Exception {
        String url = System.getenv("BLUEMOON_IT_RECORDS_DB_URL");
        assumeTrue(url != null && url.endsWith("/records_qa"));
        var database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        try (var connection = database.openConnection(); var sql = connection.createStatement();
             var tables = sql.executeQuery("SHOW TABLES")) {
            assertFalse(tables.next(), "Cần một cơ sở dữ liệu records_qa trống.");
        }
        new DatabaseBootstrap(database).initialize();
        var repository = new AppRepository(database);
        String hash = BCrypt.hashpw(PASSWORD, BCrypt.gensalt(4));
        try (var app = new WebApp(database, 0, false)) {
            int port = app.start();
            var guest = new Browser(URI.create("http://127.0.0.1:" + port), HttpClient.newBuilder().cookieHandler(new CookieManager()).build());
            assertEquals("/setup", guest.get("/login").headers().firstValue("Location").orElseThrow());
            guest.post("/setup", "/setup", Map.of("username", "qa-admin", "displayName", "Quản trị",
                    "email", "admin@example.test", "phone", "0900000001", "password", PASSWORD, "confirmation", PASSWORD));
            assertEquals("/login", guest.get("/setup").headers().firstValue("Location").orElseThrow());
            var admin = new Browser(port, "admin");
            var form = new HashMap<>(Map.of("code", "A101", "householdCode", "HK-A101", "areaM2", "55,5",
                    "householdName", "Hộ An", "contactPhone", "0901234567", "moveInDate", "2020-01-01",
                    "occupancyStatus", "OCCUPIED", "active", "on", "location", "Sảnh <Đông>"));
            admin.post("/apartments", "/apartments/save", form);
            var home = repository.listApartments().getFirst();
            assertEquals("Sảnh <Đông>", home.location());
            assertTrue(admin.html("/apartments?edit=" + home.id()).contains("value=\"Sảnh &lt;Đông&gt;\""));
            form.put("id", home.id().toString());
            form.put("location", "  Tòa Đông & Bắc  ");
            admin.post("/apartments", "/apartments/save", form);
            form.put("location", "x".repeat(256));
            admin.post("/apartments", "/apartments/save", form);
            form.remove("location");
            admin.post("/apartments", "/apartments/save", form);
            assertEquals("Tòa Đông & Bắc", repository.listApartments().getFirst().location());
            form.remove("id");
            form.put("code", "B201");
            form.put("householdCode", "HK-B201");
            admin.post("/apartments", "/apartments/save", form);
            String filtered = admin.html("/apartments?floor=1");
            assertTrue(filtered.contains(">Tòa Đông &amp; Bắc</td>"));
            assertFalse(filtered.contains(">B201</td>"));
            String location = URLEncoder.encode("Đông", UTF_8);
            assertTrue(admin.html("/apartments?floor=1&q=" + location).contains(">A101</td>"));
            assertFalse(admin.html("/apartments?floor=2&q=" + location).contains(">B201</td>"));

            try (var connection = database.openConnection(); var sql = connection.createStatement()) {
                sql.executeUpdate("""
                        INSERT INTO residents(apartment_id, full_name, date_of_birth, gender, relationship, move_in_date)
                        WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM seq WHERE n < 28)
                        SELECT a.id, CONCAT('Cư dân ', LPAD(n, 2, '0')), '2019-01-01', 'FEMALE', 'CHILD', '2020-01-01'
                        FROM apartments a CROSS JOIN seq WHERE a.code = 'A101' OR n = 1
                        """);
                sql.executeUpdate("""
                        INSERT INTO residence_changes(resident_id, status, start_date, reason, recorded_by)
                        SELECT r.id, 'TEMPORARY_RESIDENCE', '2020-01-01', 'QA', u.id FROM residents r CROSS JOIN app_users u
                        WHERE r.full_name NOT IN ('Cư dân 27', 'Cư dân 28') AND u.username = 'qa-admin'
                        """);
                sql.executeUpdate("UPDATE residents SET move_out_date = '2021-01-01' WHERE full_name = 'Cư dân 27'");
            }
            String query = "/residents?q=" + URLEncoder.encode("Đông & Bắc", UTF_8) + "&status=TEMPORARY_RESIDENCE";
            String first = admin.html(query);
            assertTrue(first.contains(">Tòa Đông &amp; Bắc</td>"));
            assertTrue(first.contains("Cư dân 01"));
            assertFalse(first.contains("Cư dân 26"));
            String second = admin.html(link(first, "page=2"));
            assertTrue(second.contains("Cư dân 26"));
            assertFalse(second.contains("Cư dân 28"));
            assertFalse(second.contains("Cư dân 01"));
            assertTrue(admin.html(link(second, "edit=")).contains("value=\"Cư dân 26\""));
            assertTrue(admin.html("/residents?includeDeparted=on&page=2").contains("Cư dân 27"));
            var file = admin.get(link(second, "format=xlsx"));
            assertEquals(200, file.statusCode());
            assertTrue(file.headers().firstValue("Content-Disposition").orElseThrow().contains(".xlsx"));
            try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(file.body()))) {
                var sheet = workbook.getSheetAt(0);
                if (System.getenv().getOrDefault("BLUEMOON_ROSTER_TEMPLATE", "").isBlank()) {
                    assertEquals(29, sheet.getLastRowNum());
                    assertEquals("Cư dân 01", sheet.getRow(4).getCell(2).getStringCellValue());
                    assertEquals("Cư dân 26", sheet.getRow(29).getCell(2).getStringCellValue());
                    assertEquals("Tòa Đông & Bắc", sheet.getRow(29).getCell(10).getStringCellValue());
                } else {
                    var properties = workbook.getProperties().getCoreProperties();
                    assertEquals(System.getenv("BLUEMOON_ROSTER_UNIT"), properties.getSubject());
                    assertEquals(System.getenv("BLUEMOON_ROSTER_VERSION"), properties.getKeywords());
                    int people = 0;
                    for (var row : sheet) for (var cell : row) if (cell.toString().startsWith("Cư dân ")) people++;
                    assertEquals(26, people);
                }
            }
            repository.createUser("qa-staff", hash, "Kế toán", Role.ACCOUNTANT, null, "staff@example.test", null);
            repository.createUser("qa-resident", hash, "Cư dân", Role.RESIDENT, home.id(), "resident@example.test", "0901234567");
            for (String name : new String[]{"staff", "resident"}) {
                var browser = new Browser(port, name);
                for (String action : new String[]{"/residents/save", "/residents/depart", "/residence/record",
                        "/accounts/active", "/accounts/role", "/accounts/reset", "/accounts/verify", "/accounts/revoke"}) {
                    assertEquals(403, browser.submit("/profile", action, Map.of()).statusCode(), name + " " + action);
                }
                assertEquals(403, browser.get("/residents?format=xlsx").statusCode());
                String page = browser.html("/residents?includeDeparted=on&page=2");
                assertFalse(page.contains("Cư dân 27"));
                assertFalse(page.contains("format=xlsx"));
                assertEquals(name.equals("staff"), page.contains(">B201</td>"));
            }
            form.put("id", home.id().toString());
            form.put("code", "A101");
            form.put("householdCode", "HK-A101");
            form.put("locationProvided", "true");
            form.put("location", "");
            admin.post("/apartments", "/apartments/save", form);
            assertNull(repository.listApartments().getFirst().location());
            String edit = admin.html("/apartments?edit=" + home.id());
            assertTrue(edit.contains("khóa tài khoản cư dân") && edit.contains("thu hồi xác minh"));
            var resident = new Browser(port, "resident");
            verifyPersonalRequest(repository, admin, resident, home.id());
            var staff = new Browser(port, "staff");
            staff.post("/expenses", "/expenses/save", Map.of("date", "2020-02-10", "category", "Bảo trì",
                    "description", "Kiểm tra báo cáo", "amount", "125000"));
            String report = staff.html("/reports?month=2020-02");
            assertTrue(report.contains(">125.000 ₫</td>") && report.contains(">-125.000 ₫</td>"));
            assertFalse(staff.html("/reports?month=2020-03").contains("125.000 ₫"));
            assertEquals(403, resident.get("/reports?month=2020-02").statusCode());
            verifyContractorLink(admin, staff);
            verifyHouseholdActivation(repository, admin, resident, home.id());
        }
    }

    private static void verifyContractorLink(Browser admin, Browser staff) throws Exception {
        String month = "/facilities?month=2020-02";
        admin.post(month, "/facilities/add", Map.of("month", "2020-02", "name", "Nhà thầu QA", "service", "Bảo trì"));
        String edit = month + "&expense=1";
        var link = new HashMap<>(Map.of("month", "2020-02", "expense", "1", "contractor", "1"));
        assertEquals(403, admin.submit(month, "/facilities/link", link).statusCode());
        staff.post(edit, "/facilities/link", link);
        assertFalse(staff.html(month).contains("Chưa liên kết"));
        assertTrue(staff.html(edit).contains("Gỡ liên kết"));
        link.put("original", "1");
        link.put("contractor", "unlink");
        staff.post(edit, "/facilities/link", link);
        assertTrue(staff.html(month).contains("Chưa liên kết"));
    }

    private static void verifyHandover(AppRepository repository, Browser admin, Browser resident, Browser member,
                                       Long apartment, long memberId) throws Exception {
        var handover = new HashMap<>(Map.of("apartment", apartment.toString(), "resident", Long.toString(memberId), "current", PASSWORD));
        admin.post("/household", "/household/handover", handover);
        assertTrue(admin.html("/household").contains("Cần xác nhận thu hồi"));
        handover.put("confirm", "on");
        admin.post("/household", "/household/handover", handover);
        assertEquals(java.util.List.of(memberId), repository.listResidents(apartment).stream()
                .filter(r -> r.relationship() == HouseholdRelationship.HEAD).map(Resident::id).toList());
        for (var browser : java.util.List.of(resident, member)) {
            assertEquals("/login", browser.get("/profile").headers().firstValue("Location").orElseThrow());
        }
    }

    private static void verifyPersonalRequest(AppRepository repository, Browser admin, Browser resident, Long apartment) throws Exception {
        String requests = resident.html("/requests");
        assertFalse(requests.contains("name=\"reporterName\""));
        assertTrue(requests.contains("<dt>Người báo</dt><dd>Cư dân</dd>"));
        assertTrue(admin.html("/requests").contains("name=\"reporterName\""));
        var request = new HashMap<>(Map.of("apartmentId", apartment.toString(), "reporterName", "Giả mạo",
                "category", "OTHER", "subject", "Kiểm tra", "description", "QA", "handlingNote", "Staff only"));
        resident.post("/requests", "/requests/save", request);
        var saved = repository.listResidentRequests(null, null).getFirst();
        assertEquals("Cư dân", saved.reporterName());
        assertNull(saved.handlingNote());
        var other = repository.listApartments().stream().filter(a -> a.code().equals("B201")).findFirst().orElseThrow();
        request.put("apartmentId", other.id().toString());
        assertEquals(403, resident.submit("/requests", "/requests/save", request).statusCode());
        request.put("apartmentId", apartment.toString());
        request.put("id", Long.toString(saved.id()));
        request.put("status", "RESOLVED");
        assertEquals(403, resident.submit("/requests", "/requests/save", request).statusCode());
        assertEquals(java.util.List.of(saved), repository.listResidentRequests(null, null));
        assertTrue(resident.html("/requests").contains(">Kiểm tra</td>"));
    }

    private static void verifyHouseholdActivation(AppRepository repository, Browser admin, Browser resident, Long apartment) throws Exception {
        var person = new HashMap<>(Map.of("apartmentId", apartment.toString(), "fullName", "Chủ hộ QA",
                "dateOfBirth", "1980-01-01", "gender", "FEMALE", "nationalId", "100000011",
                "relationship", "HEAD", "moveInDate", "2020-01-01"));
        admin.post("/residents", "/residents/save", person);
        person.put("fullName", "Thành viên QA");
        person.put("nationalId", "100000012");
        var duplicate = admin.submit("/residents", "/residents/save", person);
        assertEquals(303, duplicate.statusCode());
        assertEquals("/residents", duplicate.headers().firstValue("Location").orElseThrow());
        assertTrue(admin.html("/residents").contains("Hộ đã có chủ hộ"));
        assertEquals(java.util.List.of("Chủ hộ QA"), repository.listResidents(apartment).stream()
                .filter(r -> r.relationship() == HouseholdRelationship.HEAD).map(Resident::fullName).toList());

        person.put("relationship", "OTHER");
        admin.post("/residents", "/residents/save", person);
        long memberId = repository.listResidents(apartment).stream().filter(r -> "100000012".equals(r.nationalId()))
                .findFirst().orElseThrow().id();
        long headId = repository.listUserAccounts().stream().filter(u -> "qa-resident".equals(u.username()))
                .findFirst().orElseThrow().id();
        repository.verifyRecoveryPhone(headId, "100000011", "0901234567");
        resident.post("/household", "/household/create", Map.of("resident", Long.toString(memberId),
                "phone", "0900000012", "current", PASSWORD));
        String instructions = resident.html("/household");
        assertFalse(instructions.contains("Quên mật khẩu"));
        assertTrue(instructions.contains("Cấp lại mật khẩu"));
        String id = Long.toString(repository.listUserAccounts().stream().filter(u -> "0900000012".equals(u.phone()))
                .findFirst().orElseThrow().id());
        String page = "/account?id=" + id;
        admin.post(page, "/accounts/verify", Map.of("id", id, "nationalId", "100000012", "phone", "0900000012", "current", PASSWORD));
        String initial = "InitialQaExample123";
        admin.post(page, "/accounts/reset", Map.of("id", id, "current", PASSWORD, "password", initial, "confirmation", initial));
        var member = new Browser(resident.origin(), HttpClient.newBuilder().cookieHandler(new CookieManager()).build());
        member.post("/login", "/login", Map.of("identifier", "0900000012", "password", initial));
        String roster = member.html("/residents?includeDeparted=on");
        assertTrue(roster.contains("100000012"));
        assertFalse(roster.contains("100000011"));
        assertFalse(roster.contains("Cư dân 01"));
        assertFalse(member.html("/residents?q=100000011").contains("Chủ hộ QA"));
        assertFalse(member.html("/requests").contains(">Kiểm tra</td>"));
        assertEquals(403, member.get("/accounts").statusCode());
        String personal = "PersonalQaExample456";
        member.post("/profile", "/profile/password", Map.of("current", initial, "password", personal, "confirmation", personal));
        member.post("/login", "/login", Map.of("identifier", "0900000012", "password", personal));
        assertTrue(member.html("/profile").contains("Thành viên QA"));
        verifyHandover(repository, admin, resident, member, apartment, memberId);
    }

    private static String link(String html, String parameter) {
        var match = Pattern.compile("href=\"(/residents\\?[^\"]*" + Pattern.quote(parameter) + "[^\"]*)\"").matcher(html);
        assertTrue(match.find(), parameter);
        return match.group(1).replace("&amp;", "&");
    }

    private record Browser(URI origin, HttpClient client) {
        Browser(int port, String account) throws Exception {
            this(URI.create("http://127.0.0.1:" + port), HttpClient.newBuilder().cookieHandler(new CookieManager()).build());
            post("/login", "/login", Map.of("identifier", account + "@example.test", "password", PASSWORD));
        }

        HttpResponse<byte[]> get(String path) throws Exception {
            return client.send(HttpRequest.newBuilder(origin.resolve(path)).build(), HttpResponse.BodyHandlers.ofByteArray());
        }

        String html(String path) throws Exception {
            var response = get(path);
            assertEquals(200, response.statusCode(), path);
            return new String(response.body(), UTF_8);
        }

        void post(String page, String action, Map<String, String> fields) throws Exception {
            assertEquals(303, submit(page, action, fields).statusCode());
        }

        HttpResponse<Void> submit(String page, String action, Map<String, String> fields) throws Exception {
            var csrf = Pattern.compile("name=\"csrf\" value=\"([^\"]+)\"").matcher(html(page));
            assertTrue(csrf.find());
            var body = new StringBuilder("csrf=").append(csrf.group(1));
            fields.forEach((key, value) -> body.append('&').append(key).append('=').append(URLEncoder.encode(value, UTF_8)));
            var request = HttpRequest.newBuilder(origin.resolve(action)).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
            return client.send(request, HttpResponse.BodyHandlers.discarding());
        }
    }
}
