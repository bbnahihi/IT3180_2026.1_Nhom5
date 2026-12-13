package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.HouseholdDebt;
import com.bluemoon.service.CollectionService.DebtAge;
import com.bluemoon.service.CollectionService.DebtFilter;
import com.bluemoon.service.CollectionService.DebtSummary;
import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class DebtView extends VBox {
    private static final String ALL_PERIODS = "Tất cả kỳ thu";
    private static final String AGED_DEBT = "Quá hạn trên 3 tháng";
    private final AppServices services;
    private final AppUser user;
    private final ComboBox<String> periodFilter = new ComboBox<>();
    private final Map<String, BillingPeriod> periodsByLabel = new HashMap<>();
    private final ComboBox<String> statusFilter = new ComboBox<>();
    private final TextField apartmentFilter = new TextField();
    private final ComboBox<String> floorFrom = floorPicker("Từ tầng");
    private final ComboBox<String> floorTo = floorPicker("Đến tầng");
    private final TableView<HouseholdDebt> table = Ui.table();
    private final TilePane summaries = new TilePane(12, 12);
    private final Label footer = Ui.label("", "muted");
    private final SimpleBooleanProperty loading = new SimpleBooleanProperty();
    private final ResultPager pager = new ResultPager(this::loadPage);
    private DebtFilter applied;

    DebtView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        periodFilter.setPromptText("Chọn kỳ thu");
        periodFilter.setPrefWidth(135);
        periodFilter.getStyleClass().add("bm-input");
        statusFilter.getItems().setAll("Tất cả trạng thái", "Còn nợ", "Quá hạn", AGED_DEBT,
                "Chưa đóng", "Đóng thiếu", "Đã đóng đủ", "Không phát sinh");
        statusFilter.setValue("Tất cả trạng thái");
        statusFilter.setPrefWidth(175);
        statusFilter.getStyleClass().add("bm-input");
        apartmentFilter.setPromptText("Mã căn hộ");
        apartmentFilter.setAccessibleText("Lọc theo mã căn hộ");
        apartmentFilter.setPrefColumnCount(8);
        apartmentFilter.getStyleClass().add("bm-input");
        apartmentFilter.setOnAction(event -> refresh());
        var filter = Ui.button("Lọc công nợ", true);
        filter.setOnAction(event -> refresh());
        var export = Ui.button("Xuất CSV", false);
        export.disableProperty().bind(Bindings.isEmpty(table.getItems()));
        export.setOnAction(event -> exportDebts());
        table.setPlaceholder(Ui.empty("Không có hộ phù hợp với bộ lọc."));
        summaries.getChildren().addAll(
                metric("Tổng phải thu", "0 ₫", ""),
                metric("Đã thanh toán", "0 ₫", "summary-accent"),
                metric("Còn nợ", "0 ₫", "summary-warn"),
                metric("Hộ đã hoàn tất", "0/0", ""));
        summaries.setPrefColumns(4);
        summaries.prefTileWidthProperty().bind(Bindings.createDoubleBinding(() -> {
            int columns = getWidth() < 960 ? 2 : 4;
            return Math.max(0, Math.floor((getWidth() - summaries.getHgap() * (columns - 1)) / columns));
        }, widthProperty()));
        var toolbar = Ui.toolbar(periodFilter, apartmentFilter, statusFilter, new HBox(12, floorFrom, floorTo), filter, export);
        toolbar.disableProperty().bind(loading);
        var card = Ui.tableCard(table, toolbar);
        pager.disableProperty().bind(loading);
        pager.show(0, 0);
        card.getChildren().add(pager);
        getChildren().addAll(summaries, card, footer);
        table.setSelectionModel(null);
        configureTable();
        table.getColumns().forEach(column -> column.setSortable(false));
        refresh();
    }

    private void configureTable() {
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        table.getColumns().add(column("Kỳ thu", 90, HouseholdDebt::period));
        table.getColumns().add(column("Căn hộ", 84, HouseholdDebt::apartmentCode));
        table.getColumns().add(column("Người liên hệ", 170, HouseholdDebt::householdName));
        table.getColumns().add(Ui.moneyColumn("Phải thu", HouseholdDebt::totalDue));
        table.getColumns().add(Ui.moneyColumn("Đã thu", HouseholdDebt::paid));
        var balance = Ui.<HouseholdDebt>moneyColumn("Còn nợ", HouseholdDebt::balance);
        balance.getStyleClass().add("balance");
        table.getColumns().add(balance);
        table.getColumns().add(Ui.chargeStatusColumn(HouseholdDebt::status));
        var credit = Ui.<HouseholdDebt>moneyColumn("Số dư nộp trước", HouseholdDebt::creditBalance);
        credit.setMinWidth(140);
        table.getColumns().add(credit);
        table.getColumns().add(column("Lần thu cuối", 155, row -> row.lastPaidAt() == null ? "—"
                : row.lastPaidAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))));
        table.getColumns().add(column("Tầng", 72, row -> Integer.toString(row.floor())));
        table.getColumns().add(column("Diện tích", 96, row -> row.areaM2().stripTrailingZeros().toPlainString() + " m²"));
        table.getColumns().add(column("Nhân khẩu", 100, row -> Integer.toString(row.residentCount())));
    }

    private void refresh() {
        if (!periodsByLabel.isEmpty()) {
            load();
            return;
        }
        loading.set(true);
        footer.setText("Đang tải kỳ thu…");
        Ui.runInBackground(() -> services.billing().list(user), periods -> {
            for (BillingPeriod period : periods) {
                periodFilter.getItems().add(period.label());
                periodsByLabel.put(period.label(), period);
            }
            if (periods.isEmpty()) {
                footer.setText("Chưa có kỳ thu để theo dõi.");
                loading.set(false);
                return;
            }
            periodFilter.getItems().add(0, ALL_PERIODS);
            periodFilter.setValue(periods.getFirst().label());
            load();
        }, failure -> showLoadFailure("Không tải được kỳ thu."));
    }

    private void load() {
        BillingPeriod period = periodsByLabel.get(periodFilter.getValue());
        if (period == null && !ALL_PERIODS.equals(periodFilter.getValue())) return;
        Long periodId = period == null ? null : period.id();
        DebtAge age = switch (statusFilter.getValue()) {
            case "Quá hạn" -> DebtAge.OVERDUE;
            case AGED_DEBT -> DebtAge.AGED;
            case "Còn nợ" -> DebtAge.OUTSTANDING;
            default -> DebtAge.ALL;
        };
        applied = new DebtFilter(periodId, floorValue(floorFrom), floorValue(floorTo), selectedStatus(),
                apartmentFilter.getText(), age, LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")));
        loadPage(0);
    }

    private void loadPage(int index) {
        loading.set(true);
        table.getItems().clear();
        updateSummary(DebtSummary.EMPTY);
        footer.setText("Đang tải công nợ…");
        pager.loading(index);
        Ui.runInBackground(() -> services.collections().debtPage(user, applied, index, ResultPager.SIZE), page -> {
            if (page.rows().isEmpty() && index > 0) {
                loadPage(0);
                return;
            }
            table.getItems().setAll(page.rows());
            if (!page.rows().isEmpty()) table.scrollTo(0);
            pager.show(index, page.summary().total());
            updateSummary(page.summary());
            loading.set(false);
        }, failure -> showLoadFailure(failure instanceof IllegalArgumentException ? failure.getMessage()
                : "Không tải được công nợ. Bấm Lọc công nợ để thử lại."));
    }

    private void exportDebts() {
        if (loading.get() || getScene() == null) return;
        var target = MonthlyReportExporter.chooseTarget(getScene().getWindow(), "Xuất công nợ", "cong-no.csv",
                "Tệp CSV (*.csv)", "*.csv");
        if (target == null) return;
        var filter = applied;
        String summary = footer.getText();
        loading.set(true);
        footer.setText("Đang xuất công nợ trên tất cả các trang…");
        Ui.runInBackground(() -> {
            writeDebts(target, services.collections().exportDebts(user, filter));
            return target;
        }, saved -> {
            footer.setText(summary);
            loading.set(false);
            if (getScene() != null) Ui.info("Đã xuất tệp CSV", "Tệp đã được lưu tại:\n" + saved.toAbsolutePath());
        }, failure -> {
            footer.setText(summary);
            loading.set(false);
            if (getScene() != null) Ui.error("Không xuất được công nợ", failure);
        });
    }

    static void writeDebts(Path target, List<HouseholdDebt> rows) throws IOException {
        DateTimeFormatter date = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        MonthlyReportExporter.replaceFile(target, temporary -> CsvExporter.write(temporary,
                List.of("Kỳ thu", "Căn hộ", "Người liên hệ", "Hạn thanh toán", "Phải thu (đ)",
                        "Đã thanh toán (đ)", "Còn nợ (đ)", "Số dư nộp trước (đ)", "Trạng thái"),
                rows.stream().map(row -> List.of(row.period(), row.apartmentCode(), row.householdName(),
                        row.dueDate().format(date), row.totalDue().toPlainString(), row.paid().toPlainString(),
                        row.balance().toPlainString(), row.creditBalance().toPlainString(), status(row.status()))).toList()));
    }

    private void showLoadFailure(String message) {
        footer.setText(message);
        pager.show(0, 0);
        loading.set(false);
    }

    private void updateSummary(DebtSummary summary) {
        BigDecimal totalDue = summary.totalDue();
        BigDecimal paid = summary.paid();
        BigDecimal balance = summary.balance();
        String rate = totalDue.signum() == 0 ? "" : " · "
                + paid.multiply(BigDecimal.valueOf(100)).divide(totalDue, 1, RoundingMode.HALF_UP)
                        .toPlainString().replace('.', ',') + "%";
        setMetric(0, "Tổng phải thu", Ui.money(totalDue), "");
        setMetric(1, "Đã thanh toán" + rate, Ui.money(paid), "summary-accent");
        setMetric(2, "Còn nợ", Ui.money(balance), "summary-warn");
        boolean allPeriods = applied.periodId() == null;
        setMetric(3, allPeriods ? "Dòng đã đóng đủ" : "Hộ đã hoàn tất", summary.complete() + "/" + summary.billed(), "");
        footer.setText(summary.outstanding()
                + (allPeriods ? " dòng còn nợ" : " hộ còn nợ") + " · Tổng công nợ " + Ui.money(balance));
    }

    private void setMetric(int index, String title, String value, String valueStyle) {
        summaries.getChildren().set(index, metric(title, value, valueStyle));
    }

    private ChargeStatus selectedStatus() {
        return switch (statusFilter.getValue()) {
            case "Chưa đóng" -> ChargeStatus.UNPAID;
            case "Đóng thiếu" -> ChargeStatus.PARTIALLY_PAID;
            case "Đã đóng đủ" -> ChargeStatus.PAID;
            case "Không phát sinh" -> ChargeStatus.NO_CHARGE;
            default -> null;
        };
    }

    private static VBox metric(String title, String value, String valueStyle) {
        Label label = AuthLayout.wrapped(title, "summary-label");
        Label amount = AuthLayout.wrapped(value, "summary-value");
        if (!valueStyle.isBlank()) amount.getStyleClass().add(valueStyle);
        VBox box = new VBox(10, label, amount);
        box.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        box.getStyleClass().add("summary-item");
        return box;
    }

    private static ComboBox<String> floorPicker(String title) {
        ComboBox<String> floor = new ComboBox<>();
        floor.setAccessibleText(title);
        floor.getItems().add(title);
        floor.getItems().addAll(java.util.stream.IntStream.rangeClosed(1, 30)
                .mapToObj(value -> "Tầng " + value).toList());
        floor.getSelectionModel().selectFirst();
        floor.setPrefWidth(122);
        floor.getStyleClass().add("bm-input");
        return floor;
    }

    private static Integer floorValue(ComboBox<String> picker) {
        String value = picker.getValue();
        return value == null || value.equals(picker.getItems().getFirst()) ? null : Integer.valueOf(value.substring(5));
    }

    private static String status(ChargeStatus status) {
        return switch (status) {
            case NO_CHARGE -> "Không phát sinh";
            case UNPAID -> "Chưa đóng";
            case PARTIALLY_PAID -> "Đóng thiếu";
            case PAID -> "Đã đóng đủ";
        };
    }

    private static TableColumn<HouseholdDebt, String> column(String title, double width,
                                                             Function<HouseholdDebt, String> value) {
        return Ui.textColumn(title, 64, width, value);
    }
}
