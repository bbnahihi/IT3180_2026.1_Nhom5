package com.bluemoon.web;

import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.RoleLabels;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class WebHtml {
    private WebHtml() {}

    static final int PAGE_SIZE = 25;
    static final String PAGINATE = " data-paginate=\"" + PAGE_SIZE + "\"";

    static String pageLinks(String query, String key, long page, long total, String count, String extra) {
        long pages = Math.max(1, Math.ceilDiv(total, PAGE_SIZE));
        String base = text(query + (query.contains("?") ? "&" : "?") + key + "=");
        return "<p class=\"list-pager screen-only\">Trang " + page + "/" + pages + ", " + count
                + (page > 1 ? ". <a href=\"" + base + Math.min(page - 1, pages) + "\">Trang trước</a>" : "")
                + (page < pages ? ". <a href=\"" + base + (page + 1) + "\">Trang sau</a>" : "") + extra + "</p>";
    }

    static final java.time.format.DateTimeFormatter DAY = java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu");

    static String text(Object value) {
        return value == null ? "" : value.toString().replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    static String input(String name, String label, String type, Object value, boolean required) {
        String step = "number".equals(type) ? " step=\"any\"" : "";
        return "<label>" + text(label) + "<input name=\"" + text(name) + "\" type=\"" + text(type)
                + "\" value=\"" + text(value) + "\"" + step + (required ? " required" : "") + "></label>";
    }

    static String area(String name, String label, Object value, boolean required) {
        return "<label>" + text(label) + "<textarea name=\"" + text(name) + "\" rows=\"3\""
                + (required ? " required" : "") + ">" + text(value) + "</textarea></label>";
    }

    static String hidden(String name, Object value) {
        return "<input type=\"hidden\" name=\"" + text(name) + "\" value=\"" + text(value) + "\">";
    }

    static String check(String name, String label, boolean checked) {
        return "<label class=\"check\"><input type=\"checkbox\" name=\"" + text(name) + "\""
                + (checked ? " checked" : "") + ">" + text(label) + "</label>";
    }

    static String select(String name, String label, Object selected, Map<?, String> options, boolean required) {
        return select(name, label, selected, options, required, required ? "Chọn một mục" : "Tất cả");
    }

    static String select(String name, String label, Object selected, Map<?, String> options, boolean required, String placeholder) {
        var result = new StringBuilder("<label>").append(text(label)).append("<select name=\"")
                .append(text(name)).append('"').append(required ? " required" : "").append('>');
        result.append("<option value=\"\">").append(text(placeholder)).append("</option>");
        options.forEach((key, title) -> result.append("<option value=\"").append(text(key)).append('"')
                .append(key.equals(selected) ? " selected" : "").append('>').append(text(title)).append("</option>"));
        return result.append("</select></label>").toString();
    }

    static <T> Map<Object, String> optionMap(List<T> rows, Function<T, ?> key, Function<T, String> label) {
        var options = new LinkedHashMap<Object, String>();
        for (T row : rows) options.put(key.apply(row), label.apply(row));
        return options;
    }

    static <E extends Enum<E>> Map<E, String> enums(Class<E> type) {
        var options = new LinkedHashMap<E, String>();
        for (E value : type.getEnumConstants()) options.put(value, enumLabel(value));
        return options;
    }

    static String enumLabel(Enum<?> value) {
        if (value instanceof Role role) return RoleLabels.displayName(role);
        return switch (value.name()) {
            case "PER_M2" -> "Theo diện tích";
            case "PER_RESIDENT" -> "Theo nhân khẩu";
            case "PER_MOTORCYCLE" -> "Xe máy theo ngày gửi";
            case "PER_CAR" -> "Ô tô theo ngày gửi";
            case "FIXED" -> "Cố định";
            case "EXTERNAL_BILL" -> "Theo hóa đơn";
            case "VOLUNTARY" -> "Tự nguyện";
            case "MOTORCYCLE" -> "Xe máy";
            case "CAR" -> "Ô tô";
            case "ELECTRICITY" -> "Điện";
            case "WATER" -> "Nước";
            case "CASH" -> "Tiền mặt";
            case "BANK_TRANSFER" -> "Chuyển khoản";
            case "MALE" -> "Nam";
            case "FEMALE" -> "Nữ";
            case "HEAD" -> "Chủ hộ";
            case "WIFE" -> "Vợ";
            case "HUSBAND" -> "Chồng";
            case "CHILD" -> "Con";
            case "PARENT" -> "Cha/mẹ";
            case "TENANT" -> "Người thuê";
            case "OTHER" -> "Khác";
            case "OCCUPIED" -> "Đang ở";
            case "VACANT" -> "Đang trống";
            case "RENTED" -> "Cho thuê";
            case "PERMANENT_RESIDENCE" -> "Thường trú";
            case "TEMPORARY_RESIDENCE" -> "Tạm trú";
            case "TEMPORARY_ABSENCE" -> "Tạm vắng";
            case "MAINTENANCE" -> "Sửa chữa";
            case "CLEANING" -> "Vệ sinh";
            case "SECURITY" -> "An ninh";
            case "NOISE" -> "Tiếng ồn";
            case "RECEIVED" -> "Mới tiếp nhận";
            case "IN_PROGRESS" -> "Đang xử lý";
            case "RESOLVED" -> "Đã hoàn tất";
            case "FEE_NOTICE" -> "Thông báo kỳ thu";
            case "DEBT_REMINDER" -> "Nhắc nợ";
            case "REFUND" -> "Hoàn tiền";
            case "VOID" -> "Hủy phiếu";
            case "ADJUSTMENT" -> "Điều chỉnh";
            case "NO_CHARGE" -> "Không phải thu";
            case "UNPAID" -> "Chưa nộp";
            case "PARTIALLY_PAID" -> "Nộp một phần";
            case "PAID" -> "Đã nộp";
            default -> value.name();
        };
    }

    static String table(List<String> headers, List<List<String>> rows) {
        return table(String.join(", ", headers), headers, rows);
    }

    static String table(String label, List<String> headers, List<List<String>> rows) {
        return table(label, headers, rows, null);
    }

    static String table(String label, List<String> headers, List<List<String>> rows, String emptyMessage) {
        return table(label, headers, rows, WebHtml::column, emptyMessage, true);
    }

    static String column(String header) {
        return "<th scope=\"col\">" + text(header) + "</th>";
    }

    // A server page or a single document must stay together on screen.
    static String fixedTable(String label, List<String> headers, List<List<String>> rows) {
        return fixedTable(label, headers, rows, WebHtml::column);
    }

    static String fixedTable(String label, List<String> headers, List<List<String>> rows, Function<String, String> heading) {
        return table(label, headers, rows, heading, null, false);
    }

    private static String table(String label, List<String> headers, List<List<String>> rows, Function<String, String> heading,
                                String emptyMessage, boolean paginate) {
        if (rows.isEmpty() && emptyMessage == null) return "<p class=\"empty\">Chưa có dữ liệu phù hợp.</p>";
        boolean stack = headers.size() >= 6;
        var html = new StringBuilder("<div class=\"table-wrap\" tabindex=\"0\" role=\"region\" aria-label=\"")
                .append(text(label)).append('"').append(paginate ? PAGINATE : "")
                .append("><table").append(stack ? " class=\"stack\"" : "")
                .append(" aria-label=\"").append(text(label)).append("\"><thead><tr>");
        for (String header : headers) html.append(heading.apply(header));
        html.append("</tr></thead><tbody>");
        if (rows.isEmpty()) html.append("<tr><td class=\"empty\" colspan=\"").append(headers.size())
                .append("\">").append(text(emptyMessage)).append("</td></tr>");
        for (var row : rows) {
            html.append("<tr>");
            for (int index = 0; index < row.size(); index++) {
                html.append("<td");
                if (stack && index < headers.size()) html.append(" data-label=\"").append(text(headers.get(index))).append('"');
                html.append('>').append(row.get(index)).append("</td>");
            }
            html.append("</tr>");
        }
        return html.append("</tbody></table></div>").toString();
    }

    static String tab(String url, String label, boolean current) {
        return "<a href=\"" + text(url) + "\"" + (current ? " aria-current=\"page\"" : "") + ">" + text(label) + "</a> ";
    }

    static String section(String title, String content) {
        return "<section class=\"panel\"><h2>" + text(title) + "</h2>" + content + "</section>";
    }

    static String details(String title, String content) {
        return "<details><summary>" + text(title) + "</summary><div class=\"details-body\">" + content + "</div></details>";
    }
}
