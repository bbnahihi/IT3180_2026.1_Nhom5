package com.bluemoon.web;

import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Domain.UserAccount;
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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.bluemoon.model.Domain.Role.ADMIN;
import static com.bluemoon.model.Domain.Role.RESIDENT;
import static com.bluemoon.web.WebHtml.*;

final class AccountPages {
    private final AppRepository repository;
    private final AccountService accounts;
    private final ApartmentService apartments;
    private final AuthService auth;
    private final BillingService billing;
    private final CollectionService collections;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private final RecoveryService recovery;
    private final RateLimit logins = new RateLimit(60);
    private final RateLimit requests = new RateLimit(30);
    private final RateLimit attempts = new RateLimit(120);

    private final com.bluemoon.service.ResidentNoticeService notices;

    AccountPages(AppRepository repository, RecoveryService recovery, com.bluemoon.service.ResidentNoticeService notices) {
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
        if (recovery != null) {
            app.page("/forgot", "Khôi phục mật khẩu", this::forgot);
            app.action("/forgot/request", "/forgot", this::requestRecovery);
            app.action("/forgot/complete", "/forgot", this::completeRecovery);
            app.action("/forgot/restart", "/forgot", v -> {
                v.challenge(null);
                v.message("Nhập lại thông tin tài khoản để yêu cầu mã mới.");
            });
        }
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
        html.append("<h2>Xin chào, ").append(text(user.displayName())).append("</h2>");
        if (period == null) return html.append("<p>Chưa có kỳ thu để hiển thị.</p></div>").toString();
        long id = period.id();
        var currency = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("vi-VN"));
        var totals = collections.debtPage(user, new DebtFilter(id, null, null, null, "", DebtAge.ALL, null), 0, 1).summary();
        html.append("<form action=\"/dashboard\"><label>Kỳ thu <select name=\"periodId\">");
        for (var p : periods) html.append("<option value=\"").append(p.id()).append(p.id() == id ? "\" selected>" : "\">")
                .append(p.label()).append("</option>");
        html.append("</select></label><button>Xem</button>Hạn nộp ").append(DAY.format(period.dueDate())).append("</form>");
        boolean accountant = user.role() == Role.ACCOUNTANT;
        var payments = collections.dashboardPayments(user, LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")));
        String detail;
        if (resident) {
            var charges = collections.charges(user, id, "");
            var openCharges = charges.stream().filter(c -> c.balance().signum() > 0).toList();
            long open = openCharges.size();
            detail = section("Chi tiết khoản thu", table(List.of("Khoản thu", "Phải thu", "Còn nợ"), charges.stream()
                    .map(c -> List.of(text(c.feeName()), currency.format(c.amount()), currency.format(c.balance()))).toList())
                    + "<a href=\"/billing?periodId=" + id + "\">Bảng kê phải thu</a>");
            html.append("<div class=\"columns\">").append(section("Phí tháng " + period.label(),
                    "<strong class=\"balance\">" + currency.format(totals.balance()) + "</strong><p>Còn phải nộp · " + open
                            + " khoản chưa tất toán</p>" + progress(totals) + "<p>Tổng phí kỳ này <b>" + currency.format(totals.totalDue())
                            + "</b></p><p>Đã thanh toán <b>" + currency.format(totals.paid()) + "</b></p>"
                            + (open == 0 ? "" : "<a class=\"primary\" href=\"/transfers"
                                    + (open == 1 ? "?chargeId=" + openCharges.getFirst().id() : "")
                                    + "\">Xem mã QR chuyển khoản</a>")))
                    .append(detail).append("</div>");
        } else {
            var age = accountant ? DebtAge.OUTSTANDING : DebtAge.FOLLOW_UP;
            var followUp = collections.debtPage(user, new DebtFilter(id, null, null, null, "", age, null), 0, 4);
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
                return List.of(text(debt.apartmentCode()) + "<small>" + text(debt.householdName()) + "</small>",
                        currency.format(prepaid ? debt.creditBalance().negate() : debt.balance()),
                        prepaid ? "<span class=\"prepaid\">Nộp thừa</span>"
                                : "<span class=\"" + debt.status().name() + "\">" + text(enumLabel(debt.status())) + "</span>");
            }).toList();
            String record = accountant ? "<p><a class=\"primary\" href=\"/billing?periodId=" + id + "\">Ghi nhận thanh toán</a></p>" : "";
            String title = accountant ? "Cần thu" : "Cần theo dõi";
            detail = section(title, record + table(title, List.of("Căn hộ", accountant ? "Còn nợ" : "Còn nợ / Số dư", "Trạng thái"), debtRows)
                    + "<a href=\"/debts?periodId=" + id + "&amp;overdue=" + (accountant ? "open" : "follow-up") + "\">Công nợ theo hộ</a>");
            html.append("<div class=\"columns staff\">").append(detail);
        }
        var feed = new StringBuilder();
        if (payments.isEmpty()) feed.append(accountant ? "<p class=\"empty\">Chưa có giao dịch hôm nay.</p>" : "<p class=\"empty\">Chưa có giao dịch.</p>");
        for (var p : payments.stream().limit(4).toList()) feed.append("<a class=\"entry\" href=\"/payments/receipt?paymentId=").append(p.id()).append("\"><span>")
                .append(text(resident ? p.feeName() : p.payerName())).append("<small>").append(text(resident ? p.period() : p.apartmentCode()))
                .append(" · ").append(text(enumLabel(p.method()))).append("</small></span><span>").append(currency.format(p.amount()))
                .append("<small>").append(DAY.format(p.paidAt())).append("</small></span></a>");
        String feedTitle = resident ? "Nộp tiền gần đây" : accountant ? "Giao dịch hôm nay" : "Giao dịch gần đây";
        html.append(section(feedTitle, feed + "<a href=\"/payments\">" + (accountant ? "Lịch sử thu" : "Xem tất cả") + "</a>"));
        if (!resident) html.append("</div>");
        return html.append("</div>").toString();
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
                <label>Tên đăng nhập, email hoặc số điện thoại<input name="identifier" autocomplete="username" placeholder="Nhập tên đăng nhập, email hoặc số điện thoại" required></label>
                <label>Mật khẩu<input type="password" name="password" autocomplete="current-password" placeholder="Nhập mật khẩu" required></label>
                """ + (recovery == null ? "" : "<a href=\"/forgot\">Quên mật khẩu?</a>"));
    }

    private void login(WebApp.View v) throws SQLException {
        if (v.user() != null) { v.go("/dashboard"); return; }
        logins.check();
        try {
            var user = auth.login(v.get("identifier"), v.get("password"));
            if (user == null) throw new IllegalArgumentException("Thông tin đăng nhập chưa đúng.");
            v.login(user);
            v.go("/dashboard");
            v.message("Đã đăng nhập.");
        } catch (AccountLockedException exception) {
            throw new IllegalArgumentException("Tạm thời chưa thể đăng nhập. Vui lòng thử lại sau.");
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
                + section("Đổi mật khẩu", v.form("/profile/password", "Đổi mật khẩu", currentPassword(false) + passwordFields()));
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
        String back = "<p><a href=\"/login\">Về trang đăng nhập</a></p>";
        if (v.challenge() == null) {
            return "<p>Nhập CCCD/CMND và số điện thoại đã xác minh của tài khoản cư dân.</p>"
                    + v.form("/forgot/request", "Tiếp tục", input("nationalId", "CCCD/CMND", "text", null, true)
                    + input("phone", "Số điện thoại", "tel", null, true)) + back;
        }
        return "<p>Mã OTP demo là <strong>111111</strong>. Mã có hiệu lực trong 5 phút.</p>"
                + v.form("/forgot/complete", "Đặt lại mật khẩu", """
                    <label>Mã OTP<input name="otp" inputmode="numeric" autocomplete="one-time-code" pattern="[0-9]{6}" required></label>
                    """ + passwordFields()) + v.form("/forgot/restart", "Yêu cầu mã mới", "") + back;
    }

    private void requestRecovery(WebApp.View v) throws SQLException {
        if (v.user() != null) { v.go("/profile"); return; }
        requests.check();
        v.challenge(recovery.request(v.get("nationalId"), v.get("phone")));
        v.message("Nhập mã OTP và mật khẩu mới. Nếu vừa yêu cầu mã, hãy đợi 5 phút trước khi thử lại.");
    }

    private void completeRecovery(WebApp.View v) throws SQLException {
        if (v.user() != null) { v.go("/profile"); return; }
        attempts.check();
        if (!recovery.complete(v.challenge(), v.get("otp"), v.get("password"), v.get("confirmation"))) {
            throw new IllegalArgumentException("Mã OTP hoặc thông tin khôi phục không hợp lệ. Kiểm tra lại hoặc yêu cầu mã mới.");
        }
        v.login(null);
        v.message("Đã đặt lại mật khẩu. Vui lòng đăng nhập.");
        v.go("/login");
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
