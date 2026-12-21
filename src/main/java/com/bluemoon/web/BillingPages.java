package com.bluemoon.web;

import com.bluemoon.config.Database;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.TransferRepository;
import com.bluemoon.model.AnnualFeeEntry;
import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.Contribution;
import com.bluemoon.model.Domain.ContributionFund;
import com.bluemoon.model.Domain.FeeType;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.UtilityBill;
import com.bluemoon.model.Domain.UtilityBillInput;
import com.bluemoon.model.Domain.UtilityType;
import com.bluemoon.model.PaymentCorrection;
import com.bluemoon.model.ResidentNotice;
import com.bluemoon.model.TransferSubmission;
import com.bluemoon.service.ApartmentService;
import com.bluemoon.service.BillingService;
import com.bluemoon.service.CollectionService;
import com.bluemoon.service.ContributionService;
import com.bluemoon.service.FeeService;
import com.bluemoon.service.TransferService;
import com.bluemoon.service.UtilityService;
import com.bluemoon.ui.CsvExporter;
import com.bluemoon.ui.PaymentQr;
import com.bluemoon.ui.ReceiptExporter;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.bluemoon.model.Domain.Role.ACCOUNTANT;
import static com.bluemoon.model.Domain.VIETNAM;
import static com.bluemoon.model.Domain.Role.ADMIN;
import static com.bluemoon.model.Domain.Role.RESIDENT;
import static com.bluemoon.web.WebHtml.area;
import static com.bluemoon.web.WebHtml.details;
import static com.bluemoon.web.WebHtml.enums;
import static com.bluemoon.web.WebHtml.hidden;
import static com.bluemoon.web.WebHtml.input;
import static com.bluemoon.web.WebHtml.optionMap;
import static com.bluemoon.web.WebHtml.section;
import static com.bluemoon.web.WebHtml.select;
import static com.bluemoon.web.WebHtml.table;
import static com.bluemoon.web.WebHtml.text;

public final class BillingPages {
    static final int PAGE_SIZE = 25;
    private static final int CHARGE_PAGE_SIZE = 6;
    private static final Map<CalculationBasis, String> BASES = enums(CalculationBasis.class);
    private static final Map<ChargeStatus, String> CHARGE_STATUSES = enums(ChargeStatus.class);
    private static final Map<UtilityType, String> UTILITY_TYPES = enums(UtilityType.class);
    private static final Map<PaymentMethod, String> METHODS = enums(PaymentMethod.class);
    private static final Map<PaymentCorrection.Kind, String> CORRECTIONS = enums(PaymentCorrection.Kind.class);

    private final ApartmentService apartments;
    private final FeeService fees;
    private final BillingService billing;
    private final UtilityService utilities;
    private final CollectionService collection;
    private final ContributionService contributions;
    private final TransferService transfers;

    public BillingPages(Database database, AppRepository repository) {
        apartments = new ApartmentService(repository);
        fees = new FeeService(repository);
        billing = new BillingService(repository);
        utilities = new UtilityService(repository);
        collection = new CollectionService(repository);
        contributions = new ContributionService(repository);
        transfers = new TransferService(new TransferRepository(database));
    }

    public void register(WebApp app) {
        app.page("/fees", "Danh mục khoản thu", this::fees, ADMIN, ACCOUNTANT);
        app.action("/fees/create", "/fees", this::createFee, ADMIN, ACCOUNTANT);
        app.action("/fees/rate", "/fees", v -> fees.addRate(v.user(), v.id("feeId"),
                FeeService.parseRate(v.get("price")), date(v, "effectiveFrom", "ngày hiệu lực", true)), ADMIN, ACCOUNTANT);
        app.action("/fees/active", "/fees", v -> fees.setActive(v.user(), v.id("feeId"),
                v.checked("active")), ADMIN, ACCOUNTANT);

        app.page("/billing", "Kỳ thu", this::billing, ADMIN, ACCOUNTANT, RESIDENT);
        app.page("/charges", "Bảng kê phải thu", v -> chargeList(v, "/charges", billing.list(v.user())), ADMIN, ACCOUNTANT);
        app.page("/collection", "Thu nợ", v -> chargeList(v, "/collection", billing.list(v.user())), ACCOUNTANT, RESIDENT);
        app.page("/billing/invoice", "Bảng kê căn hộ", this::invoice, ADMIN, ACCOUNTANT, RESIDENT);
        app.page("/billing/print", "In thông báo cả kỳ", this::printPeriod, ADMIN, ACCOUNTANT);
        app.page("/billing/preview", "Xem trước kỳ thu", this::previewPeriod, ACCOUNTANT);
        app.action("/billing/issue", "/billing", this::issuePeriod, ACCOUNTANT);
        app.action("/billing/supplement", "/billing", v -> {
            long id = v.id("periodId");
            v.go("/billing?periodId=" + id);
            var added = billing.supplement(v.user(), id, v.get("preview"));
            v.message("Đã bổ sung " + added.chargeCount() + " khoản cho " + added.apartments().size() + " căn hộ.");
        }, ACCOUNTANT);
        app.action("/billing/delete", "/billing", v -> {
            if (!v.checked("confirm")) throw new IllegalArgumentException("Hãy xác nhận xóa kỳ thu.");
            billing.deleteUnpaid(v.user(), v.id("periodId"), v.id("chargeCount"));
            v.message("Đã xóa kỳ thu và các khoản phải thu của kỳ.");
        }, ACCOUNTANT);
        app.action("/billing/close", "/billing", v -> changeLock(v, true), ACCOUNTANT);
        app.action("/billing/reopen", "/billing", v -> changeLock(v, false), ADMIN);
        app.page("/utilities", "Hóa đơn tiện ích", this::utilities, ACCOUNTANT);
        app.action("/utilities/save", "/utilities", this::saveUtility, ACCOUNTANT);
        app.action("/utilities/delete", "/utilities", v -> utilities.delete(v.user(), v.id("billId")), ACCOUNTANT);

        app.page("/debts", "Công nợ theo hộ", this::debts, ADMIN, ACCOUNTANT, RESIDENT);
        app.page("/payments", "Lịch sử thu", this::payments, ADMIN, ACCOUNTANT, RESIDENT);
        app.page("/payments/receipt", "Chi tiết phiếu thu", this::receipt, ADMIN, ACCOUNTANT, RESIDENT);
        app.page("/payments/receipts", "Tải biên lai", this::receipts, ADMIN, ACCOUNTANT, RESIDENT);
        app.action("/payments/record", "/payments", this::recordPayment, ACCOUNTANT);
        app.action("/payments/correct", "/payments", this::correctPayment, ACCOUNTANT);

        app.page("/contributions", "Đóng góp tự nguyện", this::contributions, ADMIN, ACCOUNTANT, RESIDENT);
        app.action("/contributions/campaign", "/contributions", v -> fees.createContributionCampaign(v.user(),
                v.get("code"), v.get("name"), date(v, "startDate", "ngày bắt đầu", true),
                date(v, "endDate", "ngày kết thúc", true)), ACCOUNTANT);
        app.action("/contributions/active", "/contributions", v -> {
            long id = v.id("fundId");
            boolean active = switch (v.get("active")) {
                case "true" -> true;
                case "false" -> false;
                default -> throw new IllegalArgumentException("Chọn trạng thái đợt đóng góp.");
            };
            fees.setCampaignActive(v.user(), id, active);
            v.go("/contributions?fundId=" + id);
        }, ACCOUNTANT);
        app.action("/contributions/record", "/contributions", this::recordContribution, ACCOUNTANT);

        app.page("/transfers", "Xác nhận chuyển khoản", this::transfers, ACCOUNTANT, RESIDENT);
        app.action("/transfers/submit", "/transfers", this::submitTransfer, RESIDENT);
        app.action("/transfers/confirm", "/transfers", v -> {
            if ("bank".equals(v.get("from"))) v.go("/bank");
            long receipt = transfers.confirm(v.user(), v.id("submissionId"), v.optionalId("transaction"));
            v.message("Đã đối chiếu với phiếu #" + receipt + ".");
        }, ACCOUNTANT);
        app.action("/transfers/reject", "/transfers", v -> transfers.reject(v.user(), v.id("submissionId"),
                v.get("reason")), ACCOUNTANT);
    }

    private String fees(WebApp.View v) throws SQLException {
        List<FeeType> types = fees.list(v.user());
        Map<CalculationBasis, String> newBases = new EnumMap<>(BASES);
        newBases.remove(CalculationBasis.EXTERNAL_BILL);
        String create = v.form("/fees/create", "Thêm khoản thu",
                input("code", "Mã khoản thu", "text", "", true)
                + input("name", "Tên khoản thu", "text", "", true)
                + select("basis", "Cách tính", CalculationBasis.FIXED, newBases, true)
                + input("price", "Đơn giá (đồng)", "text", "", false)
                + input("effectiveFrom", "Hiệu lực từ", "date", "", false)
                + "<p>Với phí xe, nhập đơn giá tháng cho một xe. Hệ thống tự chia theo số ngày đăng ký trong tháng.</p>"
                + "<p>Khoản thu bắt buộc cần đơn giá và ngày hiệu lực. Để trống hai ô này khi chọn đóng góp tự nguyện.</p>");
        List<List<String>> rows = new ArrayList<>();
        for (FeeType fee : types) {
            String actions = v.form("/fees/active", fee.active() ? "Ngừng áp dụng" : "Áp dụng lại",
                    hidden("feeId", fee.id()) + (fee.active() ? "" : hidden("active", "true")));
            if (fee.active() && fee.required() && fee.basis() != CalculationBasis.EXTERNAL_BILL
                    && fee.basis() != CalculationBasis.VOLUNTARY) {
                actions += details("Thêm đơn giá", v.form("/fees/rate", "Lưu đơn giá",
                        hidden("feeId", fee.id()) + input("price", fee.basis().isParking()
                                ? "Đơn giá tháng cho một xe (đồng)" : "Đơn giá (đồng)", "text", "", true)
                                + input("effectiveFrom", "Hiệu lực từ", "date", LocalDate.now(VIETNAM), true)));
            }
            rows.add(List.of(text(fee.code()), text(fee.name()), text(BASES.get(fee.basis())),
                    money(fee.unitPrice()), text(fee.effectiveFrom()), text(fee.active() ? "Đang áp dụng" : "Ngừng áp dụng"), actions));
        }
        return section("Khoản thu", table("Danh mục khoản thu", List.of("Mã", "Tên", "Cách tính", "Đơn giá", "Hiệu lực từ", "Trạng thái", "Thao tác"), rows))
                + details("Thêm khoản thu", create);
    }

    private void createFee(WebApp.View v) throws SQLException {
        CalculationBasis basis = choice(v, "basis", CalculationBasis.class, "cách tính", true);
        boolean required = basis != CalculationBasis.VOLUNTARY;
        fees.create(v.user(), v.get("code"), v.get("name"), required, basis,
                required ? FeeService.parseRate(v.get("price")) : null,
                required ? date(v, "effectiveFrom", "ngày hiệu lực", true) : null);
    }

    private String billing(WebApp.View v) throws SQLException, IOException {
        List<BillingPeriod> periods = billing.list(v.user());
        if (v.user().role() == RESIDENT) {
            v.title("Bảng kê phải thu");
            return chargeList(v, "/billing", periods);
        }
        Long periodId = v.optionalId("periodId");
        StringBuilder html = new StringBuilder();
        if (v.user().role() == ACCOUNTANT) {
            LocalDate today = LocalDate.now(VIETNAM);
            html.append(details("Phát hành kỳ thu", "<form method=\"get\" action=\"/billing/preview\">"
                    + input("period", "Tháng thu", "month", YearMonth.from(today), true)
                    + input("issueDate", "Ngày phát hành", "date", today, true)
                    + input("dueDate", "Hạn nộp", "date", today.plusMonths(1).withDayOfMonth(15), true)
                    + "<button type=\"submit\">Xem trước</button></form>"));
        }
        String issued = table("Các kỳ đã phát hành",
                List.of("Kỳ thu", "Ngày phát hành", "Hạn nộp", "Số khoản", "Tổng phải thu", "Sổ", "Thao tác"),
                periods.stream().map(p -> List.of(text(p.label()), WebHtml.DAY.format(p.issueDate()), WebHtml.DAY.format(p.dueDate()),
                        text(p.chargeCount()), money(p.totalAmount()), p.closed() ? "Đã chốt" : "Đang mở",
                        link("/charges?periodId=" + p.id(), "Bảng kê " + p.label()) + " · "
                                + link("/billing?periodId=" + p.id(), "Xem sổ " + p.label()))).toList());
        if (v.fieldNames().isEmpty()) {
            return html.append(section("Các kỳ đã phát hành", link("/charges", "Bảng kê tất cả các kỳ") + issued)).toString();
        }
        html.append(details("Các kỳ đã phát hành và lịch sử chốt sổ", issued));
        if (periodId != null) html.append(ledger(v, period(periods, periodId)));
        return html.append(chargeList(v, "/billing", periods)).toString();
    }

    private String chargeList(WebApp.View v, String path, List<BillingPeriod> periods) throws SQLException, IOException {
        boolean collecting = path.equals("/collection");
        boolean resident = v.user().role() == RESIDENT;
        Long periodId = v.optionalId("periodId");
        if (periodId != null && !path.equals("/billing")) period(periods, periodId);
        var order = new AppRepository.ChargeOrder(v.get("sort"), v.checked("desc"));
        if (!collecting && "csv".equals(v.get("format"))) {
            return exportCharges(v, collection.charges(v.user(), periodId, v.get("q"), null, false, order).rows());
        }
        String filters = "<form method=\"get\" class=\"charge-filter\" action=\"" + path + "\">"
                + select("periodId", "Kỳ thu", periodId, optionMap(periods, BillingPeriod::id, BillingPeriod::label), false, "Tất cả các kỳ")
                + "<input type=\"search\" name=\"q\" aria-label=\"Căn hộ, chủ hộ, khoản thu hoặc mã BM\" placeholder=\"Tìm khoản thu\" value=\"" + text(v.get("q")) + "\">"
                + (order.field().isEmpty() ? "" : hidden("sort", order.field()) + hidden("desc", order.descending() ? "on" : "off"))
                + "<button type=\"submit\" class=\"primary\">Tìm kiếm</button>"
                + (collecting ? "" : "<button type=\"submit\" name=\"format\" value=\"csv\">Xuất CSV</button>") + "</form>";
        int page = pageIndex(v, "page");
        var charges = collection.charges(v.user(), periodId, v.get("q"), new AppRepository.PageRequest(page, CHARGE_PAGE_SIZE), collecting, order);
        String intro = "";
        if (collecting) {
            intro = resident ? "<p>Chọn khoản còn nợ để xem mã QR hoặc báo chuyển khoản.</p>"
                    : "<p>Tìm các khoản còn nợ và ghi nhận phiếu thu.</p>";
        } else if (path.equals("/charges") && periodId != null) {
            filters += link("/billing/print?periodId=" + periodId, "In thông báo cả kỳ", "nowrap");
        }
        var rows = charges.rows();
        String totals = "";
        if (!rows.isEmpty()) {
            BigDecimal balance = rows.stream().map(ChargeSummary::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal paid = rows.stream().map(ChargeSummary::paid).reduce(BigDecimal.ZERO, BigDecimal::add);
            totals = collecting ? "<p>Tổng còn nợ trên trang " + money(balance) + "</p>"
                    : "<p>Tổng trên trang · Phải thu " + money(balance.add(paid)) + " · Đã thu " + money(paid)
                            + " · Còn nợ " + money(balance) + "</p>";
        }
        String base = path + "?periodId=" + (periodId == null ? "" : periodId)
                + "&q=" + java.net.URLEncoder.encode(v.get("q"), java.nio.charset.StandardCharsets.UTF_8);
        return intro + "<section class=\"panel charges\">" + filters
                + chargeTable(v.user(), rows, collecting ? ChargeTable.COLLECTION : ChargeTable.STATEMENT, base, order)
                + totals + chargePager(v, path, page, charges.total()) + "</section>";
    }

    private static String chargePager(WebApp.View v, String path, int index, long total) {
        if (total == 0 && index == 0) return "";
        long offset = (long) index * CHARGE_PAGE_SIZE;
        long last = Math.max(1, (total + CHARGE_PAGE_SIZE - 1) / CHARGE_PAGE_SIZE);
        String range = offset >= total ? "Trang này đã trống" : "Hiển thị " + (offset + 1) + "–" + Math.min(total, offset + CHARGE_PAGE_SIZE);
        return "<form class=\"charge-pager\" method=\"get\" action=\"" + text(path) + "\">"
                + hidden("periodId", v.get("periodId")) + hidden("q", v.get("q"))
                + hidden("sort", v.get("sort")) + hidden("desc", v.get("desc"))
                + "<span>" + range + " · " + total + " kết quả</span>"
                + (index > 0 ? "<button name=\"page\" value=\"" + Math.min(index, last) + "\">Trang trước</button>" : "")
                + (offset < total ? (index + 1L) + " / " + last : "")
                + (index + 1L < last ? "<button name=\"page\" value=\"" + (index + 2L) + "\">Trang sau</button>" : "") + "</form>";
    }

    private static BillingPeriod period(List<BillingPeriod> periods, long id) {
        return periods.stream().filter(p -> p.id() == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kỳ thu."));
    }

    private String ledger(WebApp.View v, BillingPeriod period) throws SQLException {
        String fields = hidden("periodId", period.id()) + area("reason", "Lý do ghi vào nhật ký (từ 1 đến 255 ký tự)", "", true);
        String actions = "";
        if (v.user().role() == ACCOUNTANT && !period.closed()) {
            actions = " · " + link("/billing/preview?periodId=" + period.id(), "Phát hành bổ sung", "nowrap")
                    + details("Xóa kỳ thu", v.form("/billing/delete", "Xóa kỳ " + period.label(),
                    hidden("periodId", period.id()) + hidden("chargeCount", period.chargeCount())
                    + WebHtml.check("confirm", "Xác nhận xóa " + period.chargeCount()
                    + " khoản của kỳ " + period.label() + ". Chỉ xóa kỳ chưa có thanh toán, bù trừ hoặc chứng từ liên quan.", false)))
                    + details("Chốt sổ", v.form("/billing/close", "Xác nhận chốt sổ",
                    "<p>Khóa thu, chi và điều chỉnh trong thời gian đã chọn. Chỉ Ban quản trị có thể mở lại từng kỳ.</p>"
                    + select("scope", "Thời gian khóa", "month", Map.of("month", "Kỳ " + period.label(),
                            "year", "Cả năm " + period.year() + " (cần đủ 12 kỳ)"), true) + fields));
        } else if (v.user().role() == ADMIN && period.closed()) {
            actions = details("Mở lại kỳ", v.form("/billing/reopen", "Xác nhận mở lại kỳ " + period.label(),
                    "<p>Cho phép ghi nhận và điều chỉnh giao dịch trong kỳ này.</p>" + fields));
        }
        var events = billing.history(v.user(), period.id());
        return section("Sổ kỳ " + period.label() + (period.closed() ? " · Đã chốt" : " · Đang mở"),
                link("/billing/print?periodId=" + period.id(), "In thông báo cả kỳ", "nowrap") + actions
                + details("Lịch sử chốt sổ (" + events.size() + ")", table("Nhật ký sổ kỳ " + period.label(),
                        List.of("Thời điểm, tài khoản, thao tác và lý do"), events.stream()
                                .map(event -> List.of(text(event).replace("\n", "<br>"))).toList())));
    }

    private void changeLock(WebApp.View v, boolean close) throws SQLException {
        BillingPeriod period = period(billing.list(v.user()), v.id("periodId"));
        v.go("/billing?periodId=" + period.id());
        if (close == period.closed()) throw new IllegalStateException("Trạng thái kỳ thu đã thay đổi. Hãy kiểm tra lại.");
        if (close && !List.of("month", "year").contains(v.get("scope"))) throw new IllegalArgumentException("Chọn thời gian khóa.");
        billing.changeLock(v.user(), period, close, close && "year".equals(v.get("scope")), v.get("reason"));
    }

    private static String calculation(ChargeSummary c) {
        return ResidentNotice.feeLine(c.feeName(), c.basis(), c.quantity(), c.unitPrice(), c.prorationDate(),
                c.amount(), BigDecimal.ZERO, c.vehicleDays());
    }

    static String formula(ChargeSummary c) {
        var number = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        if (c.vehicleDays() != null) return c.vehicleDays().formula(c.basis(), number.format(c.unitPrice()));
        String count = number.format(c.quantity());
        String unit = switch (c.basis()) {
            case PER_M2 -> count + " m² × ";
            case PER_RESIDENT -> count + " người × ";
            case PER_MOTORCYCLE -> count + " xe máy × ";
            case PER_CAR -> count + " ô tô × ";
            case FIXED -> "Mức cố định ";
            case EXTERNAL_BILL -> "Theo hóa đơn nhà cung cấp ";
            case VOLUNTARY -> "Đóng góp tự nguyện ";
        };
        String days = c.basis() == CalculationBasis.PER_M2 && c.prorationDate() != null
                ? " × " + (c.prorationDate().lengthOfMonth() - c.prorationDate().getDayOfMonth() + 1)
                        + "/" + c.prorationDate().lengthOfMonth() + " ngày" : "";
        return unit + number.format(c.unitPrice()) + days;
    }

    private static String calculationDetail(ChargeSummary c) {
        var number = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        String calc = formula(c) + " = " + number.format(c.amount()) + " VND";
        if (c.paid().signum() == 0) return "<p>" + text(calc) + "</p>";
        return "<p>" + text(calc) + "</p><p>Đã thanh toán " + number.format(c.paid()) + " VND, còn "
                + number.format(c.balance()) + " VND</p>";
    }

    private static String exportCharges(WebApp.View v, List<ChargeSummary> charges) throws IOException {
        v.download("bang-ke-phai-thu.csv", "text/csv; charset=utf-8", CsvExporter.bytes(
                List.of("Mã", "Kỳ", "Căn hộ", "Chủ hộ", "Khoản thu", "Cách tính", "Số lượng", "Đơn giá", "Hạn nộp",
                        "Phải thu", "Đã thu", "Còn nợ", "Trạng thái"),
                charges.stream().map(c -> csvRow(PaymentQr.reference(c.id()), c.period(), c.apartmentCode(), c.householdName(),
                        c.feeName(), calculation(c), c.quantity(), c.unitPrice(), c.dueDate(), c.amount(), c.paid(),
                        c.balance(), CHARGE_STATUSES.get(c.status()))).toList()));
        return "";
    }

    private String previewPeriod(WebApp.View v) throws SQLException {
        Long id = v.optionalId("periodId");
        String back = link(id == null ? "/billing" : "/billing?periodId=" + id, "Quay lại kỳ thu");
        try {
            com.bluemoon.model.Domain.BillingPreview preview;
            String fields, title;
            LocalDate due;
            if (id == null) {
                var month = month(v);
                var issue = date(v, "issueDate", "ngày phát hành", true);
                due = date(v, "dueDate", "hạn nộp", true);
                preview = billing.preview(v.user(), month.getYear(), month.getMonthValue(), issue, due);
                fields = hidden("period", month) + hidden("issueDate", issue) + hidden("dueDate", due);
                title = "Phát hành kỳ %02d/%d".formatted(month.getMonthValue(), month.getYear());
            } else {
                var period = period(billing.list(v.user()), id);
                preview = billing.previewSupplement(v.user(), id);
                due = period.dueDate();
                fields = hidden("periodId", id);
                title = "Phát hành bổ sung kỳ " + period.label();
            }
            return section(title, "<p>Sẽ tạo " + preview.chargeCount() + " khoản cho " + preview.apartments().size()
                    + " căn hộ. Hạn nộp %1$td/%1$tm/%1$tY.</p>".formatted(due)
                    + "<p><strong>Tổng phải thu trước bù trừ " + money(preview.totalAmount()) + "</strong></p>"
                    + (id == null ? "" : "<p>Căn hộ bổ sung gồm " + text(String.join(", ", preview.apartments())) + ".</p>")
                    + v.form(id == null ? "/billing/issue" : "/billing/supplement", title,
                            fields + hidden("preview", preview.token())) + back);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return section("Xem trước kỳ thu", "<p>" + text(e.getMessage()) + "</p>" + back);
        }
    }

    private void issuePeriod(WebApp.View v) throws SQLException {
        YearMonth month = month(v);
        if (v.get("preview").isBlank()) throw new IllegalArgumentException("Hãy xem trước kỳ thu trước khi phát hành.");
        var period = billing.issue(v.user(), month.getYear(), month.getMonthValue(), date(v, "issueDate", "ngày phát hành", true),
                date(v, "dueDate", "hạn nộp", true), v.get("preview"));
        v.go("/billing?periodId=" + period.id());
    }

    private String invoice(WebApp.View v) throws SQLException, IOException {
        List<ChargeSummary> charges = collection.chargesForApartment(v.user(), v.id("periodId"), v.id("apartmentId"));
        if ("csv".equals(v.get("format"))) return exportCharges(v, charges);
        if (charges.isEmpty()) return section("Bảng kê căn hộ", "<p>Không tìm thấy bảng kê.</p>");
        ChargeSummary first = charges.getFirst();
        return invoiceNotice(v.user(), charges) + "<p class=\"screen-only\">"
                + link("/billing/invoice?periodId=" + first.periodId() + "&apartmentId=" + first.apartmentId()
                        + "&format=csv", "Tải CSV") + " · Dùng lệnh In của trình duyệt để in bảng kê.</p>";
    }

    private String printPeriod(WebApp.View v) throws SQLException {
        var period = period(billing.list(v.user()), v.id("periodId"));
        var households = collection.charges(v.user(), period.id(), "").stream()
                .collect(Collectors.groupingBy(ChargeSummary::apartmentId, LinkedHashMap::new, Collectors.toList()));
        if (households.isEmpty()) return "<p>Kỳ thu này chưa có bảng kê để in.</p>";
        var html = new StringBuilder("<p class=\"screen-only\">Dùng lệnh In của trình duyệt để in từng căn hộ trên trang riêng.</p>");
        for (var charges : households.values()) html.append(invoiceNotice(v.user(), charges));
        return html.toString();
    }

    private static String invoiceNotice(AppUser user, List<ChargeSummary> charges) {
        ChargeSummary first = charges.getFirst();
        BigDecimal due = charges.stream().map(ChargeSummary::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = charges.stream().map(ChargeSummary::paid).reduce(BigDecimal.ZERO, BigDecimal::add);
        String instructions = due.compareTo(paid) > 0 ? "<p>" + text(PaymentQr.bankInformation()) + "<br>"
                + text(ResidentNotice.TRANSFER_GUIDANCE) + "</p>" : "";
        return "<div class=\"invoice\">" + section("Thông báo thu phí BlueMoon", "<p>Căn hộ "
                + text(first.apartmentCode()) + " · " + text(first.householdName()) + "</p>"
                + "<p>Kỳ " + text(first.period()) + " · Hạn nộp " + text(first.dueDate()) + "</p>"
                + "<p>Phải thu " + money(due) + ", đã thu " + money(paid) + ", còn nợ " + money(due.subtract(paid)) + "</p>"
                + chargeTable(user, charges, ChargeTable.INVOICE, "", AppRepository.ChargeOrder.DEFAULT) + instructions) + "</div>";
    }

    private enum ChargeTable { STATEMENT, COLLECTION, INVOICE }

    private static final Map<String, String> CHARGE_COLUMNS = Map.of("Kỳ", "period", "Căn hộ", "apartment",
            "Khoản thu và cách tính", "fee", "Hạn nộp", "due", "Còn nợ", "balance", "Phải thu", "amount",
            "Đã thu", "paid", "Trạng thái", "status");

    private static String chargeTable(AppUser user, List<ChargeSummary> charges, ChargeTable view,
                                      String base, AppRepository.ChargeOrder order) {
        boolean collecting = view == ChargeTable.COLLECTION;
        boolean invoice = view == ChargeTable.INVOICE;
        String label = collecting ? "Khoản còn nợ" : invoice ? "Các khoản thu của căn hộ" : "Bảng kê phải thu";
        var headers = collecting ? List.of("Căn hộ", "Khoản thu và cách tính", "Kỳ", "Còn nợ", "Hạn nộp", "Thao tác")
                : invoice ? List.of("Kỳ", "Căn hộ", "Khoản thu và cách tính", "Hạn nộp", "Phải thu", "Đã thu", "Còn nợ", "Trạng thái", "Thao tác")
                : List.of("Căn hộ", "Thao tác", "Khoản thu và cách tính", "Kỳ", "Phải thu", "Đã thu", "Còn nợ", "Trạng thái", "Hạn nộp");
        return table(label, headers, charges.stream().map(c -> {
            String apartment = text(c.apartmentCode());
            var actions = new ArrayList<String>();
            if (!invoice) {
                apartment = "<strong>" + apartment + "</strong><br>" + text(c.householdName());
                String statement = "/billing/invoice?periodId=" + c.periodId() + "&apartmentId=" + c.apartmentId();
                actions.add(link(statement, "Xem bảng kê"));
                if (!collecting) actions.add(link(statement + "#print", "In thông báo"));
            }
            if (user.role() == RESIDENT && !collecting) {
                actions.add(link("/payments?chargeId=" + c.id(), "Xem giao dịch"));
            }
            if (c.balance().signum() > 0) {
                if (user.role() == ACCOUNTANT) actions.add(link("/payments?chargeId=" + c.id(), "Ghi nhận thanh toán"));
                if (user.role() == RESIDENT) actions.add(link("/transfers?chargeId=" + c.id(), "Chuyển khoản"));
            }
            String name = PaymentQr.reference(c.id()) + " · " + c.feeName();
            String item = invoice ? "<div>" + text(name) + "</div>" + calculationDetail(c)
                    : details(name, calculationDetail(c)) + "<small>" + text(formula(c)) + "</small>";
            String action = invoice ? String.join(" · ", actions)
                    : "<button type=\"button\" popovertarget=\"actions-" + c.id() + "\" aria-label=\"Thao tác cho căn "
                    + text(c.apartmentCode()) + ", " + text(name) + "\">•••</button>"
                    + "<div class=\"row-actions\" popover id=\"actions-" + c.id() + "\">" + String.join("", actions) + "</div>";
            if (collecting) return List.of(apartment, item, text(c.period()), money(c.balance()), WebHtml.DAY.format(c.dueDate()), action);
            if (invoice) return List.of(text(c.period()), apartment, item, WebHtml.DAY.format(c.dueDate()), money(c.amount()),
                    money(c.paid()), money(c.balance()), text(CHARGE_STATUSES.get(c.status())), action);
            return List.of(apartment, action, item, text(c.period()), money(c.amount()), money(c.paid()),
                    money(c.balance()), text(CHARGE_STATUSES.get(c.status())), WebHtml.DAY.format(c.dueDate()));
        }).toList(), header -> {
            String field = CHARGE_COLUMNS.get(header);
            if (invoice || field == null) return WebHtml.column(header);
            boolean active = field.equals(order.field());
            String sort = active ? " aria-sort=\"" + (order.descending() ? "descending" : "ascending") + "\"" : "";
            String url = base + "&sort=" + field + (active && !order.descending() ? "&desc=on" : "");
            return "<th scope=\"col\"" + sort + ">" + link(url, header, "sort") + "</th>";
        });
    }

    private String utilities(WebApp.View v) throws SQLException, IOException {
        List<UtilityBill> bills = utilities.list(v.user());
        if ("csv".equals(v.get("format"))) {
            v.download("hoa-don-tien-ich.csv", "text/csv; charset=utf-8", CsvExporter.bytes(
                    List.of("Kỳ", "Căn hộ", "Dịch vụ", "Nhà cung cấp", "Số tiền", "Mã đối chiếu", "Trạng thái"),
                    bills.stream().map(b -> csvRow(YearMonth.of(b.year(), b.month()), b.apartmentCode(),
                            UTILITY_TYPES.get(b.type()), b.provider(), b.amount(), b.reference(),
                            b.issued() ? "Đã phát hành" : "Chưa phát hành")).toList()));
            return "";
        }
        Long billId = v.optionalId("billId");
        UtilityBill current = billId == null ? null : bills.stream().filter(b -> b.id() == billId && !b.issued())
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Không tìm thấy hóa đơn chưa phát hành."));
        String identity = current == null
                ? input("period", "Tháng hóa đơn", "month", YearMonth.now(VIETNAM), true)
                    + select("apartmentId", "Căn hộ", null, apartmentOptions(v.user()), true)
                    + select("type", "Loại dịch vụ", null, UTILITY_TYPES, true)
                : hidden("billId", current.id())
                    + hidden("period", YearMonth.of(current.year(), current.month()))
                    + hidden("apartmentId", current.apartmentId()) + hidden("type", current.type().name())
                    + "<p>Tháng " + text("%02d/%d".formatted(current.month(), current.year())) + ", căn hộ "
                    + text(current.apartmentCode()) + ", " + text(UTILITY_TYPES.get(current.type())) + "</p>";
        String fields = identity
                + input("amount", "Số tiền (đồng)", "text", current == null ? "" : current.amount().toPlainString(), true)
                + input("provider", "Nhà cung cấp", "text", current == null ? "" : current.provider(), true)
                + input("reference", "Mã đối chiếu", "text", current == null ? "" : current.reference(), false);
        String form = v.form("/utilities/save", "Lưu hóa đơn", fields);
        if (current != null) {
            form = section("Sửa hóa đơn", form + link("/utilities", "Hủy chỉnh sửa"));
        } else {
            form = details("Nhập hóa đơn tiện ích", form);
        }
        return form + section("Hóa đơn điện, nước, Internet", link("/utilities?format=csv", "Tải CSV") + table("Hóa đơn tiện ích",
                List.of("Tháng", "Căn hộ", "Loại", "Nhà cung cấp", "Mã đối chiếu", "Số tiền", "Trạng thái", "Thao tác"),
                bills.stream().map(bill -> {
                    String action = bill.issued() ? ""
                            : link("/utilities?billId=" + bill.id(), "Sửa") + details("Xóa",
                            v.form("/utilities/delete", "Xác nhận xóa hóa đơn", hidden("billId", bill.id())));
                    return List.of(text("%02d/%d".formatted(bill.month(), bill.year())), text(bill.apartmentCode()),
                            text(UTILITY_TYPES.get(bill.type())), text(bill.provider()), text(bill.reference()),
                            money(bill.amount()), text(bill.issued() ? "Đã phát hành" : "Chưa phát hành"), action);
                }).toList()));
    }

    private void saveUtility(WebApp.View v) throws SQLException {
        YearMonth month = month(v);
        utilities.save(v.user(), new UtilityBillInput(v.optionalId("billId"), month.getYear(), month.getMonthValue(),
                v.id("apartmentId"), choice(v, "type", UtilityType.class, "loại dịch vụ", true),
                decimal(v, "amount", "số tiền", true), v.get("provider"), v.get("reference")));
    }

    private String debts(WebApp.View v) throws SQLException, IOException {
        Long periodId = v.optionalId("periodId");
        Integer from = integer(v, "floorFrom", "tầng bắt đầu", false);
        Integer to = integer(v, "floorTo", "tầng kết thúc", false);
        ChargeStatus status = choice(v, "status", ChargeStatus.class, "trạng thái", false);
        String filter = filter("/debts", periodSelect(billing.list(v.user()), periodId)
                + input("q", "Mã căn hộ", "search", v.get("q"), false)
                + input("floorFrom", "Từ tầng", "number", from, false) + input("floorTo", "Đến tầng", "number", to, false)
                + select("status", "Trạng thái", status, CHARGE_STATUSES, false)
                + select("overdue", "Tình trạng nợ", v.get("overdue"), Map.of("open", "Còn nợ", "due", "Đã quá hạn",
                        "3", "Quá hạn trên 3 tháng", "follow-up", "Còn nợ hoặc có dư nộp trước"), false), true);
        LocalDate today = LocalDate.now(VIETNAM);
        var age = switch (v.get("overdue")) {
            case "" -> CollectionService.DebtAge.ALL;
            case "open" -> CollectionService.DebtAge.OUTSTANDING;
            case "follow-up" -> CollectionService.DebtAge.FOLLOW_UP;
            case "due" -> CollectionService.DebtAge.OVERDUE;
            case "3" -> CollectionService.DebtAge.AGED;
            default -> throw new IllegalArgumentException("Chọn tình trạng nợ.");
        };
        var criteria = new CollectionService.DebtFilter(periodId, from, to, status, v.get("q"), age, today);
        var headers = List.of("Kỳ", "Căn hộ", "Chủ hộ", "Tầng", "Hạn nộp", "Phải thu", "Đã thu", "Còn nợ", "Tiền nộp trước", "Trạng thái");
        if ("csv".equals(v.get("format"))) {
            var debts = collection.exportDebts(v.user(), criteria);
            v.download("cong-no.csv", "text/csv; charset=utf-8", CsvExporter.bytes(headers, debts.stream()
                    .map(d -> csvRow(d.period(), d.apartmentCode(), d.householdName(), d.floor(), d.dueDate(),
                            d.totalDue(), d.paid(), d.balance(), d.creditBalance(),
                            CHARGE_STATUSES.get(d.status()) + (d.isOverdue(today, 0) ? " · Quá hạn" : ""))).toList()));
            return "";
        }
        int page = pageIndex(v, "page");
        var debts = collection.debtPage(v.user(), criteria, page, PAGE_SIZE);
        var total = debts.summary();
        String summary = "<p>Toàn bộ kết quả: phải thu " + money(total.totalDue()) + ", đã thu " + money(total.paid())
                + ", còn nợ " + money(total.balance()) + ".</p><p>Đã thu đủ " + total.complete() + "/" + total.billed()
                + " lượt hộ phát sinh phí, còn nợ " + total.outstanding() + " lượt hộ.</p>";
        return section("Công nợ theo hộ", filter + summary + table("Công nợ theo hộ và kỳ thu", headers,
                debts.rows().stream().map(d -> List.of(text(d.period()), text(d.apartmentCode()), text(d.householdName()), text(d.floor()),
                        text(d.dueDate()), money(d.totalDue()), money(d.paid()), money(d.balance()), money(d.creditBalance()),
                        text(CHARGE_STATUSES.get(d.status()) + (d.isOverdue(today, 0) ? " · Quá hạn" : "")))).toList())
                + pager(v, "/debts", "page", page, total.total(), "periodId", "q", "floorFrom", "floorTo", "status", "overdue"));
    }

    private String payments(WebApp.View v) throws SQLException, IOException {
        var headers = List.of("Phiếu thu", "Căn hộ", "Khoản thu", "Kỳ", "Ngày thu", "Người nộp", "Số tiền thu",
                "Đã cấn trừ", "Hình thức", "Mã giao dịch", "Chủ hộ", "Nộp dư", "Ghi chú", "Người ghi nhận");
        List<PaymentRecord> payments = collection.payments(v.user(), v.get("q"));
        if (v.checked("today")) {
            LocalDate today = LocalDate.now(VIETNAM);
            payments = payments.stream().filter(p -> p.paidAt().toLocalDate().equals(today)).toList();
        }
        if ("csv".equals(v.get("format"))) {
            v.download("lich-su-thu.csv", "text/csv; charset=utf-8", CsvExporter.bytes(headers, payments.stream()
                    .map(p -> csvRow("PT-" + p.id(), p.apartmentCode(), p.feeName(), p.period(), p.paidAt().toLocalDate(),
                            p.payerName(), p.amount(), p.appliedAmount(), METHODS.get(p.method()), p.reference(),
                            p.householdName(), p.amount().subtract(p.appliedAmount()), p.note(), p.recordedBy())).toList()));
            return "";
        }
        Long chargeId = v.optionalId("chargeId");
        String chargeSection = "";
        if (chargeId != null && v.user().role() == ACCOUNTANT) {
            ChargeSummary charge = collection.charges(v.user(), null, PaymentQr.reference(chargeId)).stream().filter(c -> c.id() == chargeId)
                    .findFirst().orElseThrow(() -> new IllegalArgumentException("Không tìm thấy khoản thu."));
            chargeSection = paymentForm(v, charge);
        } else if (chargeId != null && v.user().role() == RESIDENT) {
            chargeSection = section("Giao dịch đã cấn trừ vào khoản thu", table("Giao dịch cấn trừ khoản " + PaymentQr.reference(chargeId),
                    List.of("Phiếu thu", "Mã giao dịch", "Hình thức", "Ngày ghi nhận", "Đã cấn trừ", "Nguồn"),
                    collection.paymentsForCharge(v.user(), chargeId).stream().map(p -> List.of(
                            link("/payments/receipt?paymentId=" + p.receiptId(), "#" + p.receiptId()), text(p.reference()),
                            text(METHODS.get(p.method())), text(p.fromCredit() ? p.appliedAt() : p.appliedAt().toLocalDate()),
                            money(p.appliedAmount()),
                            text(p.fromCredit() ? "Tiền nộp trước" : "Thu trực tiếp"))).toList()));
        }
        String receiptAction = v.user().role() == ACCOUNTANT ? "Xử lý phiếu thu PT-" : "Lịch sử xử lý PT-";
        String history = filter("/payments", input("q", "Tìm giao dịch", "search", v.get("q"), false)
                + WebHtml.check("today", "Chỉ phiếu thu hôm nay", v.checked("today")), true)
                + (payments.isEmpty() ? "" : "<form id=\"receipts\" method=\"get\" action=\"/payments/receipts\">"
                    + "<button type=\"submit\" class=\"secondary\">Tải biên lai đã chọn (PDF)</button>Chọn từ 1 đến 128 phiếu thu để tải và in.</form>")
                + table("Lịch sử phiếu thu", headers, payments.stream().map(p -> {
                    String receipt = "/payments/receipt?paymentId=" + p.id();
                    String actions = "<input class=\"screen-only\" type=\"checkbox\" form=\"receipts\" name=\"receipt_" + p.id()
                            + "\" aria-label=\"Chọn phiếu thu PT-" + p.id() + "\"> "
                            + link(receipt, receiptAction + p.id()) + "<br>" + link(receipt + "&format=pdf", "Tải PDF PT-" + p.id(), "screen-only");
                    return List.of(actions, text(p.apartmentCode()), text(p.feeName()), text(p.period()), text(p.paidAt().toLocalDate()),
                            text(p.payerName()), money(p.amount()), money(p.appliedAmount()), text(METHODS.get(p.method())),
                            text(p.reference()), text(p.householdName()), money(p.amount().subtract(p.appliedAmount())),
                            text(p.note()), text(p.recordedBy()));
                }).toList());
        return chargeSection + section("Lịch sử phiếu thu", history)
                + (v.user().role() == RESIDENT ? annualStatement(v) : "");
    }

    private static String paymentForm(WebApp.View v, ChargeSummary charge) {
        String summary = "<p>" + text(charge.apartmentCode()) + " · " + text(charge.feeName()) + "</p><p>Kỳ "
                + text(charge.period()) + " · Còn nợ " + money(charge.balance()) + "</p>";
        if (charge.balance().signum() <= 0) return section("Ghi nhận thu", summary + "<p>Khoản thu đã hết nợ.</p>");
        return section("Ghi nhận thu", summary + v.form("/payments/record", "Lưu phiếu thu",
                hidden("chargeId", charge.id()) + hidden("expectedBalance", charge.balance().toPlainString())
                + input("amount", "Số tiền nhận (đồng)", "text", charge.balance().toPlainString(), true)
                + input("payerName", "Người nộp", "text", charge.householdName(), true)
                + input("paidOn", "Ngày thu", "date", LocalDate.now(VIETNAM), true)
                + select("method", "Hình thức", PaymentMethod.CASH, METHODS, true)
                + input("reference", "Mã giao dịch", "text", "BM-" + UUID.randomUUID(), true)
                + "<p>Với chuyển khoản, thay mã mặc định bằng mã giao dịch ngân hàng.</p>" + area("note", "Ghi chú", "", false)
                + WebHtml.check("credit", "Nếu thu vượt số còn nợ, xác nhận lưu phần dư làm tiền nộp trước", false)));
    }

    private void recordPayment(WebApp.View v) throws SQLException {
        long id = v.id("chargeId");
        BigDecimal amount = decimal(v, "amount", "số tiền", true);
        BigDecimal balance = decimal(v, "expectedBalance", "số dư", true);
        if (amount.compareTo(balance) > 0 && !v.checked("credit")) {
            v.go("/payments?chargeId=" + id);
            throw new IllegalArgumentException("Hãy xác nhận lưu tiền nộp trước khi thu vượt số còn nợ.");
        }
        var result = collection.recordPayment(v.user(), id, amount, v.get("payerName"),
                date(v, "paidOn", "ngày thu", true), choice(v, "method", PaymentMethod.class, "hình thức", true),
                v.get("reference"), v.get("note"), balance);
        v.message("Đã thu " + money(result.received()) + ", cấn trừ " + money(result.applied())
                + ", nộp trước " + money(result.credit()) + ".");
    }

    private String receipts(WebApp.View v) throws SQLException, IOException {
        var fields = v.fieldNames();
        if (fields.isEmpty() || fields.stream().anyMatch(key -> !key.matches("receipt_[1-9][0-9]{0,18}") || !v.checked(key))) {
            throw new IllegalArgumentException("Chọn phiếu thu hợp lệ.");
        }
        var selected = collection.payments(v.user(), "").stream()
                .filter(payment -> fields.contains("receipt_" + payment.id())).toList();
        if (selected.size() != fields.size()) throw new SecurityException();
        v.download("bien-lai.pdf", "application/pdf", ReceiptExporter.pdf(selected));
        return "";
    }

    private String receipt(WebApp.View v) throws SQLException, IOException {
        long paymentId = v.id("paymentId");
        PaymentRecord payment = collection.payments(v.user(), "PT-" + paymentId).stream().filter(p -> p.id() == paymentId).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy phiếu thu."));
        if ("pdf".equals(v.get("format"))) {
            v.download("bien-lai-PT-" + paymentId + ".pdf", "application/pdf", ReceiptExporter.pdf(payment));
            return "";
        }
        String download = "<p><a href=\"/payments/receipt?paymentId=" + paymentId
                + "&amp;format=pdf\">Tải biên lai PDF</a></p>";
        String html = section("Phiếu thu #" + payment.id(), download + table("Chi tiết phiếu thu PT-" + paymentId, List.of("Nội dung", "Chi tiết"), List.of(
                List.of("Căn hộ", text(payment.apartmentCode())), List.of("Chủ hộ", text(payment.householdName())),
                List.of("Khoản thu", text(payment.feeName())), List.of("Kỳ thu", text(payment.period())),
                List.of("Người nộp", text(payment.payerName())), List.of("Ngày thu", text(payment.paidAt().toLocalDate())),
                List.of("Số tiền gốc", money(payment.amount())), List.of("Đã cấn trừ", money(payment.appliedAmount())),
                List.of("Hình thức", text(METHODS.get(payment.method()))), List.of("Mã giao dịch", text(payment.reference())),
                List.of("Ghi chú", text(payment.note())), List.of("Người ghi nhận", text(payment.recordedBy())))));
        var corrections = collection.paymentCorrections(v.user(), paymentId);
        var columns = List.of("Phiếu thu", "Mã xử lý", "Loại xử lý", "Ngày hiệu lực", "Thay đổi tiền thu",
                "Thay đổi cấn trừ", "Lý do", "Mã tài khoản", "Thời điểm ghi sổ");
        if ("csv".equals(v.get("format"))) {
            v.download("xu-ly-phieu-thu-" + paymentId + ".csv", "text/csv; charset=utf-8", CsvExporter.bytes(columns,
                    corrections.stream().map(c -> csvRow("PT-" + paymentId, c.id(), CORRECTIONS.get(c.kind()),
                            c.effectiveDate(), c.cashDelta(), c.allocationDelta(), c.reason(), c.recordedBy(), c.recordedAt())).toList()));
            return "";
        }
        boolean voided = corrections.stream().anyMatch(c -> c.kind() == PaymentCorrection.Kind.VOID);
        BigDecimal net = corrections.stream().map(PaymentCorrection::cashDelta).reduce(payment.amount(), BigDecimal::add);
        html += section("Lịch sử xử lý phiếu thu", "<p>" + (voided ? "Đã hủy phiếu. " : "") + "Thực thu sau xử lý: "
                + money(net) + ". " + link("/payments/receipt?paymentId=" + paymentId + "&format=csv", "Tải lịch sử CSV") + "</p>"
                + table("Lịch sử xử lý phiếu PT-" + paymentId, columns, corrections.stream().map(c -> List.of("PT-" + paymentId,
                        text(c.id()), text(CORRECTIONS.get(c.kind())), text(c.effectiveDate()), money(c.cashDelta()),
                        money(c.allocationDelta()), text(c.reason()), text(c.recordedBy()), text(c.recordedAt()))).toList()));
        if (v.user().role() == ACCOUNTANT && !voided) {
            html += details("Xử lý phiếu thu", v.form("/payments/correct", "Xác nhận ghi sổ PT-" + paymentId,
                    hidden("paymentId", paymentId) + hidden("idempotencyKey", UUID.randomUUID())
                    + select("kind", "Loại xử lý", null, CORRECTIONS, true)
                    + input("amount", "Số tiền (đồng)", "text", "", false)
                    + input("refundDate", "Ngày hoàn tiền", "date", "", false)
                    + area("reason", "Lý do", "", true)
                    + "<p>Hoàn tiền cần số tiền và ngày hoàn. Khi hủy phiếu, để trống cả hai ô.</p>"
                    + "<p>Khi điều chỉnh cấn trừ, nhập số dương để dùng tiền nộp trước hoặc số âm để trả về tiền nộp trước.</p>"));
        }
        return html;
    }

    private void correctPayment(WebApp.View v) throws SQLException {
        long paymentId = v.id("paymentId");
        v.go("/payments/receipt?paymentId=" + paymentId);
        collection.correctPayment(v.user(), paymentId, new PaymentCorrection.Request(
                choice(v, "kind", PaymentCorrection.Kind.class, "loại xử lý", true), decimal(v, "amount", "số tiền", false),
                date(v, "refundDate", "ngày hoàn tiền", false), v.get("reason"), v.get("idempotencyKey")));
    }

    private String annualStatement(WebApp.View v) throws SQLException {
        Integer year = integer(v, "year", "năm sao kê", false);
        if (year == null) year = LocalDate.now(VIETNAM).getYear();
        List<AnnualFeeEntry> entries = collection.annualStatement(v.user(), year);
        return section("Sao kê phí trong năm", filter("/payments", input("year", "Năm", "number", year, true))
                + (entries.isEmpty() ? "" : link("/statement?year=" + year + "&format=pdf", "Tải sao kê PDF"))
                + table("Sao kê phí năm " + year, List.of("Phiếu thu", "Ngày", "Căn hộ", "Khoản thu", "Kỳ", "Nghiệp vụ", "Số tiền"),
                entries.stream().map(e -> List.of(link("/payments/receipt?paymentId=" + e.receiptId(), "#" + e.receiptId()),
                        text(e.date()), text(e.apartmentCode()), text(e.feeName()), text(e.period()), text(switch (e.kind()) {
                            case RECEIPT -> "Thu tiền";
                            case REFUND -> "Hoàn tiền";
                            case VOID -> "Hủy phiếu";
                        }), money(e.amount()))).toList()));
    }

    private String contributions(WebApp.View v) throws SQLException, IOException {
        Long fundId = v.optionalId("fundId");
        var records = contributions.list(v.user(), fundId);
        if ("csv".equals(v.get("format"))) {
            v.download("dong-gop.csv", "text/csv; charset=utf-8", CsvExporter.bytes(
                    List.of("Ngày nhận", "Căn hộ", "Chủ hộ", "Khoản đóng góp", "Số tiền", "Hình thức", "Mã giao dịch", "Ghi chú", "Người ghi nhận"),
                    records.stream().map(c -> csvRow(c.receivedOn(), c.apartmentCode(), c.householdName(), c.feeName(),
                            c.amount(), METHODS.get(c.method()), c.reference(), c.note(), c.recordedBy())).toList()));
            return "";
        }
        String html = "";
        String filters = link("/contributions?format=csv" + (fundId == null ? "" : "&fundId=" + fundId), "Tải CSV");
        if (v.user().role() != RESIDENT) {
            List<ContributionFund> funds = fees.listContributionFunds(v.user());
            filters = filter("/contributions", select("fundId", "Quỹ hoặc đợt đóng góp", fundId,
                    optionMap(funds, ContributionFund::feeTypeId, BillingPages::fundLabel), false), true);
            html = details("Quỹ và đợt đóng góp", table("Quỹ và đợt đóng góp", List.of("Mã", "Tên", "Bắt đầu", "Kết thúc", "Trạng thái"),
                    funds.stream().map(f -> List.of(text(f.code()), text(f.name()), text(f.startDate()), text(f.endDate()),
                            text(f.active() ? "Đang áp dụng" : "Ngừng áp dụng")
                            + (f.legacy() || v.user().role() != ACCOUNTANT ? "" : v.form("/contributions/active",
                                    f.active() ? "Dừng đợt" : "Mở lại đợt", hidden("fundId", f.feeTypeId())
                                    + hidden("active", !f.active()))))).toList()));
            if (v.user().role() == ACCOUNTANT) {
                html += details("Tạo đợt đóng góp", v.form("/contributions/campaign", "Tạo đợt đóng góp",
                        input("code", "Mã đợt", "text", "", true) + input("name", "Tên đợt", "text", "", true)
                        + input("startDate", "Bắt đầu", "date", LocalDate.now(VIETNAM), true)
                        + input("endDate", "Kết thúc", "date", "", true)));
                var activeFunds = funds.stream().filter(ContributionFund::active).toList();
                if (!activeFunds.isEmpty()) {
                    html += details("Ghi nhận đóng góp", v.form("/contributions/record", "Lưu đóng góp",
                            select("fundId", "Quỹ hoặc đợt đóng góp", fundId,
                                    optionMap(activeFunds, ContributionFund::feeTypeId, BillingPages::fundLabel), true)
                            + select("apartmentId", "Căn hộ", null, apartmentOptions(v.user()), true)
                            + input("amount", "Số tiền (đồng)", "text", "", true)
                            + input("receivedOn", "Ngày nhận", "date", LocalDate.now(VIETNAM), true)
                            + select("method", "Hình thức", PaymentMethod.CASH, METHODS, true)
                            + input("reference", "Mã giao dịch", "text", "", false) + area("note", "Ghi chú", "", false)));
                }
            }
        }
        BigDecimal total = records.stream().map(c -> c.amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        return html + section("Lịch sử đóng góp", filters + "<p>Tổng đóng góp theo bộ lọc <strong>" + money(total)
                + "</strong></p>" + table("Lịch sử đóng góp tự nguyện",
                List.of("Ngày nhận", "Căn hộ", "Khoản đóng góp", "Số tiền", "Hình thức", "Mã giao dịch", "Ghi chú"),
                records.stream().map(c -> List.of(text(c.receivedOn()), text(c.apartmentCode()),
                        text(c.feeName()), money(c.amount()), text(METHODS.get(c.method())), text(c.reference()), text(c.note()))).toList()));
    }

    private void recordContribution(WebApp.View v) throws SQLException {
        contributions.record(v.user(), new Contribution(v.id("fundId"), v.id("apartmentId"), decimal(v, "amount", "số tiền", true),
                date(v, "receivedOn", "ngày nhận", true), choice(v, "method", PaymentMethod.class, "hình thức", true),
                v.get("reference"), v.get("note")));
    }

    private String transfers(WebApp.View v) throws SQLException {
        boolean resident = v.user().role() == RESIDENT;
        String html = "";
        if (resident) {
            List<ChargeSummary> open = collection.charges(v.user(), null, "", null, true, AppRepository.ChargeOrder.DEFAULT).rows();
            Long chargeId = v.optionalId("chargeId");
            if (chargeId == null) {
                html = section("Chuyển khoản", open.isEmpty() ? "<p>Không có khoản thu còn nợ.</p>"
                        : "<form method=\"get\" action=\"/transfers\">"
                        + select("chargeId", "Khoản thu", null, optionMap(open, ChargeSummary::id,
                                c -> PaymentQr.reference(c.id()) + ", " + c.period() + ", " + c.feeName()
                                        + ", còn " + c.balance().toPlainString() + " đ"), true)
                        + "<button class=\"nowrap\" type=\"submit\">Xem hướng dẫn chuyển khoản</button></form>");
            } else {
                ChargeSummary selected = open.stream().filter(c -> c.id() == chargeId).findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy khoản thu còn nợ."));
                html = transferInstructions(selected) + section("Báo đã chuyển khoản", v.form("/transfers/submit", "Gửi thông tin",
                        hidden("chargeId", selected.id()) + input("amount", "Số tiền đã chuyển (đồng)", "text",
                                selected.balance().stripTrailingZeros().toPlainString(), true)
                        + input("payerName", "Người chuyển", "text", v.user().displayName(), true)
                        + input("transferredOn", "Ngày chuyển", "date", LocalDate.now(VIETNAM), true)
                        + input("reference", "Mã giao dịch ngân hàng", "text", "", true)));
            }
        }
        var rows = transfers.list(v.user()).stream().map(t -> {
            String actions = t.paymentId() == null ? "" : link("/payments/receipt?paymentId=" + t.paymentId(), "Xem phiếu thu");
            if (!resident && t.status() == TransferSubmission.Status.PENDING) {
                String id = hidden("submissionId", t.id());
                String bank = t.statement() == null ? "" : "<p>" + text(t.statement().label()) + "</p>"
                        + hidden("transaction", t.statement().transactionId());
                actions = v.form("/transfers/confirm", "Xác nhận đã nhận tiền", id + bank)
                        + details("Từ chối", v.form("/transfers/reject", "Từ chối chuyển khoản", id + area("reason", "Lý do từ chối", "", true)));
            }
            return List.of(text(t.apartmentCode()), text(t.period()), text(t.feeName()), text(t.payerName()), text(t.transferredOn()),
                    money(t.amount()), text(t.reference()), text(switch (t.status()) {
                        case PENDING -> "Chờ xác nhận";
                        case CONFIRMED -> "Đã xác nhận";
                        case REJECTED -> "Bị từ chối";
                    }), text(t.reviewNote()), actions);
        }).toList();
        return html + section("Đề nghị xác nhận chuyển khoản", table("Đề nghị xác nhận chuyển khoản", List.of("Căn hộ", "Kỳ", "Khoản thu", "Người chuyển",
                "Ngày chuyển", "Số tiền", "Mã giao dịch", "Trạng thái", "Ghi chú duyệt", "Thao tác"), rows));
    }

    private static String transferInstructions(ChargeSummary charge) {
        String reference = PaymentQr.reference(charge.id());
        boolean demo = PaymentQr.isDemo();
        String bank = text(PaymentQr.bankInformation());
        if (demo) bank = "<strong id=\"transfer-demo\">" + bank + "</strong>";
        String qr = PaymentQr.configuredPng(charge.id(), charge.balance())
                .map(bytes -> "<img alt=\"VietQR chuyển khoản " + reference + "\""
                        + (demo ? " aria-describedby=\"transfer-demo\"" : "") + " src=\"data:image/png;base64,"
                        + Base64.getEncoder().encodeToString(bytes) + "\">")
                .orElse(demo ? "<p>Không có mã VietQR demo cho khoản này.</p>"
                        : "<p>Không có mã VietQR cho khoản này. Hãy kiểm tra thông tin trước khi chuyển thủ công.</p>");
        return section("Hướng dẫn chuyển khoản", "<p>" + text(charge.feeName()) + " · Kỳ " + text(charge.period()) + "</p>"
                + "<p>Còn nợ " + money(charge.balance()) + " · " + link("/transfers", "Chọn khoản khác") + "</p>"
                + "<p>" + bank + "<br><strong>Nội dung chuyển khoản: " + reference
                + "</strong><br>" + (demo ? "Dùng thông tin giả để thử gửi đối chiếu." : text(ResidentNotice.TRANSFER_GUIDANCE))
                + "</p>" + qr);
    }

    private void submitTransfer(WebApp.View v) throws SQLException {
        transfers.submit(v.user(), v.id("chargeId"), decimal(v, "amount", "số tiền", true), v.get("payerName"),
                date(v, "transferredOn", "ngày chuyển", true), v.get("reference"));
    }

    private Map<?, String> apartmentOptions(AppUser user) throws SQLException {
        return optionMap(apartments.list(user).stream().filter(Apartment::active).toList(),
                Apartment::id, a -> a.code() + ", " + a.householdName());
    }

    private static String fundLabel(ContributionFund fund) {
        return fund.legacy() ? fund.name() : fund.name() + " (từ " + fund.startDate() + " đến " + fund.endDate() + ")";
    }

    private static String periodSelect(List<BillingPeriod> periods, Long selected) {
        return select("periodId", "Kỳ thu", selected, optionMap(periods, BillingPeriod::id, BillingPeriod::label), false);
    }

    static int pageIndex(WebApp.View v, String key) {
        Integer number = integer(v, key, "số trang", false);
        if (number == null) return 0;
        if (number < 1) throw new IllegalArgumentException("Trang phải từ 1 trở lên.");
        return number - 1;
    }

    static String pager(WebApp.View v, String path, String key, int index, long total, String... filters) {
        long last = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        if (last == 1 && index == 0) return "";
        var fields = new StringBuilder();
        for (String name : filters) if (!v.get(name).isBlank()) fields.append(hidden(name, v.get(name)));
        return "<form method=\"get\" action=\"" + text(path) + "\">" + fields
                + input(key, "Trang từ 1 đến " + last + ", " + total + " kết quả", "number", Math.min(index + 1L, last), true)
                + "<button type=\"submit\">Đến trang</button></form>";
    }

    private static String filter(String path, String fields) {
        return filter(path, fields, false);
    }

    private static String filter(String path, String fields, boolean export) {
        return "<form method=\"get\" action=\"" + text(path) + "\">" + fields + "<button type=\"submit\">Lọc</button>"
                + (export ? "<button type=\"submit\" class=\"secondary\" name=\"format\" value=\"csv\">Tải CSV</button>" : "")
                + "</form>";
    }

    private static List<String> csvRow(Object... values) {
        return java.util.Arrays.stream(values).map(value -> java.util.Objects.toString(value, "")).toList();
    }

    private static String link(String path, String label) {
        return link(path, label, "");
    }

    private static String link(String path, String label, String cssClass) {
        String cls = cssClass.isEmpty() ? "" : " class=\"" + text(cssClass) + "\"";
        return "<a" + cls + " href=\"" + text(path) + "\">" + text(label) + "</a>";
    }

    private static String money(BigDecimal amount) {
        if (amount == null) return "";
        NumberFormat format = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        format.setMaximumFractionDigits(2);
        return text(format.format(amount) + " đ");
    }

    private static YearMonth month(WebApp.View v) {
        try {
            return YearMonth.parse(v.get("period"));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Chọn tháng hợp lệ.");
        }
    }

    private static BigDecimal decimal(WebApp.View v, String name, String label, boolean required) {
        String value = v.get(name).strip();
        if (!required && value.isEmpty()) return null;
        if (!value.matches("[+-]?[0-9]{1,15}(\\.0{1,2})?")) {
            throw new IllegalArgumentException("Nhập " + label + " nguyên VND, không dùng dấu phân cách hàng nghìn.");
        }
        return new BigDecimal(value);
    }

    private static Integer integer(WebApp.View v, String name, String label, boolean required) {
        String value = v.get(name).strip();
        if (!required && value.isEmpty()) return null;
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Nhập " + label + " hợp lệ.");
        }
    }

    private static LocalDate date(WebApp.View v, String name, String label, boolean required) {
        String value = v.get(name).strip();
        if (!required && value.isEmpty()) return null;
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Chọn " + label + " hợp lệ.");
        }
    }

    private static <E extends Enum<E>> E choice(WebApp.View v, String name, Class<E> type, String label, boolean required) {
        String value = v.get(name);
        if (!required && value.isBlank()) return null;
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Chọn " + label + " hợp lệ.");
        }
    }
}
