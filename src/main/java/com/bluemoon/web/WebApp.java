package com.bluemoon.web;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseProvider;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.ResidentNoticeRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.recovery.RecoveryClient;
import com.bluemoon.recovery.RecoveryService;
import com.bluemoon.service.AccessRules;
import com.bluemoon.service.ResidentNoticeService;
import com.bluemoon.service.SessionExpiredException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static com.bluemoon.web.WebHtml.hidden;
import static com.bluemoon.web.WebHtml.text;

public final class WebApp implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(WebApp.class.getName());
    private static final String COOKIE = "BlueMoonWeb";
    private static final long SESSION_AGE = Duration.ofMinutes(30).toNanos();
    private static final int SESSION_LIMIT = 512;
    private static final int FORM_LIMIT = 1024 * 1024;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final HttpServer server;
    private final java.util.concurrent.ExecutorService requests = Executors.newFixedThreadPool(8);
    private final java.util.concurrent.ScheduledExecutorService maintenance = Executors.newSingleThreadScheduledExecutor();
    private final Map<String, Route> routes = new LinkedHashMap<>();
    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();
    private final RecoveryClient recovery;
    private final ResidentNoticeService notices;
    private static final Map<String, String> ASSETS = Map.of(
            "/bluemoon.css", "/web/bluemoon.css",
            "/bluemoon.js", "/web/bluemoon.js",
            "/mark.png", "/ui/brand/bluemoon-mark-on-dark.png",
            "/regular.ttf", "/fonts/BeVietnamPro-Regular.ttf",
            "/medium.ttf", "/fonts/BeVietnamPro-Medium.ttf",
            "/semibold.ttf", "/fonts/BeVietnamPro-SemiBold.ttf",
            "/bold.ttf", "/fonts/BeVietnamPro-Bold.ttf");
    private final Map<String, byte[]> assets = new HashMap<>();
    private final String assetTags;
    private final WebOrigin origin;
    private final Database database;

    public WebApp(Database database, int port, boolean demoRecovery) throws IOException {
        this(database, port, demoRecovery, new WebOrigin(""), "127.0.0.1");
    }

    WebApp(Database database, int port, boolean demoRecovery, WebOrigin origin, String bind) throws IOException {
        this(database, port, demoRecovery ? RecoveryClient.localDemo(RecoveryService.localDemo(database))
                : RecoveryClient.configured(), origin, bind);
    }

    WebApp(Database database, int port, RecoveryClient recovery, WebOrigin origin, String bind) throws IOException {
        if (!bind.equals("127.0.0.1") && !(origin.proxied() && bind.equals("0.0.0.0"))) {
            throw new IllegalArgumentException("Cần cấu hình HTTPS trước khi mở cổng ngoài localhost.");
        }
        this.database = database;
        this.origin = origin;
        var repository = new AppRepository(database);
        this.recovery = recovery;
        notices = new ResidentNoticeService(new ResidentNoticeRepository(database));
        new AccountPages(repository, recovery, notices).register(this);
        new RecordPages(repository).register(this);
        new HouseholdPages(database).register(this);
        new CommunityPages(database).register(this);
        new FacilitiesPages(database).register(this);
        new BillingPages(database, repository).register(this);
        new LateFeePages(database).register(this);
        new FinancePages(database, repository).register(this);
        for (var asset : ASSETS.entrySet()) {
            try (var resource = WebApp.class.getResourceAsStream(asset.getValue())) {
                if (resource == null) throw new IOException("Thiếu tài nguyên " + asset.getKey());
                assets.put(asset.getKey(), resource.readAllBytes());
            }
        }
        assetTags = "<script src=\"/bluemoon.js?v=%x\"></script><link rel=\"stylesheet\" href=\"/bluemoon.css?v=%x\">"
                .formatted(java.util.Arrays.hashCode(assets.get("/bluemoon.js")), java.util.Arrays.hashCode(assets.get("/bluemoon.css")));
        server = HttpServer.create(new InetSocketAddress(bind, port), 32);
        server.setExecutor(requests);
        server.createContext("/", this::handle);
    }

    public int start() {
        server.start();
        maintenance.scheduleWithFixedDelay(() -> {
            sessions.entrySet().removeIf(entry -> entry.getValue().expired());
            try {
                notices.runScheduledReminders();
            } catch (Exception exception) {
                LOG.log(System.Logger.Level.WARNING, "Không chạy được lịch nhắc nợ.");
            }
        }, 0, 1, TimeUnit.MINUTES);
        return server.getAddress().getPort();
    }

    void page(String path, String title, Page page, Role... roles) {
        register("GET", path, new Route(title, Set.of(roles), page, null, null));
    }

    void action(String path, String returnPath, Action action, Role... roles) {
        register("POST", path, new Route(null, Set.of(roles), null, action, returnPath));
    }

    private void register(String method, String path, Route route) {
        if (routes.putIfAbsent(method + " " + path, route) != null) {
            throw new IllegalStateException("Trùng tuyến web " + method + " " + path);
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            headers(exchange);
            String path = exchange.getRequestURI().getRawPath();
            String method = exchange.getRequestMethod();
            if ("GET".equals(method) && "/healthz".equals(path)) {
                try (var connection = database.openConnection()) {
                    if (!connection.isValid(2)) throw new java.sql.SQLException();
                    write(exchange, 200, "text/plain", "ok".getBytes(StandardCharsets.US_ASCII));
                } catch (java.sql.SQLException unavailable) {
                    write(exchange, 503, "text/plain", "unavailable".getBytes(StandardCharsets.US_ASCII));
                }
                return;
            }
            var request = exchange.getRequestHeaders();
            String host = request.getFirst("Host");
            if (!origin.acceptsHost(host, server.getAddress().getPort(), request.getFirst("X-Forwarded-Proto"))) {
                send(exchange, 400, "Yêu cầu không hợp lệ.");
                return;
            }
            if ("GET".equals(method) && ("/favicon.svg".equals(path) || "/favicon.ico".equals(path))) {
                write(exchange, 200, "image/svg+xml", ICON.getBytes(StandardCharsets.UTF_8));
                return;
            }
            if ("GET".equals(method) && assets.containsKey(path)) {
                String type = switch (path.substring(path.lastIndexOf('.'))) {
                    case ".css" -> "text/css; charset=utf-8";
                    case ".js" -> "text/javascript; charset=utf-8";
                    case ".png" -> "image/png";
                    case ".ttf" -> "font/ttf";
                    default -> throw new IOException("Định dạng không hỗ trợ.");
                };
                exchange.getResponseHeaders().set("Cache-Control", "private, max-age=3600");
                write(exchange, 200, type, assets.get(path));
                return;
            }
            Route route = routes.get(method + " " + path);
            if (route == null) {
                if (routes.containsKey("GET " + path) || routes.containsKey("POST " + path)) {
                    exchange.getResponseHeaders().set("Allow", routes.containsKey("GET " + path) ? "GET" : "POST");
                    send(exchange, 405, "Phương thức không được hỗ trợ.");
                } else {
                    send(exchange, 404, "Không tìm thấy trang.");
                }
                return;
            }
            String cookie = sessionCookie(exchange);
            Session session = cookie == null ? null : sessions.get(cookie);
            if (session != null && session.expired()) {
                sessions.remove(cookie, session);
                session = null;
            }
            AppUser user = session == null ? null : session.user;
            try {
                if (user != null) AccessRules.requireSignedIn(user);
                if (!route.roles.isEmpty() && user == null) {
                    redirect(exchange, "/login");
                    return;
                }
                if (!route.roles.isEmpty() && !route.roles.contains(user.role())) {
                    send(exchange, 403, "Bạn không có quyền truy cập trang này.");
                    return;
                }
                if (route.action != null) {
                    if (session == null || !origin.acceptsPost(host, request.getFirst("Origin"), request.getFirst("Sec-Fetch-Site"))) {
                        send(exchange, 403, "Biểu mẫu đã hết hạn. Mở lại trang rồi thử lại.");
                        return;
                    }
                    boolean csv = path.equals("/bank/import") && "text/csv".equalsIgnoreCase(request.getFirst("Content-Type"));
                    var fields = csv ? Map.of("csrf", request.getFirst("X-CSRF-Token") == null ? "" : request.getFirst("X-CSRF-Token"))
                            : parseBody(exchange);
                    boolean minimal = csv || ((path.equals("/notices/acknowledge") || path.equals("/notices/payment-read"))
                    && "return=minimal".equals(request.getFirst("Prefer")));
                    execute(exchange, route, new View(exchange, session, fields), minimal);
                } else {
                    if (session == null) session = newSession(exchange, null, null);
                    var view = new View(exchange, session, parseFields(exchange.getRequestURI().getRawQuery()));
                    String body = route.page.render(view);
                    if (view.redirect != null) redirect(exchange, view.redirect);
                    else if (view.download != null) {
                        var file = view.download;
                        exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + file.name + "\"");
                        write(exchange, 200, file.type, file.bytes);
                    } else {
                        String message = session.flash.getAndSet(null);
                        html(exchange, 200, layout(view, path, view.title == null ? route.title : view.title, body, message));
                    }
                }
            } catch (SessionExpiredException exception) {
                if (cookie != null) sessions.remove(cookie);
                Session guest = newSession(exchange, null, null);
                guest.flash.set("Phiên đăng nhập đã hết hiệu lực. Vui lòng đăng nhập lại.");
                redirect(exchange, "/login");
            } catch (HttpProblem exception) {
                send(exchange, exception.status, exception.getMessage());
            } catch (SecurityException exception) {
                send(exchange, 403, "Bạn không có quyền thực hiện thao tác này.");
            } catch (IllegalArgumentException exception) {
                send(exchange, 400, "Tham số yêu cầu không hợp lệ.");
            } catch (Exception exception) {
                LOG.log(System.Logger.Level.WARNING, "Không xử lý được tuyến web " + method + " " + path);
                send(exchange, 503, "BlueMoon tạm thời chưa xử lý được yêu cầu. Vui lòng thử lại.");
            }
        }
    }

    private void execute(HttpExchange exchange, Route route, View view, boolean minimal) throws Exception {
        String provided = view.get("csrf");
        if (!MessageDigest.isEqual(view.session.csrf.getBytes(StandardCharsets.US_ASCII),
                provided.getBytes(StandardCharsets.UTF_8))) {
            send(exchange, 403, "Biểu mẫu đã hết hạn. Mở lại trang rồi thử lại.");
            return;
        }
        try {
            route.action.run(view);
            if (minimal) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!route.roles.isEmpty()) view.session.flash.compareAndSet(null, "Đã lưu thay đổi.");
        } catch (IllegalArgumentException | IllegalStateException exception) {
            String message = exception.getMessage() == null ? "Thông tin chưa hợp lệ. Vui lòng kiểm tra lại." : exception.getMessage();
            if (minimal) {
                write(exchange, 422, "text/plain; charset=utf-8", message.getBytes(StandardCharsets.UTF_8));
                return;
            }
            view.message(message);
        }
        redirect(exchange, view.redirect == null ? route.returnPath : view.redirect);
    }

    private synchronized Session newSession(HttpExchange exchange, Session previous, AppUser user) {
        if (previous != null) sessions.remove(previous.token, previous);
        if (sessions.size() >= SESSION_LIMIT) sessions.entrySet().removeIf(entry -> entry.getValue().expired());
        if (sessions.size() >= SESSION_LIMIT) throw new HttpProblem(503, "Đang có quá nhiều phiên. Vui lòng thử lại sau.");
        var session = new Session(user);
        sessions.put(session.token, session);
        exchange.getResponseHeaders().set("Set-Cookie", COOKIE + "=" + session.token + origin.cookieFlags());
        return session;
    }

    private static final String ICON = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32">
              <rect width="32" height="32" rx="8" fill="#11214b"/>
              <path d="M7 9A11 11 0 1 0 25 8A10 10 0 1 1 7 9" fill="#ffc248"/>
              <path d="M10 20v-8h3v8m2 0V6h3v14m2 0V10h3v10" fill="#fff"/>
            </svg>""";

    private static String sessionCookie(HttpExchange exchange) {
        String cookie = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookie == null) return null;
        for (String part : cookie.split(";")) {
            String candidate = part.strip();
            if (candidate.startsWith(COOKIE + "=")) {
                String token = candidate.substring(COOKIE.length() + 1);
                return token.matches("[A-Za-z0-9_-]{43}") ? token : null;
            }
        }
        return null;
    }

    private static String token() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static Map<String, String> parseBody(HttpExchange exchange) throws IOException {
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        if (type == null || !"application/x-www-form-urlencoded".equalsIgnoreCase(type.split(";", 2)[0].strip())) {
            throw new HttpProblem(415, "Định dạng biểu mẫu không được hỗ trợ.");
        }
        byte[] bytes = exchange.getRequestBody().readNBytes(FORM_LIMIT + 1);
        if (bytes.length > FORM_LIMIT) throw new HttpProblem(413, "Biểu mẫu vượt quá kích thước cho phép.");
        return parseFields(new String(bytes, StandardCharsets.UTF_8));
    }

    private static Map<String, String> parseFields(String encoded) {
        var fields = new HashMap<String, String>();
        if (encoded == null || encoded.isEmpty()) return fields;
        for (String pair : encoded.split("&", -1)) {
            int delimiter = pair.indexOf('=');
            if (delimiter <= 0 || fields.size() >= 128) throw new IllegalArgumentException();
            String name = URLDecoder.decode(pair.substring(0, delimiter), StandardCharsets.UTF_8);
            String value = URLDecoder.decode(pair.substring(delimiter + 1), StandardCharsets.UTF_8);
            if (fields.putIfAbsent(name, value) != null) throw new IllegalArgumentException();
        }
        return fields;
    }

    private String layout(View view, String path, String title, String content, String message) {
        AppUser user = view.user();
        String notice = message == null ? "" : "<p class=\"notice\" role=\"status\">" + text(message) + "</p>";
        String skip = "<a class=\"skip\" href=\"#main\">Đến nội dung chính</a>";
        if (user == null) return document(title, skip + WebShell.guest(path, title, notice + content));
        var links = new LinkedHashMap<String, String>();
        routes.forEach((key, route) -> {
            if (route.page == null || route.title == null || !route.roles.contains(user.role())) return;
            String url = key.substring(4);
            if (url.indexOf('/', 1) < 0) links.put(url, route.title);
        });
        return document(title, skip + WebShell.workspace(view, links, path, title, notice + content));
    }

    private String document(String title, String markup) {
        return "<!doctype html><html lang=\"vi\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<meta name=\"description\" content=\"BlueMoon, phần mềm quản lý chung cư: thu phí, công nợ, cư dân và vận hành tòa nhà.\">"
                + "<title>"
                + text(title) + " · BlueMoon</title><link rel=\"icon\" href=\"/favicon.svg\" type=\"image/svg+xml\">"
                + assetTags + "</head><body>"
                + markup + "</body></html>";
    }

    private static void headers(HttpExchange exchange) {
        var headers = exchange.getResponseHeaders();
        headers.set("Cache-Control", "no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        // no-referrer makes browsers send Origin: null even on same-origin form posts.
        headers.set("Referrer-Policy", "same-origin");
        headers.set("Content-Security-Policy", "default-src 'none'; style-src 'self'; img-src 'self' data:; "
                + "font-src 'self'; script-src 'self'; connect-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'");
    }

    private void send(HttpExchange exchange, int status, String message) throws IOException {
        html(exchange, status, document("BlueMoon", "<main class=\"error-page\"><h1>" + text(message)
                + "</h1><a href=\"/\">Về trang chính</a></main>"));
    }

    private static void html(HttpExchange exchange, int status, String html) throws IOException {
        write(exchange, status, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
    }

    private static void write(HttpExchange exchange, int status, String type, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length != 0) exchange.getResponseBody().write(bytes);
    }

    private static void redirect(HttpExchange exchange, String target) throws IOException {
        exchange.getResponseHeaders().set("Location", target);
        exchange.sendResponseHeaders(303, -1);
    }

    @Override public void close() {
        server.stop(0);
        requests.shutdownNow();
        maintenance.shutdownNow();
        if (recovery != null) recovery.close();
    }

    public static void main(String[] args) throws Exception {
        var database = DatabaseProvider.INSTANCE.getDatabase();
        new DatabaseBootstrap(database).initialize();
        int port = Integer.parseInt(System.getenv().getOrDefault("BLUEMOON_WEB_PORT", "8090"));
        boolean demo = "true".equalsIgnoreCase(System.getenv("BLUEMOON_WEB_DEMO_OTP"));
        var origin = new WebOrigin(System.getenv().getOrDefault("BLUEMOON_WEB_ORIGIN", ""));
        String bind = System.getenv().getOrDefault("BLUEMOON_WEB_BIND", "127.0.0.1");
        var app = new WebApp(database, port, demo, origin, bind);
        Runtime.getRuntime().addShutdownHook(new Thread(app::close));
        int runningPort = app.start();
        LOG.log(System.Logger.Level.INFO, "BlueMoon Web: " + (origin.proxied() ? origin.origin() : "http://127.0.0.1:" + runningPort));
    }

    @FunctionalInterface interface Page { String render(View view) throws Exception; }
    @FunctionalInterface interface Action { void run(View view) throws Exception; }

    private record Route(String title, Set<Role> roles, Page page, Action action, String returnPath) {}
    private record Download(String name, String type, byte[] bytes) {}

    private static final class Session {
        final String token = token();
        final String csrf = token();
        final long started = System.nanoTime();
        final AppUser user;
        final AtomicReference<String> flash = new AtomicReference<>();
        volatile UUID challenge;

        Session(AppUser user) { this.user = user; }
        boolean expired() { return System.nanoTime() - started >= SESSION_AGE; }
    }

    private static final class HttpProblem extends RuntimeException {
        final int status;
        HttpProblem(int status, String message) { super(message); this.status = status; }
    }

    final class View {
        private final HttpExchange exchange;
        private final Map<String, String> fields;
        private Session session;
        private String redirect;
        private Download download;
        private String title;

        private View(HttpExchange exchange, Session session, Map<String, String> fields) {
            this.exchange = exchange;
            this.session = session;
            this.fields = fields;
        }

        AppUser user() { return session.user; }
        String get(String key) { return fields.getOrDefault(key, ""); }
        byte[] statement(int limit) throws IOException {
            byte[] bytes = "text/csv".equalsIgnoreCase(exchange.getRequestHeaders().getFirst("Content-Type"))
                    ? exchange.getRequestBody().readNBytes(limit + 1) : get("csv").getBytes(StandardCharsets.UTF_8);
            if (bytes.length > limit) throw new HttpProblem(413, "Sao kê vượt quá 5 MiB.");
            return bytes;
        }
        Set<String> fieldNames() { return Set.copyOf(fields.keySet()); }
        boolean checked(String key) { return "on".equals(get(key)) || "true".equals(get(key)); }
        Long optionalId(String key) { return get(key).isBlank() ? null : id(key); }
        UUID challenge() { return session.challenge; }
        void challenge(UUID value) { session.challenge = value; }
        void message(String message) { session.flash.set(message); }
        void title(String value) { title = value; }
        void go(String path) {
            if (!path.startsWith("/") || path.startsWith("//") || path.indexOf('\\') >= 0
                    || path.indexOf('\r') >= 0 || path.indexOf('\n') >= 0) throw new IllegalArgumentException();
            redirect = path;
        }

        void login(AppUser user) { session = newSession(exchange, session, user); }
        void download(String filename, String mediaType, byte[] content) {
            if (!filename.matches("[a-zA-Z0-9._-]+")) throw new IllegalArgumentException();
            download = new Download(filename, mediaType, content);
        }

        long id(String key) {
            try {
                long id = Long.parseLong(get(key));
                if (id > 0) return id;
            } catch (NumberFormatException ignored) {
                // The form field must identify one existing record.
            }
            throw new IllegalArgumentException("Hãy chọn bản ghi hợp lệ.");
        }

        String form(String action, String button, String fields) {
            return "<form method=\"post\" action=\"" + text(action) + "\">" + hidden("csrf", session.csrf)
                    + fields + "<button type=\"submit\">" + text(button) + "</button></form>";
        }
    }
}
