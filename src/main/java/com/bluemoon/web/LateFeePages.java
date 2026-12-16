package com.bluemoon.web;

import com.bluemoon.config.Database;
import com.bluemoon.service.LateFeeService;
import com.bluemoon.service.LateFeeService.Preview;
import com.bluemoon.service.LateFeeService.Review;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.bluemoon.model.Domain.Role.*;
import static com.bluemoon.web.WebHtml.*;

final class LateFeePages {
    private static final String PATH = "/late-fees";
    private final LateFeeService service;

    LateFeePages(Database database) {
        service = new LateFeeService(database);
    }

    void register(WebApp app) {
        app.page(PATH, "Lãi chậm nộp", this::page, ADMIN, ACCOUNTANT);
        app.action(PATH + "/enable", PATH, v -> {
            try {
                service.enable(v.user(), v.id("fee"), v.get("grace"), v.get("rate"),
                        LocalDate.parse(v.get("start")), v.get("reference"), v.checked("automatic"));
            } catch (DateTimeParseException invalid) {
                throw new IllegalArgumentException("Chọn ngày bắt đầu theo văn bản phê duyệt.");
            }
        }, ADMIN);
        app.action(PATH + "/disable", PATH, v -> service.disable(v.user()), ADMIN);
        app.action(PATH + "/post", PATH, v -> {
            service.post(v.user(), v.id("source"), v.get("token"));
            v.message("Đã ghi khoản lãi riêng vào kỳ hiện tại.");
        }, ACCOUNTANT);
        app.action(PATH + "/waive", PATH, v -> {
            service.waive(v.user(), v.id("source"), v.get("token"), v.get("reason"));
            v.message("Đã lưu quyết định miễn lãi, không phát sinh khoản thu.");
        }, ACCOUNTANT);
    }

    private String page(WebApp.View v) throws SQLException {
        var review = service.review(v.user());
        var history = review.history().stream().map(d -> List.of(text(d.time().withNano(0).toString().replace('T', ' ')),
                text(d.actor()), text(d.apartment()) + " · BM" + d.source(), money(d.principal()), String.valueOf(d.days()),
                money(d.amount()), text(d.reference()), text(d.outcome()))).toList();
        var rows = review.previews().stream().map(p -> List.of(text(p.apartment()) + " · BM" + p.source(),
                text(p.month()), text(p.due()), money(p.principal()), String.valueOf(p.days()), money(p.amount()), actions(v, p))).toList();
        return section("Chính sách phí dịch vụ", policy(v, review))
                + section("Dự tính đến " + review.today(),
                "<p>Lãi đơn = dư gốc hiện tại × lãi suất năm (%) × số ngày tính lãi / 36.500. Làm tròn đến đồng. "
                + "Tính từ ngày sau hạn và hết ân hạn, sớm nhất là ngày áp dụng. Mỗi khoản gốc chỉ xử lý một lần.</p>"
                + table(List.of("Căn hộ · Gốc", "Kỳ gốc", "Hạn nộp", "Dư gốc", "Ngày tính lãi", "Tiền lãi", "Xử lý"), rows))
                + section("100 quyết định gần nhất", table(List.of("Thời điểm", "Kế toán", "Căn hộ · Gốc", "Dư gốc",
                "Số ngày", "Tiền lãi", "Văn bản", "Kết quả"), history));
    }

    private String policy(WebApp.View v, Review review) {
        String status = "<p>Đang tắt. Không tự động tính hoặc ghi lãi.</p>";
        if (review.policy() != null) {
            var t = review.policy().terms();
            status = "<p>Phí SERVICE, lãi suất " + t.rate().stripTrailingZeros().toPlainString() + "%/năm, ân hạn " + t.grace()
                    + " ngày, áp dụng từ " + t.start() + ", văn bản " + text(t.reference())
                    + (review.policy().automatic() ? ", tự ghi khi phát hành kỳ hiện tại và miễn lãi trước khi phát hành." : ", kế toán duyệt từng khoản.") + "</p>";
            if (v.user().role() == ADMIN) status += v.form(PATH + "/disable", "Tắt chính sách", "");
        }
        if (review.feeId() == null) return status + "<p>Chưa có phí SERVICE bắt buộc theo m² đang hoạt động. Tạm ngừng xử lý.</p>";
        if (v.user().role() != ADMIN) return status;
        return status + details("Áp dụng chính sách đã được phê duyệt", v.form(PATH + "/enable", "Bật theo văn bản",
                select("fee", "Khoản thu", null, Map.of(review.feeId(), "Phí dịch vụ SERVICE theo m²"), true)
                + input("start", "Ngày bắt đầu tính lãi", "date", null, true)
                + input("grace", "Ân hạn sau ngày đến hạn (ngày)", "number", null, true)
                + input("rate", "Lãi suất (%/năm, cơ sở 365 ngày)", "number", null, true)
                + input("reference", "Văn bản phê duyệt", "text", null, true)
                + check("automatic", "Tự ghi lãi khi phát hành kỳ hiện tại theo văn bản này", false)));
    }

    private String actions(WebApp.View v, Preview p) {
        String target = p.canPost() ? "Kỳ " + YearMonth.from(p.today()) : "Cần kỳ hiện tại mở, còn hạn, cùng hộ và số tiền hợp lệ.";
        if (v.user().role() != ACCOUNTANT) return target;
        String fields = hidden("source", p.source()) + hidden("token", p.token());
        String post = p.canPost() ? details("Ghi vào kỳ " + YearMonth.from(p.today()),
                v.form(PATH + "/post", "Xác nhận ghi " + money(p.amount()), fields)) : target;
        return post + details("Miễn lãi", v.form(PATH + "/waive", "Xác nhận miễn", fields + input("reason", "Lý do miễn", "text", null, true)));
    }

    private static String money(BigDecimal amount) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(amount) + " ₫";
    }
}
