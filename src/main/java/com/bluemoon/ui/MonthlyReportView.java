package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.MonthlyFinanceReport;
import com.bluemoon.service.MonthlyFinanceReportService;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

final class MonthlyReportView extends VBox {
    private final MonthlyFinanceReportService reports;
    private final AppUser user;
    private final ComboBox<YearMonth> month = new ComboBox<>();
    private final VBox body = new VBox(20);
    private final BooleanProperty busy = new SimpleBooleanProperty();
    private final ObjectProperty<MonthlyFinanceReport> current = new SimpleObjectProperty<>();

    MonthlyReportView(MonthlyFinanceReportService reports, AppUser user) {
        this.reports = reports;
        this.user = user;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        month.getStyleClass().add("form-field");
        month.setConverter(new StringConverter<>() {
            @Override public String toString(YearMonth value) {
                return value == null ? "" : "Tháng %02d/%d".formatted(value.getMonthValue(), value.getYear());
            }
            @Override public YearMonth fromString(String value) { return null; }
        });
        month.valueProperty().addListener((ignored, old, value) -> {
            if (value != null) load(value);
        });
        month.setAccessibleText("Tháng báo cáo");
        month.disableProperty().bind(busy.or(month.valueProperty().isNull()));
        ScrollPane scroll = new ScrollPane(body);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        var exportExcel = exportButton("Xuất Excel tháng", MonthlyReportExporter::saveWorkbook);
        var exportPdf = exportButton("Xuất PDF tháng", MonthlyReportExporter::saveMonthlyPdf);
        var exportYear = Ui.button("Xuất PDF năm", false);
        exportYear.disableProperty().bind(month.disableProperty());
        exportYear.setOnAction(ignored -> exportYear(exportYear));
        getChildren().addAll(Ui.pageHeader("Báo cáo thu – chi – công nợ",
                "Tiền thu và chi phí theo tháng; tỷ lệ thu hồi theo kỳ thu tương ứng."),
                Ui.toolbar(month, exportExcel, exportPdf, exportYear), scroll);
        loadMonths();
    }

    private void loadMonths() {
        busy.set(true);
        body.getChildren().setAll(Ui.label("Đang tải kỳ báo cáo…", "muted"));
        Ui.runInBackground(() -> months(reports.periods(user)), months -> {
            month.getItems().setAll(months);
            month.setValue(months.getFirst());
        }, failure -> showLoadFailure("Không tải được kỳ báo cáo.", this::loadMonths));
    }

    private Button exportButton(String text, MonthExport export) {
        Button button = Ui.button(text, false);
        button.disableProperty().bind(busy.or(current.isNull()));
        button.setOnAction(ignored -> export.save(getScene().getWindow(), month.getValue(), current.get()));
        return button;
    }

    private void exportYear(Button button) {
        int year = month.getValue().getYear();
        busy.set(true);
        button.setText("Đang tải báo cáo năm…");
        Ui.runInBackground(() -> {
            List<MonthlyReportExporter.AnnualLine> lines = new ArrayList<>();
            for (int index = 1; index <= 12; index++) {
                YearMonth monthOfYear = YearMonth.of(year, index);
                lines.add(new MonthlyReportExporter.AnnualLine(monthOfYear, reports.report(user, monthOfYear)));
            }
            return lines;
        }, lines -> {
            button.setText("Xuất PDF năm");
            busy.set(false);
            if (getScene() != null) MonthlyReportExporter.saveAnnualPdf(getScene().getWindow(), year, lines);
        }, failure -> {
            button.setText("Xuất PDF năm");
            busy.set(false);
            if (getScene() != null) Ui.error("Không tải được báo cáo năm", failure);
        });
    }

    private void load(YearMonth selected) {
        busy.set(true);
        current.set(null);
        body.getChildren().setAll(Ui.label("Đang tải số liệu…", "muted"));
        Ui.runInBackground(() -> reports.report(user, selected), report -> {
            current.set(report);
            body.getChildren().setAll(
                    row(metric("Tiền thu trong tháng", Ui.money(report.cashReceived()), "summary-accent"),
                            metric("Chi phí trong tháng", Ui.money(report.expenses()), ""),
                            metric("Chênh lệch thu – chi", Ui.money(report.netCash()),
                                    report.netCash().signum() < 0 ? "summary-warn" : "")),
                    row(metric("Phải thu của kỳ", Ui.money(report.due()), ""),
                            metric("Đã thu hồi của kỳ", Ui.money(report.recovered()), "summary-accent"),
                            metric("Còn nợ của kỳ", Ui.money(report.outstanding()),
                                    report.outstanding().signum() > 0 ? "summary-warn" : "")),
                    recovery(report, selected),
                    chart(report),
                    details(report),
                    Ui.label("Tiền thu là tiền thực nhận trong tháng (phiếu thu và đóng góp); khoản nộp trước"
                            + " chỉ tính một lần khi nhận. Đã thu hồi của kỳ gồm tiền áp dụng cho khoản phải thu"
                            + " và phần nộp trước được dùng sau, nên không cộng lại vào tiền thu tháng.", "muted"));
            busy.set(false);
        }, failure -> showLoadFailure("Không tải được số liệu.", () -> load(selected)));
    }

    private void showLoadFailure(String message, Runnable retry) {
        Button button = Ui.button("Thử lại", false);
        button.setOnAction(ignored -> retry.run());
        body.getChildren().setAll(Ui.label(message, "inline-error"), button);
        busy.set(false);
    }

    @FunctionalInterface
    private interface MonthExport {
        void save(javafx.stage.Window owner, YearMonth month, MonthlyFinanceReport report);
    }

    private static VBox recovery(MonthlyFinanceReport report, YearMonth selected) {
        var title = Ui.label("Tỷ lệ thu hồi kỳ " + selected.format(java.time.format.DateTimeFormatter.ofPattern("MM/yyyy")),
                "section-title");
        VBox box = new VBox(10, title);
        box.getStyleClass().add("surface");
        var percent = report.recoveryPercent();
        if (percent.isEmpty()) {
            box.getChildren().add(Ui.label(report.due().signum() == 0
                    ? "Kỳ chưa phát hành hoặc chưa có khoản phải thu trong tháng."
                    : "Kỳ chưa có khoản phải thu.", "muted"));
            return box;
        }
        double ratio = percent.get().doubleValue() / 100;
        ProgressBar bar = new ProgressBar(Math.max(0, Math.min(1, ratio)));
        bar.setMaxWidth(Double.MAX_VALUE);
        Label value = Ui.label(percent.get().setScale(2, RoundingMode.HALF_UP).toPlainString() + " %", "summary-value");
        box.getChildren().addAll(bar, value);
        if (ratio > 1) {
            box.getChildren().add(Ui.label("Đã thu vượt số phải thu của kỳ nhờ phần nộp trước.", "muted"));
        }
        return box;
    }

    private static VBox chart(MonthlyFinanceReport report) {
        CategoryAxis categories = new CategoryAxis();
        NumberAxis amounts = new NumberAxis();
        amounts.setForceZeroInRange(true);
        BarChart<String, Number> chart = new BarChart<>(categories, amounts);
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(300);
        XYChart.Data<String, Number> income = new XYChart.Data<>("Tiền thu", report.cashReceived());
        XYChart.Data<String, Number> expense = new XYChart.Data<>("Chi phí", report.expenses());
        XYChart.Data<String, Number> net = new XYChart.Data<>("Chênh lệch", report.netCash());
        style(income, "-bm-chart-income");
        style(expense, "-bm-chart-expense");
        style(net, "-bm-chart-net");
        var series = new XYChart.Series<String, Number>();
        series.getData().setAll(List.of(income, expense, net));
        chart.getData().add(series);
        VBox box = new VBox(10, Ui.label("Thu – chi trong tháng (VND)", "section-title"), chart);
        box.getStyleClass().add("surface");
        return box;
    }

    private static VBox details(MonthlyFinanceReport report) {
        var table = new javafx.scene.control.TableView<MonthlyFinanceReport.Detail>();
        table.setPlaceholder(new Label("Tháng này chưa có dữ liệu chi tiết."));
        table.setColumnResizePolicy(javafx.scene.control.TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(70 + 28 * Math.min(9, report.details().size()));
        table.getColumns().add(detailColumn("Nhóm", MonthlyFinanceReport.Detail::group));
        table.getColumns().add(detailColumn("Loại khoản", MonthlyFinanceReport.Detail::name));
        table.getColumns().add(detailColumn("Tiền thu", row -> detailAmount(row.received())));
        table.getColumns().add(detailColumn("Chi phí", row -> detailAmount(row.spent())));
        table.getColumns().add(detailColumn("Phải thu", row -> detailAmount(row.due())));
        table.getColumns().add(detailColumn("Đã thu hồi", row -> detailAmount(row.recovered())));
        table.getColumns().add(detailColumn("Còn nợ", row -> detailAmount(row.outstanding())));
        table.getItems().setAll(report.details());
        return new VBox(10, Ui.label("Chi tiết theo loại khoản", "section-title"), table);
    }

    private static javafx.scene.control.TableColumn<MonthlyFinanceReport.Detail, String> detailColumn(
            String title, java.util.function.Function<MonthlyFinanceReport.Detail, String> value) {
        var column = new javafx.scene.control.TableColumn<MonthlyFinanceReport.Detail, String>(title);
        column.setCellValueFactory(cell -> new javafx.beans.property.ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setSortable(false);
        return column;
    }

    private static String detailAmount(BigDecimal amount) {
        return amount == null ? "—" : Ui.money(amount);
    }

    private static void style(XYChart.Data<String, Number> bar, String fill) {
        String tooltip = Ui.money(new BigDecimal(bar.getYValue().toString()));
        bar.nodeProperty().addListener((ignored, old, node) -> {
            if (node == null) return;
            node.setStyle("-fx-bar-fill: " + fill + ";");
            Tooltip.install(node, new Tooltip(bar.getXValue() + ": " + tooltip));
        });
    }

    private static List<YearMonth> months(List<BillingPeriod> periods) {
        YearMonth latest = YearMonth.now();
        for (BillingPeriod period : periods) {
            YearMonth issued = YearMonth.of(period.year(), period.month());
            if (issued.isAfter(latest)) latest = issued;
        }
        List<YearMonth> months = new ArrayList<>();
        for (int offset = 0; offset < 12; offset++) months.add(latest.minusMonths(offset));
        return months;
    }

    private static HBox row(Node... nodes) {
        HBox row = new HBox(12, nodes);
        for (Node node : nodes) HBox.setHgrow(node, Priority.ALWAYS);
        return row;
    }

    private static VBox metric(String label, String value, String valueStyle) {
        var amount = Ui.label(value, "summary-value");
        if (!valueStyle.isBlank()) amount.getStyleClass().add(valueStyle);
        VBox box = new VBox(10, Ui.label(label, "summary-label"), amount);
        box.getStyleClass().add("summary-item");
        box.setMaxWidth(Double.MAX_VALUE);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }
}
