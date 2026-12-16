package com.bluemoon.web;

import com.bluemoon.config.Database;
import com.bluemoon.dao.CommunityRepository.Option;
import com.bluemoon.service.CommunityService;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.bluemoon.model.Domain.Role.ADMIN;
import static com.bluemoon.model.Domain.Role.RESIDENT;
import static com.bluemoon.web.WebHtml.*;

final class CommunityPages {
    private static final String HOME = "/community";
    private static final String GUESTS = HOME + "?tab=guests";
    private static final String RATINGS = HOME + "?tab=ratings";
    private final CommunityService service;

    CommunityPages(Database database) {
        service = new CommunityService(database);
    }

    void register(WebApp app) {
        app.page(HOME, "Cộng đồng", this::page, ADMIN, RESIDENT);
        app.action(HOME + "/rate", RATINGS, v -> {
            long stars = v.id("stars");
            if (stars > 5) throw new IllegalArgumentException("Chọn từ 1 đến 5 sao.");
            service.rate(v.user(), v.id("request"), (int) stars, v.get("comment"));
        }, RESIDENT);
        app.action(HOME + "/guest", GUESTS, v -> {
            try {
                service.registerGuest(v.user(), v.get("name"), LocalDate.parse(v.get("arrival")), LocalDate.parse(v.get("departure")));
            } catch (DateTimeParseException invalid) {
                throw new IllegalArgumentException("Kiểm tra ngày đến và ngày đi.");
            }
        }, RESIDENT);
        app.action(HOME + "/review", GUESTS, v -> service.reviewGuest(v.user(), v.id("guest"), switch (v.get("decision")) {
            case "approve" -> true;
            case "reject" -> false;
            default -> throw new IllegalArgumentException("Chọn kết quả xét duyệt.");
        }), ADMIN);
        app.action(HOME + "/poll", HOME, v -> service.createPoll(v.user(), v.get("question"), v.get("options")), ADMIN);
        app.action(HOME + "/close", HOME, v -> service.closePoll(v.user(), v.id("poll")), ADMIN);
        app.action(HOME + "/vote", HOME, v -> service.vote(v.user(), v.id("poll"), v.id("option")), RESIDENT);
    }

    private String page(WebApp.View v) throws SQLException {
        return "<p><a href=\"" + HOME + "\">Bỏ phiếu</a>, <a href=\"" + GUESTS
                + "\">Khách qua đêm</a>, <a href=\"" + RATINGS + "\">Đánh giá bảo trì</a></p>" + switch (v.get("tab")) {
            case "ratings" -> ratings(v);
            case "guests" -> guests(v);
            default -> polls(v);
        };
    }

    private String ratings(WebApp.View v) throws SQLException {
        var rows = new ArrayList<List<String>>();
        var stars = optionMap(List.of(1, 2, 3, 4, 5), n -> n, n -> n + " sao");
        for (var r : service.ratings(v.user())) {
            String score = r.stars() == null ? "Chưa đánh giá" : r.stars() + "/5";
            if (r.stars() == null && v.user().role() == RESIDENT) {
                score = details("Đánh giá", secondary(v, "/rate", "Gửi đánh giá", hidden("request", r.requestId())
                        + select("stars", "Số sao", null, stars, true) + area("comment", "Nhận xét (tối đa 500 ký tự)", "", false)));
            }
            rows.add(List.of(text(r.apartment()), "#" + r.requestId() + " · " + text(r.subject()), score, text(r.comment())));
        }
        return section("Bảo trì đã hoàn thành", table(List.of("Căn hộ", "Yêu cầu", "Đánh giá", "Nhận xét"), rows));
    }

    private String guests(WebApp.View v) throws SQLException {
        boolean admin = v.user().role() == ADMIN;
        var today = CommunityService.today();
        String create = admin ? "" : details("Đăng ký khách", v.form(HOME + "/guest", "Đăng ký",
                input("name", "Họ tên khách", "text", "", true) + input("arrival", "Ngày đến", "date", today, true)
                        + input("departure", "Ngày đi", "date", today.plusDays(1), true)));
        var rows = new ArrayList<List<String>>();
        for (var g : service.guests(v.user())) {
            String review = text(g.statusLabel());
            if (admin && g.status().equals("PENDING")) {
                review += details("Xét duyệt", secondary(v, "/review", "Xác nhận", hidden("guest", g.id())
                        + select("decision", "Kết quả", null, Map.of("approve", "Duyệt", "reject", "Từ chối"), true)));
            }
            rows.add(List.of(text(g.apartment()), text(g.name()), text(g.arrival()), text(g.departure()), review));
        }
        return section("Khách qua đêm", "<p>Danh sách nội bộ, không thay thế khai báo lưu trú.</p>" + create
                + table(List.of("Căn hộ", "Họ tên khách", "Ngày đến", "Ngày đi", "Trạng thái"), rows));
    }

    private String polls(WebApp.View v) throws SQLException {
        boolean admin = v.user().role() == ADMIN;
        String create = !admin ? "" : details("Tạo cuộc bỏ phiếu", v.form(HOME + "/poll", "Mở bỏ phiếu",
                input("question", "Câu hỏi", "text", "", true) + area("options", "Từ 2 đến 8 phương án, mỗi dòng một phương án", "", true)));
        var rows = new ArrayList<List<String>>();
        for (var p : service.polls(v.user())) {
            String results = p.options().stream().map(o -> text(o.label()) + ": " + o.votes() + " phiếu")
                    .collect(Collectors.joining("<br>"));
            String action = text(p.statusLabel());
            if (!p.closed() && admin) {
                action += details("Đóng bỏ phiếu", secondary(v, "/close", "Xác nhận đóng", hidden("poll", p.id())));
            } else if (!p.closed() && !p.voted()) {
                action += secondary(v, "/vote", "Gửi phiếu", hidden("poll", p.id())
                        + select("option", "Phương án", null, optionMap(p.options(), Option::id, Option::label), true));
            }
            rows.add(List.of(text(p.question()), results, text(p.total()), action));
        }
        return section("Bỏ phiếu nội bộ", "<p>Mỗi căn hộ có một phiếu. Kết quả chỉ dùng để tham khảo.</p>" + create
                + table(List.of("Câu hỏi", "Kết quả", "Tổng phiếu", "Trạng thái"), rows));
    }

    private static String secondary(WebApp.View v, String path, String label, String fields) {
        return v.form(HOME + path, label, fields).replace("<button type=", "<button class=\"secondary\" type=");
    }
}
