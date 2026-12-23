package com.bluemoon.web;

import com.bluemoon.config.Database;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.BankTransactionRepository;
import com.bluemoon.dao.ExpenseRepository;
import com.bluemoon.dao.ResidentNoticeRepository;
import com.bluemoon.model.AnnualFeeEntry;
import com.bluemoon.model.BankTransaction;
import com.bluemoon.model.BankVariance;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Expense;
import com.bluemoon.model.MonthlyFinanceReport;
import com.bluemoon.model.ResidentNotice.Kind;
import com.bluemoon.model.ResidentNotice.Target;
import com.bluemoon.service.BankReconciliationService;
import com.bluemoon.service.CollectionService;
import com.bluemoon.service.ExpenseService;
import com.bluemoon.service.MonthlyFinanceReportService;
import com.bluemoon.service.ResidentNoticeService;
import com.bluemoon.ui.AnnualReportSigner;
import com.bluemoon.ui.MonthlyReportExporter;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.NumberFormat;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import static com.bluemoon.model.Domain.VIETNAM;
import static com.bluemoon.web.BillingPages.pageIndex;
import static com.bluemoon.web.BillingPages.pager;
import static com.bluemoon.web.WebHtml.*;

public final class FinancePages {
    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi-VN");
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private static final Map<Kind, String> SEND_KINDS = Map.of(
            Kind.FEE_NOTICE, "Thông báo kỳ thu", Kind.DEBT_REMINDER, "Nhắc nợ quá hạn");

    private final BankReconciliationService bank;
    private final ExpenseService expenses;
    private final CollectionService collections;
    private final MonthlyFinanceReportService reports;
    private final ResidentNoticeService notices;

    public FinancePages(Database database, AppRepository repository) {
        var expenseRepository = new ExpenseRepository(database);
        bank = new BankReconciliationService(new BankTransactionRepository(database));
        expenses = new ExpenseService(expenseRepository);
        collections = new CollectionService(repository);
        reports = new MonthlyFinanceReportService(repository, expenseRepository);
        notices = new ResidentNoticeService(new ResidentNoticeRepository(database));
    }

    public void register(WebApp app) {
        app.page("/bank", "Đối chiếu ngân hàng", this::bankPage, Role.ACCOUNTANT);
        app.action("/bank/import", "/bank", this::importStatement, Role.ACCOUNTANT);
        app.action("/bank/match", "/bank", this::matchTransaction, Role.ACCOUNTANT);
        app.action("/bank/contribution", "/bank", v -> {
            long id = bank.matchContribution(v.user(), v.id("transaction"));
            v.message("Đã đối chiếu với đóng góp #" + id + ".");
        }, Role.ACCOUNTANT);
        app.page("/expenses", "Chi phí", this::expensePage, Role.ACCOUNTANT);
        app.action("/expenses/save", "/expenses", this::saveExpense, Role.ACCOUNTANT);
        app.page("/reports", "Báo cáo thu chi tháng", this::reportPage, Role.ADMIN, Role.ACCOUNTANT);
        app.page("/statement", "Sao kê phí hằng năm", this::statementPage, Role.RESIDENT);
        app.page("/notices", "Thông báo", this::noticePage, Role.ADMIN, Role.ACCOUNTANT, Role.RESIDENT);
        app.action("/notices/send", "/notices", this::sendNotice, Role.ADMIN, Role.ACCOUNTANT);
        app.action("/notices/emergency", "/notices?tab=emergency", v -> {
            int sent = notices.sendEmergency(v.user(), v.get("message"));
            v.message("Đã gửi cảnh báo trong ứng dụng đến " + sent + " tài khoản cư dân.");
        }, Role.ADMIN);
        app.action("/notices/acknowledge", "/notices", v -> notices.acknowledgeEmergency(v.user(), v.id("noticeId")), Role.RESIDENT);
        app.action("/notices/schedule", "/notices?tab=schedule", v -> {
            notices.configure(v.user(), v.checked("enabled"), integer(v.get("days"), "Chu kỳ phải từ 1 đến 30 ngày."));
            notices.runScheduledReminders();
            v.message("Đã lưu lịch nhắc nợ.");
        }, Role.ADMIN, Role.ACCOUNTANT);
    }

    private String bankPage(WebApp.View v) throws Exception {
        boolean variance = "variance".equals(v.get("tab")) || (!v.get("month").isBlank() && v.get("transaction").isBlank());
        boolean pending = v.checked("pending") || (v.get("pending").isBlank() && !v.checked("filtered"));
        String tabs = "<nav class=\"tabs\" aria-label=\"Đối chiếu ngân hàng\">"
                + tab(pending ? "/bank" : "/bank?pending=off", "Giao dịch sao kê", !variance)
                + tab("/bank?tab=variance" + (pending ? "" : "&pending=off"), "Kiểm tra chênh lệch", variance) + "</nav>";
        if (variance) {
            var now = YearMonth.now(VIETNAM);
            var month = month(v.get("month"), now.minusMonths(1));
            return tabs + section("Chênh lệch theo tháng", getForm("/bank", "Kiểm tra chênh lệch", hidden("tab", "variance")
                    + (pending ? "" : hidden("pending", "off"))
                    + "<label>Tháng<input name=\"month\" type=\"month\" min=\"1970-01\" max=\"" + now + "\" value=\"" + month + "\" required></label>")
                    + (v.get("month").isBlank() ? "<p>Chọn tháng rồi bấm Kiểm tra chênh lệch.</p>" : bankVariance(bank.variance(v.user(), month))));
        }
        int page = pageIndex(v, "page");
        var transactions = bank.page(v.user(), pending, page, PAGE_SIZE);
        Long selected = v.optionalId("transaction");
        String matching = "";
        if (selected != null) {
            var transaction = transactions.rows().stream().filter(row -> row.id() == selected && row.pending() && row.transfer() == null)
                    .findFirst().orElseThrow(() -> new IllegalArgumentException("Giao dịch không còn chờ ghép thủ công trên trang này."));
            int candidatePage = pageIndex(v, "candidatePage");
            var candidates = collections.matchCandidates(v.user(), v.get("q"), candidatePage, PAGE_SIZE);
            var charges = optionMap(candidates.rows(),
                    charge -> charge.id() + ":" + charge.balance().toPlainString(),
                    charge -> "BM" + charge.id() + ", " + charge.apartmentCode() + ", " + charge.feeName()
                            + ", " + charge.period() + ", còn nợ " + money(charge.balance())
                            + matchEffect(transaction.input().amount(), charge.balance()));
            var entry = transaction.input();
            matching = section("Ghép giao dịch " + entry.reference(), "<p>" + text(entry.date()) + " · "
                    + text(entry.payer()) + " · " + money(entry.amount()) + "</p><p>" + text(entry.description()) + "</p>"
                    + getForm("/bank", "Tìm khoản thu", hidden("transaction", selected)
                            + hidden("page", page + 1) + hidden("pending", pending ? "on" : "off")
                            + input("q", "Mã BM, căn hộ, chủ hộ, khoản thu hoặc kỳ", "search", v.get("q"), false))
                    + (charges.isEmpty() ? "<p>Không có khoản thu phù hợp.</p>"
                    : v.form("/bank/match", "Xác nhận ghép khoản thu", hidden("transaction", selected)
                            + select("charge", "Khoản thu", null, charges, true)
                            + "<p>Nếu tạo phiếu thu mới, phần vượt số còn nợ được lưu làm số dư nộp trước.</p>"))
                    + pager(v, "/bank", "candidatePage", candidatePage, candidates.total(), "transaction", "filtered", "pending", "page", "q")
                    + details("Ghép đóng góp chuyển khoản", v.form("/bank/contribution", "Xác nhận ghép đóng góp",
                            hidden("transaction", selected) + "<p>Chỉ ghép đóng góp đã ghi nhận trùng mã, ngày và số tiền. Không tạo phiếu mới.</p>")));
        }
        var rows = transactions.rows().stream().map(row -> bankRow(v, row, pending, page)).toList();
        return tabs + matching + section("Nhập sao kê", v.form("/bank/import", "Nhập và đối chiếu", """
                <p>Chọn tệp hoặc dán CSV UTF-8 có dòng tiêu đề <code>reference,date,amount,payer,description</code>.
                Dùng ngày YYYY-MM-DD và số tiền nguyên VND. Chỉ nhập giao dịch tiền vào đã xác nhận;
                giao dịch đủ điều kiện sẽ tự động ghi thu. Mỗi lần nhập tối đa 5 MiB và 2.000 giao dịch.
                Nếu chia nhỏ sao kê, hãy giữ dòng tiêu đề trong từng tệp.</p>
                <label>Chọn sao kê CSV<input type="file" id="bank-csv-file" accept=".csv" aria-describedby="bank-csv-status"></label>
                <span id="bank-csv-status" role="status"></span>
                """ + area("csv", "Nội dung CSV", "", true)))
                + section("Giao dịch sao kê", getForm("/bank", "Lọc giao dịch", hidden("filtered", "on")
                        + check("pending", "Chỉ hiện giao dịch chưa ghép", pending))
                        + pager(v, "/bank", "page", page, transactions.total(), "filtered", "pending")
                        + fixedTable("Giao dịch sao kê", List.of("Ngày", "Mã giao dịch", "Người chuyển", "Số tiền", "Nội dung", "Đối chiếu"), rows));
    }

    private static String matchEffect(BigDecimal amount, BigDecimal balance) {
        if (balance.signum() == 0) return " · chỉ ghép với phiếu đã ghi trùng thông tin giao dịch";
        if (amount.compareTo(balance) <= 0) return "";
        return " · nếu tạo phiếu mới: thu " + money(balance) + ", lưu " + money(amount.subtract(balance)) + " nộp trước";
    }

    private static List<String> bankRow(WebApp.View v, BankTransaction row, boolean pending, int page) {
        var values = row.input();
        var cells = new ArrayList<>(cells(values.date(), values.reference(), values.payer(), money(values.amount()),
                values.description()));
        if (row.transfer() != null) {
            cells.add(v.form("/transfers/confirm", row.transfer().action(), "<p>" + text(row.matchLabel()) + "</p>"
                    + hidden("submissionId", row.transfer().submissionId()) + hidden("transaction", row.id()) + hidden("from", "bank")));
            return cells;
        }
        cells.add(row.pending() ? "<a href=\"/bank?transaction=" + row.id() + "&amp;page=" + (page + 1)
                + "&amp;pending=" + (pending ? "on" : "off") + "\">Ghép khoản thu hoặc đóng góp</a>"
                : text(row.matchLabel()));
        return cells;
    }

    private static String bankVariance(BankVariance result) {
        String difference = result.difference().map(value -> switch (value.signum()) {
            case 0 -> "Hai tổng bằng nhau trong phạm vi đã nhập";
            case 1 -> "Tiền vào trên sao kê cao hơn " + money(value);
            default -> "Tiền chuyển khoản đã ghi nhận cao hơn " + money(value.abs());
        }).orElse("Chưa có sao kê để so sánh");
        return "<p><strong>Tháng " + result.month() + "</strong> · Chỉ so sánh dòng tiền vào đã nhập với phiếu thu và đóng góp chuyển khoản đã ghi nhận. "
                + "Không xác nhận số dư tài khoản và không tính phiếu đã hủy hoặc khoản hoàn tiền.</p>"
                + table("So sánh dòng tiền chuyển khoản", List.of("Sao kê", "Đã ghi nhận", "Chênh lệch (sao kê trừ ghi nhận)"),
                List.of(cells(result.importedCount() + " giao dịch · " + money(result.importedTotal()),
                        result.recognizedCount() + " khoản · " + money(result.recognizedTotal()), difference)))
                + table("Giao dịch chênh lệch cần kiểm tra", List.of("Nguồn cần kiểm tra", "Mã tham chiếu", "Ngày", "Số tiền", "Tình trạng"),
                        result.exceptions().stream().map(item -> cells(switch (item.source()) {
                            case STATEMENT -> "Sao kê";
                            case RECEIPT -> "Phiếu #" + item.id();
                            case CONTRIBUTION -> "Đóng góp #" + item.id();
                        }, item.reference(), item.date(), money(item.amount()), item.status())).toList());
    }

    private void importStatement(WebApp.View v) throws Exception {
        byte[] csv = v.statement(BankReconciliationService.MAX_STATEMENT_BYTES);
        // The existing importer accepts a path; never read a path supplied by the browser.
        var source = Files.createTempFile("bluemoon-statement-", ".csv");
        try {
            int added = bank.importStatement(v.user(), Files.write(source, csv));
            v.message("Đã nhập " + added + " giao dịch mới.");
        } catch (IOException exception) {
            throw new IllegalArgumentException("Không đọc được sao kê. Hãy kiểm tra định dạng CSV UTF-8.", exception);
        } finally {
            Files.deleteIfExists(source);
        }
    }

    private void matchTransaction(WebApp.View v) throws Exception {
        // Keep the balance that was displayed, so a stale form cannot silently apply a different amount.
        String[] charge = v.get("charge").split(":", 2);
        long chargeId;
        try {
            if (charge.length != 2) throw new NumberFormatException();
            chargeId = Long.parseLong(charge[0]);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Hãy chọn khoản phải thu để đối chiếu.", exception);
        }
        long receipt = bank.match(v.user(), v.id("transaction"), chargeId, vnd(charge[1]));
        v.message("Đã đối chiếu với phiếu thu #" + receipt + ".");
    }

    private String expensePage(WebApp.View v) throws Exception {
        LocalDate from = v.get("from").isBlank() ? null : date(v.get("from"));
        LocalDate to = v.get("to").isBlank() ? null : date(v.get("to"));
        String range = expenseRange(from, to);
        String back = range.isEmpty() ? "/expenses" : "/expenses?" + range;
        Long historyId = v.optionalId("history");
        if (historyId != null) return expenseHistory(historyId, expenses.history(v.user(), historyId), back);
        var all = expenses.list(v.user(), from, to);
        var total = all.stream().map(Expense::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        String filter = getForm("/expenses", "Lọc khoản chi", input("from", "Từ ngày", "date", v.get("from"), false)
                + input("to", "Đến ngày", "date", v.get("to"), false));
        Long editId = v.optionalId("edit");
        Expense original = editId == null ? null : all.stream().filter(row -> row.id() == editId).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy khoản chi cần sửa."));
        String fields = input("date", "Ngày chi", "date", original == null ? LocalDate.now(VIETNAM) : original.date(), true)
                + input("category", "Loại chi", "text", original == null ? "" : original.category(), true)
                + area("description", "Nội dung chi", original == null ? "" : original.description(), true)
                + input("amount", "Số tiền (VND)", "text", original == null ? "" : original.amount().toPlainString(), true);
        if (original != null) fields += hidden("expense", original.id()) + hidden("version", expenseVersion(original));
        if (from != null) fields += hidden("from", from);
        if (to != null) fields += hidden("to", to);
        String suffix = range.isEmpty() ? "" : "&amp;" + text(range);
        var rows = all.stream().map(row -> {
            var cells = new ArrayList<>(cells(row.date(), row.category(), row.description(), money(row.amount()), row.recordedBy()));
            cells.add("<a href=\"/expenses?edit=" + row.id() + suffix + "\">Sửa khoản chi #" + row.id() + "</a> · "
                    + "<a href=\"/expenses?history=" + row.id() + suffix + "\">Lịch sử sửa #" + row.id() + "</a>");
            return List.copyOf(cells);
        }).toList();
        return section(original == null ? "Ghi khoản chi" : "Sửa khoản chi #" + original.id(),
                v.form("/expenses/save", "Lưu khoản chi", fields)
                        + (original == null ? "" : "<p><a href=\"" + text(back) + "\">Hủy sửa</a></p>"))
                + section("Danh sách khoản chi", filter + (range.isEmpty() ? "" : "<a href=\"/expenses\">Bỏ lọc</a>")
                        + "<p>Tổng chi: <strong>" + money(total) + "</strong></p>"
                        + table("Danh sách khoản chi", List.of("Ngày chi", "Loại chi", "Nội dung", "Số tiền",
                        "Người ghi", "Thao tác"), rows));
    }

    private static String expenseRange(LocalDate from, LocalDate to) {
        if (from == null) return to == null ? "" : "to=" + to;
        if (to != null && from.isAfter(to)) throw new IllegalArgumentException("Ngày bắt đầu không được sau ngày kết thúc.");
        return "from=" + from + (to == null ? "" : "&to=" + to);
    }

    static String expenseHistory(long id, List<Expense.Change> history) {
        return expenseHistory(id, history, "/expenses");
    }

    private static String expenseHistory(long id, List<Expense.Change> history, String back) {
        String title = "Lịch sử sửa khoản chi #" + id;
        var rows = history.stream().map(change -> List.of(text(timestamp(change.editedAt())), text(change.editor()),
                expenseSnapshot(change.before()), expenseSnapshot(change.after()))).toList();
        return section(title, "<p><a href=\"" + text(back) + "\">Quay lại sổ chi phí</a></p>"
                + (rows.isEmpty() ? "<p>Chưa có lần chỉnh sửa nào.</p>"
                : table(title, List.of("Thời điểm", "Người sửa", "Trước khi sửa", "Sau khi sửa"), rows)));
    }

    private static String expenseSnapshot(Expense row) {
        return lines("Ngày " + row.date() + ", loại " + row.category() + ", " + money(row.amount()) + "\n" + row.description());
    }

    private void saveExpense(WebApp.View v) throws Exception {
        String range = expenseRange(v.get("from").isBlank() ? null : date(v.get("from")),
                v.get("to").isBlank() ? null : date(v.get("to")));
        if (!range.isEmpty()) v.go("/expenses?" + range);
        LocalDate date = date(v.get("date"));
        String value = v.get("amount").strip();
        if (value.matches("[0-9]{1,3}([.,][0-9]{3}){1,4}")) value = value.replace(".", "").replace(",", "");
        BigDecimal amount = vnd(value);
        Long id = v.optionalId("expense");
        if (id == null) {
            expenses.record(v.user(), date, v.get("category"), v.get("description"), amount);
        } else {
            var original = expenses.list(v.user()).stream().filter(row -> row.id() == id).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy khoản chi cần sửa."));
            if (!expenseVersion(original).equals(v.get("version"))) {
                throw new IllegalStateException("Khoản chi đã thay đổi. Hãy mở lại trước khi sửa.");
            }
            expenses.update(v.user(), original, date, v.get("category"), v.get("description"), amount);
        }
    }

    private static String expenseVersion(Expense row) throws NoSuchAlgorithmException {
        var digest = MessageDigest.getInstance("SHA-256");
        for (String value : List.of(Long.toString(row.id()), Long.toString(row.revision()), row.date().toString(),
                row.category(), row.description(),
                row.amount().toPlainString())) {
            digest.update((value.length() + ":" + value).getBytes(StandardCharsets.UTF_8));
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private String reportPage(WebApp.View v) throws Exception {
        YearMonth month = v.get("month").isBlank() ? reports.months(v.user()).getFirst() : month(v.get("month"), null);
        if ("annual".equals(v.get("format"))) {
            int year = month.getYear();
            var signer = AnnualReportSigner.configured();
            var lines = new ArrayList<MonthlyReportExporter.AnnualLine>();
            for (int n = 1; n <= 12; n++) {
                YearMonth current = YearMonth.of(year, n);
                lines.add(new MonthlyReportExporter.AnnualLine(current, reports.report(v.user(), current)));
            }
            v.download("bao-cao-thu-chi-" + year + (signer == null ? "-chua-ky" : "") + ".pdf", "application/pdf",
                    MonthlyReportExporter.annualPdf(year, lines, signer));
            return "";
        }
        var report = reports.report(v.user(), month);
        String filename = "bao-cao-thu-chi-" + month;
        switch (v.get("format")) {
            case "pdf" -> {
                v.download(filename + ".pdf", "application/pdf", MonthlyReportExporter.monthlyPdf(month, report));
                return "";
            }
            case "xlsx" -> {
                v.download(filename + ".xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        MonthlyReportExporter.monthlyWorkbook(month, report));
                return "";
            }
            case "" -> { }
            default -> throw new IllegalArgumentException("Định dạng báo cáo không hợp lệ.");
        }
        String url = "/reports?month=" + text(month) + "&amp;format=";
        return getForm("/reports", "Xem báo cáo", input("month", "Tháng báo cáo", "month", month, true))
                + "<p><a href=\"" + url + "pdf\">Tải PDF</a> · <a href=\"" + url + "xlsx\">Tải Excel (XLSX)</a></p>"
                + "<p><a href=\"" + url + "annual\">Tải báo cáo PDF cả năm " + month.getYear() + "</a>"
                + " · Báo cáo năm ghi rõ nếu chưa ký số.</p>"
                + section("Dòng tiền trong tháng", cashFlow(month, report))
                + section("Công nợ của kỳ thu", table("Công nợ kỳ " + month, List.of("Phải thu", "Đã thu", "Còn nợ", "Tỷ lệ thu"),
                        List.of(cells(money(report.due()), money(report.recovered()), money(report.outstanding()),
                                report.recoveryPercent().map(value -> NumberFormat.getNumberInstance(VIETNAMESE).format(value) + "%")
                                        .orElse("Chưa có"))))
                        + report.recoveryPercent().map(value -> "<progress aria-label=\"Tỷ lệ thu hồi\" max=\"100\" value=\""
                                + value.max(BigDecimal.ZERO).min(BigDecimal.valueOf(100)).toPlainString() + "\"></progress>"
                                + (value.compareTo(BigDecimal.valueOf(100)) > 0 ? "<p>Đã thu vượt số phải thu của kỳ nhờ phần nộp trước.</p>" : ""))
                                .orElse("<p>Kỳ chưa phát hành hoặc chưa có khoản phải thu trong tháng.</p>")
                        + "<p>Tiền nộp trước chỉ tính vào dòng tiền khi nhận. Khi được áp dụng cho kỳ thu, số tiền này chỉ tính vào phần đã thu hồi của kỳ.</p>")
                + section("Chi tiết", table("Chi tiết thu chi tháng " + month, List.of("Nhóm", "Khoản mục", "Thu", "Chi", "Phải thu", "Đã thu", "Còn nợ"),
                        report.details().stream().map(row -> cells(row.group(), row.name(), money(row.received()),
                                money(row.spent()), money(row.due()), money(row.recovered()), money(row.outstanding()))).toList()));
    }

    private static String cashFlow(YearMonth month, MonthlyFinanceReport report) {
        record Item(String name, BigDecimal amount) {}
        var items = List.of(new Item("Tổng thu", report.cashReceived()), new Item("Chi phí", report.expenses()),
                new Item("Thu trừ chi", report.netCash()));
        // Keep one VND scale and a common zero even when refunds or spending make a total negative.
        var low = items.stream().map(Item::amount).reduce(BigDecimal.ZERO, BigDecimal::min);
        var high = items.stream().map(Item::amount).reduce(BigDecimal.ZERO, BigDecimal::max);
        String axis = low.toPlainString() + " 0 " + high.subtract(low).max(BigDecimal.ONE).toPlainString() + " 20";
        var rows = items.stream().map(item -> List.of(text(item.name()), text(money(item.amount())),
                "<svg aria-hidden=\"true\" width=\"100%\" height=\"20\" viewBox=\"" + axis + "\" preserveAspectRatio=\"none\">"
                        + "<title>" + text(item.name() + ": " + money(item.amount())) + "</title>"
                        + "<rect x=\"" + item.amount().min(BigDecimal.ZERO).toPlainString() + "\" y=\"4\" width=\""
                        + item.amount().abs().toPlainString() + "\" height=\"12\" fill=\"var(--bar)\"/>"
                        + "<line x1=\"0\" x2=\"0\" y2=\"20\" stroke=\"currentColor\" vector-effect=\"non-scaling-stroke\"/></svg>"))
                .toList();
        return "<p>Thu phí: " + money(report.cashReceived().subtract(report.contributions())) + " · Đóng góp: "
                + money(report.contributions()) + "</p>" + table("Dòng tiền tháng " + month,
                List.of("Khoản mục", "Số tiền", "So sánh thu chi (VND)"), rows);
    }

    private String statementPage(WebApp.View v) throws Exception {
        int year = v.get("year").isBlank() ? LocalDate.now(VIETNAM).getYear()
                : integer(v.get("year"), "Chọn năm sao kê hợp lệ.");
        var entries = collections.annualStatement(v.user(), year);
        switch (v.get("format")) {
            case "pdf" -> {
                if (entries.isEmpty()) throw new IllegalArgumentException("Năm đã chọn chưa có giao dịch phí.");
                var signer = AnnualReportSigner.configured();
                String filename = "sao-ke-phi-" + year;
                if (signer == null) {
                    v.download(filename + "-chua-ky.pdf", "application/pdf",
                            MonthlyReportExporter.unsignedResidentStatement(year, entries));
                } else {
                    v.download(filename + ".pdf", "application/pdf",
                            MonthlyReportExporter.signedResidentStatement(year, entries, signer));
                }
                return "";
            }
            case "" -> { }
            default -> throw new IllegalArgumentException("Định dạng sao kê không hợp lệ.");
        }
        BigDecimal total = entries.stream().map(AnnualFeeEntry::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return getForm("/statement", "Xem sao kê", input("year", "Năm sao kê", "number", year, true))
                + (entries.isEmpty() ? "" : "<p><a href=\"/statement?year=" + year + "&amp;format=pdf\">Tải sao kê PDF</a>"
                        + " · PDF ghi rõ nếu chưa được ký số.</p>")
                + section("Sao kê năm " + year, "<p>Tổng đã nộp sau hoàn tiền và hủy phiếu: <strong>" + money(total)
                        + "</strong></p>" + table("Sao kê phí năm " + year, List.of("Ngày", "Phiếu thu", "Căn hộ", "Khoản phí", "Kỳ thu", "Loại", "Số tiền"),
                        entries.stream().map(row -> cells(row.date(), "PT-" + row.receiptId(), row.apartmentCode(),
                                row.feeName(), row.period(), switch (row.kind()) {
                                    case RECEIPT -> "Thu phí";
                                    case REFUND -> "Hoàn tiền";
                                    case VOID -> "Hủy phiếu";
                                }, money(row.amount()))).toList()));
    }

    private String emergencies(WebApp.View v) throws Exception {
        boolean admin = v.user().role() == Role.ADMIN;
        String send = admin ? details("Gửi cảnh báo khẩn cấp", v.form("/notices/emergency", "Gửi đến tất cả cư dân đang hoạt động",
                area("message", "Nội dung cảnh báo trong ứng dụng (từ 1 đến 1.000 ký tự)", "", true))) : "";
        var alerts = notices.emergencies(v.user());
        if (!admin && alerts.isEmpty() && v.get("tab").isBlank()) return "";
        var pending = admin ? java.util.Set.<Long>of() : notices.pendingEmergencies(v.user()).stream()
                .map(alert -> alert.id()).collect(Collectors.toSet());
        var rows = alerts.stream().map(alert -> {
            var row = new ArrayList<>(cells(timestamp(alert.sentAt()), alert.sender()));
            row.add(lines(alert.message()));
            if (!admin) row.add(pending.contains(alert.id()) ? v.form("/notices/acknowledge", "Xác nhận đã đọc",
                    hidden("noticeId", alert.id())) : "Đã đọc");
            return List.copyOf(row);
        }).toList();
        return section("Cảnh báo khẩn cấp", send + table("Lịch sử cảnh báo khẩn cấp", admin
                ? List.of("Thời điểm", "Người gửi", "Nội dung") : List.of("Thời điểm", "Người gửi", "Nội dung", "Xác nhận"), rows));
    }

    private static String lines(String value) {
        return text(value.replace(" · ", ", ")).replace("\n", "<br>");
    }

    private static List<String> noticeCells(String body, Object... values) {
        var row = new ArrayList<>(cells(values));
        row.add(body == null || body.isBlank() ? "Không có nội dung" : details("Xem chi tiết", lines(body)));
        return List.copyOf(row);
    }

    private String noticePage(WebApp.View v) throws Exception {
        boolean resident = v.user().role() == Role.RESIDENT;
        String selected = v.get("tab");
        String tabs = "<nav class=\"tabs\" aria-label=\"Thông báo\">"
                + (resident ? tab("/notices", "Thông báo thu phí", selected.isEmpty() || selected.equals("history"))
                : tab("/notices", "Gửi thông báo", selected.isEmpty())
                + tab("/notices?tab=history", "Lịch sử gửi", selected.equals("history"))
                + tab("/notices?tab=email", "Lịch sử email", selected.equals("email"))
                + tab("/notices?tab=schedule", "Lịch nhắc nợ", selected.equals("schedule")))
                + (v.user().role() == Role.ACCOUNTANT ? "" : tab("/notices?tab=emergency", "Cảnh báo khẩn cấp", selected.equals("emergency")))
                + "</nav>";
        return tabs + switch (selected) {
            case "" -> resident ? emergencies(v) + noticeHistory(v) : section("Gửi thông báo", noticeForm(v));
            case "history" -> noticeHistory(v);
            case "email" -> emailHistory(v);
            case "schedule" -> scheduleForm(v);
            case "emergency" -> emergencies(v);
            default -> throw new IllegalArgumentException("Chọn mục thông báo hợp lệ.");
        };
    }

    private String noticeHistory(WebApp.View v) throws Exception {
        var history = notices.list(v.user());
        return section("Thông báo trong ứng dụng", "<p>" + history.size() + " thông báo · <a href=\"/notices?tab=history\">Làm mới</a></p>"
                + table("Thông báo trong ứng dụng", List.of("Căn hộ", "Kỳ thu", "Thông báo", "Số tiền lúc gửi",
                "Hạn nộp", "Thời điểm gửi", "Người gửi", "Nội dung"), history.stream().map(row -> noticeCells(row.body(), row.apartmentCode(), row.period(),
                row.kind() == Kind.PAYMENT_RECEIVED ? "Đã nhận tiền · PT-" + row.paymentId() : SEND_KINDS.get(row.kind()),
                money(row.amount()), row.kind() == Kind.PAYMENT_RECEIVED ? null : row.dueOn(), timestamp(row.sentAt()),
                row.sender() == null ? "Lịch nhắc tự động" : row.sender())).toList()));
    }

    private String scheduleForm(WebApp.View v) throws Exception {
        var schedule = notices.schedule(v.user());
        return section("Lịch nhắc nợ", "<p>Khi lưu và khi máy chủ đang chạy, hệ thống kiểm tra lịch nhắc nợ quá hạn. "
                + "Mỗi căn hộ nhận tối đa một lời nhắc trong ứng dụng mỗi ngày cho một kỳ.</p><p>Lần chạy gần nhất: "
                + text(schedule.lastRun() == null ? "Chưa chạy" : schedule.lastRun()) + "</p>"
                + v.form("/notices/schedule", "Lưu lịch nhắc", check("enabled", "Bật nhắc nợ trong ứng dụng", schedule.enabled())
                        + "<label>Số ngày giữa hai lần nhắc (từ 1 đến 30)<input name=\"days\" type=\"number\" min=\"1\" max=\"30\" value=\""
                        + schedule.intervalDays() + "\" required></label>"));
    }

    private String emailHistory(WebApp.View v) throws Exception {
        return section("Lịch sử email", "<p>Chế độ mô phỏng chỉ ghi lịch sử, không gửi email thật. <a href=\"/notices?tab=email\">Làm mới</a></p>"
                + table("Lịch sử email thông báo kỳ thu", List.of("Căn hộ", "Kỳ thu", "Email nhận", "Trạng thái", "Yêu cầu lúc", "Kết quả lúc", "Người yêu cầu", "Nội dung"),
                notices.emailHistory(v.user()).stream().map(row -> noticeCells(row.body(), row.apartmentCode(), row.period(), row.address(),
                        switch (row.status()) {
                            case QUEUED -> "Đang chờ gửi";
                            case SENDING -> "Đang gửi hoặc chưa rõ kết quả";
                            case ACCEPTED -> "Máy chủ thư đã nhận";
                            case FAILED -> "Gửi thất bại";
                            case UNKNOWN -> "Chưa rõ kết quả gửi";
                            case SIMULATED -> "Gửi giả lập · không gửi email thật";
                        }, timestamp(row.queuedAt()), timestamp(row.finishedAt()), row.sender())).toList()));
    }

    private String noticeForm(WebApp.View v) throws Exception {
        var periods = reports.periods(v.user());
        if (periods.isEmpty()) return "<p>Chưa có kỳ thu.</p>";
        Long selection = v.optionalId("period");
        long period = selection == null ? periods.getFirst().id() : selection;
        Kind kind = sendKind(v.get("kind"));
        String filters = getForm("/notices", "Xem người nhận",
                select("period", "Kỳ thu", period, optionMap(periods, BillingPeriod::id, BillingPeriod::label), true)
                        + select("kind", "Loại thông báo", kind, SEND_KINDS, true));
        var targets = notices.targets(v.user(), period, kind);
        if (targets.isEmpty()) return filters + "<p>Không có căn hộ phù hợp với kỳ thu và loại thông báo này.</p>";
        // Keep selections across browser pages when the form fits WebApp's 128-field limit.
        // Larger sets use server pages and the existing send-to-all action.
        int pageSize = targets.size() <= 120 ? 120 : PAGE_SIZE;
        int last = (targets.size() - 1) / pageSize + 1;
        int page = v.get("page").isBlank() ? 1 : Math.clamp(integer(v.get("page"), "Chọn số trang hợp lệ."), 1, last);
        int start = (page - 1) * pageSize;
        var rows = targets.subList(start, Math.min(start + pageSize, targets.size())).stream()
                .map(target -> List.of(text(target.apartmentCode()), text(target.householdName()),
                        text(money(target.amount())), check(recipientKey(target), "Gửi đến " + target.apartmentCode(), false)))
                .toList();
        String label = "Căn hộ nhận thông báo";
        var headers = List.of("Căn hộ", "Người liên hệ", "Số tiền", "Chọn người nhận");
        return filters + "<p>" + targets.size() + " căn hộ phù hợp với kỳ thu và loại thông báo.</p>"
                + (last == 1 ? "" : pager(v, "/notices", "page", page - 1, targets.size(), "period", "kind"))
                + v.form("/notices/send", "Gửi thông báo", hidden("period", period) + hidden("kind", kind)
                + check("all", "Gửi đến tất cả căn hộ phù hợp (mọi trang)", false)
                + (last == 1 ? table(label, headers, rows) : fixedTable(label, headers, rows))
                + (kind == Kind.FEE_NOTICE ? check("email", "Mô phỏng gửi kèm email (không gửi thật)", false) : ""));
    }

    private void sendNotice(WebApp.View v) throws Exception {
        long period = v.id("period");
        Kind kind = sendKind(v.get("kind"));
        boolean all = v.checked("all");
        var recipients = notices.targets(v.user(), period, kind).stream()
                .filter(target -> all || v.checked(recipientKey(target)))
                .map(Target::apartmentId).collect(Collectors.toSet());
        if (recipients.isEmpty()) throw new IllegalArgumentException("Hãy chọn ít nhất một căn hộ hoặc chọn gửi đến tất cả.");
        if (v.checked("email")) {
            if (kind != Kind.FEE_NOTICE) throw new IllegalArgumentException("Chỉ mô phỏng email cho thông báo kỳ thu.");
            var result = notices.simulateFeeEmails(v.user(), period, recipients);
            v.message("Thông báo mới: " + result.inApp() + ". Email mô phỏng: " + result.queued()
                    + ". Căn hộ thiếu địa chỉ email: " + result.missingContact() + ". Không gửi email thật.");
        } else {
            int sent = notices.send(v.user(), period, recipients, kind);
            v.message("Đã gửi " + sent + " thông báo mới trong ứng dụng.");
        }
        v.go("/notices?period=" + period + "&kind=" + kind);
    }

    private static Kind sendKind(String value) {
        return switch (value) {
            case "", "FEE_NOTICE" -> Kind.FEE_NOTICE;
            case "DEBT_REMINDER" -> Kind.DEBT_REMINDER;
            default -> throw new IllegalArgumentException("Chọn loại thông báo có thể gửi.");
        };
    }

    private static String recipientKey(Target target) {
        return "apartment_" + target.apartmentId();
    }

    private static YearMonth month(String value, YearMonth fallback) {
        if (value.isBlank()) return fallback;
        try {
            var month = YearMonth.parse(value);
            if (month.getYear() >= 1000 && month.getYear() <= 2200) return month;
        } catch (DateTimeException ignored) {
            // Report the same validation message for bad syntax and out-of-range months.
        }
        throw new IllegalArgumentException("Chọn tháng hợp lệ (YYYY-MM).");
    }

    private static LocalDate date(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException("Nhập ngày hợp lệ (YYYY-MM-DD).", exception);
        }
    }

    private static int integer(String value, String message) {
        try {
            return Integer.parseInt(value.strip());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(message, exception);
        }
    }

    private static BigDecimal vnd(String value) {
        String amount = value.strip();
        if (!amount.matches("[0-9]{1,15}(\\.0{1,2})?")) {
            throw new IllegalArgumentException("Nhập số tiền nguyên VND, tối đa 15 chữ số.");
        }
        return new BigDecimal(amount);
    }

    private static String money(BigDecimal amount) {
        return amount == null ? "Không có" : NumberFormat.getNumberInstance(VIETNAMESE).format(amount) + " ₫";
    }

    private static String timestamp(Instant value) {
        return value == null ? "Chưa có" : TIMESTAMP.format(value);
    }

    private static String getForm(String action, String button, String fields) {
        return "<form method=\"get\" action=\"" + text(action) + "\">" + fields
                + "<button type=\"submit\">" + text(button) + "</button></form>";
    }

    private static List<String> cells(Object... data) {
        return Arrays.stream(data).map(value -> text(value == null ? "Không có" : value)).toList();
    }
}
