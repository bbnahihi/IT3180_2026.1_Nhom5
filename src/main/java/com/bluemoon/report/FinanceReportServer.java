package com.bluemoon.report;

import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.config.DatabaseProvider;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.ExpenseRepository;
import com.bluemoon.model.AnnualFeeEntry;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.AccessRules;
import com.bluemoon.service.AccountLockedException;
import com.bluemoon.service.AuthService;
import com.bluemoon.service.CollectionService;
import com.bluemoon.service.MonthlyFinanceReportService;
import com.bluemoon.service.SessionExpiredException;
import com.bluemoon.ui.AnnualReportSigner;
import com.bluemoon.ui.MonthlyReportExporter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class FinanceReportServer implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(FinanceReportServer.class.getName());
    private static final String COOKIE = "__Host-BlueMoonReport";
    private static final int SESSION_SECONDS = 1800;
    private static final int MAX_SESSIONS = 256;
    private static final int MAX_LOGIN_BODY = 4096;
    private static final Set<String> LOGIN_FIELDS = Set.of("username", "password");
    private final String origin;
    private final AuthService auth;
    private final MonthlyFinanceReportService reports;
    private final CollectionService collections;
    private final AnnualReportSigner signer;
    private final Map<String, Session> sessions = new HashMap<>();
    private final Map<String, Asset> assets;
    private final HttpServer server;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16), Thread.ofPlatform().daemon().name("finance-web-", 0).factory());
    private long loginWindow = System.nanoTime();
    private int loginAttempts;

    public FinanceReportServer(int port, URI origin, AuthService auth, MonthlyFinanceReportService reports,
                               CollectionService collections, AnnualReportSigner signer)
            throws IOException {
        if (!"https".equals(origin.getScheme()) || origin.getHost() == null || origin.getRawUserInfo() != null
                || !origin.getRawPath().isEmpty() || origin.getRawQuery() != null || origin.getRawFragment() != null
                || origin.getPort() == 443 || origin.getPort() == 0 || origin.getPort() > 65535) {
            throw new IllegalArgumentException("BLUEMOON_REPORT_ORIGIN phải là origin HTTPS của trang báo cáo.");
        }
        this.origin = origin.toString();
        this.auth = auth;
        this.reports = reports;
        this.collections = Objects.requireNonNull(collections);
        this.signer = signer;
        assets = Map.of(
                "/report.css", asset("/report/report.css", "text/css; charset=UTF-8"),
                "/bluemoon.png", asset("/ui/brand/bluemoon-mark-on-dark.png", "image/png"),
                "/regular.ttf", asset("/fonts/BeVietnamPro-Regular.ttf", "font/ttf"),
                "/bold.ttf", asset("/fonts/BeVietnamPro-Bold.ttf", "font/ttf"));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 16);
        server.setExecutor(workers);
        server.createContext("/", this::handle);
    }

    public int start() {
        server.start();
        return server.getAddress().getPort();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            exchange.getResponseHeaders().set("Referrer-Policy", "same-origin");
            exchange.getResponseHeaders().set("Content-Security-Policy", "default-src 'none'; "
                    + "style-src 'self'; style-src-attr 'unsafe-inline'; img-src 'self'; font-src 'self'; "
                    + "form-action 'self'; frame-ancestors 'none'; base-uri 'none'");
            try {
                route(exchange);
            } catch (SessionExpiredException exception) {
                endSession(exchange);
                redirect(exchange, "/login");
            } catch (SQLException exception) {
                LOG.log(System.Logger.Level.WARNING, "Không tải được dữ liệu báo cáo web BlueMoon.");
                error(exchange, 503, "Dịch vụ tạm thời không khả dụng. Vui lòng thử lại sau.");
            }
        }
    }

    private void route(HttpExchange exchange) throws IOException, SQLException {
        String path = exchange.getRequestURI().getRawPath();
        String query = exchange.getRequestURI().getRawQuery();
        String method = exchange.getRequestMethod();
        if ("/".equals(path)) {
            if (requireMethod(exchange, "GET")) report(exchange, query);
            return;
        }
        if ("/statement".equals(path)) {
            if (requireMethod(exchange, "GET")) statement(exchange, query);
            return;
        }
        if (query != null) {
            error(exchange, 404, "Không tìm thấy trang.");
            return;
        }
        switch (path) {
            case "/login" -> {
                if ("GET".equals(method)) html(exchange, 200, FinanceReportPage.login(""));
                else if (requireMethod(exchange, "POST", "GET, POST") && requireOrigin(exchange)) login(exchange);
            }
            case "/logout" -> {
                if (requireMethod(exchange, "POST") && requireOrigin(exchange)) {
                    endSession(exchange);
                    redirect(exchange, "/login");
                }
            }
            default -> {
                Asset asset = assets.get(path);
                if (asset == null) error(exchange, 404, "Không tìm thấy trang.");
                else if (requireMethod(exchange, "GET")) send(exchange, 200, asset.type(), asset.bytes());
            }
        }
    }

    private void report(HttpExchange exchange, String query) throws IOException, SQLException {
        AppUser user = sessionUser(sessionToken(exchange));
        if (user == null) {
            redirect(exchange, "/login");
            return;
        }
        if (user.role() == Role.RESIDENT) {
            AccessRules.requireSignedIn(user);
            if (query != null) {
                error(exchange, 404, "Không tìm thấy trang.");
                return;
            }
            html(exchange, 200, FinanceReportPage.statement(LocalDate.now(VIETNAM).getYear(), signer != null, ""));
            return;
        }
        var months = reports.months(user);
        YearMonth month = months.getFirst();
        if (query != null) {
            try {
                if (!query.matches("month=[0-9]{4}-[0-9]{2}")) throw new IllegalArgumentException();
                month = YearMonth.parse(query.substring("month=".length()));
                if (!months.contains(month)) throw new IllegalArgumentException();
            } catch (DateTimeParseException | IllegalArgumentException exception) {
                error(exchange, 400, "Tháng báo cáo không hợp lệ.");
                return;
            }
        }
        html(exchange, 200, FinanceReportPage.report(months, month, reports.report(user, month)));
    }

    private void statement(HttpExchange exchange, String query) throws IOException, SQLException {
        AppUser user = sessionUser(sessionToken(exchange));
        if (user == null) {
            redirect(exchange, "/login");
            return;
        }
        if (user.role() != Role.RESIDENT) {
            redirect(exchange, "/");
            return;
        }
        if (signer == null) {
            AccessRules.requireSignedIn(user);
            error(exchange, 503, "Dịch vụ ký số sao kê chưa được cấu hình.");
            return;
        }
        int year = LocalDate.now(VIETNAM).getYear();
        if (query == null || !query.matches("year=[0-9]{4}")) {
            html(exchange, 400, FinanceReportPage.statement(year, true, "Năm sao kê không hợp lệ."));
            return;
        }
        year = Integer.parseInt(query.substring("year=".length()));
        List<AnnualFeeEntry> entries;
        try {
            entries = collections.annualStatement(user, year);
        } catch (IllegalArgumentException exception) {
            html(exchange, 400, FinanceReportPage.statement(LocalDate.now(VIETNAM).getYear(), true, exception.getMessage()));
            return;
        }
        if (entries.isEmpty()) {
            html(exchange, 404, FinanceReportPage.statement(year, true, "Năm đã chọn chưa có giao dịch phí."));
            return;
        }
        byte[] body;
        try {
            body = MonthlyReportExporter.signedResidentStatement(year, entries, signer);
        } catch (IOException exception) {
            LOG.log(System.Logger.Level.WARNING, "Không tạo được sao kê ký số BlueMoon.");
            html(exchange, 503, FinanceReportPage.statement(year, true,
                    "Chưa tạo được sao kê ký số. Vui lòng thử lại sau."));
            return;
        }
        AccessRules.requireSignedIn(user);
        exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"sao-ke-phi-" + year + ".pdf\"");
        send(exchange, 200, "application/pdf", body);
    }

    private void login(HttpExchange exchange) throws IOException, SQLException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !"application/x-www-form-urlencoded".equalsIgnoreCase(contentType.split(";", 2)[0].strip())) {
            error(exchange, 415, "Định dạng yêu cầu đăng nhập không hợp lệ.");
            return;
        }
        if (!allowLoginAttempt()) {
            exchange.getResponseHeaders().set("Retry-After", "60");
            html(exchange, 429, FinanceReportPage.login("Có quá nhiều yêu cầu đăng nhập. Vui lòng thử lại sau một phút."));
            return;
        }
        byte[] body = exchange.getRequestBody().readNBytes(MAX_LOGIN_BODY + 1);
        if (body.length > MAX_LOGIN_BODY) {
            error(exchange, 413, "Yêu cầu đăng nhập quá dài.");
            return;
        }
        Map<String, String> fields;
        try {
            fields = loginFields(new String(body, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException exception) {
            html(exchange, 400, FinanceReportPage.login("Vui lòng nhập lại thông tin đăng nhập."));
            return;
        }
        AppUser user;
        try {
            user = auth.login(fields.get("username"), fields.get("password"));
        } catch (AccountLockedException exception) {
            user = null;
        }
        if (user == null) {
            html(exchange, 401, FinanceReportPage.login("Không thể đăng nhập. Kiểm tra thông tin đăng nhập."));
            return;
        }
        String token = newSession(sessionToken(exchange), user);
        if (token == null) {
            html(exchange, 503, FinanceReportPage.login("Dịch vụ đang bận. Vui lòng thử lại sau."));
            return;
        }
        setCookie(exchange, token, SESSION_SECONDS);
        redirect(exchange, "/");
    }

    private static Map<String, String> loginFields(String form) {
        var fields = new HashMap<String, String>();
        for (String pair : form.split("&", -1)) {
            int equals = pair.indexOf('=');
            if (equals <= 0) throw new IllegalArgumentException();
            String key = pair.substring(0, equals);
            if (!LOGIN_FIELDS.contains(key) || fields.putIfAbsent(key,
                    URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8)) != null) {
                throw new IllegalArgumentException();
            }
        }
        if (!fields.keySet().equals(LOGIN_FIELDS) || fields.get("username").length() > 254) {
            throw new IllegalArgumentException();
        }
        return fields;
    }

    private synchronized boolean allowLoginAttempt() {
        long now = System.nanoTime();
        if (now - loginWindow >= TimeUnit.MINUTES.toNanos(1)) {
            loginWindow = now;
            loginAttempts = 0;
        }
        if (loginAttempts >= 30) return false;
        loginAttempts++;
        return true;
    }

    private synchronized String newSession(String oldToken, AppUser user) {
        long now = System.nanoTime();
        sessions.remove(oldToken);
        sessions.values().removeIf(session -> session.expired(now));
        if (sessions.size() >= MAX_SESSIONS) return null;
        String token = UUID.randomUUID().toString();
        sessions.put(token, new Session(user, now));
        return token;
    }

    private synchronized AppUser sessionUser(String token) {
        Session session = sessions.get(token);
        if (session == null) return null;
        if (session.expired(System.nanoTime())) {
            sessions.remove(token);
            return null;
        }
        return session.user();
    }

    private synchronized void endSession(HttpExchange exchange) {
        sessions.remove(sessionToken(exchange));
        setCookie(exchange, "", 0);
    }

    private static String sessionToken(HttpExchange exchange) {
        for (String header : exchange.getRequestHeaders().getOrDefault("Cookie", java.util.List.of())) {
            for (String pair : header.split(";")) {
                String field = pair.strip();
                if (field.startsWith(COOKIE + "=")) return field.substring(COOKIE.length() + 1);
            }
        }
        return "";
    }

    private static void setCookie(HttpExchange exchange, String token, int seconds) {
        exchange.getResponseHeaders().set("Set-Cookie", COOKIE + "=" + token + "; Path=/; Max-Age=" + seconds
                + "; Secure; HttpOnly; SameSite=Strict");
    }

    private boolean requireOrigin(HttpExchange exchange) throws IOException {
        if (origin.equals(exchange.getRequestHeaders().getFirst("Origin"))) return true;
        error(exchange, 403, "Nguồn gửi yêu cầu không hợp lệ.");
        return false;
    }

    private static boolean requireMethod(HttpExchange exchange, String method) throws IOException {
        return requireMethod(exchange, method, method);
    }

    private static boolean requireMethod(HttpExchange exchange, String method, String allowed) throws IOException {
        if (method.equals(exchange.getRequestMethod())) return true;
        exchange.getResponseHeaders().set("Allow", allowed);
        error(exchange, 405, "Thao tác không được hỗ trợ.");
        return false;
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(303, -1);
    }

    private static void error(HttpExchange exchange, int status, String message) throws IOException {
        html(exchange, status, FinanceReportPage.error(message));
    }

    private static void html(HttpExchange exchange, int status, String body) throws IOException {
        send(exchange, status, "text/html; charset=UTF-8", body.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }

    private static Asset asset(String path, String type) throws IOException {
        try (var stream = Objects.requireNonNull(FinanceReportServer.class.getResourceAsStream(path), path)) {
            return new Asset(type, stream.readAllBytes());
        }
    }

    @Override public void close() {
        server.stop(0);
        workers.shutdownNow();
    }

    public static void main(String[] args) throws Exception {
        var database = DatabaseProvider.INSTANCE.getDatabase();
        var repository = new AppRepository(database);
        int port = Integer.parseInt(System.getenv().getOrDefault("BLUEMOON_REPORT_PORT", "8092"));
        URI origin = URI.create(System.getenv().getOrDefault("BLUEMOON_REPORT_ORIGIN", ""));
        var server = new FinanceReportServer(port, origin, new AuthService(repository),
                new MonthlyFinanceReportService(repository, new ExpenseRepository(database)),
                new CollectionService(repository), AnnualReportSigner.configured());
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        LOG.log(System.Logger.Level.INFO, "Báo cáo BlueMoon đang chạy tại 127.0.0.1:" + server.start());
        new CountDownLatch(1).await();
    }

    private record Asset(String type, byte[] bytes) {}

    private record Session(AppUser user, long startedAt) {
        boolean expired(long now) {
            return now - startedAt >= TimeUnit.SECONDS.toNanos(SESSION_SECONDS);
        }
    }
}
