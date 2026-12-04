package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.recovery.RecoveryClient;
import com.bluemoon.service.AccountLockedException;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.function.Consumer;

final class LoginView extends StackPane {
    private final AppServices services;
    private final Consumer<AppUser> onLogin;
    private final AuthLayout layout;
    private final Label footer = AuthLayout.wrapped("Tài khoản do Ban quản trị chung cư BlueMoon cấp.\n"
            + "Hãy đổi mật khẩu sau lần đăng nhập đầu tiên.", "bm-auth-foot");

    LoginView(AppServices services, Consumer<AppUser> onLogin, Button themeSwitch) {
        this.services = services;
        this.onLogin = onLogin;

        themeSwitch.getStyleClass().setAll("button", "bm-btn", "bm-ghost", "bm-sm");
        Label contact = Ui.label("Liên hệ Ban quản trị", "bm-strong");
        HBox header = new HBox(8, Ui.label("Cần hỗ trợ?", "bm-muted"), contact, themeSwitch);
        header.setAlignment(Pos.CENTER_RIGHT);
        layout = new AuthLayout(AuthLayout.Screen.LOGIN, loginForm(), header, footer);
        getChildren().add(layout);
    }

    private VBox loginForm() {
        TextField identifier = AuthLayout.textField("Nhập email hoặc số điện thoại");
        AuthLayout.focusOnAttach(identifier);
        PasswordField password = new PasswordField();
        password.setPromptText("Nhập mật khẩu");
        Label error = new Label();
        Button submit = AuthLayout.primary("Đăng nhập");
        submit.setOnAction(event -> signIn(identifier.getText(), password.getText(), submit, error));
        password.setOnAction(event -> submit.fire());
        VBox passwordField = AuthLayout.field("Mật khẩu", password, "lock", true);
        identifier.setOnAction(event -> AuthLayout.focusField(passwordField));

        Hyperlink forgotPassword = new Hyperlink("Quên mật khẩu?");
        forgotPassword.getStyleClass().add("bm-link");
        forgotPassword.focusedProperty().addListener((observable, previous, focused) ->
                forgotPassword.setStyle(focused ? "-fx-underline: true;" : ""));
        forgotPassword.setOnAction(event -> showForgotPassword());
        HBox options = new HBox(forgotPassword);
        options.setAlignment(Pos.CENTER_RIGHT);
        identifier.disableProperty().bind(submit.disableProperty());
        passwordField.disableProperty().bind(submit.disableProperty());
        forgotPassword.disableProperty().bind(submit.disableProperty());

        return new VBox(16, AuthLayout.formHeading("Đăng nhập",
                "Chào mừng trở lại! Đăng nhập để xem và quản lý thu phí chung cư BlueMoon."),
                AuthLayout.field("Email hoặc số điện thoại", identifier, "user"), passwordField,
                options, AuthLayout.alert(error, true), submit);
    }

    private void signIn(String identifier, String password, Button submit, Label error) {
        error.setText("");
        submit.setDisable(true);
        submit.setText("Đang đăng nhập…");
        Ui.runInBackground(() -> services.auth().login(identifier, password), user -> {
            if (user != null) {
                onLogin.accept(user);
                return;
            }
            loginFailed(submit, error, "Email, số điện thoại hoặc mật khẩu chưa đúng. Vui lòng kiểm tra lại.");
        }, failure -> loginFailed(submit, error, failure instanceof AccountLockedException
                ? failure.getMessage()
                : "Không thể đăng nhập lúc này. Vui lòng thử lại."));
    }

    private static void loginFailed(Button submit, Label error, String message) {
        error.setText(message);
        submit.setText("Đăng nhập");
        submit.setDisable(false);
    }

    private void showForgotPassword() {
        var form = new PasswordRecoveryView(RecoveryClient.configured(),
                () -> layout.show(AuthLayout.Screen.LOGIN, loginForm(), footer));
        layout.show(AuthLayout.Screen.RECOVERY, form, null);
    }
}
