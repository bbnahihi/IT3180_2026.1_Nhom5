package com.bluemoon.ui;

import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.PaymentCorrection;
import com.bluemoon.model.PaymentCorrection.Kind;
import com.bluemoon.service.CollectionService;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

final class PaymentCorrectionDialog {
    private static final DateTimeFormatter RECORDED_AT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private PaymentCorrectionDialog() {}

    static void show(Window owner, CollectionService service, AppUser user, PaymentRecord payment) {
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(owner);
        dialog.setTitle("Xử lý phiếu thu");
        dialog.setHeaderText("PT-" + payment.id() + " · " + payment.apartmentCode() + " · " + payment.feeName());
        var close = new ButtonType("Đóng", ButtonBar.ButtonData.CANCEL_CLOSE);
        var record = new ButtonType("Ghi xử lý", ButtonBar.ButtonData.OTHER);
        var pane = dialog.getDialogPane();
        pane.setPrefWidth(700);
        pane.getButtonTypes().add(close);
        if (user.role() == Role.ACCOUNTANT) pane.getButtonTypes().addFirst(record);
        var table = Ui.<PaymentCorrection>table();
        table.setPrefHeight(220);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Thao tác", value -> label(value.kind())));
        table.getColumns().add(column("Ngày hạch toán", value -> Ui.date(value.effectiveDate())));
        table.getColumns().add(Ui.moneyColumn("Thay đổi tiền thu", value -> value.cashDelta()));
        table.getColumns().add(Ui.moneyColumn("Thay đổi cấn trừ", value -> value.allocationDelta()));
        Label empty = Ui.label("", "muted");
        table.setPlaceholder(Ui.empty(empty));
        Label audit = Ui.label("Lý do xử lý", "bm-field-label");
        var recordedReason = new TextArea();
        recordedReason.setEditable(false);
        recordedReason.setWrapText(true);
        recordedReason.setPrefRowCount(3);
        recordedReason.getStyleClass().add("bm-input");
        recordedReason.setPromptText("Chọn một lần xử lý để xem lý do.");
        audit.setLabelFor(recordedReason);
        table.getSelectionModel().selectedItemProperty().addListener((ignored, previous, row) -> {
            audit.setText(row == null ? "Lý do xử lý" : "Lý do xử lý #" + row.id() + " · Tài khoản #"
                    + row.recordedBy() + " · " + row.recordedAt().format(RECORDED_AT));
            recordedReason.setText(row == null ? "" : row.reason());
            recordedReason.positionCaret(0);
        });
        var refresh = Ui.button("Làm mới", false);
        var export = Ui.button("Xuất CSV", false);
        export.disableProperty().bind(Bindings.isEmpty(table.getItems()));
        export.setOnAction(event -> CsvExporter.save(pane.getScene().getWindow(), "Xuất lịch sử xử lý phiếu thu",
                "xu-ly-phieu-thu-" + payment.id() + ".csv",
                List.of("Mã phiếu", "Mã xử lý", "Thao tác", "Ngày hạch toán", "Thay đổi tiền thu (VND)",
                        "Thay đổi cấn trừ (VND)", "Lý do", "Mã tài khoản", "Thời điểm ghi sổ"),
                table.getItems().stream().map(row -> List.of("PT-" + payment.id(), Long.toString(row.id()),
                        label(row.kind()), Ui.date(row.effectiveDate()), row.cashDelta().toPlainString(),
                        row.allocationDelta().toPlainString(), row.reason(), Long.toString(row.recordedBy()),
                        row.recordedAt().format(RECORDED_AT))).toList()));
        Node recordButton = pane.lookupButton(record);
        Runnable load = () -> {
            refresh.setDisable(true);
            if (recordButton != null) recordButton.setDisable(true);
            table.getItems().clear();
            empty.setText("Đang tải lịch sử xử lý…");
            Ui.runInBackground(() -> service.paymentCorrections(user, payment.id()), history -> {
                empty.setText("Phiếu thu chưa có lần xử lý nào.");
                table.getItems().setAll(history);
                if (!history.isEmpty()) table.getSelectionModel().selectFirst();
                if (recordButton != null) recordButton.setDisable(history.stream().anyMatch(value -> value.kind() == Kind.VOID));
                refresh.setDisable(false);
            }, failure -> {
                empty.setText("Không tải được lịch sử xử lý. Bấm Làm mới để thử lại.");
                refresh.setDisable(false);
            });
        };
        refresh.setOnAction(event -> load.run());
        if (recordButton != null) recordButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            if (record(pane.getScene().getWindow(), service, user, payment)) load.run();
        });
        pane.setContent(new VBox(10,
                Ui.label("Phiếu gốc " + Ui.money(payment.amount()) + " · Ngày thu " + Ui.date(payment.paidAt().toLocalDate()), "muted"),
                Ui.toolbar(refresh, export), table, new VBox(4, audit, recordedReason)));
        load.run();
        dialog.showAndWait();
    }

    private static boolean record(Window owner, CollectionService service, AppUser user, PaymentRecord payment) {
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(owner);
        dialog.setTitle("Ghi xử lý phiếu thu");
        dialog.setHeaderText("PT-" + payment.id() + " · " + payment.apartmentCode());
        var save = new ButtonType("Xác nhận ghi sổ", ButtonBar.ButtonData.OK_DONE);
        var pane = dialog.getDialogPane();
        pane.setPrefWidth(505);
        pane.getButtonTypes().setAll(save, ButtonType.CANCEL);
        ComboBox<Kind> kind = new ComboBox<>();
        kind.getItems().setAll(Kind.REFUND, Kind.VOID, Kind.ADJUSTMENT);
        kind.setValue(Kind.REFUND);
        kind.getStyleClass().add("bm-input");
        kind.setConverter(new StringConverter<>() {
            @Override public String toString(Kind value) { return value == null ? "" : label(value); }
            @Override public Kind fromString(String value) { return null; }
        });
        var amount = Ui.textField("Số nguyên VND");
        var date = Ui.datePicker(LocalDate.now(VIETNAM));
        date.setEditable(false);
        date.getStyleClass().add("bm-input");
        var reason = new TextArea();
        reason.getStyleClass().add("bm-input");
        reason.setPrefRowCount(3);
        reason.setWrapText(true);
        var hint = Ui.label("", "muted");
        hint.setWrapText(true);
        var feedback = Ui.label("", "inline-error");
        feedback.setWrapText(true);
        feedback.visibleProperty().bind(feedback.textProperty().isNotEmpty());
        feedback.managedProperty().bind(feedback.visibleProperty());
        var amountField = field("Số tiền (VND)", amount);
        var dateField = field("Ngày đã hoàn tiền", date);
        Runnable update = () -> {
            amountField.setVisible(kind.getValue() != Kind.VOID);
            dateField.setVisible(kind.getValue() == Kind.REFUND);
            hint.setText(switch (kind.getValue()) {
                case REFUND -> "Ghi số tiền thực tế đã trả cho cư dân. Số tiền được trừ khỏi phần nộp trước còn lại trước khi giảm phần đã cấn trừ.";
                case VOID -> "Đảo toàn bộ phiếu ghi sai về ngày thu ban đầu. Phiếu gốc và lịch sử xử lý vẫn được lưu.";
                case ADJUSTMENT -> "Nhập số dương để dùng tiền nộp trước của phiếu cho khoản thu này. Nhập số âm để chuyển phần đã cấn trừ về tiền nộp trước.";
            });
            feedback.setText("");
        };
        amountField.managedProperty().bind(amountField.visibleProperty());
        dateField.managedProperty().bind(dateField.visibleProperty());
        kind.valueProperty().addListener((ignored, previous, value) -> update.run());
        update.run();
        pane.setContent(new VBox(10, field("Thao tác", kind), hint, amountField, dateField, field("Lý do", reason), feedback));
        String key = UUID.randomUUID().toString();
        pane.lookupButton(save).addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            Kind selected = kind.getValue();
            String entered = amount.getText().strip();
            if (selected != Kind.VOID && !entered.matches("[+-]?[0-9]{1,15}")) {
                feedback.setText("Nhập số tiền nguyên theo VND.");
                return;
            }
            if (reason.getText().isBlank() || reason.getText().strip().length() > 500) {
                feedback.setText("Nhập lý do từ 1 đến 500 ký tự.");
                return;
            }
            var request = new PaymentCorrection.Request(selected, selected == Kind.VOID ? null : new BigDecimal(entered),
                    selected == Kind.REFUND ? date.getValue() : null, reason.getText(), key);
            feedback.setText("");
            Ui.submitInBackground(dialog, save, "Đang ghi sổ…", () -> service.correctPayment(user, payment.id(), request),
                    ignored -> {}, failure -> feedback.setText(failure instanceof IllegalArgumentException
                            || failure instanceof IllegalStateException || failure instanceof SecurityException
                            ? failure.getMessage() : "Chưa xác nhận được kết quả. Giữ nguyên thông tin rồi thử lại."));
        });
        return dialog.showAndWait().filter(save::equals).isPresent();
    }

    private static String label(Kind kind) {
        return switch (kind) {
            case REFUND -> "Hoàn tiền";
            case VOID -> "Hủy phiếu";
            case ADJUSTMENT -> "Điều chỉnh cấn trừ";
        };
    }

    private static VBox field(String title, Node input) {
        Label label = Ui.label(title, "bm-field-label");
        label.setLabelFor(input);
        return new VBox(4, label, input);
    }

    private static TableColumn<PaymentCorrection, String> column(String title, Function<PaymentCorrection, String> value) {
        var column = new TableColumn<PaymentCorrection, String>(title);
        column.setCellValueFactory(entry -> new ReadOnlyStringWrapper(value.apply(entry.getValue())));
        return column;
    }
}
