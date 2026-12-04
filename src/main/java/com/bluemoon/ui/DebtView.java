package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.HouseholdDebt;
import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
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
    private final ComboBox<String> floorFrom = floorPicker();
    private final ComboBox<String> floorTo = floorPicker();
    private final TableView<HouseholdDebt> table = Ui.table();
    private final HBox summaries = new HBox(12);
    private final Label footer = Ui.label("", "muted");
    private final SimpleBooleanProperty loading = new SimpleBooleanProperty();

    DebtView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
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
        for (var node : summaries.getChildren()) HBox.setHgrow(node, Priority.ALWAYS);
        floorFrom.setAccessibleText("Từ tầng");
        floorFrom.setTooltip(new javafx.scene.control.Tooltip("Từ tầng"));
        floorTo.setAccessibleText("Đến tầng");
        floorTo.setTooltip(new javafx.scene.control.Tooltip("Đến tầng"));
        var toolbar = Ui.toolbar(periodFilter, apartmentFilter, statusFilter, floorFrom, floorTo, filter, export);
        toolbar.disableProperty().bind(loading);
        getChildren().addAll(Ui.pageHeader("Công nợ theo hộ", ""), summaries, Ui.tableCard(table, toolbar), footer);
        table.setSelectionModel(null);
        configureTable();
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
        String filter = statusFilter.getValue();
        String apartment = apartmentFilter.getText();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        Integer firstFloor = floorValue(floorFrom);
        Integer lastFloor = floorValue(floorTo);
        ChargeStatus status = selectedStatus();
        loading.set(true);
        table.getItems().clear();
        updateSummary(List.of());
        footer.setText("Đang tải công nợ…");
        Ui.runInBackground(() -> services.collections().debts(user, periodId, firstFloor, lastFloor, status, apartment)
                .stream().filter(row -> switch (filter) {
                    case "Quá hạn" -> row.isOverdue(today, 0);
                    case AGED_DEBT -> row.isOverdue(today, 3);
                    case "Còn nợ" -> row.balance().signum() > 0;
                    default -> true;
                }).toList(), debts -> {
            table.getItems().setAll(debts);
            updateSummary(debts);
            loading.set(false);
        }, failure -> showLoadFailure(failure instanceof IllegalArgumentException ? failure.getMessage()
                : "Không tải được công nợ. Bấm Lọc công nợ để thử lại."));
    }

    private void exportDebts() {
        DateTimeFormatter date = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        CsvExporter.save(getScene().getWindow(), "Xuất công nợ", "cong-no.csv",
                List.of("Kỳ thu", "Căn hộ", "Người liên hệ", "Hạn thanh toán", "Phải thu (đ)",
                        "Đã thanh toán (đ)", "Còn nợ (đ)", "Trạng thái"),
                table.getItems().stream().map(row -> List.of(row.period(), row.apartmentCode(), row.householdName(),
                        row.dueDate().format(date), row.totalDue().toPlainString(), row.paid().toPlainString(),
                        row.balance().toPlainString(), status(row.status()))).toList());
    }

    private void showLoadFailure(String message) {
        footer.setText(message);
        loading.set(false);
    }

    private void updateSummary(List<HouseholdDebt> debts) {
        BigDecimal totalDue = sum(debts, HouseholdDebt::totalDue);
        BigDecimal paid = sum(debts, HouseholdDebt::paid);
        BigDecimal balance = sum(debts, HouseholdDebt::balance);
        long complete = debts.stream().filter(row -> row.status() == ChargeStatus.PAID).count();
        long billed = debts.stream().filter(row -> row.totalDue().signum() > 0).count();
        String rate = totalDue.signum() == 0 ? "" : " · "
                + paid.multiply(BigDecimal.valueOf(100)).divide(totalDue, 1, RoundingMode.HALF_UP)
                        .toPlainString().replace('.', ',') + "%";
        setMetric(0, "Tổng phải thu", Ui.money(totalDue), "");
        setMetric(1, "Đã thanh toán", Ui.money(paid) + rate, "summary-accent");
        setMetric(2, "Còn nợ", Ui.money(balance), "summary-warn");
        boolean allPeriods = ALL_PERIODS.equals(periodFilter.getValue());
        setMetric(3, allPeriods ? "Dòng đã đóng đủ" : "Hộ đã hoàn tất", complete + "/" + billed, "");
        footer.setText(debts.stream().filter(row -> row.balance().signum() > 0).count()
                + (allPeriods ? " dòng còn nợ" : " hộ còn nợ") + " · Tổng công nợ " + Ui.money(balance));
    }

    private void setMetric(int index, String title, String value, String valueStyle) {
        summaries.getChildren().set(index, metric(title, value, valueStyle));
        HBox.setHgrow(summaries.getChildren().get(index), Priority.ALWAYS);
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

    private static BigDecimal sum(List<HouseholdDebt> rows, Function<HouseholdDebt, BigDecimal> value) {
        return rows.stream().map(value).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static VBox metric(String title, String value, String valueStyle) {
        Label label = Ui.label(title, "summary-label");
        Label amount = Ui.label(value, "summary-value");
        if (!valueStyle.isBlank()) amount.getStyleClass().add(valueStyle);
        VBox box = new VBox(10, label, amount);
        box.getStyleClass().add("summary-item");
        return box;
    }

    private static ComboBox<String> floorPicker() {
        ComboBox<String> floor = new ComboBox<>();
        floor.getItems().add("Tất cả tầng");
        floor.getItems().addAll(java.util.stream.IntStream.rangeClosed(1, 30)
                .mapToObj(value -> "Tầng " + value).toList());
        floor.setValue("Tất cả tầng");
        floor.setPrefWidth(122);
        floor.getStyleClass().add("bm-input");
        return floor;
    }

    private static Integer floorValue(ComboBox<String> picker) {
        String value = picker.getValue();
        return value == null || value.equals("Tất cả tầng") ? null : Integer.valueOf(value.substring(5).trim());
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
