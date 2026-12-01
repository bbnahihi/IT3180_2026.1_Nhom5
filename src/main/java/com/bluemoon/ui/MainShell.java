package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.RoleLabels;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.function.Supplier;

final class MainShell extends BorderPane {
    private final AppServices services;
    private final AppUser user;
    private final Runnable logout;
    private final ToggleGroup navigation = new ToggleGroup();
    private final VBox navItems = new VBox(5);
    private final Label location = Ui.label("", "navigation-location");
    private String section = "";

    MainShell(AppServices services, AppUser user, Runnable logout, Button themeSwitch) {
        this.services = services;
        this.user = user;
        this.logout = logout;
        getStyleClass().add("app-shell");
        setLeft(sidebar());
        setTop(topbar(themeSwitch));
    }

    private VBox sidebar() {
        VBox sidebar = new VBox(14);
        sidebar.getStyleClass().add("app-sidebar");
        HBox brand = new HBox(10, new MoonMark(), new Label("BlueMoon"));
        brand.setAlignment(Pos.CENTER_LEFT);
        brand.getStyleClass().add("sidebar-brand");
        navItems.getStyleClass().add("sidebar-nav");
        sidebar.getChildren().add(brand);
        addNavigation("Tổng quan", () -> new DashboardView(services, user, () -> select("Kỳ thu")));
        addSection("Tài chính");
        switch (user.role()) {
            case ADMIN -> addNavigation("Khoản thu", () -> new FeeView(services, user));
            case ACCOUNTANT -> {
                addNavigation("Khoản thu", () -> new FeeView(services, user));
                addNavigation("Điện, nước, internet", () -> new UtilityView(services, user));
                addNavigation("Kỳ thu", () -> new BillingView(services, user, this::showCharges));
                addNavigation("Thu nợ", () -> new ChargesView(services, user, true));
            }
            case RESIDENT -> addNavigation("Thanh toán", () -> new ChargesView(services, user, true));
        }
        addNavigation("Công nợ", () -> new DebtView(services, user));
        addNavigation("Thông báo thu phí", () -> new ResidentNoticeView(services, user));
        addNavigation("Bảng kê phải thu", () -> new ChargesView(services, user));
        addNavigation("Lịch sử thu", () -> new TransactionsView(services, user));
        if (user.role() == Role.ACCOUNTANT) {
            addNavigation("Đối chiếu chuyển khoản", () -> new TransferView(services.transfers(), user));
            addNavigation("Sao kê ngân hàng", () -> new BankReconciliationView(services, user));
            addNavigation("Sổ chi phí", () -> new ExpenseView(services.expenses(), user));
        } else if (user.role() == Role.RESIDENT) {
            addNavigation("Chuyển khoản của căn hộ", () -> new TransferView(services.transfers(), user));
        }
        if (user.role() != Role.RESIDENT) {
            addNavigation("Đóng góp", () -> new ContributionView(services, user));
            addNavigation("Báo cáo thu–chi", () -> new MonthlyReportView(services.reports(), user));
        }

        addSection(user.role() == Role.RESIDENT ? "Hồ sơ căn hộ" : "Hồ sơ cư dân");
        if (user.role() == Role.ADMIN) {
            addNavigation("Căn hộ", () -> new ApartmentView(services, user));
            addNavigation("Cư dân", () -> new ResidentView(services, user));
            addNavigation("Biến động cư trú", () -> new ResidenceChangeView(services, user));
            addSection("Vận hành");
            addNavigation("Phương tiện", () -> new VehicleView(services, user));
            addNavigation("Yêu cầu cư dân", () -> new ResidentRequestView(services, user));
            addSection("Quản trị");
            addNavigation("Tài khoản", () -> new AccountView(services, user));
        } else if (user.role() == Role.ACCOUNTANT) {
            addNavigation("Cư dân", () -> new ResidentView(services, user));
        } else {
            addNavigation("Căn hộ của tôi", () -> new ApartmentView(services, user));
            addNavigation("Cư dân trong hộ", () -> new ResidentView(services, user));
            addNavigation("Yêu cầu cư dân", () -> new ResidentRequestView(services, user));
        }
        ScrollPane navScroll = new ScrollPane(navItems);
        navScroll.setFitToWidth(true);
        navScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        navScroll.getStyleClass().add("sidebar-scroll");
        VBox.setVgrow(navScroll, Priority.ALWAYS);
        VBox account = new VBox(5, Ui.label(user.displayName(), ""),
                Ui.label(RoleLabels.displayName(user.role()), "sidebar-role"));
        account.getStyleClass().add("sidebar-user");
        sidebar.getChildren().addAll(navScroll, account);
        return sidebar;
    }

    private HBox topbar(Button themeSwitch) {
        Region spacer = Ui.spacer();
        var changePassword = Ui.button("Đổi mật khẩu", false);
        changePassword.setOnAction(event -> changePassword());
        var signOut = Ui.button("Đăng xuất", false);
        signOut.setOnAction(event -> logout.run());
        HBox bar = new HBox(12, location, spacer, themeSwitch, changePassword, signOut);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("app-topbar");
        return bar;
    }

    private void changePassword() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Đổi mật khẩu");
        dialog.setHeaderText("Cập nhật mật khẩu đăng nhập");
        dialog.initOwner(getScene().getWindow());
        var save = new ButtonType("Cập nhật", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);
        var current = new PasswordField();
        current.setPromptText("Mật khẩu hiện tại");
        current.getStyleClass().add("form-field");
        var next = new PasswordField();
        next.setPromptText("Mật khẩu mới");
        next.getStyleClass().add("form-field");
        var confirmation = new PasswordField();
        confirmation.setPromptText("Nhập lại mật khẩu mới");
        confirmation.getStyleClass().add("form-field");
        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addPasswordRow(form, 0, "Mật khẩu hiện tại", current);
        addPasswordRow(form, 1, "Mật khẩu mới", next);
        addPasswordRow(form, 2, "Xác nhận mật khẩu", confirmation);
        Label error = Ui.label("", "inline-error");
        error.setWrapText(true);
        dialog.getDialogPane().setContent(new VBox(8, form, error));
        dialog.getDialogPane().setMinWidth(480);
        var saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            String oldPassword = current.getText();
            String newPassword = next.getText();
            String repeatedPassword = confirmation.getText();
            error.setText("");
            Ui.submitInBackground(dialog, save, "Đang cập nhật…", () -> {
                services.accounts().changePassword(user, oldPassword, newPassword, repeatedPassword);
                return null;
            }, ignored -> {}, failure -> error.setText(failure instanceof IllegalArgumentException
                    || failure instanceof IllegalStateException || failure instanceof SecurityException
                    ? failure.getMessage() : "Không đổi được mật khẩu. Vui lòng thử lại."));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) {
            Ui.info("Đã đổi mật khẩu", "Mật khẩu đăng nhập đã được cập nhật.");
        }
    }

    private static void addPasswordRow(GridPane form, int row, String title, Node field) {
        var label = new Label(title);
        label.getStyleClass().add("form-label");
        label.setLabelFor(field);
        form.add(label, 0, row);
        form.add(field, 1, row);
        GridPane.setHgrow(field, Priority.ALWAYS);
    }

    private void addSection(String title) {
        section = title;
        navItems.getChildren().add(Ui.label(title, "sidebar-section"));
    }

    private void addNavigation(String title, Supplier<Node> page) {
        String path = section.isEmpty() ? title : section + " / " + title;
        ToggleButton button = new ToggleButton(title);
        button.setToggleGroup(navigation);
        button.setMaxWidth(Double.MAX_VALUE);
        button.getStyleClass().add("nav-button");
        button.selectedProperty().addListener((observable, previous, selected) -> {
            if (selected) location.setText(path);
        });
        button.setOnAction(event -> {
            button.setSelected(true);
            setCenter(page.get());
        });
        navItems.getChildren().add(button);
        if ("Tổng quan".equals(title)) button.fire();
    }

    private java.util.Optional<ToggleButton> navigationButton(String title) {
        return navigation.getToggles().stream().map(ToggleButton.class::cast)
                .filter(button -> title.equals(button.getText())).findFirst();
    }

    private void select(String title) {
        navigationButton(title).ifPresent(ToggleButton::fire);
    }

    private void showCharges(long periodId) {
        setCenter(new ChargesView(services, user, periodId));
        navigationButton("Bảng kê phải thu").ifPresent(button -> button.setSelected(true));
    }
}
