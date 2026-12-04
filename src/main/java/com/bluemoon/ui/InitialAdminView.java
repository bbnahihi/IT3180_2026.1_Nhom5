package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.service.AccountService;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.function.Consumer;

final class InitialAdminView extends StackPane {
    private final AccountService accounts;
    private final Consumer<AppUser> onCreated;
    private final TextField username = AuthLayout.textField("Tên đăng nhập");
    private final TextField displayName = AuthLayout.textField("Tên hiển thị");
    private final TextField email = AuthLayout.textField("Email");
    private final TextField phone = AuthLayout.textField("Số điện thoại");
    private final PasswordField password = new PasswordField();
    private final PasswordField confirmation = new PasswordField();
    private final Label error = new Label();
    private final Label confirmationError = new Label();

    InitialAdminView(AccountService accounts, Consumer<AppUser> onCreated) {
        this.accounts = accounts;
        this.onCreated = onCreated;

        AuthLayout.focusOnAttach(username);
        password.setPromptText("Nhập mật khẩu");
        confirmation.setPromptText("Nhập lại mật khẩu");
        var create = AuthLayout.primary("Tạo tài khoản và bắt đầu");
        create.setOnAction(event -> createAccount());
        confirmation.setOnAction(event -> create.fire());

        VBox heading = AuthLayout.formHeading("Tạo tài khoản Ban quản trị",
                "Cơ sở dữ liệu chưa có tài khoản nào. Tạo tài khoản quản trị đầu tiên để bắt đầu thiết lập chung cư.");
        Label setup = Ui.label("Thiết lập lần đầu", "bm-pill");
        setup.getStyleClass().add("info");
        heading.getChildren().add(0, setup);

        VBox passwordField = AuthLayout.field("Mật khẩu", password, "lock");
        passwordField.getChildren().add(AuthLayout.passwordRequirements(password));
        VBox confirmationField = AuthLayout.field("Nhập lại mật khẩu", confirmation, "lock");
        confirmationField.getChildren().add(AuthLayout.fieldError(confirmation, confirmationError));
        password.textProperty().addListener((observable, oldValue, newValue) -> confirmationError.setText(""));
        confirmation.textProperty().addListener((observable, oldValue, newValue) -> confirmationError.setText(""));
        VBox form = new VBox(16, heading, AuthLayout.field("Tên đăng nhập", username, "user"),
                AuthLayout.field("Tên hiển thị", displayName, null),
                pair(AuthLayout.field("Email", email, "mail"), AuthLayout.field("Số điện thoại", phone, "phone")),
                pair(passwordField, confirmationField), AuthLayout.alert(error, true), create);
        getChildren().add(new AuthLayout(AuthLayout.Screen.FIRST_ADMIN, form, null, null));
    }

    private static GridPane pair(VBox left, VBox right) {
        GridPane row = new GridPane();
        row.setHgap(14);
        row.getColumnConstraints().setAll(AuthLayout.halfWidth(), AuthLayout.halfWidth());
        row.addRow(0, left, right);
        return row;
    }

    private void createAccount() {
        error.setText("");
        confirmationError.setText("");
        try {
            AppUser user = accounts.createInitialAdmin(username.getText(), displayName.getText(),
                    email.getText(), phone.getText(), password.getText(), confirmation.getText());
            onCreated.accept(user);
        } catch (Exception exception) {
            String message = exception.getMessage();
            if (AuthLayout.isConfirmationError(exception)) {
                confirmationError.setText(message);
                confirmation.requestFocus();
            } else {
                error.setText(message == null ? "Không tạo được tài khoản quản trị." : message);
            }
        }
    }
}
