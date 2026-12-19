package com.bluemoon.web;

import com.bluemoon.config.Database;
import com.bluemoon.service.HouseholdService;
import com.bluemoon.service.HouseholdService.Candidate;

import java.sql.SQLException;
import java.util.List;

import static com.bluemoon.model.Domain.Role.ADMIN;
import static com.bluemoon.model.Domain.Role.RESIDENT;
import static com.bluemoon.web.WebHtml.*;

final class HouseholdPages {
    private static final String ACTIVATION = "Thành viên cần gặp quản trị viên để đối chiếu giấy tờ và xác minh số điện thoại. "
            + "Quản trị viên chọn Cấp lại mật khẩu trong chi tiết tài khoản và giao riêng mật khẩu cho thành viên. "
            + "Đăng nhập bằng số điện thoại rồi đổi mật khẩu trong Hồ sơ.";
    private final HouseholdService service;

    HouseholdPages(Database database) { service = new HouseholdService(database); }

    void register(WebApp app) {
        app.page("/household", "Tài khoản hộ gia đình", this::household, ADMIN, RESIDENT);
        app.action("/household/create", "/household", v -> {
            service.create(v.user(), v.id("resident"), v.get("phone"), v.get("current"));
            v.message("Đã tạo tài khoản. Xem hướng dẫn kích hoạt bên dưới.");
        }, RESIDENT);
        app.action("/household/handover", "/household", v -> {
            if (!v.checked("confirm")) throw new IllegalArgumentException("Cần xác nhận thu hồi quyền truy cập trước khi bàn giao.");
            service.handover(v.user(), v.id("apartment"), v.id("resident"), v.get("current"));
            v.message("Đã bàn giao và kết thúc các phiên cũ. Chủ hộ mới đăng nhập lại bằng tài khoản riêng.");
        }, ADMIN);
    }

    private String household(WebApp.View view) throws SQLException {
        var candidates = service.candidates(view.user());
        String password = "<label>Mật khẩu hiện tại<input type=\"password\" name=\"current\" autocomplete=\"current-password\" required></label>";
        if (view.user().role() == ADMIN) {
            var rows = candidates.stream().map(person -> List.of(text(person.code()), text(person.name()) + " (#" + person.residentId() + ")",
                    details("Bàn giao", view.form("/household/handover", "Xác nhận bàn giao",
                            hidden("apartment", person.apartmentId()) + hidden("resident", person.residentId()) + password
                                    + check("confirm", "Thu hồi tất cả tài khoản cư dân khác của căn này", false))))).toList();
            return section("Bàn giao quyền chủ hộ", "<p>Chọn người đang ở trong căn hộ và đã xác minh số nhận OTP. "
                    + "Hệ thống cập nhật tên và điện thoại liên hệ, kết thúc các phiên đăng nhập, giữ số dư và công nợ của căn hộ. "
                    + "Phiếu thu cũ và thông tin khôi phục của người khác không được chuyển giao. Ghi nhận chuyển đi riêng trong Nhân khẩu.</p>"
                    + (rows.isEmpty() ? "<p>Chưa có thành viên đủ điều kiện nhận bàn giao.</p>"
                            : table(List.of("Căn hộ", "Người nhận", "Thao tác"), rows)));
        }
        String fields = candidates.isEmpty() ? "<p>Chỉ chủ hộ đã xác minh số nhận OTP mới có thể thêm thành viên đang ở cùng hộ, có giấy tờ và chưa có tài khoản.</p>"
                : view.form("/household/create", "Tạo tài khoản phụ", select("resident", "Thành viên", null,
                optionMap(candidates, Candidate::residentId, Candidate::toString), true)
                + input("phone", "Số điện thoại riêng của thành viên", "tel", "", true) + password);
        return section("Tài khoản phụ", "<p>Thành viên có quyền cư dân, xem thông báo, công nợ và phiếu thu chung của hộ hiện tại, kể cả tên người nộp và ghi chú. Yêu cầu và báo chuyển khoản được tách theo tài khoản."
                + "</p><p><strong>Kích hoạt tài khoản phụ</strong> · " + ACTIVATION + "</p>" + fields);
    }
}
