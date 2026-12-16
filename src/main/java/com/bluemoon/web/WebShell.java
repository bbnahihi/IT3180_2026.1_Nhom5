package com.bluemoon.web;

import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.RoleLabels;

import java.util.List;
import java.util.Map;

import static com.bluemoon.web.WebHtml.text;

final class WebShell {
    private WebShell() {}

    private record Group(String name, String... paths) {}
    private static final List<Group> STAFF = List.of(
            new Group("Tổng quan", "/dashboard"),
            new Group("Cư trú", "/apartments", "/residents", "/residence", "/vehicles", "/requests", "/household", "/community", "/cards", "/facilities"),
            new Group("Thu phí", "/fees", "/utilities", "/billing", "/notices"),
            new Group("Công nợ & thu tiền", "/debts", "/late-fees", "/payments", "/transfers", "/bank", "/expenses", "/contributions", "/reports"),
            new Group("Hệ thống", "/accounts", "/profile"));
    private static final List<Group> RESIDENT = List.of(
            new Group("Căn hộ của tôi", "/dashboard", "/apartments", "/residents", "/billing", "/debts", "/payments", "/transfers", "/contributions", "/statement"),
            new Group("Hỗ trợ", "/requests", "/household", "/community", "/notices", "/profile"));
    private static final String BRAND = "<a href=\"/\" class=\"brand\"><img src=\"/mark.png\" alt=\"\" width=\"34\" height=\"34\">BlueMoon</a>";
    private static final String THEME = "<button hidden type=\"button\" class=\"theme\" role=\"switch\" aria-label=\"Giao diện tối\">"
            + icon("sun") + icon("moon") + "</button>";

    static String guest(String title, String body) {
        return "<div class=\"guest\"><aside>" + BRAND + """
                <div class="pitch"><strong>Thu phí <em>rõ ràng</em>,<br>quản lý nhẹ nhàng.</strong>
                <p>Mọi khoản phí, công nợ và hồ sơ cư trú của tòa nhà ở một nơi. Xem ngay căn nào đã nộp và căn nào còn nợ.</p></div>
                </aside><main id="main"><h1>""" + text(title) + "</h1>" + body + "</main>" + THEME + "</div>";
    }

    static String workspace(WebApp.View view, Map<String, String> links, String path, String title, String body) {
        var user = view.user();
        boolean resident = user.role() == Role.RESIDENT;
        if (!resident && path.equals("/dashboard")) title = "Bảng điều khiển";
        String current = path.equals("/account") ? "/accounts" : path.split("/", 3)[1];
        if (!current.startsWith("/")) current = "/" + current;
        var navigation = new StringBuilder();
        String section = "";
        for (Group group : resident ? RESIDENT : STAFF) {
            var items = new StringBuilder();
            for (String url : group.paths) {
                if (!links.containsKey(url)) continue;
                items.append("<a href=\"").append(url).append('"');
                if (url.equals(current)) {
                    section = group.name;
                    items.append(" aria-current=\"page\"");
                }
                String label = switch (url) {
                    case "/dashboard" -> resident ? "Tổng quan" : "Bảng điều khiển";
                    case "/payments" -> resident ? "Lịch sử nộp tiền" : "Lịch sử thu";
                    case "/billing" -> resident ? "Bảng kê phải thu" : "Kỳ thu & bảng kê";
                    case "/requests" -> resident ? "Yêu cầu của tôi" : "Yêu cầu và phản ánh";
                    case "/contributions" -> "Đóng góp";
                    case "/household" -> "Tài khoản hộ";
                    default -> links.get(url);
                };
                items.append('>').append(icon(url)).append(text(label)).append("</a>");
            }
            if (!items.isEmpty()) navigation.append("<h2>").append(text(group.name)).append("</h2>").append(items);
        }
        String name = user.displayName();
        String initial = name.isBlank() ? "" : name.substring(0, name.offsetByCodePoints(0, 1));
        return "<div class=\"workspace\"><aside class=\"sidebar\"><div class=\"mast\">" + BRAND
                + "<button hidden type=\"button\" class=\"nav-toggle\" aria-controls=\"menu\" aria-label=\"Menu chức năng\">" + icon("menu") + "</button></div>"
                + "<nav id=\"menu\" aria-label=\"Chức năng\">" + navigation + "</nav></aside>"
                + "<main id=\"main\"><header class=\"topbar\"><div class=\"location\"><small>" + text(section) + "</small><h1>" + text(title) + "</h1></div>"
                + THEME + "<a class=\"bell\" href=\"/notices\" aria-label=\"Mở thông báo\">" + icon("/notices") + "</a>"
                + "<a class=\"account\" href=\"/profile\"><span class=\"avatar\" aria-hidden=\"true\">" + text(initial) + "</span><span>"
                + text(name) + "<small>" + text(RoleLabels.displayName(user.role())) + "</small></span></a>"
                + view.form("/logout", "Đăng xuất", "") + "</header>" + body + "</main></div>";
    }

    static String icon(String key) {
        String path = switch (key) {
            case "menu" -> "M4 6h16M4 12h16M4 18h16";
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
