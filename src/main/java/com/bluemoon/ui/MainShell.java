package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.ResidentNotice.Emergency;
import com.bluemoon.model.ResidentNotice.PaymentAlert;
import com.bluemoon.model.ResidentNotice.Popup;
import com.bluemoon.model.RoleLabels;
import javafx.animation.PauseTransition;
import javafx.concurrent.Task;
import javafx.util.Duration;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.prefs.Preferences;

final class MainShell extends BorderPane {
    private final AppServices services;
    private final AppUser user;
    private final Runnable logout;
    private final ToggleGroup navigation = new ToggleGroup();
    private final VBox navItems = new VBox(1);
    private final StackPane page = new StackPane();
    private final Label breadcrumb = Ui.label("", "bm-topbar-crumb");
    private final Label location = Ui.label("", "bm-topbar-title");
    private final Preferences preferences = Preferences.userNodeForPackage(BlueMoonApplication.class);
    private static final String COLLAPSED = "sidebarCollapsed";
    private String section = "";

    MainShell(AppServices services, AppUser user, Runnable logout, ToggleButton themeSwitch) {
        this.services = services;
        this.user = user;
        this.logout = logout;
        getStyleClass().add("bm-app");
        if (user.role() == Role.RESIDENT) getStyleClass().add("bm-resident");
        VBox main = new VBox(topbar(themeSwitch), page);
        main.getStyleClass().add("bm-main");
        VBox.setVgrow(page, Priority.ALWAYS);
        setCenter(main);
        setLeft(sidebar());
        select(user.role() == Role.RESIDENT ? "Tổng quan" : "Bảng điều khiển");
        if (user.role() == Role.RESIDENT) {
            var timer = new PauseTransition(Duration.seconds(5));
            timer.setOnFinished(event -> pollNotices(timer, null));
            sceneProperty().addListener((observable, previous, scene) -> {
                if (scene == null) timer.stop();
                else pollNotices(timer, null);
            });
        }
    }

    private void pollNotices(PauseTransition timer, Popup read) {
        var task = new Task<Popup>() {
            @Override protected Popup call() throws Exception {
                if (read instanceof Emergency e) services.notices().acknowledgeEmergency(user, e.id());
                if (read instanceof PaymentAlert p) services.notices().acknowledgePayment(user, p.paymentId());
                return services.notices().nextPopup(user);
            }
        };
        task.setOnSucceeded(event -> {
            if (getScene() == null) return;
            var alert = task.getValue();
            if (alert == null || getScene().getWindow() == null || !getScene().getWindow().isShowing()) {
                timer.playFromStart();
                return;
            }
            if (alert instanceof Emergency e) ResidentNoticeView.promptEmergency(getScene().getWindow(), e);
            if (alert instanceof PaymentAlert p) ResidentNoticeView.promptPayment(getScene().getWindow(), p, services, user);
            if (getScene() != null) pollNotices(timer, alert);
        });
        task.setOnFailed(event -> {
            if (getScene() != null && !(task.getException() instanceof SecurityException)
                    && !(task.getException() instanceof com.bluemoon.service.SessionExpiredException)) {
                System.getLogger(MainShell.class.getName()).log(System.Logger.Level.WARNING, "Không cập nhật được thông báo cư dân.");
                timer.playFromStart();
            }
        });
        Thread.startVirtualThread(task);
    }

    private VBox sidebar() {
        VBox sidebar = new VBox();
        sidebar.getStyleClass().add("bm-sidebar");
        var logo = new MoonMark(true);
        var name = Ui.label("BlueMoon", "bm-brand-name");
        HBox brand = new HBox(logo, name);
        brand.getStyleClass().add("bm-brand");
        navItems.getStyleClass().add("sidebar-nav");
        if (user.role() == Role.RESIDENT) residentNavigation();
        else staffNavigation();

        ScrollPane navScroll = new ScrollPane(navItems);
        navScroll.setFitToWidth(true);
        navScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        navScroll.getStyleClass().add("sidebar-scroll");
        VBox.setVgrow(navScroll, Priority.ALWAYS);
        sidebar.getChildren().addAll(brand, navScroll);
        if (user.role() != Role.RESIDENT) {
            Button toggle = new Button();
            toggle.getStyleClass().add("bm-sidebar-toggle");
            brand.getChildren().addAll(Ui.spacer(), toggle);
            setCollapsed(sidebar, brand, toggle, preferences.getBoolean(COLLAPSED, false));
            toggle.setOnAction(event -> {
                boolean collapsed = !sidebar.getStyleClass().contains("bm-collapsed");
                setCollapsed(sidebar, brand, toggle, collapsed);
                preferences.putBoolean(COLLAPSED, collapsed);
            });
        }
        return sidebar;
    }

    private void setCollapsed(VBox sidebar, HBox brand, Button toggle, boolean collapsed) {
        sidebar.getStyleClass().remove("bm-collapsed");
        if (collapsed) sidebar.getStyleClass().add("bm-collapsed");
        String action = collapsed ? "Mở rộng menu" : "Thu gọn menu";
        toggle.setAccessibleText(action);
        toggle.setTooltip(new Tooltip(action));
        toggle.setGraphic(new FontIcon(collapsed ? "fth-chevrons-right" : "fth-chevrons-left"));
        if (collapsed && brand.getChildren().remove(toggle)) sidebar.getChildren().add(1, toggle);
        if (!collapsed && sidebar.getChildren().remove(toggle)) brand.getChildren().add(toggle);
        for (int index = 1; index < brand.getChildren().size(); index++) {
            Node node = brand.getChildren().get(index);
            node.setVisible(!collapsed);
            node.setManaged(!collapsed);
        }
        navItems.setAlignment(collapsed ? Pos.TOP_CENTER : Pos.TOP_LEFT);
        for (var item : navigation.getToggles()) {
            var button = (ToggleButton) item;
            button.setContentDisplay(collapsed ? ContentDisplay.GRAPHIC_ONLY : ContentDisplay.LEFT);
        }
    }

    private void staffNavigation() {
        boolean admin = user.role() == Role.ADMIN;
        addSection("Tổng quan");
        addNavigation("Bảng điều khiển", "grid", () -> new DashboardView(services, user, () -> select("Kỳ thu"),
                new DashboardView.Navigation(admin ? null : this::showCollection,
                        () -> select("Công nợ theo hộ"), () -> select("Lịch sử thu"), null, null, null)));
        addSection("Cư trú");
        addNavigation("Căn hộ", "home", () -> new ApartmentView(services, user));
        addNavigation("Nhân khẩu", "users", () -> new ResidentView(services, user));
        addNavigation("Biến động cư trú", "repeat", () -> new ResidenceChangeView(services, user));
        if (admin) {
            addNavigation("Phương tiện", "truck", () -> new VehicleView(services, user));
            addNavigation("Yêu cầu – phản ánh", "message-square", () -> new ResidentRequestView(services, user));
        }
        if (admin) householdNavigation();
        addNavigation(admin ? "Thẻ & nhà thầu" : "Nhà thầu", "briefcase", () -> new FacilitiesView(services.database(), user));
        addSection("Thu phí");
        addNavigation("Khoản thu", "tag", () -> new FeeView(services, user));
        if (!admin) {
            addNavigation("Hóa đơn dịch vụ", "zap", () -> new UtilityView(services, user));
        }
        addNavigation("Kỳ thu", "calendar", () -> new BillingView(services, user, this::showCharges));
        addNavigation("Bảng kê phải thu", "file-text", () -> new ChargesView(services, user));
        addNavigation(admin ? "Thông báo & cảnh báo" : "Thông báo thu phí", "bell", () -> new ResidentNoticeView(services, user));
        addSection("Công nợ & thu tiền");
        addNavigation("Công nợ theo hộ", "book-open", () -> new DebtView(services, user));
        addNavigation("Lãi chậm nộp", "percent", () -> new LateFeeView(services.database(), user));
        if (!admin) addNavigation("Thu nợ", "credit-card", () -> new ChargesView(services, user, true));
        addNavigation("Lịch sử thu", "clock", () -> new TransactionsView(services, user));
        if (!admin) {
            addNavigation("Đối chiếu chuyển khoản", "repeat", () -> new TransferView(services.transfers(), user));
            addNavigation("Sao kê ngân hàng", "inbox", () -> new BankReconciliationView(services, user));
            addNavigation("Sổ chi phí", "book-open", () -> new ExpenseView(services.expenses(), user));
        }
        addNavigation("Đóng góp", "heart", () -> new ContributionView(services, user));
        addNavigation("Báo cáo thu–chi", "file-text", () -> new MonthlyReportView(services.reports(), user));
        if (admin) {
            addSection("Hệ thống");
            addNavigation("Tài khoản & phân quyền", "shield", () -> new AccountView(services, user));
        }
    }

    private void residentNavigation() {
        addSection("Căn hộ của tôi");
        addNavigation("Tổng quan", "grid", () -> new DashboardView(services, user, () -> {},
                new DashboardView.Navigation(null, null, () -> select("Lịch sử nộp tiền"),
                        () -> select("Phí & công nợ"), () -> select("Yêu cầu của tôi"), this::showRequestEditor)));
        addNavigation("Thông tin hộ", "home", () -> new TabPane(
                tab("Căn hộ", () -> new ApartmentView(services, user)),
                tab("Nhân khẩu", () -> new ResidentView(services, user))));
        addNavigation("Phí & công nợ", "file-text", () -> new TabPane(
                tab("Thanh toán", () -> new ChargesView(services, user, true)),
                tab("Công nợ", () -> new DebtView(services, user)),
                tab("Bảng kê phải thu", () -> new ChargesView(services, user)),
                tab("Chuyển khoản", () -> new TransferView(services.transfers(), user))));
        addNavigation("Lịch sử nộp tiền", "clock", () -> new TransactionsView(services, user));
        addNavigation("Đóng góp", "heart", () -> new ContributionView(services, user));
        addSection("Hỗ trợ");
        addNavigation("Yêu cầu của tôi", "message-square", () -> new ResidentRequestView(services, user));
        householdNavigation();
    }

    private void householdNavigation() {
        addNavigation("Tài khoản hộ", "user-check", () -> new HouseholdView(services.database(), user));
        addNavigation("Cộng đồng", "message-circle", () -> new CommunityView(services.database(), user));
    }

    private static Tab tab(String title, Supplier<Node> content) {
        Tab tab = new Tab(title);
        tab.setClosable(false);
        tab.setOnSelectionChanged(event -> {
            if (tab.isSelected()) tab.setContent(content.get());
        });
        return tab;
    }

    private HBox topbar(ToggleButton themeSwitch) {
        MenuItem change = new MenuItem("Đổi mật khẩu", new FontIcon("fth-key"));
        change.setOnAction(event -> changePassword());
        MenuItem signOut = new MenuItem("Đăng xuất", new FontIcon("fth-log-out"));
        signOut.getStyleClass().add("bm-danger");
        signOut.setOnAction(event -> logout.run());
        Label role = Ui.label(RoleLabels.displayName(user.role()), "bm-role-tag");
        Label name = Ui.label(user.displayName(), "bm-user-name");
        name.setMaxWidth(235);
        HBox identity = new HBox(10, avatar(user.displayName()), new VBox(3, name, role));
        identity.setAlignment(Pos.CENTER_LEFT);
        MenuButton account = new MenuButton("", identity, change, signOut);
        account.setAccessibleText(user.displayName() + ", " + role.getText());
        account.getStyleClass().add("bm-user-card");
        VBox title = new VBox(2, breadcrumb, location);
        title.setAlignment(Pos.CENTER_LEFT);
        HBox bar = new HBox(title, Ui.spacer(), themeSwitch);
        if (user.role() == Role.RESIDENT) {
            Button notices = new Button("", new FontIcon("fth-bell"));
            notices.getStyleClass().add("bm-icon-button");
            notices.setTooltip(new Tooltip("Thông báo & cảnh báo"));
            notices.setAccessibleText("Thông báo & cảnh báo");
            notices.setOnAction(event -> {
                navigation.selectToggle(null);
                breadcrumb.setText("Căn hộ của tôi");
                location.setText("Thông báo & cảnh báo");
                page.getChildren().setAll(new ResidentNoticeView(services, user));
            });
            bar.getChildren().add(notices);
        }
        bar.getChildren().add(account);
        bar.getStyleClass().add("bm-topbar");
        return bar;
    }

    private static Label avatar(String name) {
        String[] words = name.strip().split("\\s+");
        String first = words[0].isEmpty() ? "?" : words[0].substring(0, words[0].offsetByCodePoints(0, 1));
        String lastWord = words[words.length - 1];
        String last = words.length == 1 ? "" : lastWord.substring(0, lastWord.offsetByCodePoints(0, 1));
        Label avatar = Ui.label((first + last).toUpperCase(Locale.ROOT), "bm-avatar");
        String[] colors = {"blue", "peach", "mint", "lilac", "butter", "aqua", "rose"};
        avatar.getStyleClass().addAll("lg", colors[Math.floorMod(name.hashCode(), colors.length)]);
        return avatar;
    }

    private void changePassword() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Đổi mật khẩu");
        dialog.initOwner(getScene().getWindow());
        var pane = new DialogPane() {
            @Override protected Node createButtonBar() {
                var bar = (ButtonBar) super.createButtonBar();
                bar.setButtonOrder("C O");
                return bar;
            }
        };
        dialog.setDialogPane(pane);
        var save = new ButtonType("Đổi mật khẩu", ButtonBar.ButtonData.OK_DONE);
        var cancel = new ButtonType("Hủy", ButtonBar.ButtonData.CANCEL_CLOSE);
        pane.getButtonTypes().setAll(cancel, save);
        pane.setPrefWidth(460);

        var chip = new StackPane(new FontIcon("fth-key"));
        chip.getStyleClass().addAll("bm-kpi-chip", "moon");
        String identity = user.email() == null || user.email().isBlank() ? user.username() : user.email();
        var header = new HBox(12, chip, new VBox(4, Ui.label("Đổi mật khẩu", "bm-dialog-title"),
                AuthLayout.wrapped(identity + " · " + RoleLabels.displayName(user.role()), "bm-dialog-sub")));
        header.getStyleClass().add("bm-dialog-head");
        header.setAlignment(Pos.CENTER_LEFT);
        pane.setHeader(header);

        var current = new PasswordField();
        var next = new PasswordField();
        var confirmation = new PasswordField();
        var currentField = AuthLayout.field("Mật khẩu hiện tại", current, "lock");
        var nextField = AuthLayout.field("Mật khẩu mới", next, "lock", true);
        var confirmationField = AuthLayout.field("Nhập lại mật khẩu mới", confirmation, null);
        var currentError = AuthLayout.fieldError(current, new Label());
        var nextError = AuthLayout.fieldError(next, new Label());
        var confirmationError = AuthLayout.fieldError(confirmation, new Label());
        currentField.getChildren().add(currentError);
        nextField.getChildren().addAll(AuthLayout.passwordRequirements(next), nextError);
        confirmationField.getChildren().add(confirmationError);
        confirmation.focusedProperty().addListener((observable, wasFocused, focused) -> {
            if (!focused && !confirmation.getText().isEmpty() && !confirmation.getText().equals(next.getText())) {
                confirmationError.setText("Mật khẩu xác nhận chưa khớp.");
            }
        });
        current.textProperty().addListener((observable, previous, value) -> currentError.setText(""));
        next.textProperty().addListener((observable, previous, value) -> {
            nextError.setText("");
            confirmationError.setText("");
        });
        confirmation.textProperty().addListener((observable, previous, value) -> confirmationError.setText(""));
        var error = new Label();
        pane.setContent(new VBox(16, currentField, nextField, confirmationField, AuthLayout.alert(error, true)));
        dialog.setOnShown(event -> javafx.application.Platform.runLater(current::requestFocus));
        var saveButton = (Button) pane.lookupButton(save);
        saveButton.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        ButtonBar.setButtonUniformSize(saveButton, false);
        saveButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            String oldPassword = current.getText();
            String newPassword = next.getText();
            String repeatedPassword = confirmation.getText();
            error.setText("");
            currentError.setText("");
            nextError.setText("");
            confirmationError.setText("");
            Ui.submitInBackground(dialog, save, "Đang cập nhật…", () -> {
                services.accounts().changePassword(user, oldPassword, newPassword, repeatedPassword);
                return null;
            }, ignored -> {}, failure -> {
                String message = failure.getMessage();
                if (failure instanceof IllegalArgumentException && message != null) {
                    if (message.startsWith("Mật khẩu hiện tại")) {
                        currentError.setText(message);
                        current.requestFocus();
                    } else if (message.startsWith("Mật khẩu xác nhận")) {
                        confirmationError.setText(message);
                        confirmation.requestFocus();
                    } else {
                        nextError.setText(message);
                        AuthLayout.focusField(nextField);
                    }
                } else {
                    error.setText(failure instanceof IllegalStateException || failure instanceof SecurityException
                            ? message : "Không đổi được mật khẩu. Vui lòng thử lại.");
                }
                pane.getScene().getWindow().sizeToScene();
            });
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) {
            Ui.success("Đã đổi mật khẩu", "Mật khẩu đăng nhập đã được cập nhật.");
        }
    }

    private void addSection(String title) {
        section = title;
        navItems.getChildren().add(Ui.label(title.toUpperCase(Locale.ROOT), "bm-nav-label"));
    }

    private void addNavigation(String title, String icon, Supplier<Node> content) {
        String group = section;
        ToggleButton button = new ToggleButton(title, new FontIcon("fth-" + icon));
        button.setToggleGroup(navigation);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setAccessibleText(title);
        button.setTooltip(new Tooltip(title));
        button.getStyleClass().add("bm-nav-item");
        button.selectedProperty().addListener((observable, previous, selected) -> {
            if (selected) {
                breadcrumb.setText(group);
                location.setText(title);
            }
        });
        button.setOnAction(event -> {
            button.setSelected(true);
            page.getChildren().setAll(content.get());
        });
        navItems.getChildren().add(button);
    }

    private Optional<ToggleButton> navigationButton(String title) {
        return navigation.getToggles().stream().map(ToggleButton.class::cast)
                .filter(button -> title.equals(button.getText())).findFirst();
    }

    private void select(String title) {
        navigationButton(title).ifPresent(ToggleButton::fire);
    }

    private void showCollection(long periodId) {
        page.getChildren().setAll(new ChargesView(services, user, periodId, true));
        navigationButton("Thu nợ").ifPresent(button -> button.setSelected(true));
    }

    private void showRequestEditor() {
        page.getChildren().setAll(new ResidentRequestView(services, user, true));
        navigationButton("Yêu cầu của tôi").ifPresent(button -> button.setSelected(true));
    }

    private void showCharges(long periodId) {
        page.getChildren().setAll(new ChargesView(services, user, periodId));
        navigationButton("Bảng kê phải thu").ifPresent(button -> button.setSelected(true));
    }
}
