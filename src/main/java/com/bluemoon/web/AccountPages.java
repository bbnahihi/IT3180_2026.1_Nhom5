package com.bluemoon.web;

import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Domain.UserAccount;
import com.bluemoon.model.ResidentNotice;
import com.bluemoon.recovery.RecoveryClient;
import com.bluemoon.recovery.RecoveryService;
import com.bluemoon.service.AccountLockedException;
import com.bluemoon.service.AccountService;
import com.bluemoon.service.ApartmentService;
import com.bluemoon.service.AuthService;
import com.bluemoon.service.BillingService;
import com.bluemoon.service.CollectionService;
import com.bluemoon.service.CollectionService.DebtAge;
import com.bluemoon.service.CollectionService.DebtFilter;
import com.bluemoon.service.CollectionService.DebtSummary;
import com.bluemoon.service.ContactInfo;
import com.bluemoon.service.ResidentRequestService;
import com.bluemoon.service.ResidentService;
import com.bluemoon.ui.CsvExporter;
import com.bluemoon.ui.PaymentQr;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static com.bluemoon.model.Domain.Role.ADMIN;
import static com.bluemoon.model.Domain.Role.RESIDENT;
import static com.bluemoon.model.Domain.VIETNAM;
import static com.bluemoon.web.WebHtml.*;

final class AccountPages {
    private final AppRepository repository;
    private final AccountService accounts;
    private final ApartmentService apartments;
    private final AuthService auth;
    private final BillingService billing;
    private final CollectionService collections;
    private final RecoveryClient recovery;
    private final RateLimit logins = new RateLimit(60);
    private final RateLimit requests = new RateLimit(30);
    private final RateLimit attempts = new RateLimit(120);

    private final com.bluemoon.service.ResidentNoticeService notices;

    AccountPages(AppRepository repository, RecoveryClient recovery, com.bluemoon.service.ResidentNoticeService notices) {
        this.notices = notices;
        this.repository = repository;
        this.accounts = new AccountService(repository);
        this.apartments = new ApartmentService(repository);
        this.auth = new AuthService(repository);
        this.billing = new BillingService(repository);
        this.collections = new CollectionService(repository);
        this.recovery = recovery;
    }

    void register(WebApp app) {
        app.page("/", null, v -> {
            v.go(v.user() == null ? "/login" : "/dashboard");
            return "";
        });
        app.page("/dashboard", "Tổng quan", this::dashboard, Role.values());
        app.page("/dashboard/today", null, this::todayCsv, Role.ACCOUNTANT);
        app.page("/notices/pending", null, v -> {
            var pending = v.checked("paymentsOnly") ? notices.pendingPayment(v.user()) : notices.nextPopup(v.user());
            String alert = switch (pending) {
                case ResidentNotice.Emergency e -> e.id() + "\n" + e.sender() + "\n" + e.message();
                case ResidentNotice.PaymentAlert p -> "PT-" + p.paymentId() + "\n" + p.message();
                case null -> "";
            };
            v.download("alert.txt", "text/plain; charset=utf-8", alert.getBytes(StandardCharsets.UTF_8));
            return "";
        }, RESIDENT);
        app.action("/notices/payment-read", "/notices", v -> notices.acknowledgePayment(v.user(), v.id("paymentId")), RESIDENT);
        app.page("/login", "Đăng nhập", this::loginPage);
        app.action("/login", "/login", this::login);
        app.page("/setup", "Tạo tài khoản quản trị đầu tiên", this::setup);
        app.action("/setup", "/setup", v -> {
            if (repository.hasUsers()) { v.go("/login"); return; }
            accounts.createInitialAdmin(v.get("username"), v.get("displayName"), v.get("email"), v.get("phone"),
                    v.get("password"), v.get("confirmation"));
            v.message("Đã tạo tài khoản quản trị. Bạn có thể đăng nhập.");
            v.go("/login");
        });
        app.action("/logout", "/login", v -> {
            v.login(null);
            v.message("Bạn đã đăng xuất.");
        }, Role.values());
        app.page("/profile", "Tài khoản của tôi", this::profile, Role.values());
        app.action("/profile/password", "/profile", v -> {
            accounts.changePassword(v.user(), v.get("current"), v.get("password"), v.get("confirmation"));
            v.login(null);
            v.message("Đã đổi mật khẩu. Vui lòng đăng nhập lại.");
            v.go("/login");
        }, Role.values());
        app.page("/accounts", "Tài khoản & phân quyền", this::list, ADMIN);
        app.page("/account", null, this::edit, ADMIN);
        app.action("/accounts/create", "/accounts", v -> accounts.create(v.user(), v.get("username"), v.get("displayName"),
                Role.valueOf(v.get("role")), v.optionalId("apartment"), v.get("email"), v.get("phone"), v.get("password"),
                v.get("confirmation")), ADMIN);
        app.action("/accounts/active", "/accounts", v -> {
            accountLocation(v);
            accounts.setActive(v.user(), v.id("id"), v.checked("active"), v.get("current"));
        }, ADMIN);
        app.action("/accounts/role", "/accounts", v -> {
            accountLocation(v);
            accounts.changeRole(v.user(), v.id("id"), Role.valueOf(v.get("role")), v.optionalId("apartment"), v.get("current"));
        }, ADMIN);
        app.action("/accounts/reset", "/accounts", v -> {
            accountLocation(v);
            accounts.resetPassword(v.user(), v.id("id"), v.get("current"), v.get("password"), v.get("confirmation"));
        }, ADMIN);
        app.action("/accounts/verify", "/accounts", v -> {
            accountLocation(v);
            accounts.verifyRecoveryPhone(v.user(), v.id("id"), v.get("nationalId"), v.get("phone"), v.get("current"));
        }, ADMIN);
        app.action("/accounts/revoke", "/accounts", v -> {
            accountLocation(v);
            accounts.revokeRecoveryPhone(v.user(), v.id("id"), v.get("current"));
        }, ADMIN);
        app.page("/forgot", "Lấy lại mật khẩu", this::forgot);
        app.action("/forgot/request", "/forgot", this::requestRecovery);
        app.action("/forgot/complete", "/forgot", this::completeRecovery);
        app.action("/forgot/restart", "/forgot", v -> {
            if (v.user() != null) { v.go("/profile"); return; }
            v.challenge(null);
        });
    }

    private String todayCsv(WebApp.View v) throws Exception {
        var today = LocalDate.now(VIETNAM);
        var rows = collections.dashboardPayments(v.user(), today).stream().map(p -> List.of(
                "PT-" + p.id(), DAY.format(today), p.apartmentCode(), p.payerName(), p.feeName(), p.period(),
                p.amount().toPlainString(), enumLabel(p.method()))).toList();
        v.download("phieu-thu-" + today + ".csv", "text/csv; charset=utf-8", CsvExporter.bytes(
                List.of("Phiếu thu", "Ngày thu", "Căn hộ", "Người nộp", "Khoản thu", "Kỳ", "Số tiền (VND)", "Hình thức"), rows));
        return "";
    }

    private String residentRequests(WebApp.View v) throws SQLException {
        var latest = new ResidentRequestService(repository).list(v.user()).stream()
                .max(java.util.Comparator.comparing(com.bluemoon.model.Domain.ResidentRequest::createdAt));
        String content = latest.map(request -> "<p>" + text(request.subject()) + "<small>Gửi " + DAY.format(request.createdAt())
                + " · " + switch (request.status()) {
                    case RECEIVED -> "Mới tiếp nhận";
                    case IN_PROGRESS -> "Đang xử lý";
                    case RESOLVED -> "Đã hoàn tất";
                } + "</small></p>").orElse("<p class=\"empty\">Chưa có yêu cầu nào.</p>");
        return linkedPanel("Yêu cầu của tôi", "/requests", "Xem tất cả", content);
    }

    private static String linkedPanel(String title, String url, String label, String content) {
        return "<section class=\"panel\"><div class=\"panel-heading\"><h2>" + text(title) + "</h2><a href=\"" + text(url)
                + "\">" + text(label) + "</a></div>" + content + "</section>";
    }

    private String dashboard(WebApp.View v) throws SQLException {
        var user = v.user();
        boolean resident = user.role() == RESIDENT;
        var periods = billing.list(user);
        Long selected = v.optionalId("periodId");
        var period = periods.stream().filter(p -> selected == null || p.id() == selected).findFirst().orElse(null);
        if (selected != null && period == null) throw new IllegalArgumentException("Kỳ thu không hợp lệ.");
        var html = new StringBuilder("<div class=\"overview\">");
        int pending = resident ? notices.pendingEmergencies(user).size() : 0;
        if (pending > 0) html.append("<p class=\"notice\" role=\"alert\"><a href=\"/notices\">Có ").append(pending)
                .append(" cảnh báo khẩn chưa xác nhận. Xem cảnh báo</a></p>");
        boolean accountant = user.role() == Role.ACCOUNTANT;
        var today = LocalDate.now(VIETNAM);
        var payments = collections.dashboardPayments(user, today);
        int hour = LocalTime.now(VIETNAM).getHour();
        String greeting = hour < 11 ? "Chào buổi sáng" : hour < 13 ? "Chào buổi trưa" : hour < 18 ? "Chào buổi chiều" : "Chào buổi tối";
        String name = user.displayName().strip();
        html.append("<div class=\"dashboard-title\"><h2>").append(greeting).append(", ")
                .append(text(name.substring(name.lastIndexOf(' ') + 1))).append("</h2>");
        if (resident) html.append("<a class=\"primary\" href=\"/requests?new=1#request-editor\">Gửi yêu cầu mới</a>");
        else if (accountant && period == null) html.append("<a class=\"primary\" href=\"/billing\">Tạo kỳ thu</a>");
        else if (accountant && !payments.isEmpty()) html.append("<a class=\"outline\" href=\"/dashboard/today\">Xuất CSV</a>");
        else if (!accountant && period != null) html.append("<a class=\"outline\" href=\"/billing/print?periodId=")
                .append(period.id()).append("\">In thông báo phí</a>");
        html.append("</div>");
        if (resident) {
            var homes = apartments.list(user);
            if (homes.isEmpty()) return html.append("<p>Tài khoản chưa được liên kết với căn hộ.</p></div>").toString();
            var home = homes.getFirst();
            html.append("<small>Căn hộ ").append(text(home.code()));
            if (home.areaM2() != null) html.append(" · ").append(NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).format(home.areaM2())).append(" m²");
            html.append(" · ").append(new ResidentService(repository).list(user, home.id()).size()).append(" nhân khẩu</small>");
        }
        if (period == null) return html.append("<p>Chưa có kỳ thu để hiển thị.</p>")
                .append(resident ? residentRequests(v) : "").append("</div>").toString();
        long id = period.id();
        var currency = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("vi-VN"));
        var current = collections.debtPage(user, new DebtFilter(id, null, null, null, "", DebtAge.ALL, null), 0, 1);
        var totals = current.summary();
        html.append("<form action=\"/dashboard\"><label>Bạn đang xem <select name=\"periodId\">");
        for (var p : periods) html.append("<option value=\"").append(p.id()).append(p.id() == id ? "\" selected>" : "\">")
                .append("Kỳ thu tháng ").append(p.label()).append("</option>");
        html.append("</select></label><button>Xem</button>");
        if (!resident) html.append(accountant ? "Hôm nay " : "Hạn nộp ").append(DAY.format(accountant ? today : period.dueDate()));
        html.append("</form>");
        String detail;
        if (resident) {
            var charges = collections.charges(user, id, "");
            var openCharges = charges.stream().filter(c -> c.balance().signum() > 0).toList();
            long open = openCharges.size();
            String breakdown = charges.isEmpty() ? "<p class=\"empty\">Chưa có khoản thu để hiển thị.</p>"
                    : table(List.of("Khoản thu", "Phải thu"), charges.stream()
                            .map(c -> List.of(text(c.feeName()) + "<small>" + text(BillingPages.formula(c)) + "</small>",
                                    currency.format(c.amount()))).toList())
                    + "<p>Tổng cộng <b>" + currency.format(totals.totalDue()) + "</b></p>";
            detail = linkedPanel("Chi tiết khoản thu", "/billing", "Xem các kỳ trước", breakdown);
            var debts = collections.debts(user, null, null, null, null, "");
            var credit = debts.isEmpty() ? BigDecimal.ZERO : debts.getFirst().creditBalance();
            var other = debts.stream().filter(d -> !d.period().equals(period.label()) && d.balance().signum() > 0)
                    .map(d -> d.balance()).reduce(BigDecimal.ZERO, BigDecimal::add);
            boolean prepaid = !charges.isEmpty() && totals.balance().signum() <= 0 && credit.signum() > 0;
            String bill = "<p>Căn hộ chưa có khoản thu trong kỳ này.</p>";
            if (!charges.isEmpty() && !current.rows().isEmpty()) {
                var status = current.rows().getFirst().status();
                String badge = prepaid ? "<span class=\"prepaid\">Nộp thừa</span>"
                        : "<span class=\"" + status.name() + "\">" + text(enumLabel(status)) + "</span>";
                bill = "<div class=\"bill-status\"><small>Hạn nộp " + DAY.format(period.dueDate()) + "</small>" + badge + "</div>"
                        + "<strong class=\"balance\">" + currency.format(prepaid ? credit : totals.balance()) + "</strong>"
                        + (prepaid ? "<p>Số dư nộp trước</p>" : "<p>Còn phải nộp</p>")
                        + progress(totals) + "<p>Tổng phí kỳ này <b>" + currency.format(totals.totalDue())
                        + "</b></p><p>Đã thanh toán <b>" + currency.format(totals.paid()) + "</b></p>";
            }
            html.append("<div class=\"columns household\">").append(section("Phí tháng " + period.label(), bill
                            + (!prepaid && credit.signum() > 0 ? "<p>Số dư nộp trước <b>" + currency.format(credit) + "</b></p>" : "")
                            + (other.signum() > 0 ? "<p>Còn nợ các kỳ khác <b>" + currency.format(other) + "</b></p>" : "")
                            + "<p class=\"bank-info\">" + text(PaymentQr.bankInformation()) + "</p>"
                            + (open == 0 ? "" : "<a class=\"primary\" href=\"/transfers"
                                    + (open == 1 ? "?chargeId=" + openCharges.getFirst().id() : "")
                                    + "\">Xem mã QR chuyển khoản</a>")))
                    .append("<div>").append(detail).append(residentRequests(v)).append("</div>");
        } else {
            var age = accountant ? DebtAge.OUTSTANDING : DebtAge.FOLLOW_UP;
            int page = BillingPages.pageIndex(v, "page");
            String query = v.get("q").strip();
            var followUp = collections.debtPage(user, new DebtFilter(id, null, null, null, query, age, null), page, 4);
            String first;
            if (accountant) {
                BigDecimal received = payments.stream().map(PaymentRecord::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
                long transfers = payments.stream().filter(p -> p.method() == PaymentMethod.BANK_TRANSFER).count();
                first = metric("Thu hôm nay", currency.format(received), payments.size() + " phiếu thu · " + transfers + " chuyển khoản", "/bank");
            } else {
                first = metric("Tổng phải thu", currency.format(totals.totalDue()), totals.total() + " căn có bảng kê", "/reports");
            }
            html.append("<dl class=\"totals\">").append(first)
                    .append(metric(accountant ? "Đã thu kỳ này" : "Đã thu", currency.format(totals.paid()), "Đã cấn trừ vào các khoản thu", "/payments"))
                    .append(metric("Còn phải thu", currency.format(totals.balance()), totals.outstanding() + " căn còn nợ", "/debts"))
                    .append(metric("Tỉ lệ thu", percent(totals), progress(totals) + "<small>" + totals.complete() + " / " + totals.billed()
                            + " căn đã nộp đủ</small>", "moon")).append("</dl>");
            var debtRows = followUp.rows().stream().map(debt -> {
                boolean prepaid = debt.balance().signum() <= 0 && debt.creditBalance().signum() > 0;
                return List.of("<div class=\"home\"><span class=\"avatar\" aria-hidden=\"true\">" + text(debt.apartmentCode())
                                + "</span><span>" + text(debt.apartmentCode()) + "<small>" + text(debt.householdName()) + "</small></span></div>",
                        currency.format(prepaid ? debt.creditBalance().negate() : debt.balance()),
                        prepaid ? "<span class=\"prepaid\">Nộp thừa</span>"
                                : "<span class=\"" + debt.status().name() + "\">" + text(enumLabel(debt.status())) + "</span>");
            }).toList();
            String record = accountant ? "<a class=\"primary\" href=\"/collection?periodId=" + id + "\">Ghi nhận thanh toán</a>" : "";
            String title = accountant ? "Cần thu" : "Cần theo dõi";
            long count = followUp.summary().total();
            String filters = hidden("periodId", id) + hidden("q", query);
            String pages = count <= 4 && page == 0 ? "" : "<form action=\"/dashboard\">" + filters
                    + (page > 0 ? "<button name=\"page\" value=\"" + page + "\">Trang trước</button>" : "")
                    + "Trang " + (page + 1) + " / " + Math.max(1, (count + 3) / 4)
                    + ((page + 1L) * 4 < count ? "<button name=\"page\" value=\"" + (page + 2) + "\">Trang sau</button>" : "") + "</form>";
            detail = "<section class=\"panel\"><div class=\"debt-tools\"><h2>" + title + " <small>" + count + " căn</small></h2>"
                    + "<form action=\"/dashboard\">" + hidden("periodId", id)
                    + "<input type=\"search\" name=\"q\" aria-label=\"Tìm căn hộ theo mã hoặc tên hộ\" placeholder=\"Tìm căn hộ…\" value=\""
                    + text(query) + "\"></form>" + record + "</div>"
                    + table(title, List.of("Căn hộ", accountant ? "Còn nợ" : "Còn nợ / Số dư", "Trạng thái"), debtRows) + pages
                    + "<a href=\"/debts?periodId=" + id + "&amp;overdue=" + (accountant ? "open" : "follow-up") + "\">Công nợ theo hộ</a></section>";
            html.append("<div class=\"columns staff\">").append(detail);
        }
        var feed = new StringBuilder();
        if (payments.isEmpty()) feed.append(accountant ? "<p class=\"empty\">Chưa có giao dịch hôm nay.</p>" : "<p class=\"empty\">Chưa có giao dịch.</p>");
        for (var p : payments.stream().limit(4).toList()) feed.append("<a class=\"entry\" href=\"/payments/receipt?paymentId=").append(p.id()).append("\">")
                .append(resident ? "" : "<span class=\"avatar\" aria-hidden=\"true\">" + text(WebShell.initials(p.payerName())) + "</span>")
                .append("<span>").append(text(resident ? "Kỳ " + p.period() : p.payerName())).append("<small>").append(text(resident ? p.feeName() : p.apartmentCode()))
                .append(" · ").append(text(enumLabel(p.method()))).append("</small></span><span>").append(currency.format(p.amount()))
                .append("<small>").append(DAY.format(p.paidAt())).append("</small></span></a>");
        String feedTitle = resident ? "Nộp tiền gần đây" : accountant ? "Giao dịch hôm nay" : "Giao dịch gần đây";
        html.append(linkedPanel(feedTitle, "/payments", resident ? "Lịch sử nộp tiền" : accountant ? "Lịch sử thu" : "Xem tất cả", feed.toString()));
        return html.append("</div></div>").toString();
    }

    private static String metric(String label, String value, String detail, String icon) {
        return "<div><dt>" + label + WebShell.icon(icon) + "</dt><dd>" + text(value) + "</dd><dd>" + detail + "</dd></div>";
    }

    private static String percent(DebtSummary totals) {
        if (totals.totalDue().signum() <= 0) return "0%";
        BigDecimal rate = totals.paid().movePointRight(2).divide(totals.totalDue(), 1, RoundingMode.HALF_UP);
        return rate.toPlainString().replace('.', ',') + "%";
    }

    private static String progress(DebtSummary totals) {
        if (totals.totalDue().signum() <= 0) return "Chưa phát sinh phí";
        return "<progress aria-label=\"Tỉ lệ thu\" title=\"" + percent(totals) + "\" max=\"" + totals.totalDue().toPlainString()
                + "\" value=\"" + totals.paid().toPlainString() + "\"></progress>";
    }

    private String loginPage(WebApp.View v) throws SQLException {
        if (v.user() != null) { v.go("/dashboard"); return ""; }
        if (!repository.hasUsers()) { v.go("/setup"); return ""; }
        return "<p>Chào mừng trở lại! Đăng nhập để xem và quản lý thu phí chung cư BlueMoon.</p>"
                + v.form("/login", "Đăng nhập", """
                <label class="with-icon">Tên đăng nhập, email hoặc số điện thoại%s<input name="identifier" autocomplete="username" placeholder="Nhập tên đăng nhập, email hoặc số điện thoại" autofocus required></label>
                """.formatted(WebShell.icon("user")) + authPassword(false) + "<a href=\"/forgot\">Lấy lại mật khẩu</a>")
                + "<p class=\"auth-foot\">Tài khoản do Ban quản trị chung cư BlueMoon cấp.<br>Hãy đổi mật khẩu sau lần đăng nhập đầu tiên.</p>";
    }

    private static String passwordHint() {
        return "<small class=\"password-hint\" id=\"password-hint\" role=\"status\">Tối thiểu 8 ký tự</small>";
    }

    private static String authPassword(boolean reset) {
        return """
                <div class="password-field"><label class="with-icon">%s%s<input type="password" name="password" autocomplete="%s" placeholder="%s" required%s></label>
                <button hidden type="button" class="password-toggle" aria-label="Hiện mật khẩu" aria-pressed="false">Hiện mật khẩu</button></div>
                """.formatted(reset ? "Mật khẩu mới" : "Mật khẩu", WebShell.icon("lock"), reset ? "new-password" : "current-password",
                reset ? "Nhập mật khẩu mới" : "Nhập mật khẩu", reset ? " minlength=\"8\" aria-describedby=\"password-hint\"" : "");
    }

    private void login(WebApp.View v) {
        if (v.user() != null) { v.go("/dashboard"); return; }
        logins.check();
        try {
            var user = auth.login(v.get("identifier"), v.get("password"));
            if (user == null) {
                v.message("Thông tin đăng nhập chưa đúng. Vui lòng kiểm tra lại.");
                return;
            }
            v.login(user);
            v.go("/dashboard");
            v.message("Đã đăng nhập.");
        } catch (AccountLockedException exception) {
            v.message(exception.getMessage());
        } catch (SQLException | IllegalArgumentException exception) {
            v.message("Không thể đăng nhập lúc này. Vui lòng thử lại.");
        }
    }

    private String setup(WebApp.View v) throws SQLException {
        if (repository.hasUsers()) { v.go("/login"); return ""; }
        return v.form("/setup", "Tạo tài khoản", identityFields() + passwordFields());
    }

    private String profile(WebApp.View v) {
        var user = v.user();
        return section("Hồ sơ", table("Hồ sơ cá nhân", List.of("Tên hiển thị", "Vai trò", "Email", "Số điện thoại"), List.of(List.of(
                text(user.displayName()), text(enumLabel(user.role())), text(user.email()), text(user.phone())))))
                + section("Đổi mật khẩu", v.form("/profile/password", "Đổi mật khẩu", currentPassword(false)
                        + authPassword(true) + passwordHint()
                        + "<label>Nhập lại mật khẩu<input type=\"password\" name=\"confirmation\" autocomplete=\"new-password\" required minlength=\"8\"></label>"));
    }

    private String list(WebApp.View v) throws SQLException {
        var homes = apartments.list(v.user());
        var names = optionMap(homes, Apartment::id, Apartment::code);
        var rows = accounts.list(v.user()).stream().map(account -> List.of(text(account.displayName()),
                text(account.username()), text(enumLabel(account.role())), text(names.getOrDefault(account.apartmentId(), "Chưa gắn căn hộ")),
                text(account.email()), text(account.phone()), text(status(account)),
                "<a href=\"/account?id=" + account.id() + "\">Chi tiết</a>")).toList();
        var options = optionMap(homes.stream().filter(Apartment::active).toList(), Apartment::id, Apartment::code);
        return section("Danh sách tài khoản", table("Tài khoản và trạng thái truy cập", List.of("Tên hiển thị", "Tên đăng nhập", "Vai trò", "Căn hộ",
                "Email", "Điện thoại", "Trạng thái", "Thao tác"), rows))
                + details("Tạo tài khoản", v.form("/accounts/create", "Tạo tài khoản", identityFields()
                + roleFields(RESIDENT, null, options) + passwordFields()));
    }

    private String edit(WebApp.View v) throws SQLException {
        long id = v.id("id");
        var account = accounts.list(v.user()).stream().filter(row -> row.id() == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));
        v.title(account.displayName());
        var out = new StringBuilder("<p>").append(text(enumLabel(account.role()))).append(" · ").append(text(status(account))).append("</p>")
                .append("<p><a href=\"/accounts\">Quay lại danh sách tài khoản</a></p>");
        var history = accounts.resetHistory(v.user(), id).stream().map(entry -> List.of(text(entry.resetAt()),
                text(entry.administrator() == null ? "Tự khôi phục" : entry.administrator()))).toList();
        if (id != v.user().id()) {
            String authorization = hidden("id", id) + currentPassword(true);
            var options = optionMap(apartments.list(v.user()).stream().filter(Apartment::active).toList(),
                    Apartment::id, Apartment::code);
            out.append(details("Đổi vai trò hoặc căn hộ", v.form("/accounts/role", "Lưu phân quyền",
                    roleFields(account.role(), account.apartmentId(), options) + authorization)));
            if (account.active()) {
                out.append(details("Cấp lại mật khẩu", v.form("/accounts/reset", "Cấp lại mật khẩu", authorization + passwordFields())));
            }
            String toggle = !account.active() ? "Kích hoạt tài khoản" : account.loginLocked() ? "Mở khóa đăng nhập" : "Ngừng hoạt động";
            out.append(details(toggle, v.form("/accounts/active", toggle,
                    authorization + hidden("active", !account.active() || account.loginLocked()))));
            if (account.role() == RESIDENT && account.active()) {
                out.append(details("Xác minh số nhận OTP", v.form("/accounts/verify", "Xác minh số điện thoại", authorization
                        + input("nationalId", "CCCD/CMND đã đối chiếu", "text", null, true)
                        + input("phone", "Số điện thoại của cư dân", "tel", account.phone(), true))));
                if (account.recoveryVerified()) out.append(details("Thu hồi xác minh số nhận OTP",
                        v.form("/accounts/revoke", "Thu hồi xác minh", authorization)));
            }
        }
        return out.append(section("Lịch sử cấp lại mật khẩu", table("Lịch sử cấp lại mật khẩu", List.of("Thời điểm", "Người thực hiện"), history))).toString();
    }

    private String forgot(WebApp.View v) {
        if (v.user() != null) { v.go("/profile"); return ""; }
        boolean demo = recovery != null && recovery.isDemo();
        if (v.challenge() == null) {
            String help = demo ? "Bản demo dùng mã cố định và không gửi SMS. Mã có hiệu lực trong 5 phút."
                    : "Mã OTP được gửi qua SMS và có hiệu lực trong 5 phút.";
            return "<p>Nhập CCCD/CMND và số điện thoại đã xác minh cho tài khoản cư dân.</p>"
                    + v.form("/forgot/request", demo ? "Tiếp tục" : "Gửi mã OTP", """
                    <label>CCCD/CMND<input name="nationalId" inputmode="numeric" autocomplete="off" placeholder="CCCD hoặc CMND" autofocus required></label>
                    <label>Số điện thoại<input type="tel" name="phone" autocomplete="tel" placeholder="Số điện thoại đã xác minh" required></label>
                    <p class="auth-help">%s</p>
                    """.formatted(help));
        }
        v.title("Xác minh mã OTP");
        String subtitle = demo ? "Nhập mã demo <strong>" + RecoveryService.DEMO_OTP + "</strong> và chọn mật khẩu mới."
                : "Nhập mã xác minh và chọn mật khẩu mới.";
        return "<p>" + subtitle + "</p>" + v.form("/forgot/complete", "Đặt lại mật khẩu", """
                <label>Mã OTP<input name="otp" inputmode="numeric" autocomplete="one-time-code" placeholder="Mã gồm 6 chữ số" pattern="[0-9]{6}" autofocus required></label>
                """ + authPassword(true) + passwordHint() + """
                <label>Nhập lại mật khẩu mới<input type="password" name="confirmation" autocomplete="new-password" placeholder="Nhập lại mật khẩu mới" required minlength="8"></label>
                <p class="auth-help">%sBạn có thể yêu cầu mã mới sau 5 phút.</p>
                """.formatted(demo ? "" : "Kiểm tra tin nhắn SMS. ")) + v.form("/forgot/restart", "Yêu cầu mã mới", "");
    }

    private void requestRecovery(WebApp.View v) {
        if (v.user() != null) { v.go("/profile"); return; }
        requests.check();
        if (v.challenge() != null) return;
        String id = v.get("nationalId").strip();
        if (!id.matches("[0-9]{9}|[0-9]{12}")) throw new IllegalArgumentException("CCCD/CMND phải gồm 9 hoặc 12 chữ số.");
        String phone = ContactInfo.normalizePhone(v.get("phone"));
        if (recovery == null) throw new IllegalStateException("Dịch vụ gửi mã xác minh chưa sẵn sàng. Vui lòng thử lại sau.");
        v.challenge(awaitRecovery(recovery.request(id, phone)));
    }

    private void completeRecovery(WebApp.View v) {
        if (v.user() != null) { v.go("/profile"); return; }
        attempts.check();
        var challenge = v.challenge();
        if (challenge == null) throw new IllegalArgumentException("Hãy yêu cầu mã OTP trước.");
        String code = v.get("otp").strip();
        if (!code.matches("[0-9]{6}")) throw new IllegalArgumentException("Nhập mã OTP gồm 6 chữ số.");
        String password = v.get("password");
        String confirmation = v.get("confirmation");
        AccountService.validatePassword(password, confirmation);
        if (!awaitRecovery(recovery.complete(challenge, code, password, confirmation))) {
            throw new IllegalArgumentException("Mã không hợp lệ, đã hết hạn hoặc đã hết lượt thử. Bạn có thể yêu cầu mã mới sau 5 phút.");
        }
        v.login(null);
        v.message("Đã đặt lại mật khẩu. Đăng nhập bằng mật khẩu mới.");
        v.go("/login");
    }

    private <T> T awaitRecovery(CompletableFuture<T> operation) {
        try {
            return operation.join();
        } catch (CompletionException exception) {
            if (!recovery.isDemo() && exception.getCause() instanceof IllegalStateException error) throw error;
            throw new IllegalStateException(recovery.isDemo()
                    ? "Không xử lý được yêu cầu khôi phục mật khẩu. Vui lòng thử lại sau."
                    : "Không kết nối được dịch vụ gửi mã xác minh. Vui lòng thử lại sau.");
        }
    }

    private static String identityFields() {
        return input("username", "Tên đăng nhập", "text", null, true)
                + input("displayName", "Tên hiển thị", "text", null, true)
                + input("email", "Email", "email", null, true)
                + input("phone", "Số điện thoại", "tel", null, true);
    }

    private static String passwordFields() {
        return """
                <label>Mật khẩu mới<input type="password" name="password" autocomplete="new-password" required minlength="8"></label>
                <label>Nhập lại mật khẩu<input type="password" name="confirmation" autocomplete="new-password" required minlength="8"></label>
                """;
    }

    private static String currentPassword(boolean admin) {
        return "<label>" + (admin ? "Mật khẩu quản trị" : "Mật khẩu hiện tại")
                + "<input type=\"password\" name=\"current\" autocomplete=\"current-password\" required></label>";
    }

    private static String roleFields(Role role, Long apartmentId, Map<?, String> options) {
        return select("role", "Vai trò", role, enums(Role.class), true)
                + select("apartment", "Căn hộ (bắt buộc với cư dân)", apartmentId, options, false, "Không gắn căn hộ");
    }

    private static void accountLocation(WebApp.View v) { v.go("/account?id=" + v.id("id")); }

    private static String status(UserAccount account) {
        if (!account.active()) return "Ngừng hoạt động";
        return account.loginLocked() ? "Tạm khóa đăng nhập" : "Đang hoạt động";
    }

    private static final class RateLimit {
        private final int max;
        private final ArrayDeque<Long> history = new ArrayDeque<>();

        RateLimit(int max) { this.max = max; }

        synchronized void check() {
            long now = System.nanoTime();
            while (!history.isEmpty() && now - history.getFirst() >= Duration.ofMinutes(1).toNanos()) history.removeFirst();
            if (history.size() >= max) throw new IllegalArgumentException("Có quá nhiều yêu cầu. Vui lòng thử lại sau một phút.");
            history.addLast(now);
        }
    }
}
