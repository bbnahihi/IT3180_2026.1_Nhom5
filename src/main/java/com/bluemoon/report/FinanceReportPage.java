package com.bluemoon.report;

import com.bluemoon.model.MonthlyFinanceReport;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

final class FinanceReportPage {
    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi-VN");
    private static final DateTimeFormatter MONTH_LABEL = DateTimeFormatter.ofPattern("MM/yyyy", VIETNAMESE);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final String SIGN_OUT = """
            <form action="/logout" method="post"><button class="sign-out">Đăng xuất</button></form>
            """;

    private FinanceReportPage() {}

    static String login(String message) {
        String alert = message.isEmpty() ? "" : "<p class=\"alert\" role=\"alert\">" + message + "</p>";
        return page("Đăng nhập", "", """
                <main class="login">
                  <section class="panel">
                    <h1>Đăng nhập</h1>
                    <p class="muted">Xem báo cáo thu – chi hoặc tải sao kê phí cả năm bằng tài khoản BlueMoon.</p>
                    %s
                    <form action="/login" method="post" class="sign-in">
                      <label for="username">Tên đăng nhập, email hoặc số điện thoại</label>
                      <input id="username" name="username" autocomplete="username" autocapitalize="none"
                             spellcheck="false" maxlength="254" required>
                      <label for="password">Mật khẩu</label>
                      <input id="password" name="password" type="password" autocomplete="current-password" required>
                      <button class="bm-primary">Đăng nhập</button>
                    </form>
                  </section>
                </main>
                """.formatted(alert));
    }

    static String error(String message) {
        return page("Báo cáo thu – chi", "", """
                <main class="login">
                  <section class="panel">
                    <h1>Báo cáo thu – chi</h1>
                    <p class="alert" role="alert">%s</p>
                    <a href="/" class="bm-primary">Về trang báo cáo</a>
                  </section>
                </main>
                """.formatted(message));
    }

    static String statement(int year, boolean signingAvailable, String message) {
        String notice = message.isEmpty() ? "" : "<p class=\"alert\" role=\"alert\">" + text(message) + "</p>";
        String action = signingAvailable ? """
                <form action="/statement" method="get" class="sign-in">
                  <label for="year">Năm sao kê</label>
                  <input id="year" name="year" inputmode="numeric" pattern="[0-9]{4}" maxlength="4"
                         value="%s" required>
                  <button class="bm-primary">Tải PDF ký số</button>
                </form>
                """.formatted(year) : "<p class=\"muted note\">Dịch vụ ký số sao kê chưa được cấu hình.</p>";
        return page("Sao kê phí cả năm", SIGN_OUT, """
                <main class="login">
                  <section class="panel">
                    <h1>Sao kê phí cả năm</h1>
                    <p>Bản PDF liệt kê các khoản phí đã nộp của hộ, gồm cả hoàn tiền và hủy phiếu.</p>
                    %s
                    %s
                  </section>
                </main>
                """.formatted(notice, action));
    }

    static String report(List<YearMonth> months, YearMonth month, MonthlyFinanceReport report) {
        var options = new StringBuilder();
        for (YearMonth available : months) {
            options.append("<option value=\"%s\"%s>%s</option>".formatted(available,
                    available.equals(month) ? " selected" : "", available.format(MONTH_LABEL)));
        }
        return page("Báo cáo thu – chi", SIGN_OUT, """
                <main>
                  <div class="report-heading">
                    <h1>Báo cáo thu – chi</h1>
                    <form action="/" method="get" class="filters">
                      <label for="month">Tháng báo cáo</label>
                      <select id="month" name="month">%s</select>
                      <button class="bm-primary">Xem báo cáo</button>
                    </form>
                  </div>
                  <div class="report-grid">
                    %s
                    %s
                  </div>
                  %s
                </main>
                """.formatted(options, cashFlow(report), recovery(report, month), details(report.details())));
    }

    private static String cashFlow(MonthlyFinanceReport report) {
        BigDecimal received = report.cashReceived();
        BigDecimal expenses = report.expenses();
        BigDecimal minimum = received.min(expenses).min(BigDecimal.ZERO);
        BigDecimal maximum = received.max(expenses).max(BigDecimal.ZERO);
        BigDecimal range = maximum.subtract(minimum);
        if (range.signum() == 0) range = BigDecimal.ONE;
        return """
                <section class="panel" aria-labelledby="cash-title">
                  <h2 id="cash-title">Thu – chi trong tháng</h2>
                  <dl class="chart" style="--baseline: %s%%">
                    %s
                    %s
                  </dl>
                  <dl class="totals"><div><dt>Chênh lệch thu – chi</dt><dd>%s</dd></div></dl>
                  <p class="muted note">Tiền thu gồm phí và đóng góp thực nhận trong tháng.</p>
                </section>
                """.formatted(scale(minimum.negate(), range), bar("Tiền thu", "received", received, minimum, range),
                bar("Chi phí", "expenses", expenses, minimum, range), money(report.netCash()));
    }

    private static String bar(String label, String style, BigDecimal amount, BigDecimal minimum, BigDecimal range) {
        String value = money(amount);
        return """
                <div class="chart-row %s" title="%s — %s">
                  <dt><span class="key" aria-hidden="true"></span>%s</dt><dd>%s</dd>
                  <dd class="track" aria-hidden="true"><span style="left: %s%%; width: %s%%"></span></dd>
                </div>
                """.formatted(style, label, value, label, value,
                scale(amount.min(BigDecimal.ZERO).subtract(minimum), range), scale(amount.abs(), range));
    }

    private static String scale(BigDecimal amount, BigDecimal range) {
        return amount.multiply(HUNDRED).divide(range, 4, RoundingMode.HALF_UP).toPlainString();
    }

    private static String recovery(MonthlyFinanceReport report, YearMonth month) {
        NumberFormat ratio = NumberFormat.getNumberInstance(VIETNAMESE);
        ratio.setMinimumFractionDigits(2);
        String indicator = report.recoveryPercent().map(percent -> """
                <p class="ratio">%s%%</p>
                <progress max="100" value="%s" aria-label="Tỷ lệ thu hồi công nợ"></progress>
                """.formatted(ratio.format(percent),
                percent.max(BigDecimal.ZERO).min(HUNDRED).toPlainString()))
                .orElse("<p class=\"muted\">Kỳ chưa có khoản phải thu.</p>");
        return """
                <section class="panel" aria-labelledby="recovery-title">
                  <h2 id="recovery-title">Thu hồi công nợ kỳ %s</h2>
                  %s
                  <dl class="totals">
                    <div><dt>Phải thu</dt><dd>%s</dd></div>
                    <div><dt>Đã thu hồi</dt><dd>%s</dd></div>
                    <div><dt>Còn nợ</dt><dd>%s</dd></div>
                  </dl>
                  <p class="muted note">Đã thu hồi gồm cả tiền nộp trước đã được áp dụng cho kỳ này.</p>
                </section>
                """.formatted(month.format(MONTH_LABEL), indicator, money(report.due()), money(report.recovered()),
                money(report.outstanding()));
    }

    private static String details(List<MonthlyFinanceReport.Detail> rows) {
        var content = new StringBuilder();
        if (rows.isEmpty()) content.append("<p class=\"muted note\">Tháng này chưa có dữ liệu chi tiết.</p>");
        for (var row : rows) {
            content.append("<section class=\"detail-row\"><p class=\"muted\">%s</p><h3>%s</h3><dl class=\"totals\">"
                    .formatted(text(row.group()), text(row.name())));
            detailAmount(content, "Tiền thu", row.received());
            detailAmount(content, "Chi phí", row.spent());
            detailAmount(content, "Phải thu", row.due());
            detailAmount(content, "Đã thu hồi", row.recovered());
            detailAmount(content, "Còn nợ", row.outstanding());
            content.append("</dl></section>");
        }
        return """
                <details class="panel categories">
                  <summary>Chi tiết theo loại khoản</summary>
                  %s
                </details>
                """.formatted(content);
    }

    private static void detailAmount(StringBuilder content, String label, BigDecimal amount) {
        if (amount != null) {
            content.append("<div><dt>%s</dt><dd>%s</dd></div>".formatted(label, money(amount)));
        }
    }

    private static String text(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String money(BigDecimal amount) {
        return NumberFormat.getNumberInstance(VIETNAMESE).format(amount) + " ₫";
    }

    private static String page(String title, String headerAction, String main) {
        return """
                <!doctype html>
                <html lang="vi">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>%s | BlueMoon</title>
                  <link rel="stylesheet" href="/report.css">
                </head>
                <body>
                  <header><div class="topbar">
                    <span class="brand"><img src="/bluemoon.png" alt="" width="30" height="30">BlueMoon</span>
                    %s
                  </div></header>
                  %s
                </body>
                </html>
                """.formatted(title, headerAction, main);
    }
}
