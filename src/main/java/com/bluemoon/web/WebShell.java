package com.bluemoon.web;

import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.RoleLabels;

import java.util.List;
import java.util.Map;

import static com.bluemoon.web.WebHtml.text;

final class WebShell {
    private WebShell() {}

    private record Group(String name, String... paths) {
        boolean contains(String path) {
            return List.of(paths).contains(path);
        }
    }
    private static final Group HOUSEHOLD = new Group("Thông tin hộ", "/apartments", "/residents");
    private static final Group FEES = new Group("Phí & công nợ", "/collection", "/debts", "/billing", "/transfers");
    private static final Group FACILITIES = new Group("Thẻ & nhà thầu", "/cards", "/facilities");
    private static final List<Group> STAFF = List.of(
            new Group("Tổng quan", "/dashboard"),
            new Group("Cư trú", "/apartments", "/residents", "/residence", "/vehicles", "/requests", "/household", "/community", "/cards", "/facilities"),
            new Group("Thu phí", "/fees", "/utilities", "/billing", "/charges", "/notices"),
            new Group("Công nợ & thu tiền", "/debts", "/late-fees", "/collection", "/payments", "/transfers", "/bank", "/expenses", "/contributions", "/reports"),
            new Group("Hệ thống", "/accounts", "/profile"));
    private static final List<Group> RESIDENT = List.of(
            new Group("Căn hộ của tôi", "/dashboard", "/apartments", "/residents", "/collection", "/debts", "/billing", "/transfers", "/payments", "/contributions", "/statement"),
            new Group("Hỗ trợ", "/requests", "/household", "/community", "/notices", "/profile"));
    private static final String BRAND = "<a href=\"/\" class=\"brand\"><img src=\"/mark.png\" alt=\"\" width=\"34\" height=\"34\">BlueMoon</a>";
    private static final String THEME = "<button hidden type=\"button\" class=\"theme\" role=\"switch\" aria-label=\"Giao diện tối\">"
            + icon("sun") + icon("moon") + "</button>";

    static String guest(String path, String title, String body) {
        String pitch = switch (path) {
            case "/forgot" -> "<strong>Lấy lại quyền truy cập<br><em>tài khoản BlueMoon</em>.</strong>"
                    + "<p>Xác minh danh tính bằng thông tin đã đăng ký với Ban quản trị để đặt lại mật khẩu.</p>";
            case "/setup" -> "<strong>Chào mừng đến với<br><em>BlueMoon</em>.</strong>"
                    + "<p>Ban quản trị thiết lập hồ sơ căn hộ, cư dân và tài khoản. Kế toán phát hành kỳ thu và ghi nhận thanh toán.</p>";
            default -> "<strong>Thu phí <em>rõ ràng</em>,<br>quản lý nhẹ nhàng.</strong>"
                    + "<p>Mọi khoản phí, công nợ và hồ sơ cư trú của tòa nhà ở một nơi. Xem ngay căn nào đã nộp và căn nào còn nợ.</p>";
        };
        String back = path.equals("/forgot") ? "<a class=\"back\" href=\"/login\">" + icon("back") + "Quay lại đăng nhập</a>" : "";
        return "<div class=\"guest\"><aside>" + BRAND
                + "<span class=\"phases\" aria-hidden=\"true\"><i></i><i></i><i></i><i></i></span>"
                + "<div class=\"pitch\">" + pitch + "</div></aside><main id=\"main\">" + back
                + "<h1>" + text(title) + "</h1>" + body + "</main>" + THEME + "</div>";
    }

    static String workspace(WebApp.View view, Map<String, String> links, String path, String title, String body) {
        var user = view.user();
        boolean resident = user.role() == Role.RESIDENT;
        if (!resident && path.equals("/dashboard")) title = "Bảng điều khiển";
        String current = path.equals("/account") ? "/accounts" : path.split("/", 3)[1];
        if (!current.startsWith("/")) current = "/" + current;
        var navigation = new StringBuilder();
        List<Group> tabGroups = switch (user.role()) {
            case RESIDENT -> List.of(HOUSEHOLD, FEES);
            case ADMIN -> List.of(FACILITIES);
            case ACCOUNTANT -> List.of();
        };
        var tabs = new StringBuilder();
        String section = "";
        for (Group group : resident ? RESIDENT : STAFF) {
            var items = new StringBuilder();
            for (String url : group.paths) {
                if (!links.containsKey(url)) continue;
                String label = switch (url) {
                    case "/dashboard" -> resident ? "Tổng quan" : "Bảng điều khiển";
                    case "/payments" -> resident ? "Lịch sử nộp tiền" : "Lịch sử thu";
                    case "/billing" -> resident ? "Bảng kê phải thu" : "Kỳ thu";
                    case "/charges" -> "Bảng kê phải thu";
                    case "/collection" -> resident ? "Thanh toán" : "Thu nợ";
                    case "/fees" -> "Khoản thu";
                    case "/utilities" -> "Hóa đơn dịch vụ";
                    case "/bank" -> "Sao kê ngân hàng";
                    case "/expenses" -> "Sổ chi phí";
                    case "/accounts" -> "Tài khoản & phân quyền";
                    case "/reports" -> "Báo cáo thu–chi";
                    case "/debts" -> resident ? "Công nợ" : "Công nợ theo hộ";
                    case "/notices" -> user.role() == Role.ACCOUNTANT ? "Thông báo thu phí" : "Thông báo & cảnh báo";
                    case "/transfers" -> resident ? "Chuyển khoản" : "Đối chiếu chuyển khoản";
                    case "/requests" -> resident ? "Yêu cầu của tôi" : "Yêu cầu – phản ánh";
                    case "/contributions" -> "Đóng góp";
                    case "/household" -> "Tài khoản hộ";
                    default -> links.get(url);
                };
                Group parent = tabGroups.stream().filter(g -> g.contains(url)).findFirst().orElse(null);
                if (parent != null) {
                    if (parent.contains(path)) {
                        tabs.append(WebHtml.tab(url, label, url.equals(path)));
                        title = parent.name;
                    }
                    if (!url.equals(parent.paths[0])) continue;
                    label = parent.name;
                } else if (url.equals(path) && title.equals(links.get(url))) title = label;
                items.append("<a href=\"").append(url).append('"');
                if (parent == null ? url.equals(current) : parent.contains(current)) {
                    section = group.name;
                    items.append(" aria-current=\"page\"");
                }
                items.append(" title=\"").append(text(label)).append("\">").append(icon(url)).append("<span>")
                        .append(text(label)).append("</span></a>");
            }
            if (!items.isEmpty()) navigation.append("<h2>").append(text(group.name)).append("</h2>").append(items);
        }
        if (!tabs.isEmpty()) body = "<nav class=\"tabs group-tabs\" aria-label=\"" + text(title) + "\">" + tabs + "</nav>" + body;
        String name = user.displayName();
        String initial = initials(name);
        String alerts = resident ? "<dialog id=\"emergency\" aria-labelledby=\"emergency-heading\">"
                + "<h2 id=\"emergency-heading\">Cảnh báo khẩn cấp</h2><p></p>"
                + (current.equals("/notices") ? "" : "<a href=\"/notices\">Xem thông báo</a>")
                + view.form("/notices/acknowledge", "Xác nhận đã đọc", WebHtml.hidden("noticeId", ""))
                + "<span role=\"status\"></span></dialog>" : "";
        if (resident) alerts += "<dialog id=\"payment-alert\" aria-labelledby=\"payment-heading\">"
                + "<h2 id=\"payment-heading\">Đã nhận tiền</h2><p></p><a download>Tải biên lai PDF</a>"
                + view.form("/notices/payment-read", "Đã xem", WebHtml.hidden("paymentId", ""))
                + "<span role=\"status\"></span></dialog>";
        return "<div class=\"workspace\"><aside class=\"sidebar\"><div class=\"mast\">" + BRAND
                + "<button hidden type=\"button\" class=\"nav-toggle\" aria-controls=\"menu\" aria-label=\"Menu chức năng\">" + icon("menu") + "</button></div>"
                + "<nav id=\"menu\" aria-label=\"Chức năng\">" + navigation + "</nav></aside>"
                + "<main id=\"main\"><header class=\"topbar\"><div class=\"location\"><small>" + text(section) + "</small><h1>" + text(title) + "</h1></div>"
                + THEME + (resident ? "<a class=\"bell\" href=\"/notices\" aria-label=\"Mở thông báo\">" + icon("/notices") + "</a>" : "")
                + "<details class=\"user-menu\"><summary class=\"account\"><span class=\"avatar\" aria-hidden=\"true\">" + text(initial) + "</span><span>"
                + text(name) + "<small>" + text(RoleLabels.displayName(user.role())) + "</small></span>" + icon("down") + "</summary>"
                + "<div><a href=\"/profile\">Đổi mật khẩu</a>" + view.form("/logout", "Đăng xuất", "")
                + "</div></details></header>" + body + alerts + "</main></div>";
    }

    static String initials(String name) {
        if (name == null || name.isBlank()) return "";
        String trimmed = name.strip();
        String first = trimmed.substring(0, trimmed.offsetByCodePoints(0, 1));
        int last = trimmed.lastIndexOf(' ') + 1;
        return last == 0 ? first : first + trimmed.substring(last, trimmed.offsetByCodePoints(last, 1));
    }

    static String icon(String key) {
        String path = switch (key) {
            case "menu" -> "M11 6l-6 6 6 6m8-12-6 6 6 6";
            case "user" -> "M16 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0ZM4 21v-2q0-4 4-4h8q4 0 4 4v2";
            case "lock" -> "M4 10h16v11H4zM7 10V7a5 5 0 0 1 10 0v3";
            case "back" -> "M15 6l-6 6 6 6";
            case "down" -> "M6 9l6 6 6-6";
            case "/collection" -> "M2 5h20v14H2zM2 10h20M6 15h4";
            case "/charges" -> "M5 2h9l5 5v15H5zM14 2v6h5M8 12h8M8 16h8";
            case "moon" -> "M21 13A9 9 0 1 1 11 3a8 8 0 0 0 10 10Z";
            case "sun" -> "M17 12a5 5 0 1 1-10 0 5 5 0 0 1 10 0ZM12 1v2m0 18v2M1 12h2m18 0h2M4 4l2 2m12 12 2 2M4 20l2-2M18 6l2-2";
            case "/dashboard" -> "M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z";
            case "/apartments" -> "M3 10l9-8 9 8v11H3zM9 21V12h6v9";
            case "/residents", "/household", "/profile" -> "M13 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0ZM2 21v-2q0-4 4-4h6q4 0 4 4v2M17 4q6 3 0 6m1 5q4 1 4 6";
            case "/residence", "/transfers" -> "M3 10V8q0-2 2-2h15m-4-4 4 4-4 4m5 4v2q0 2-2 2H4m4-4-4 4 4 4";
            case "/vehicles" -> "M2 5h13v12H8m-4 0H2zM15 9h4l3 4v4h-2m-4 0h-1M8 18a2 2 0 1 1-4 0 2 2 0 0 1 4 0Zm12 0a2 2 0 1 1-4 0 2 2 0 0 1 4 0Z";
            case "/requests", "/community" -> "M3 21V4h18v13H7z";
            case "/cards", "/bank" -> "M2 5h20v14H2zM2 10h20M6 15h4";
            case "/facilities" -> "M2 7h20v14H2zM9 7V3h6v4M6 7v14M18 7v14";
            case "/fees" -> "M3 3h9l10 10-9 9L3 12zM8 8h.1";
            case "/utilities" -> "M14 2 3 14h8l-1 8 11-13h-8z";
            case "/billing" -> "M3 5h18v16H3zM7 2v6m10-6v6M3 11h18";
            case "/notices" -> "M4 17q2-3 2-8a6 6 0 0 1 12 0q0 5 2 8zM10 20q2 3 4 0";
            case "/debts", "/expenses" -> "M12 6Q9 3 2 4v15q7-1 10 2 3-3 10-2V4q-7-1-10 2v15";
            case "/late-fees" -> "M4 20 20 4M9 6a3 3 0 1 1-6 0 3 3 0 0 1 6 0Zm12 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z";
            case "/payments" -> "M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0ZM12 6v6l4 2";
            case "/contributions" -> "M12 21 3 12C-2 5 7 0 12 6c5-6 14-1 9 6Z";
            case "/accounts" -> "M12 2 3 6q0 12 9 16 9-4 9-16zM8 12l3 3 5-6";
            default -> "M5 2h9l5 5v15H5zM14 2v6h5M9 12h6m-6 4h6";
        };
        return "<svg aria-hidden=\"true\" width=\"18\" height=\"18\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.7\" stroke-linejoin=\"round\" stroke-linecap=\"round\"><path d=\"" + path + "\"/></svg>";
    }
}
