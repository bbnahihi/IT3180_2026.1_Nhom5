package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.service.AccountLockedException;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.function.Consumer;

final class LoginView extends StackPane {
    private final AppServices services;
    private final Consumer<AppUser> onLogin;

    LoginView(AppServices services, Consumer<AppUser> onLogin, Button themeSwitch) {
        this.services = services;
        this.onLogin = onLogin;
        getStyleClass().add("login-background");
        VBox panel = loginPanel(themeSwitch);
        panel.setMaxWidth(440);
        panel.setMaxHeight(Region.USE_PREF_SIZE);
        panel.getStyleClass().add("login-card");
        getChildren().add(panel);
        StackPane.setAlignment(panel, Pos.CENTER);
        StackPane.setMargin(panel, new Insets(20));
    }

    private VBox loginPanel(Button themeSwitch) {
        VBox panel = new VBox(16);
        panel.setAlignment(Pos.CENTER_LEFT);
        panel.setPadding(new Insets(36));
        HBox logo = new HBox(10, new MoonMark(), new Label("BlueMoon"), Ui.spacer(), themeSwitch);
        logo.setAlignment(Pos.CENTER_LEFT);
        logo.getStyleClass().add("login-logo");
        Label title = new Label("Đăng nhập");
        title.getStyleClass().add("page-title");
        TextField identifier = Ui.textField("Email hoặc số điện thoại");
        identifier.sceneProperty().addListener((observable, oldScene, scene) -> {
            if (scene != null) Platform.runLater(identifier::requestFocus);
        });
        Label identifierLabel = new Label("Email hoặc số điện thoại");
        identifierLabel.getStyleClass().add("form-label");
        identifierLabel.setLabelFor(identifier);
        PasswordField password = new PasswordField();
        password.setPromptText("Mật khẩu");
        password.getStyleClass().add("form-field");
        Label passwordLabel = new Label("Mật khẩu");
        passwordLabel.getStyleClass().add("form-label");
        passwordLabel.setLabelFor(password);
        Label error = new Label();
        error.getStyleClass().add("inline-error");
        error.setWrapText(true);
        Button submit = Ui.button("Đăng nhập", true);
        submit.setMaxWidth(Double.MAX_VALUE);
        submit.setDefaultButton(true);
        submit.setOnAction(event -> signIn(identifier.getText(), password.getText(), submit, error));
        identifier.setOnAction(event -> password.requestFocus());
        password.setOnAction(event -> submit.fire());
        Hyperlink forgotPassword = new Hyperlink("Quên mật khẩu?");
        forgotPassword.setOnAction(event -> showForgotPassword());
        identifier.disableProperty().bind(submit.disableProperty());
        password.disableProperty().bind(submit.disableProperty());
        forgotPassword.disableProperty().bind(submit.disableProperty());

        panel.getChildren().addAll(logo, title, identifierLabel, identifier,
                passwordLabel, password, forgotPassword, error, submit);
        return panel;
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
        var recovery = com.bluemoon.recovery.RecoveryClient.configured();
        if (recovery == null) {
            Ui.info("Quên mật khẩu", "Liên hệ Ban quản trị để xác minh danh tính và được cấp lại mật khẩu.");
            return;
        }
        new PasswordRecoveryDialog(getScene().getWindow(), recovery).show();
    }
}
