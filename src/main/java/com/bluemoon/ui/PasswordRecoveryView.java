package com.bluemoon.ui;

import com.bluemoon.recovery.RecoveryClient;
import com.bluemoon.recovery.RecoveryService;
import com.bluemoon.service.AccountService;
import com.bluemoon.service.ContactInfo;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;

final class PasswordRecoveryView extends VBox {
    private final RecoveryClient client;
    private final Runnable backToLogin;
    private final Button submit = AuthLayout.primary("Gửi mã OTP");
    private final Label error = new Label();
    private final HBox errorAlert = AuthLayout.alert(error, true);
    private final VBox body = new VBox(16);
    private final TextField nationalId = AuthLayout.textField("CCCD hoặc CMND");
    private final TextField phone = AuthLayout.textField("Số điện thoại đã xác minh");
    private final TextField otp = AuthLayout.textField("Mã gồm 6 chữ số");
    private final PasswordField password = new PasswordField();
    private final PasswordField confirmation = new PasswordField();
    private final Label identityError = AuthLayout.fieldError(nationalId, new Label());
    private final Label phoneError = AuthLayout.fieldError(phone, new Label());
    private final Label otpError = AuthLayout.fieldError(otp, new Label());
    private final Label passwordError = AuthLayout.fieldError(password, new Label());
    private final Label confirmationError = AuthLayout.fieldError(confirmation, new Label());
    private final VBox identityField = withError(AuthLayout.field("CCCD/CMND", nationalId, "credit-card"), identityError);
    private final VBox phoneField = withError(AuthLayout.field("Số điện thoại", phone, "phone"), phoneError);
    private final VBox passwordField;
    private UUID challenge;

    PasswordRecoveryView(RecoveryClient client, Runnable backToLogin) {
        super(16);
        this.client = client;
        this.backToLogin = backToLogin;
        password.setPromptText("Nhập mật khẩu mới");
        passwordField = AuthLayout.field("Mật khẩu mới", password, "lock", true);
        passwordField.getChildren().add(AuthLayout.passwordRequirements(password));
        passwordField.getChildren().add(passwordError);
        var back = new Hyperlink("Quay lại đăng nhập", new FontIcon("fth-chevron-left"));
        back.getStyleClass().add("bm-link");
        back.setOnAction(event -> backToLogin.run());
        getChildren().addAll(back, body);
        AuthLayout.focusOnAttach(nationalId);
        nationalId.setOnAction(event -> phone.requestFocus());
        phone.setOnAction(event -> submit.fire());
        confirmation.setOnAction(event -> submit.fire());
        confirmation.setPromptText("Nhập lại mật khẩu mới");
        submit.setOnAction(event -> {
            for (Label message : List.of(error, identityError, phoneError, otpError, passwordError, confirmationError)) {
                message.setText("");
            }
            if (challenge == null) request();
            else complete();
        });
        showIdentityStep();
    }

    private void showIdentityStep() {
        challenge = null;
        otp.clear();
        password.clear();
        confirmation.clear();
        error.setText("");
        submit.setText(requestLabel());
        String help = client != null && client.isDemo()
                ? "Bản demo dùng mã cố định và không gửi SMS. Mã có hiệu lực trong 5 phút."
                : "Mã OTP được gửi qua SMS và có hiệu lực trong 5 phút.";
        showStep("Lấy lại mật khẩu", "Nhập CCCD/CMND và số điện thoại đã xác minh cho tài khoản cư dân.",
                identityField, phoneField, AuthLayout.alert(new Label(help), false));
    }

    private String requestLabel() {
        return client != null && client.isDemo() ? "Tiếp tục" : "Gửi mã OTP";
    }

    private void request() {
        String id = nationalId.getText().strip();
        if (!id.matches("[0-9]{9}|[0-9]{12}")) {
            identityError.setText("CCCD/CMND phải gồm 9 hoặc 12 chữ số.");
            nationalId.requestFocus();
            return;
        }
        String recipient;
        try {
            recipient = ContactInfo.normalizePhone(phone.getText());
        } catch (IllegalArgumentException exception) {
            phoneError.setText(exception.getMessage());
            phone.requestFocus();
            return;
        }
        if (client == null) {
            error.setText("Dịch vụ gửi mã xác minh chưa sẵn sàng. Vui lòng thử lại sau.");
            return;
        }
        body.setDisable(true);
        submit.setText(client.isDemo() ? "Đang xử lý…" : "Đang gửi mã OTP…");
        client.request(id, recipient).whenComplete((requestedId, failure) -> Platform.runLater(() -> {
            if (getScene() == null) return;
            body.setDisable(false);
            submit.setText(requestLabel());
            if (failure != null) {
                showFailure(failure);
                submit.requestFocus();
                return;
            }
            challenge = requestedId;
            nationalId.clear();
            phone.clear();
            String subtitle = client.isDemo() ? "Nhập mã demo " + RecoveryService.DEMO_OTP + " và chọn mật khẩu mới."
                    : "Nhập mã xác minh và chọn mật khẩu mới.";
            String resendHelp = "Bạn có thể yêu cầu mã mới sau 5 phút.";
            Label instructions = new Label(client.isDemo() ? resendHelp : "Kiểm tra tin nhắn SMS. " + resendHelp);
            otp.setOnAction(event -> AuthLayout.focusField(passwordField));
            password.setOnAction(event -> confirmation.requestFocus());
            submit.setText("Đặt lại mật khẩu");
            var again = new Hyperlink("Yêu cầu mã mới", new FontIcon("fth-refresh-cw"));
            again.getStyleClass().add("bm-link");
            again.setOnAction(event -> {
                showIdentityStep();
                nationalId.requestFocus();
            });
            showStep("Xác minh mã OTP", subtitle,
                    withError(AuthLayout.field("Mã OTP", otp, "hash"), otpError), passwordField,
                    withError(AuthLayout.field("Nhập lại mật khẩu mới", confirmation, "lock"), confirmationError),
                    AuthLayout.alert(instructions, false), again);
            otp.requestFocus();
        }));
    }

    private void complete() {
        String code = otp.getText().strip();
        if (!code.matches("[0-9]{6}")) {
            otpError.setText("Nhập mã OTP gồm 6 chữ số.");
            otp.requestFocus();
            return;
        }
        String newPassword = password.getText();
        String confirm = confirmation.getText();
        try {
            AccountService.validatePassword(newPassword, confirm);
        } catch (IllegalArgumentException exception) {
            if (AuthLayout.isConfirmationError(exception)) {
                confirmationError.setText(exception.getMessage());
                confirmation.requestFocus();
            } else {
                passwordError.setText(exception.getMessage());
                AuthLayout.focusField(passwordField);
            }
            return;
        }
        body.setDisable(true);
        submit.setText("Đang đặt lại mật khẩu…");
        client.complete(challenge, code, newPassword, confirm).whenComplete((updated, failure) -> Platform.runLater(() -> {
            if (getScene() == null) return;
            body.setDisable(false);
            submit.setText("Đặt lại mật khẩu");
            if (failure != null) {
                showFailure(failure);
                submit.requestFocus();
            } else if (updated) {
                otp.clear();
                password.clear();
                confirmation.clear();
                backToLogin.run();
                Ui.success("Đã đặt lại mật khẩu", "Đăng nhập bằng mật khẩu mới.");
            } else {
                otpError.setText("Mã không hợp lệ, đã hết hạn hoặc đã hết lượt thử. Bạn có thể yêu cầu mã mới sau 5 phút.");
                otp.selectAll();
                otp.requestFocus();
            }
        }));
    }

    private void showFailure(Throwable failure) {
        Throwable cause = failure instanceof CompletionException completion ? completion.getCause() : failure;
        String unavailable = client.isDemo()
                ? "Không xử lý được yêu cầu khôi phục mật khẩu. Vui lòng thử lại sau."
                : "Không kết nối được dịch vụ gửi mã xác minh. Vui lòng thử lại sau.";
        error.setText(cause instanceof IllegalStateException ? cause.getMessage() : unavailable);
    }

    private static VBox withError(VBox field, Label message) {
        field.getChildren().add(message);
        return field;
    }

    private void showStep(String title, String subtitle, Node... content) {
        body.getChildren().setAll(AuthLayout.formHeading(title, subtitle));
        body.getChildren().addAll(content);
        body.getChildren().addAll(errorAlert, submit);
    }
}
