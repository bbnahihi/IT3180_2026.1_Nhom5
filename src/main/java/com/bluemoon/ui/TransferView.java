package com.bluemoon.ui;

import com.google.zxing.WriterException;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.TransferSubmission;
import com.bluemoon.model.TransferSubmission.Status;
import com.bluemoon.service.TransferService;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextInputControl;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;

final class TransferView extends VBox {
    private final TransferService service;
    private final AppUser user;
    private final TableView<TransferSubmission> table = new TableView<>();
    private final ComboBox<String> statusFilter = new ComboBox<>();
    private final SimpleBooleanProperty loading = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("", "muted");
    private List<TransferSubmission> submissions = List.of();

    TransferView(TransferService service, AppUser user) {
        this.service = service;
        this.user = user;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        boolean canReview = user.role() == Role.ACCOUNTANT;
        var refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        refresh.disableProperty().bind(loading);
        statusFilter.getItems().setAll("Tất cả", label(Status.PENDING), label(Status.CONFIRMED), label(Status.REJECTED));
        statusFilter.getStyleClass().add("form-field");
        statusFilter.setAccessibleText("Lọc theo trạng thái");
        statusFilter.setValue(canReview ? label(Status.PENDING) : "Tất cả");
        statusFilter.setOnAction(event -> applyFilter());
        getChildren().addAll(Ui.pageHeader(canReview ? "Đối chiếu chuyển khoản" : "Chuyển khoản của căn hộ",
                        canReview ? "Kiểm tra mã, ngày và số tiền trên sao kê trước khi xác nhận."
                                : "Báo chuyển khoản từ bảng kê phải thu. Công nợ cập nhật sau khi kế toán xác nhận."),
                Ui.toolbar(statusFilter, refresh), table);
        VBox.setVgrow(table, Priority.ALWAYS);
        table.setPlaceholder(tableStatus);
        table.setSelectionModel(null);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Căn hộ", TransferSubmission::apartmentCode));
        table.getColumns().add(column("Khoản thu", row -> row.feeName() + " · " + row.period()));
        table.getColumns().add(column("Người chuyển", TransferSubmission::payerName));
        table.getColumns().add(column("Ngày chuyển", row -> Ui.date(row.transferredOn())));
        table.getColumns().add(column("Số tiền", row -> Ui.money(row.amount())));
        table.getColumns().add(column("Mã giao dịch", TransferSubmission::reference));
        table.getColumns().add(column("Trạng thái", row -> label(row.status())));
        table.getColumns().add(column("Lý do từ chối", row -> row.reviewNote() == null ? "" : row.reviewNote()));
        if (canReview) {
            var review = Ui.<TransferSubmission>actionColumn("Thao tác", row -> {
                if (row.status() != Status.PENDING) return new Label(row.paymentId() == null ? "" : "Phiếu #" + row.paymentId());
                Button button = Ui.button("Đối chiếu", true);
                button.setOnAction(event -> review(row));
                return button;
            });
            table.getColumns().add(review);
        }
        load();
    }

    static void submit(Window owner, TransferService service, AppUser resident, ChargeSummary charge) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Báo chuyển khoản tiện ích");
        dialog.setHeaderText(charge.feeName() + " · " + charge.period() + " · " + charge.apartmentCode());
        ButtonType send = new ButtonType("Gửi đối chiếu", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(send, ButtonType.CANCEL);
        var payer = Ui.textField("Tên hiển thị trên giao dịch");
        payer.setText(resident.displayName());
        var amount = Ui.textField("Số tiền đã chuyển (VND)");
        amount.setText(charge.balance().toPlainString());
        var reference = Ui.textField("Mã giao dịch trên sao kê hoặc ứng dụng ngân hàng");
        DatePicker date = new DatePicker(LocalDate.now());
        date.setEditable(false);
        date.setAccessibleText("Ngày chuyển khoản");
        var dateLabel = Ui.label("Ngày chuyển", "form-label");
        dateLabel.setLabelFor(date);
        Label error = Ui.label("", "inline-error");
        error.setWrapText(true);
        Label instructions = new Label("Sau khi chuyển tiền, nhập thông tin thực tế để kế toán đối chiếu. "
                + "Còn phải nộp " + Ui.money(charge.balance()) + ".");
        instructions.setWrapText(true);
        Label bank = Ui.label(FeeNoticePrinter.bankInformation(), "muted");
        bank.setWrapText(true);
        dialog.getDialogPane().setPrefWidth(500);
        VBox content = new VBox(10, bank,
                Ui.label("Nội dung chuyển khoản " + PaymentQr.reference(charge.id()), "muted"));
        PaymentQr.configured().filter(qr -> PaymentQr.supportsAmount(charge.balance())).ifPresent(qr -> {
            Button showQr = Ui.button("Xem mã QR", false);
            showQr.setOnAction(event -> showPaymentQr(dialog.getDialogPane().getScene().getWindow(), charge, qr));
            content.getChildren().add(showQr);
        });
        content.getChildren().addAll(instructions, field("Tên người chuyển", payer), field("Số tiền đã chuyển (VND)", amount),
                new HBox(12, dateLabel, date), field("Mã giao dịch ngân hàng", reference), error);
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().lookupButton(send).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            String value = amount.getText().strip();
            if (!value.matches("[0-9]{1,15}")) {
                error.setText("Nhập số tiền nguyên, ví dụ 100000.");
                return;
            }
            var transferred = new BigDecimal(value);
            var transferredOn = date.getValue();
            String payerName = payer.getText();
            String bankReference = reference.getText();
            error.setText("");
            Ui.submitInBackground(dialog, send, "Đang gửi đối chiếu…", () -> {
                service.submit(resident, charge.id(), transferred, payerName, transferredOn, bankReference);
                return null;
            }, ignored -> {}, failure -> error.setText(
                    failure instanceof IllegalArgumentException || failure instanceof SecurityException
                            ? failure.getMessage() : "Không gửi được thông tin chuyển khoản. Vui lòng thử lại."));
        });
        if (dialog.showAndWait().filter(send::equals).isPresent()) {
            Ui.info("Đã gửi đối chiếu", "Xem trạng thái trong mục Chuyển khoản của căn hộ.");
        }
    }

    private static void showPaymentQr(Window owner, ChargeSummary charge, PaymentQr qr) {
        ImageView image = new ImageView();
        try {
            image.setImage(qr.image(charge.id(), charge.balance()));
        } catch (WriterException exception) {
            Ui.error("Không tạo được mã QR", exception);
            return;
        }
        image.setAccessibleText("Mã QR chuyển khoản " + PaymentQr.reference(charge.id()));
        Label recipient = new Label(FeeNoticePrinter.bankInformation());
        recipient.setWrapText(true);
        Label transfer = new Label(Ui.money(charge.balance()) + " · Nội dung " + PaymentQr.reference(charge.id()));
        Label instructions = new Label("Quét bằng ứng dụng ngân hàng rồi kiểm tra người nhận và số tiền trước khi chuyển.");
        instructions.setWrapText(true);
        ButtonType close = new ButtonType("Đóng", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert dialog = new Alert(Alert.AlertType.NONE, "", close);
        dialog.initOwner(owner);
        dialog.setTitle("Mã QR chuyển khoản");
        dialog.setHeaderText(charge.apartmentCode() + " · " + charge.feeName() + " · " + charge.period());
        VBox content = new VBox(10, image, recipient, transfer, instructions);
        content.setAlignment(javafx.geometry.Pos.CENTER);
        dialog.getDialogPane().setPrefWidth(420);
        dialog.getDialogPane().setContent(content);
        dialog.showAndWait();
    }

    private void load() {
        loading.set(true);
        submissions = List.of();
        table.getItems().clear();
        tableStatus.setText("Đang tải chuyển khoản…");
        Ui.runInBackground(() -> service.list(user), rows -> {
            submissions = rows;
            tableStatus.setText("Không có chuyển khoản phù hợp.");
            applyFilter();
            loading.set(false);
        }, failure -> {
            tableStatus.setText("Không tải được chuyển khoản. Bấm Làm mới để thử lại.");
            loading.set(false);
        });
    }

    private void applyFilter() {
        String filter = statusFilter.getValue();
        table.getItems().setAll(submissions.stream().filter(row -> "Tất cả".equals(filter) || label(row.status()).equals(filter)).toList());
    }

    private void review(TransferSubmission row) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle("Đối chiếu chuyển khoản");
        dialog.setHeaderText(row.apartmentCode() + " · " + row.feeName() + " · " + row.period());
        var approve = new ButtonType("Đã đối chiếu và xác nhận", ButtonBar.ButtonData.OK_DONE);
        var reject = new ButtonType("Từ chối", ButtonBar.ButtonData.OTHER);
        dialog.getDialogPane().getButtonTypes().setAll(approve, reject, ButtonType.CANCEL);
        var reason = new TextArea();
        reason.setPrefRowCount(2);
        reason.setWrapText(true);
        var error = Ui.label("", "inline-error");
        error.setWrapText(true);
        dialog.getDialogPane().setPrefWidth(500);
        dialog.getDialogPane().setContent(new VBox(10,
                Ui.label(Ui.money(row.amount()) + " · " + Ui.date(row.transferredOn()) + " · " + row.payerName(), "section-title"),
                Ui.label("Mã giao dịch " + row.reference(), "muted"), field("Lý do nếu từ chối", reason), error));
        for (ButtonType action : List.of(approve, reject)) {
            dialog.getDialogPane().lookupButton(action).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
                event.consume();
                String rejectionReason = reason.getText();
                error.setText("");
                Ui.submitInBackground(dialog, action, "Đang cập nhật…", () -> {
                    if (action == approve) service.confirm(user, row.id());
                    else service.reject(user, row.id(), rejectionReason);
                    return null;
                }, ignored -> {}, failure -> error.setText(failure instanceof IllegalArgumentException
                        ? failure.getMessage() : "Không cập nhật được giao dịch. Vui lòng thử lại."));
            });
        }
        if (dialog.showAndWait().filter(action -> action == approve || action == reject).isPresent()) load();
    }

    private static VBox field(String name, TextInputControl input) {
        var label = Ui.label(name, "form-label");
        label.setLabelFor(input);
        return new VBox(4, label, input);
    }

    private static String label(Status status) {
        return switch (status) {
            case PENDING -> "Chờ xác nhận";
            case CONFIRMED -> "Đã xác nhận";
            case REJECTED -> "Bị từ chối";
        };
    }

    private static TableColumn<TransferSubmission, String> column(String title, Function<TransferSubmission, String> value) {
        var column = new TableColumn<TransferSubmission, String>(title);
        column.setCellValueFactory(row -> new ReadOnlyStringWrapper(value.apply(row.getValue())));
        return column;
    }
}
