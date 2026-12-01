package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.Role;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;

final class TransactionsView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final javafx.scene.control.TextField search = Ui.textField("Tìm phiếu thu hoặc giao dịch");
    private final TableView<PaymentRecord> table = new TableView<>();
    private final javafx.scene.control.Button exportCsv = Ui.button("Xuất CSV", false);
    private final BooleanProperty loading = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("Chưa có giao dịch phù hợp.", "muted");

    TransactionsView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        var find = Ui.button("Tìm kiếm", true);
        find.setOnAction(event -> load());
        search.setOnAction(event -> load());
        exportCsv.setDisable(true);
        exportCsv.setOnAction(event -> exportVisibleRows());
        table.setPlaceholder(tableStatus);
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
        getChildren().addAll(Ui.pageHeader("Lịch sử thu", ""), toolbar, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        configureTable();
        load();
    }

    private void exportAnnualStatement() {
        var owner = getScene().getWindow();
        int currentYear = java.time.Year.now().getValue();
        var year = Ui.textField("YYYY");
        year.setText(Integer.toString(currentYear));
        year.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().matches("[0-9]{0,4}") ? change : null));
        var label = new Label("Năm sao kê");
        label.setLabelFor(year);
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(owner);
        dialog.setTitle("Sao kê phí cả năm");
        var submit = new ButtonType("Chọn tệp PDF", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(submit, ButtonType.CANCEL);
        dialog.getDialogPane().setContent(new VBox(8, label, year));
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
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Ngày thu", payment -> payment.paidAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))));
        table.getColumns().add(column("Căn hộ", PaymentRecord::apartmentCode));
        table.getColumns().add(column("Người liên hệ", PaymentRecord::householdName));
        table.getColumns().add(column("Người nộp", PaymentRecord::payerName));
        table.getColumns().add(column("Khoản thu", PaymentRecord::feeName));
        table.getColumns().add(column("Kỳ", PaymentRecord::period));
        table.getColumns().add(column("Số tiền nhận", payment -> Ui.money(payment.amount())));
        table.getColumns().add(column("Đã cấn trừ", payment -> Ui.money(payment.appliedAmount())));
        table.getColumns().add(column("Nộp dư", payment -> Ui.money(payment.amount().subtract(payment.appliedAmount()))));
        table.getColumns().add(column("Hình thức", payment -> payment.method() == PaymentMethod.CASH ? "Tiền mặt" : "Chuyển khoản"));
        table.getColumns().add(column("Mã giao dịch", payment -> empty(payment.reference())));
        table.getColumns().add(column("Ghi chú", payment -> empty(payment.note())));
        table.getColumns().add(column("Người ghi nhận", PaymentRecord::recordedBy));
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

    private static TableColumn<PaymentRecord, String> column(String title, Function<PaymentRecord, String> value) {
        TableColumn<PaymentRecord, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }
}
