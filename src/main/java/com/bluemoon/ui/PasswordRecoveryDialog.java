package com.bluemoon.ui;

import com.bluemoon.recovery.RecoveryClient;
import com.bluemoon.service.AccountService;
import com.bluemoon.service.ContactInfo;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.UUID;
import java.util.concurrent.CompletionException;

final class PasswordRecoveryDialog {
    private final RecoveryClient client;
    private final Dialog<ButtonType> dialog = new Dialog<>();
    private final ButtonType next = new ButtonType("Gửi mã OTP", ButtonBar.ButtonData.OK_DONE);
    private final Button submit;
    private final Label error = Ui.label("", "inline-error");
    private final TextField nationalId = Ui.textField("CCCD hoặc CMND");
    private final TextField phone = Ui.textField("Số điện thoại đã xác minh");
    private final TextField otp = Ui.textField("Mã gồm 6 chữ số");
    private final PasswordField password = passwordField();
    private final PasswordField confirmation = passwordField();
    private UUID challenge;

    PasswordRecoveryDialog(Window owner, RecoveryClient client) {
        this.client = client;
        dialog.initOwner(owner);
        dialog.setTitle("Khôi phục mật khẩu");
        dialog.getDialogPane().setPrefWidth(460);
        dialog.getDialogPane().getButtonTypes().setAll(next, ButtonType.CANCEL);
        submit = (Button) dialog.getDialogPane().lookupButton(next);
        submit.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            error.setText("");
            if (challenge == null) request();
            else complete();
        });
        error.setWrapText(true);
        dialog.setHeaderText("Nhập thông tin đã xác minh với Ban quản trị");
        dialog.getDialogPane().setContent(new VBox(12, field("CCCD/CMND", nationalId),
                field("Số điện thoại", phone), error));
        dialog.setOnShown(event -> Platform.runLater(nationalId::requestFocus));
    }

    void show() {
        dialog.showAndWait();
    }

    private void request() {
        String id = nationalId.getText().strip();
        if (!id.matches("[0-9]{9}|[0-9]{12}")) {
            error.setText("CCCD/CMND phải gồm 9 hoặc 12 chữ số.");
            nationalId.requestFocus();
            return;
        }
        String recipient;
        try {
            recipient = ContactInfo.normalizePhone(phone.getText());
        } catch (IllegalArgumentException exception) {
            error.setText(exception.getMessage());
            phone.requestFocus();
            return;
        }
        submit.setDisable(true);
        client.request(id, recipient).whenComplete((requestedId, failure) -> Platform.runLater(() -> {
            if (!dialog.isShowing()) return;
            submit.setDisable(false);
            if (failure != null) {
                showFailure(failure);
                return;
            }
            challenge = requestedId;
            dialog.setHeaderText("Nhập mã OTP và mật khẩu mới");
            Label instructions = new Label("Nếu thông tin khớp, mã OTP sẽ được gửi qua SMS và có hiệu lực trong 5 phút. "
                    + "Nếu chưa nhận mã, hãy thử lại sau 5 phút hoặc liên hệ Ban quản trị.");
            instructions.setWrapText(true);
            submit.setText("Đặt lại mật khẩu");
            dialog.getDialogPane().setContent(new VBox(10, instructions, field("Mã OTP", otp),
                    field("Mật khẩu mới", password), field("Xác nhận mật khẩu", confirmation), error));
            dialog.getDialogPane().getScene().getWindow().sizeToScene();
            otp.requestFocus();
        }));
    }

    private void complete() {
        String code = otp.getText().strip();
        if (!code.matches("[0-9]{6}")) {
            error.setText("Nhập mã OTP gồm 6 chữ số.");
            otp.requestFocus();
            return;
        }
        String newPassword = password.getText();
        String confirm = confirmation.getText();
        try {
            AccountService.validatePassword(newPassword, confirm);
        } catch (IllegalArgumentException exception) {
            error.setText(exception.getMessage());
            return;
        }
        submit.setDisable(true);
        client.complete(challenge, code, newPassword, confirm).whenComplete((updated, failure) -> Platform.runLater(() -> {
            if (!dialog.isShowing()) return;
            submit.setDisable(false);
            if (failure != null) {
                showFailure(failure);
            } else if (updated) {
                password.clear();
                confirmation.clear();
                dialog.close();
                Ui.info("Đã đặt lại mật khẩu", "Đăng nhập bằng mật khẩu mới.");
            } else {
                error.setText("Mã không hợp lệ, đã hết hạn hoặc đã hết lượt thử. Bạn có thể yêu cầu mã mới sau 5 phút.");
                otp.selectAll();
                otp.requestFocus();
            }
        }));
    }

    private void showFailure(Throwable failure) {
        Throwable cause = failure instanceof CompletionException completion ? completion.getCause() : failure;
        error.setText(cause instanceof IllegalStateException ? cause.getMessage()
                : "Không kết nối được dịch vụ khôi phục. Vui lòng thử lại hoặc liên hệ Ban quản trị.");
    }

    private static VBox field(String name, TextField input) {
        Label label = Ui.label(name, "form-label");
        label.setLabelFor(input);
        return new VBox(4, label, input);
    }

    private static PasswordField passwordField() {
        PasswordField field = new PasswordField();
        field.getStyleClass().add("form-field");
        return field;
    }
}
