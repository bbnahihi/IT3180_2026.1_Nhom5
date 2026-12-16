package com.bluemoon.web;

import com.bluemoon.config.Database;
import com.bluemoon.dao.FacilitiesRepository.*;
import com.bluemoon.service.FacilitiesService;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static com.bluemoon.model.Domain.Role.*;
import static com.bluemoon.model.Domain.VIETNAM;
import static com.bluemoon.web.WebHtml.*;

public final class FacilitiesPages {
    private final FacilitiesService service;

    public FacilitiesPages(Database database) { service = new FacilitiesService(database); }

    public void register(WebApp app) {
        app.page("/cards", "Thẻ ra vào", this::cards, ADMIN);
        app.action("/cards/issue", "/cards", v -> service.issue(v.user(), v.id("apartment"), v.get("code")), ADMIN);
        app.action("/cards/status", "/cards", v -> service.changeStatus(v.user(), v.id("card"),
                status(v.get("original")), status(v.get("status"))), ADMIN);
        app.page("/facilities", "Nhà thầu", this::monthly, ADMIN, ACCOUNTANT);
        app.action("/facilities/add", "/facilities", v -> {
            v.go("/facilities?month=" + month(v));
            service.addContractor(v.user(), v.get("name"), v.get("service"), v.get("phone"));
        }, ADMIN, ACCOUNTANT);
        app.action("/facilities/link", "/facilities", v -> {
            var month = month(v);
            v.go("/facilities?month=" + month);
            service.associate(v.user(), month, v.id("expense"), v.optionalId("original"),
                    "unlink".equals(v.get("contractor")) ? null : v.id("contractor"));
        }, ACCOUNTANT);
    }

    private static Status status(String value) {
        try { return Status.valueOf(value); }
        catch (IllegalArgumentException ex) { throw new IllegalArgumentException("Chọn trạng thái thẻ hợp lệ."); }
    }

    private String cards(WebApp.View v) throws Exception {
        var data = service.cards(v.user());
        Long selected = v.optionalId("card");
        String form;
        if (selected == null) {
            form = section("Ghi nhận cấp thẻ", v.form("/cards/issue", "Ghi nhận thẻ",
                    select("apartment", "Căn hộ", null, optionMap(data.units(), Unit::id, Unit::code), true)
                    + input("code", "Mã thẻ", "text", null, true)));
        } else {
            var card = data.cards().stream().filter(c -> c.id() == selected).findFirst()
                    .orElseThrow(IllegalArgumentException::new);
            var options = Arrays.stream(Status.values()).filter(s -> s != card.status()).toList();
            form = section(card.apartment() + ", " + card.code() + ", " + card.status().label(),
                    v.form("/cards/status", "Lưu trạng thái", hidden("card", selected) + hidden("original", card.status())
                    + select("status", "Trạng thái mới", null, optionMap(options, Status::name, Status::label), true))
                    + "<a href=\"/cards\">Hủy</a>");
        }
        return "<p>Chỉ ghi nhận trạng thái thủ công. Không điều khiển cửa hoặc tự động khóa thẻ khi nợ phí.</p>"
                + form + section("Thẻ theo căn hộ", table(List.of("Căn hộ", "Mã thẻ", "Trạng thái", "Thao tác"),
                data.cards().stream().map(c -> List.of(text(c.apartment()), text(c.code()), text(c.status().label()),
                        "<a href=\"/cards?card=" + c.id() + "\">Đổi trạng thái</a>")).toList()));
    }

    private static YearMonth month(WebApp.View v) {
        try {
            var month = YearMonth.parse(v.get("month"));
            if (month.getYear() >= 1000 && month.getYear() <= 9999) return month;
        } catch (DateTimeParseException ignored) { }
        throw new IllegalArgumentException("Tháng đối soát không hợp lệ.");
    }

    private static String money(BigDecimal value) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(value) + " ₫";
    }

    private String monthly(WebApp.View v) throws Exception {
        var month = v.get("month").isBlank() ? YearMonth.now(VIETNAM) : month(v);
        var report = service.monthly(v.user(), month);
        boolean edit = v.user().role() == ACCOUNTANT;
        String path = "/facilities?month=" + month;
        String filter = "<form method=\"get\" action=\"/facilities\">" + input("month", "Tháng đối soát", "month", month, true)
                + "<button class=\"secondary\">Xem tháng</button></form>";
        Long selected = v.optionalId("expense");
        String form;
        if (edit && selected != null) {
            var entry = report.expenses().stream().filter(e -> e.id() == selected).findFirst()
                    .orElseThrow(IllegalArgumentException::new);
            var options = optionMap(report.contractors(), Contractor::id, Contractor::toString);
            if (entry.contractorId() != null) options.put("unlink", "Gỡ liên kết");
            form = section("Khoản chi #" + selected + ": " + entry.description() + ", " + money(entry.amount()),
                    v.form("/facilities/link", "Lưu liên kết", hidden("month", month) + hidden("expense", selected)
                    + hidden("original", entry.contractorId())
                    + select("contractor", "Nhà thầu", entry.contractorId(), options, true))
                    + "<a href=\"" + path + "\">Hủy</a>");
        } else {
            form = details("Thêm nhà thầu", v.form("/facilities/add", "Thêm nhà thầu", hidden("month", month)
                    + input("name", "Tên nhà thầu", "text", null, true) + input("service", "Dịch vụ", "text", null, true)
                    + input("phone", "Điện thoại (tùy chọn)", "tel", null, false)));
        }
        String totals = table(List.of("Nhà thầu", "Dịch vụ", "Điện thoại", "Tổng chi tháng"),
                report.contractors().stream().map(c -> List.of(text(c.name()), text(c.service()), text(c.phone()),
                        money(c.total()))).toList());
        String expenses = table(List.of("Mã chi", "Ngày chi", "Nội dung", "Số tiền", "Nhà thầu"),
                report.expenses().stream().map(e -> {
                    String name = e.contractorId() == null ? "Chưa liên kết" : text(e.contractor());
                    if (edit) name += " · <a href=\"" + path + "&amp;expense=" + e.id() + "\">Chọn nhà thầu</a>";
                    return List.of(text(e.id()), text(e.date()), text(e.description()), money(e.amount()), name);
                }).toList());
        return filter + form + section("Đối soát theo nhà thầu", totals) + section("Khoản chi trong tháng", expenses);
    }
}
