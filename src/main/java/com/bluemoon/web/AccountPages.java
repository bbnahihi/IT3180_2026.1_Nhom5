package com.bluemoon.web;

import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Domain.UserAccount;
import com.bluemoon.recovery.RecoveryService;
import com.bluemoon.service.AccountLockedException;
import com.bluemoon.service.AccountService;
import com.bluemoon.service.ApartmentService;
import com.bluemoon.service.AuthService;
import com.bluemoon.service.DashboardService;

import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.Duration;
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
    private final DashboardService dashboard;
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
        this.dashboard = new DashboardService(repository);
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
        var summary = dashboard.summary(v.user());
        var currency = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("vi-VN"));
        String alerts = "";
        if (v.user().role() == RESIDENT) {
            int pending = notices.pendingEmergencies(v.user()).size();
            if (pending > 0) alerts = "<p class=\"notice\" role=\"alert\"><a href=\"/notices\">Có " + pending
                    + " cảnh báo khẩn chưa xác nhận. Xem cảnh báo</a></p>";
        }
        return alerts + section("Kỳ thu " + summary.period(), "<dl class=\"totals\">"
                + metric("Phải thu", currency.format(summary.totalAmount()))
                + metric("Đã thu", currency.format(summary.paidAmount()))
                + metric("Còn nợ", currency.format(summary.balance()))
                + metric(v.user().role() == RESIDENT ? "Khoản chưa tất toán" : "Căn hộ", v.user().role() == RESIDENT
                        ? summary.openCharges() : summary.apartmentCount()) + "</dl>");
    }

    private static String metric(String label, Object value) {
        return "<div><dt>" + text(label) + "</dt><dd>" + text(value) + "</dd></div>";
    }

    private String loginPage(WebApp.View v) throws SQLException {
        if (v.user() != null) { v.go("/dashboard"); return ""; }
        if (!repository.hasUsers()) { v.go("/setup"); return ""; }
        return v.form("/login", "Đăng nhập", """
                <label>Tên đăng nhập, email hoặc số điện thoại<input name="identifier" autocomplete="username" required></label>
                <label>Mật khẩu<input type="password" name="password" autocomplete="current-password" required></label>
                """) + (recovery == null ? "" : "<p><a href=\"/forgot\">Quên mật khẩu?</a></p>");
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
                text(account.username()), text(enumLabel(account.role())), text(names.getOrDefault(account.apartmentId(), "—")),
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
                + select("apartment", "Căn hộ (bắt buộc với cư dân)", apartmentId, options, false);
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
