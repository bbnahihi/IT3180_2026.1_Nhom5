package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.PasswordResetEvent;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Domain.UserAccount;
import com.bluemoon.model.RoleLabels;
import com.bluemoon.service.AccountLockedException;
import com.bluemoon.service.SessionExpiredException;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.function.Function;

final class AccountView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final TableView<UserAccount> table = Ui.table();
    private final Label tableStatus = Ui.label("", "muted");
    private final SimpleBooleanProperty busy = new SimpleBooleanProperty();

    AccountView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        var create = Ui.button("Tạo tài khoản", true);
        create.setOnAction(event -> create());
        var refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        var toolbar = Ui.toolbar(refresh, create);
        toolbar.disableProperty().bind(busy);
        table.disableProperty().bind(busy);
        getChildren().addAll(Ui.pageHeader("Tài khoản", ""), toolbar, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        table.setPlaceholder(Ui.empty(tableStatus));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setSelectionModel(null);
        table.getColumns().add(column("Tên hiển thị", UserAccount::displayName));
        table.getColumns().add(column("Tên tài khoản", UserAccount::username));
        table.getColumns().add(column("Email", account -> account.email() == null ? "" : account.email()));
        table.getColumns().add(column("Số điện thoại", account -> account.phone() == null ? "" : account.phone()));
        table.getColumns().add(column("Vai trò", account -> roleName(account.role())));
        table.getColumns().add(column("Trạng thái", account -> !account.active() ? "Đã khóa" :
                account.loginLocked() ? "Tạm khóa" : "Đang hoạt động"));
        var actions = Ui.<UserAccount>actionColumn("Thao tác", account -> {
            var reset = new MenuItem("Cấp lại mật khẩu");
            reset.setDisable(!account.active() || account.id() == user.id());
            reset.setOnAction(event -> resetPassword(account));
            boolean self = account.id() == user.id();
            var access = new MenuItem(accessAction(account));
            access.setDisable(self);
            access.setOnAction(event -> manage(account, false));
            var role = new MenuItem("Đổi vai trò");
            role.setDisable(self);
            role.setOnAction(event -> manage(account, true));
            var history = new MenuItem("Lịch sử cấp lại mật khẩu");
            history.setOnAction(event -> showResetHistory(account));
            var menu = new MenuButton("Thao tác", null, access, role, reset, history);
            if (account.role() == Role.RESIDENT) {
                var verify = new MenuItem(account.recoveryVerified() ? "Xác minh lại số nhận OTP" : "Xác minh số nhận OTP");
                verify.setDisable(!account.active() || account.phone() == null);
                verify.setOnAction(event -> setRecoveryPhone(account, true));
                var revoke = new MenuItem("Hủy xác minh số nhận OTP");
                revoke.setOnAction(event -> setRecoveryPhone(account, false));
                menu.getItems().addAll(verify, revoke);
            }
            return menu;
        });
        actions.setMinWidth(150);
        table.getColumns().add(actions);
        load();
    }

    private void load() {
        if (busy.get()) return;
        busy.set(true);
        table.getItems().clear();
        tableStatus.setText("Đang tải tài khoản…");
        Ui.runInBackground(() -> services.accounts().list(user), accounts -> {
            tableStatus.setText("Chưa có tài khoản.");
            table.getItems().setAll(accounts);
            busy.set(false);
        }, failure -> {
            tableStatus.setText("Không tải được danh sách tài khoản. Bấm Làm mới để thử lại.");
            busy.set(false);
        });
    }

    private void create() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Tạo tài khoản");
        dialog.setHeaderText("Thông tin đăng nhập và phân quyền");
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Tạo tài khoản", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);
        var displayName = Ui.textField("Họ và tên");
        var username = Ui.textField("Tên đăng nhập");
        var email = Ui.textField("Email");
        var phone = Ui.textField("Số điện thoại");
        var role = rolePicker();
        role.setValue(Role.ACCOUNTANT);
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        var apartment = apartmentPicker(role, saveButton);
        var password = new PasswordField();
        password.setPromptText("Mật khẩu");
        password.getStyleClass().add("bm-input");
        var confirmation = new PasswordField();
        confirmation.setPromptText("Nhập lại mật khẩu");
        confirmation.getStyleClass().add("bm-input");
        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Tên hiển thị", displayName);
        addRow(form, 1, "Tên đăng nhập", username);
        addRow(form, 2, "Email", email);
        addRow(form, 3, "Số điện thoại", phone);
        addRow(form, 4, "Vai trò", role);
        addRow(form, 5, "Căn hộ", apartment);
        addRow(form, 6, "Mật khẩu", password);
        addRow(form, 7, "Xác nhận mật khẩu", confirmation);
        Label error = Ui.label("", "inline-error");
        error.setWrapText(true);
        dialog.getDialogPane().setContent(new VBox(10, form, error));
        dialog.getDialogPane().setMinWidth(500);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            String enteredUsername = username.getText();
            String enteredDisplayName = displayName.getText();
            Role enteredRole = role.getValue();
            Apartment selectedApartment = apartment.getValue();
            Long apartmentId = selectedApartment == null ? null : selectedApartment.id();
            String enteredEmail = email.getText();
            String enteredPhone = phone.getText();
            String enteredPassword = password.getText();
            String enteredConfirmation = confirmation.getText();
            error.setText("");
            Ui.submitInBackground(dialog, save, "Đang tạo tài khoản…", () -> {
                services.accounts().create(user, enteredUsername, enteredDisplayName, enteredRole, apartmentId,
                        enteredEmail, enteredPhone, enteredPassword, enteredConfirmation);
                return null;
            }, ignored -> {}, failure -> error.setText(message(failure,
                    "Không tạo được tài khoản. Vui lòng thử lại.")));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load();
    }

    private void resetPassword(UserAccount account) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Cấp lại mật khẩu");
        dialog.setHeaderText("Xác minh danh tính trước khi cấp lại mật khẩu cho "
                + account.displayName() + " (" + account.username() + ").");
        dialog.initOwner(getScene().getWindow());
        ButtonType reset = new ButtonType("Cấp lại mật khẩu", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(reset, ButtonType.CANCEL);
        var current = new PasswordField();
        var password = new PasswordField();
        var confirmation = new PasswordField();
        current.getStyleClass().add("bm-input");
        password.getStyleClass().add("bm-input");
        confirmation.getStyleClass().add("bm-input");
        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Mật khẩu quản trị hiện tại", current);
        addRow(form, 1, "Mật khẩu mới", password);
        addRow(form, 2, "Xác nhận mật khẩu mới", confirmation);
        Label error = Ui.label("", "inline-error");
        error.setWrapText(true);
        dialog.getDialogPane().setContent(new VBox(10, form, error));
        dialog.getDialogPane().setMinWidth(500);
        long accountId = account.id();
        dialog.getDialogPane().lookupButton(reset).addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            String enteredCurrent = current.getText();
            String enteredPassword = password.getText();
            String enteredConfirmation = confirmation.getText();
            error.setText("");
            Ui.submitInBackground(dialog, reset, "Đang cấp lại mật khẩu…", () -> {
                services.accounts().resetPassword(user, accountId, enteredCurrent, enteredPassword, enteredConfirmation);
                return null;
            }, ignored -> {}, failure -> error.setText(message(failure,
                    "Không cấp lại được mật khẩu. Vui lòng thử lại.")));
        });
        if (dialog.showAndWait().filter(reset::equals).isPresent()) {
            load();
            Ui.info("Đã cấp lại mật khẩu", "Yêu cầu người dùng đổi mật khẩu sau khi đăng nhập.");
        }
    }

    private void setRecoveryPhone(UserAccount account, boolean verify) {
        String title = verify ? "Xác minh số nhận OTP" : "Hủy xác minh số nhận OTP";
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle(title);
        dialog.setHeaderText(verify ? "Đối chiếu CCCD/CMND và xác minh người dùng sở hữu số điện thoại "
                + account.phone() + " trước khi lưu." : "Thu hồi quyền khôi phục qua SMS của " + account.username() + ".");
        ButtonType save = new ButtonType(title, ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);
        var current = new PasswordField();
        current.getStyleClass().add("bm-input");
        var nationalId = Ui.textField("CCCD hoặc CMND của người dùng");
        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        if (verify) addRow(form, 0, "CCCD/CMND", nationalId);
        addRow(form, 1, "Mật khẩu quản trị hiện tại", current);
        Label error = Ui.label("", "inline-error");
        error.setWrapText(true);
        dialog.getDialogPane().setContent(new VBox(10, form, error));
        dialog.getDialogPane().setPrefWidth(500);
        long accountId = account.id();
        String accountPhone = account.phone();
        dialog.getDialogPane().lookupButton(save).addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            String enteredId = nationalId.getText();
            String enteredCurrent = current.getText();
            error.setText("");
            Ui.submitInBackground(dialog, save, "Đang cập nhật xác minh…", () -> {
                if (verify) {
                    services.accounts().verifyRecoveryPhone(user, accountId, enteredId, accountPhone, enteredCurrent);
                } else {
                    services.accounts().revokeRecoveryPhone(user, accountId, enteredCurrent);
                }
                return null;
            }, ignored -> {}, failure -> error.setText(message(failure,
                    "Không cập nhật được xác minh. Vui lòng thử lại.")));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) {
            load();
            Ui.info(title, verify ? "Số điện thoại đã được xác minh." : "Đã thu hồi quyền khôi phục qua SMS.");
        }
    }

    private static String accessAction(UserAccount account) {
        return account.active() && !account.loginLocked() ? "Khóa tài khoản" : "Mở khóa tài khoản";
    }

    private void manage(UserAccount account, boolean changeRole) {
        String title = changeRole ? "Đổi vai trò" : accessAction(account);
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle(title);
        dialog.setHeaderText(account.displayName() + " · " + account.username());
        ButtonType save = new ButtonType(title, ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);
        var current = new PasswordField();
        current.getStyleClass().add("bm-input");
        var role = rolePicker();
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        var apartment = apartmentPicker(role, saveButton);
        var form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        if (changeRole) {
            role.getItems().remove(account.role());
            role.setPromptText("Chọn vai trò mới");
            addRow(form, 0, "Vai trò mới", role);
            addRow(form, 1, "Căn hộ", apartment);
        }
        addRow(form, 2, "Mật khẩu quản trị hiện tại", current);
        Label feedback = Ui.label("", "inline-error");
        feedback.setWrapText(true);
        dialog.getDialogPane().setContent(new VBox(10, form, feedback));
        dialog.getDialogPane().setMinWidth(500);
        long accountId = account.id();
        boolean activate = !account.active() || account.loginLocked();
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            Role selectedRole = role.getValue();
            Apartment selectedApartment = apartment.getValue();
            Long apartmentId = selectedApartment == null ? null : selectedApartment.id();
            String enteredCurrent = current.getText();
            feedback.setText("");
            Ui.submitInBackground(dialog, save, "Đang cập nhật tài khoản…", () -> {
                if (changeRole) {
                    services.accounts().changeRole(user, accountId, selectedRole, apartmentId, enteredCurrent);
                } else {
                    services.accounts().setActive(user, accountId, activate, enteredCurrent);
                }
                return null;
            }, ignored -> {}, failure -> feedback.setText(message(failure,
                    "Không cập nhật được tài khoản. Vui lòng thử lại.")));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load();
    }

    private void showResetHistory(UserAccount account) {
        var history = Ui.<PasswordResetEvent>table();
        var time = new TableColumn<PasswordResetEvent, String>("Thời điểm");
        var dateTime = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
        time.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().resetAt().format(dateTime)));
        var actor = new TableColumn<PasswordResetEvent, String>("Người thực hiện");
        actor.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().administrator() == null
                ? "Cư dân qua OTP" : cell.getValue().administrator()));
        history.getColumns().add(time);
        history.getColumns().add(actor);
        history.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        history.setPrefHeight(240);
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle("Lịch sử cấp lại mật khẩu");
        dialog.setHeaderText(account.displayName() + " · " + account.username());
        dialog.getDialogPane().setContent(history);
        dialog.getDialogPane().setMinWidth(500);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        long accountId = account.id();
        Button retry = Ui.button("Thử lại", false);
        var loadError = new VBox(8, Ui.label("Không tải được lịch sử cấp lại mật khẩu.", "inline-error"), retry);
        loadError.setAlignment(Pos.CENTER);
        Label loading = Ui.label("Đang tải lịch sử…", "muted");
        Runnable loadHistory = () -> {
            retry.setDisable(true);
            history.setPlaceholder(Ui.empty(loading));
            Ui.runInBackground(() -> services.accounts().resetHistory(user, accountId), rows -> {
                if (!dialog.isShowing()) return;
                history.setPlaceholder(Ui.empty("Chưa có lần cấp lại mật khẩu."));
                history.getItems().setAll(rows);
            }, failure -> {
                if (!dialog.isShowing()) return;
                retry.setDisable(false);
                history.setPlaceholder(loadError);
            });
        };
        retry.setOnAction(event -> loadHistory.run());
        loadHistory.run();
        dialog.showAndWait();
    }

    private static ComboBox<Role> rolePicker() {
        var role = new ComboBox<Role>();
        role.getItems().setAll(Role.values());
        role.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Role value) { return roleName(value); }
            @Override public Role fromString(String value) { return null; }
        });
        role.getStyleClass().add("bm-input");
        return role;
    }

    private ComboBox<Apartment> apartmentPicker(ComboBox<Role> role, Button submit) {
        var apartment = new ComboBox<Apartment>();
        SimpleBooleanProperty loading = new SimpleBooleanProperty();
        Label status = Ui.label("", "muted");
        apartment.setPlaceholder(Ui.empty(status));
        apartment.getStyleClass().add("bm-input");
        apartment.setPromptText("Chọn căn hộ của người dùng");
        apartment.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Apartment value) {
                return value == null ? "" : value.code() + " · " + value.householdName();
            }
            @Override public Apartment fromString(String value) { return null; }
        });
        apartment.visibleProperty().bind(role.valueProperty().isEqualTo(Role.RESIDENT));
        apartment.managedProperty().bind(apartment.visibleProperty());
        submit.disableProperty().bind(loading.and(apartment.visibleProperty()));
        apartment.setOnShowing(event -> {
            if (loading.get() || !apartment.getItems().isEmpty()) return;
            loading.set(true);
            status.setText("Đang tải căn hộ…");
            Ui.runInBackground(() -> services.apartments().list(user).stream().filter(Apartment::active).toList(),
                    apartments -> {
                        apartment.getItems().setAll(apartments);
                        status.setText("Không có căn hộ đang hoạt động.");
                        loading.set(false);
                    }, failure -> {
                        status.setText("Không tải được căn hộ. Mở lại danh sách để thử lại.");
                        loading.set(false);
                    });
        });
        return apartment;
    }

    private static String roleName(Role role) {
        return role == null ? "" : RoleLabels.displayName(role);
    }

    private static String message(Throwable failure, String fallback) {
        boolean validation = failure instanceof IllegalArgumentException || failure instanceof SecurityException
                || failure instanceof AccountLockedException || failure instanceof SessionExpiredException;
        return validation && failure.getMessage() != null ? failure.getMessage() : fallback;
    }

    private static void addRow(GridPane form, int row, String title, javafx.scene.Node field) {
        Label label = new Label(title);
        label.getStyleClass().add("bm-field-label");
        label.setLabelFor(field);
        label.visibleProperty().bind(field.visibleProperty());
        label.managedProperty().bind(field.managedProperty());
        form.add(label, 0, row);
        form.add(field, 1, row);
        GridPane.setHgrow(field, Priority.ALWAYS);
    }

    private static TableColumn<UserAccount, String> column(String title, Function<UserAccount, String> value) {
        TableColumn<UserAccount, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }
}
