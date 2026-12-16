package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.Role;

import static com.bluemoon.model.Domain.VIETNAM;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.concurrent.Task;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.time.format.DateTimeFormatter;
import java.util.List;

final class TransactionsView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final javafx.scene.control.TextField search = Ui.textField("Tìm phiếu thu hoặc giao dịch");
    private final TableView<PaymentRecord> table = Ui.table();
    private final javafx.scene.control.Button exportCsv = Ui.button("Xuất CSV", false);
    private final BooleanProperty loading = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("Chưa có giao dịch phù hợp.", "muted");

    TransactionsView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        var find = Ui.button("Tìm kiếm", true);
        find.setOnAction(event -> load());
        search.setAccessibleText(search.getPromptText());
        search.setPrefWidth(300);
        search.setOnAction(event -> load());
        exportCsv.setDisable(true);
        exportCsv.setOnAction(event -> exportVisibleRows());
        table.setPlaceholder(Ui.empty(tableStatus));
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        var selection = table.getSelectionModel().getSelectedItems();
        var selectedCount = Bindings.size(selection);
        var downloadReceipt = Ui.button("Xuất PDF biên lai", false);
        downloadReceipt.disableProperty().bind(selectedCount.isNotEqualTo(1));
        downloadReceipt.setOnAction(event -> ReceiptExporter.save(getScene().getWindow(), selection.getFirst()));

        var printing = new SimpleBooleanProperty();
        var printReceipts = Ui.button("In biên lai đã chọn", false);
        printReceipts.disableProperty().bind(selectedCount.isEqualTo(0).or(printing));
        printReceipts.setOnAction(event -> printReceipts(List.copyOf(selection), printing));
        var corrections = Ui.button(user.role() == Role.ACCOUNTANT
                ? "Xử lý phiếu thu" : "Lịch sử xử lý", false);
        corrections.disableProperty().bind(selectedCount.isNotEqualTo(1));
        corrections.setOnAction(event -> PaymentCorrectionDialog.show(
                getScene().getWindow(), services.collections(), user, selection.getFirst()));
        var toolbar = Ui.toolbar(search, find, exportCsv, downloadReceipt, printReceipts, corrections);
        if (user.role() == Role.RESIDENT) {
            var statement = Ui.button("Sao kê phí cả năm", false);
            statement.setOnAction(event -> exportAnnualStatement());
            toolbar.getChildren().add(statement);
        }
        toolbar.disableProperty().bind(loading);
        getChildren().add(Ui.tableCard(table, toolbar));
        configureTable();
        load();
    }

    private void exportAnnualStatement() {
        var owner = getScene().getWindow();
        int currentYear = java.time.Year.now(VIETNAM).getValue();
        var year = Ui.textField("YYYY");
        year.setText(Integer.toString(currentYear));
        year.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().matches("[0-9]{0,4}") ? change : null));
        var label = Ui.label("Năm sao kê", "bm-field-label");
        label.setLabelFor(year);
        var field = new VBox(8, label, year);
        field.getStyleClass().add("bm-field");
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(owner);
        dialog.setTitle("Sao kê phí cả năm");
        var submit = new ButtonType("Lưu PDF chưa ký", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(submit, ButtonType.CANCEL);
        String reportOrigin = System.getenv("BLUEMOON_REPORT_ORIGIN");
        if (reportOrigin != null && !reportOrigin.isBlank()) {
            var signed = new ButtonType("Mở trang tải PDF ký số", ButtonBar.ButtonData.OTHER);
            dialog.getDialogPane().getButtonTypes().add(signed);
            dialog.getDialogPane().lookupButton(signed).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
                event.consume();
                Ui.submitInBackground(dialog, signed, "Đang mở…", () -> {
                    URI address = URI.create(reportOrigin);
                    if (!"https".equals(address.getScheme()) || address.getHost() == null
                            || address.getUserInfo() != null) {
                        throw new IOException("Địa chỉ trang sao kê phải dùng HTTPS.");
                    }
                    if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                        throw new IOException("Mở địa chỉ sau bằng trình duyệt: " + address);
                    }
                    Desktop.getDesktop().browse(address);
                    return null;
                }, ignored -> {}, failure -> Ui.error("Không mở được trang sao kê", failure));
            });
        }
        dialog.getDialogPane().setContent(field);
        var action = dialog.getDialogPane().lookupButton(submit);
        action.disableProperty().bind(year.textProperty().length().isNotEqualTo(4));
        action.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            int selected = Integer.parseInt(year.getText());
            Ui.submitInBackground(dialog, submit, "Đang tải…", () -> {
                var rows = services.collections().annualStatement(user, selected);
                if (rows.isEmpty()) throw new IllegalArgumentException("Năm đã chọn chưa có giao dịch phí.");
                return rows;
            }, rows -> MonthlyReportExporter.saveResidentStatement(owner, selected, rows),
                    failure -> Ui.error("Không tải được sao kê", failure));
        });
        dialog.showAndWait();
    }

    private void configureTable() {
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        table.getColumns().add(Ui.textColumn("Ngày thu", 100, 112, payment -> payment.paidAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))));
        table.getColumns().add(Ui.textColumn("Căn hộ", 78, 90, PaymentRecord::apartmentCode));
        table.getColumns().add(Ui.textColumn("Khoản thu", 140, 170, PaymentRecord::feeName));
        table.getColumns().add(Ui.textColumn("Kỳ", 80, 95, PaymentRecord::period));
        var received = Ui.<PaymentRecord>moneyColumn("Số tiền nhận", PaymentRecord::amount);
        received.setPrefWidth(138);
        table.getColumns().add(received);
        var applied = Ui.<PaymentRecord>moneyColumn("Đã cấn trừ", PaymentRecord::appliedAmount);
        applied.setPrefWidth(120);
        table.getColumns().add(applied);
        var surplus = Ui.<PaymentRecord>moneyColumn("Nộp dư", payment -> payment.amount().subtract(payment.appliedAmount()));
        surplus.setPrefWidth(110);
        table.getColumns().add(surplus);
        table.getColumns().add(Ui.textColumn("Hình thức", 110, 125, payment -> payment.method() == PaymentMethod.CASH ? "Tiền mặt" : "Chuyển khoản"));
        table.getColumns().add(Ui.textColumn("Người nộp", 130, 150, PaymentRecord::payerName));
        table.getColumns().add(Ui.textColumn("Người liên hệ", 140, 180, PaymentRecord::householdName));
        table.getColumns().add(Ui.textColumn("Mã giao dịch", 120, 145, payment -> empty(payment.reference())));
        table.getColumns().add(Ui.textColumn("Ghi chú", 130, 190, payment -> empty(payment.note())));
        table.getColumns().add(Ui.textColumn("Người ghi nhận", 130, 160, PaymentRecord::recordedBy));
    }

    private void load() {
        String term = search.getText();
        loading.set(true);
        table.getSelectionModel().clearSelection();
        table.getItems().clear();
        tableStatus.setText("Đang tải lịch sử thu…");
        Ui.runInBackground(() -> services.collections().payments(user, term), rows -> {
            tableStatus.setText("Chưa có giao dịch phù hợp.");
            table.getItems().setAll(rows);
            exportCsv.setDisable(rows.isEmpty());
            loading.set(false);
        }, failure -> {
            tableStatus.setText("Không tải được lịch sử thu. Bấm Tìm kiếm để thử lại.");
            exportCsv.setDisable(true);
            loading.set(false);
        });
    }

    private static void printReceipts(List<PaymentRecord> payments, BooleanProperty printing) {
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                ReceiptExporter.print(payments);
                return null;
            }
        };
        task.setOnSucceeded(event -> printing.set(false));
        task.setOnFailed(event -> {
            printing.set(false);
            Ui.error("Không in được biên lai", task.getException());
        });
        printing.set(true);
        Thread.ofPlatform().daemon().name("bluemoon-receipt-print").start(task);
    }

    private void exportVisibleRows() {
        if (table.getItems().isEmpty()) return;
        DateTimeFormatter dateTime = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        List<List<String>> rows = table.getItems().stream().map(payment -> List.of(
                payment.paidAt().format(dateTime), payment.apartmentCode(), payment.householdName(),
                payment.payerName(), payment.feeName(), payment.period(), payment.amount().toPlainString(),
                payment.appliedAmount().toPlainString(), payment.amount().subtract(payment.appliedAmount()).toPlainString(),
                payment.method() == PaymentMethod.CASH ? "Tiền mặt" : "Chuyển khoản", empty(payment.reference()),
                empty(payment.note()), payment.recordedBy())).toList();
        CsvExporter.save(getScene().getWindow(), "Xuất lịch sử thu", "lich-su-thu.csv",
                List.of("Ngày thu", "Căn hộ", "Người liên hệ", "Người nộp", "Khoản thu", "Kỳ", "Số tiền nhận (VND)",
                        "Đã cấn trừ (VND)", "Nộp dư (VND)", "Hình thức", "Mã giao dịch", "Ghi chú", "Người ghi nhận"), rows);
    }

    private static String empty(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

}
