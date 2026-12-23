package com.bluemoon.ui;

import com.bluemoon.config.DatabaseProvider;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.ExpenseRepository;
import com.bluemoon.model.Domain.*;
import com.bluemoon.service.*;
import javafx.scene.Scene;
import javafx.stage.Window;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.image.PixelFormat;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mindrot.jbcrypt.BCrypt;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "BLUEMOON_ISOLATED_UI", matches = "true")
class DesktopAcceptanceTest {
    private Stage stage;
    private final Path output = Path.of("target", "ui-review");

    private AppServices isolatedServices() {
        assertEquals(System.getenv("BLUEMOON_IT_DB_URL"), System.getenv("BLUEMOON_DB_URL"));
        assertTrue(System.getenv("BLUEMOON_DB_URL").startsWith("jdbc:mysql://127.0.0.1:"));
        var db = DatabaseProvider.INSTANCE.getDatabase();
        var repo = new AppRepository(db);
        return new AppServices(db, null, null, new ApartmentService(repo), new ResidentService(repo), new FeeService(repo),
                new BillingService(repo), new CollectionService(repo), null, null, null, null,
                new ResidentRequestService(repo), null, null, new MonthlyFinanceReportService(repo, new ExpenseRepository(db)),
                null, null, null);
    }

    private void showView(Callable<Parent> view) throws Exception {
        try { Platform.startup(() -> {}); } catch (IllegalStateException running) { /* shared JavaFX toolkit */ }
        fx(() -> {
            Platform.setImplicitExit(false);
            stage = new Stage(StageStyle.UNDECORATED);
            stage.setX(-2500);
            stage.setScene(new Scene(view.call(), 1200, 710));
            AppTheme.applyStylesheets(stage.getScene());
            stage.show();
            return null;
        });
    }

    private DialogPane dialog() {
        return Window.getWindows().stream().filter(w -> w instanceof Stage s && s.getOwner() == stage)
                .map(w -> w.getScene().getRoot()).filter(DialogPane.class::isInstance).map(DialogPane.class::cast)
                .findFirst().orElse(null);
    }

    @Test
    void departedDetailsShowSelectedPersonAndDepartureDate() throws Exception {
        var services = isolatedServices();
        var admin = new AppUser(1, "qa", "QA", Role.ADMIN);
        var home = services.apartments().list(admin).getFirst();
        var departed = new Resident(99999L, home.id(), "QA chuyển đi", LocalDate.of(1995, 1, 1), Gender.FEMALE,
                null, HouseholdRelationship.OTHER, LocalDate.of(2020, 1, 1), LocalDate.of(2022, 3, 14));
        showView(() -> new ResidentView(services, admin));
        try {
            waitFor(() -> !((TableView<?>) root().lookup(".table-view")).getItems().isEmpty());
            fx(() -> {
                @SuppressWarnings("unchecked") var table = (TableView<ResidentDirectoryEntry>) root().lookup(".table-view");
                table.getItems().setAll(new ResidentDirectoryEntry(home, departed, null));
                table.refresh();
                table.layout();
                return null;
            });
            waitFor(() -> root().lookupAll(".button").stream().anyMatch(b -> b instanceof Button button && "Chi tiết".equals(button.getText())));
            fx(() -> {
                var details = root().lookupAll(".button").stream().filter(b -> b instanceof Button button && "Chi tiết".equals(button.getText()))
                        .map(Button.class::cast).findFirst().orElseThrow();
                Platform.runLater(details::fire);
                return null;
            });
            waitFor(() -> dialog() != null);
            fx(() -> {
                String header = dialog().getHeaderText();
                assertTrue(header.contains("QA chuyển đi") && header.contains("14/03/2022"));
                assertTrue(dialog().getContentText().contains("01/01/2020"));
                return null;
            });
        } finally { fx(() -> { stage.close(); return null; }); }
    }

    @Test
    void residentSeesDemoWarningTogetherWithPaymentQr() throws Exception {
        var services = isolatedServices();
        var home = services.apartments().list(new AppUser(1, "qa", "QA", Role.ADMIN)).getFirst();
        var resident = new AppUser(99999, "member", "QA member", Role.RESIDENT, home.id());
        var charge = services.collections().charges(resident, null, "").stream()
                .filter(c -> c.balance().signum() > 0).findFirst().orElseThrow();
        showView(() -> new ChargesView(services, resident, true));
        try {
            Platform.runLater(() -> TransferView.submit(stage, services.transfers(), resident, charge));
            waitFor(() -> dialog() != null);
            var qr = fx(() -> dialog().lookupAll(".button").stream().filter(n -> n instanceof Button b
                    && "Xem mã QR demo".equals(b.getText())).map(Button.class::cast).findFirst().orElseThrow());
            Platform.runLater(qr::fire);
            waitFor(() -> Window.getWindows().stream().anyMatch(w -> w instanceof Stage s && "Mã QR demo".equals(s.getTitle())));
            var snapshot = fx(() -> {
                var pane = Window.getWindows().stream().filter(w -> w instanceof Stage s && "Mã QR demo".equals(s.getTitle()))
                        .findFirst().orElseThrow().getScene().getRoot();
                assertTrue(pane.lookupAll(".label").stream().anyMatch(n -> n instanceof Label l && !l.isTextTruncated()
                        && l.getText() != null && l.getText().startsWith("DEMO: Không chuyển tiền thật.")));
                assertTrue(pane.lookupAll(".image-view").stream().anyMatch(n -> n instanceof javafx.scene.image.ImageView image
                        && image.getImage() != null && image.getAccessibleText().endsWith("BM" + charge.id())));
                return pane.snapshot(null, null);
            });
            saveSnapshot("RESIDENT-qr", snapshot);
        } finally { fx(() -> { stage.close(); return null; }); }
    }

    @Test
    void billingTableSortsAcrossYearsAndByNumericCounts() throws Exception {
        var services = isolatedServices();
        var staff = new AppRepository(DatabaseProvider.INSTANCE.getDatabase()).findLoginCredential("le.thu.ngan").user();
        showView(() -> new BillingView(services, staff, id -> {}));
        try {
            waitFor(() -> !root().lookup(".table-view").isDisabled());
            fx(() -> {
                @SuppressWarnings("unchecked")
                var table = (PagedTable<BillingPeriod>) root().lookup(".table-view");
                var december = LocalDate.of(2026, 12, 31);
                var january = december.plusDays(1);
                var first = new BillingPeriod(1, 2026, 12, december, december, 2, java.math.BigDecimal.TEN, false);
                var second = new BillingPeriod(2, 2027, 1, january, january, 10, java.math.BigDecimal.TEN, false);
                for (var column : table.getColumns().subList(0, 4)) {
                    table.setRows(List.of(second, first));
                    table.getSortOrder().setAll(List.of(column));
                    assertEquals(first, table.getItems().getFirst(), column.getText());
                    column.setSortType(TableColumn.SortType.DESCENDING);
                    assertEquals(second, table.getItems().getFirst(), column.getText());
                }
                return null;
            });
        } finally {
            fx(() -> { stage.close(); return null; });
        }
    }

    @Test
    void chargeAndRateTablesSortDatesAndAmountsByValue() throws Exception {
        var services = isolatedServices();
        var staff = new AppRepository(DatabaseProvider.INSTANCE.getDatabase()).findLoginCredential("le.thu.ngan").user();
        var december = LocalDate.of(2026, 12, 31);
        var january = december.plusDays(1);
        var low = new FeeType(1, "A", "QA", true, CalculationBasis.FIXED, new BigDecimal("2.25"), december, true);
        var high = new FeeType(2, "B", "QB", true, CalculationBasis.FIXED, BigDecimal.TEN, january, true);
        showView(() -> new FeeView(services, staff));
        try {
            waitFor(() -> !((TableView<?>) root().lookup(".table-view")).getItems().isEmpty());
            boolean rates = ascendingOrder("Đơn giá gần nhất", low, high);
            fx(() -> { stage.getScene().setRoot(new ChargesView(services, staff)); return null; });
            waitFor(() -> !((TableView<?>) root().lookup(".table-view")).getItems().isEmpty());
            fx(() -> {
                var charges = (PagedTable<?>) root().lookup(".table-view");
                assertEquals(Math.min(25, charges.allRows().size()), charges.getItems().size());
                assertTrue(charges.pager.isVisible());
                return null;
            });
            var first = sampleCharge("12/2026", december);
            var second = sampleCharge("01/2027", january);
            assertAll(() -> assertTrue(rates, "Đơn giá"),
                    () -> assertTrue(ascendingOrder("Kỳ", first, second), "Kỳ"),
                    () -> assertTrue(ascendingOrder("Hạn nộp", first, second), "Hạn nộp"));
        } finally {
            fx(() -> { stage.close(); return null; });
        }
    }

    private static ChargeSummary sampleCharge(String period, LocalDate due) {
        return new ChargeSummary(1, 1, 1, "A101", "QA", "QA", period, CalculationBasis.FIXED,
                BigDecimal.ONE, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.TEN, ChargeStatus.UNPAID, due, null);
    }

    private <T> boolean ascendingOrder(String title, T first, T second) throws Exception {
        return fx(() -> {
            @SuppressWarnings("unchecked")
            var table = (TableView<T>) root().lookup(".table-view");
            var column = table.getColumns().stream().filter(c -> title.equals(c.getText())).findFirst().orElseThrow();
            table.getSortOrder().setAll(List.of(column));
            return table.getComparator().compare(first, second) < 0;
        });
    }

    @Test
    void accountantCanPreviewAndIssueWithoutLeavingAnUnownedModal() throws Exception {
        var services = isolatedServices();
        var repo = new AppRepository(DatabaseProvider.INSTANCE.getDatabase());
        var staff = repo.findLoginCredential("le.thu.ngan").user();
        var month = YearMonth.of(2097, 8);
        assertTrue(repo.listBillingPeriods().stream().noneMatch(p -> p.year() == 2097 && p.month() == 8));
        showView(() -> new BillingView(services, staff, id -> {}));
        var theme = fx(() -> new AppTheme(stage.getScene()));
        try {
            waitFor(() -> !root().lookup(".table-view").isDisabled());
            var create = fx(() -> root().lookupAll(".button").stream().filter(n -> n instanceof Button b
                    && "Phát hành kỳ thu".equals(b.getText())).map(Button.class::cast).findFirst().orElseThrow());
            Platform.runLater(create::fire);
            waitFor(() -> dialog() != null);
            var existing = repo.listBillingPeriods().getFirst();
            previewMonth(YearMonth.of(existing.year(), existing.month()));
            waitFor(() -> dialog() != null && dialog().getHeaderText().contains("đã được phát hành")
                    && !dialog().isDisabled());
            previewMonth(month);
            waitFor(() -> dialog() != null && dialog().getHeaderText().contains("08/2097"));
            fx(() -> {
                ((Button) dialog().lookupButton(dialog().getButtonTypes().getFirst())).fire();
                return null;
            });
            waitFor(() -> !create.isDisabled() && ((TableView<?>) root().lookup(".table-view")).getItems().stream()
                    .anyMatch(item -> item instanceof BillingPeriod p && p.year() == 2097 && p.month() == 8));
            assertTrue(fx(() -> hasMessage("Đã phát hành kỳ 08/2097")));
            assertTrue(fx(() -> Window.getWindows().stream().noneMatch(w -> w.getScene().getRoot() instanceof DialogPane)),
                    "A dialog still blocks the ledger");
        } finally {
            fx(() -> {
                theme.close();
                stage.close();
                return null;
            });
            for (var p : repo.listBillingPeriods()) {
                if (p.year() == 2097 && p.month() == 8) repo.deleteUnpaidPeriod(p.id(), staff.id(), p.chargeCount());
            }
        }
    }

    private void previewMonth(YearMonth month) throws Exception {
        fx(() -> {
            for (var node : dialog().lookupAll(".spinner")) {
                var values = (SpinnerValueFactory.IntegerSpinnerValueFactory) ((Spinner<?>) node).getValueFactory();
                values.setValue(values.getMax() == 12 ? month.getMonthValue() : month.getYear());
            }
            ((Button) dialog().lookupButton(dialog().getButtonTypes().getFirst())).fire();
            return null;
        });
    }

    @Test
    void overpaymentReturnsToLedgerWithoutAnotherModal() throws Exception {
        var services = isolatedServices();
        var db = DatabaseProvider.INSTANCE.getDatabase();
        var repo = new AppRepository(db);
        var staff = repo.findLoginCredential("le.thu.ngan").user();
        var reference = "QA-UI-" + java.util.UUID.randomUUID();
        showView(() -> new ChargesView(services, staff, true));
        try {
            waitFor(() -> !root().lookup(".table-view").isDisabled() && !root().lookupAll(".bm-row-menu").isEmpty());
            Platform.runLater(() -> root().lookupAll(".bm-row-menu").stream().map(MenuButton.class::cast)
                    .flatMap(menu -> menu.getItems().stream()).filter(item -> item.getText().equals("Ghi nhận thanh toán"))
                    .findFirst().orElseThrow().fire());
            waitFor(() -> dialog() != null);
            var fields = fx(() -> ((javafx.scene.layout.GridPane) dialog().getContent()).getChildren().stream()
                    .filter(TextField.class::isInstance).map(TextField.class::cast)
                    .collect(java.util.stream.Collectors.toMap(javafx.scene.layout.GridPane::getRowIndex, field -> field)));
            var amount = fields.get(1);
            String overpayment = fx(() -> Long.toString(Long.parseLong(amount.getText()) + 1));
            Runnable save = () -> {
                var pane = dialog();
                ((Button) pane.lookupButton(pane.getButtonTypes().getFirst())).fire();
            };
            Platform.runLater(() -> {
                amount.setText("10.000");
                fields.get(2).setText("QA");
                fields.get(5).setText(reference);
                save.run();
            });
            String errorTitle = "Không ghi nhận được thanh toán";
            waitFor(() -> dialog() == null || Window.getWindows().stream()
                    .anyMatch(w -> w instanceof Stage s && errorTitle.equals(s.getTitle())));
            assertTrue(repo.listPayments(reference).isEmpty(), "10.000 must never silently post as 10 VND");
            fx(() -> {
                Window.getWindows().stream().filter(w -> w instanceof Stage s && errorTitle.equals(s.getTitle()))
                        .findFirst().orElseThrow().hide();
                amount.setText(overpayment);
                return null;
            });
            Platform.runLater(save);
            waitFor(() -> Window.getWindows().stream().anyMatch(w -> w instanceof Stage s && "Xác nhận nộp dư".equals(s.getTitle())));
            fx(() -> {
                var warning = Window.getWindows().stream().filter(w -> w instanceof Stage s && "Xác nhận nộp dư".equals(s.getTitle()))
                        .map(w -> (DialogPane) w.getScene().getRoot()).findFirst().orElseThrow();
                ((Button) warning.lookupButton(warning.getButtonTypes().getFirst())).fire();
                return null;
            });
            waitFor(() -> dialog() == null && !root().lookup(".table-view").isDisabled());
            assertTrue(fx(() -> hasMessage("Đã lưu số dư nộp trước")));
            var receipts = repo.listPayments(reference);
            assertEquals(1, receipts.size());
            String day = Ui.date(receipts.getFirst().paidAt().toLocalDate());
            fx(() -> {
                stage.getScene().setRoot(new DashboardView(services, staff, null,
                        new DashboardView.Navigation(null, null, null, null, null, null)));
                return null;
            });
            waitFor(() -> hasMessage("Giao dịch hôm nay") && hasMessage("QA"));
            assertTrue(fx(() -> root().lookupAll(".bm-feed-row .bm-caption").stream()
                    .anyMatch(node -> node instanceof Label label && day.equals(label.getText()))),
                    "Daily receipts should display the accounting date, not midnight");
        } finally {
            fx(() -> { stage.close(); return null; });
            try (var connection = db.openConnection();
                 var credit = connection.prepareStatement("DELETE ac FROM apartment_credits ac JOIN payments p ON ac.source_payment_id=p.id WHERE p.reference=?");
                 var payment = connection.prepareStatement("DELETE FROM payments WHERE reference=?")) {
                credit.setString(1, reference);
                credit.executeUpdate();
                payment.setString(1, reference);
                payment.executeUpdate();
            }
        }
    }

    @Test
    void onlyStaffCanPrintTheWholePeriod() throws Exception {
        var services = isolatedServices();
        var home = services.apartments().list(new AppUser(1, "qa", "QA", Role.ADMIN)).getFirst();
        for (var role : Role.values()) {
            var user = new AppUser(99999, "qa", "QA", role, role == Role.RESIDENT ? home.id() : null);
            showView(() -> new ChargesView(services, user));
            try {
                waitFor(() -> root().lookup(".table-view") != null);
                assertEquals(role != Role.RESIDENT, fx(() -> root().lookupAll(".button").stream()
                        .anyMatch(b -> b instanceof Button btn && "In cả kỳ".equals(btn.getText()))), role.name());
            } finally { fx(() -> { stage.close(); return null; }); }
        }
    }

    @Test
    void requestEditorExplainsPersonalScope() throws Exception {
        var services = isolatedServices();
        var home = services.apartments().list(new AppUser(1, "qa", "QA", Role.ADMIN)).getFirst();
        var resident = new AppUser(99999, "member", "QA member", Role.RESIDENT, home.id());
        showView(() -> new ResidentRequestView(services, resident, true));
        try {
            waitFor(() -> dialog() != null);
            fx(() -> {
                assertTrue(dialog().getHeaderText().contains("tài khoản của bạn"));
                assertTrue(dialog().getHeaderText().contains("Ban quản trị"));
                return null;
            });
        } finally { fx(() -> { stage.close(); return null; }); }
    }

    @Test
    void monthlyReportOpensOlderMonthAndMatchesSharedTotals() throws Exception {
        var reports = isolatedServices().reports();
        var user = new AppUser(1, "qa", "QA", Role.ACCOUNTANT);
        var older = YearMonth.of(2020, 2);
        var billed = YearMonth.of(2026, 11);
        var totals = reports.report(user, billed);
        assertTrue(totals.cashReceived().signum() > 0 && totals.outstanding().signum() > 0);
        showView(() -> new MonthlyReportView(reports, user));
        try {
            waitFor(() -> hasMessage("Tỷ lệ thu hồi kỳ"));
            var field = fx(() -> root().lookupAll(".text-field").stream().filter(n -> "Tháng báo cáo".equals(n.getAccessibleText()))
                    .map(TextField.class::cast).findFirst().orElseThrow());
            fx(() -> {
                field.setText("2020-13");
                field.fireEvent(new javafx.event.ActionEvent());
                assertTrue(hasMessage("YYYY-MM"));
                assertTrue(root().lookupAll(".button").stream().filter(b -> b instanceof Button btn && btn.getText().startsWith("Xuất"))
                        .allMatch(Node::isDisabled));
                field.setText(older.toString());
                field.fireEvent(new javafx.event.ActionEvent());
                return null;
            });
            waitFor(() -> hasMessage("Tỷ lệ thu hồi kỳ 02/2020"));
            fx(() -> {
                field.setText(billed.toString());
                field.fireEvent(new javafx.event.ActionEvent());
                return null;
            });
            waitFor(() -> hasMessage("Tỷ lệ thu hồi kỳ 11/2026"));
            fx(() -> {
                assertTrue(hasMessage(Ui.money(totals.cashReceived())));
                assertTrue(hasMessage(Ui.money(totals.expenses())));
                assertTrue(hasMessage(Ui.money(totals.outstanding())));
                return null;
            });
        } finally { fx(() -> { stage.close(); return null; }); }
    }

    @Test
    void roleNavigationAtSupportedSizes() throws Exception {
        assertEquals(System.getenv("BLUEMOON_IT_DB_URL"), System.getenv("BLUEMOON_DB_URL"));
        assertTrue(System.getenv("BLUEMOON_DB_URL").startsWith("jdbc:mysql://127.0.0.1:"));
        var repo = new AppRepository(DatabaseProvider.INSTANCE.getDatabase());
        long apartment = repo.listApartments().stream().filter(a -> a.code().equals("A101")).findFirst().orElseThrow().id();
        String password = UUID.randomUUID().toString();
        var hash = BCrypt.hashpw(password, BCrypt.gensalt(4));
        Files.createDirectories(output);
        try { Platform.startup(() -> {}); } catch (IllegalStateException running) { /* shared JavaFX toolkit */ }
        var app = new BlueMoonApplication();
        var prefs = Preferences.userNodeForPackage(BlueMoonApplication.class);
        String dark = prefs.get("darkTheme", null);
        try {
            fx(() -> {
                Platform.setImplicitExit(false);
                stage = new Stage(StageStyle.UNDECORATED);
                stage.setX(-2500);
                app.start(stage);
                return null;
            });
            for (var role : List.of(Role.ADMIN, Role.ACCOUNTANT, Role.RESIDENT)) {
                String username = "qa.ui." + role.name().toLowerCase(java.util.Locale.ROOT);
                String email = username + "@example.invalid";
                String phone = "089888888" + role.ordinal();
                repo.createUser(username, hash, "QA " + role, role, role == Role.RESIDENT ? apartment : null, email, phone);
                waitFor(() -> root() instanceof LoginView);
                resize(1080, 700);
                capture(role + "-login");
                if (role == Role.ADMIN) {
                    fx(() -> {
                        var identifier = root().lookupAll(".bm-field-label").stream().map(Label.class::cast)
                                .map(Label::getLabelFor).filter(n -> n instanceof TextField && !(n instanceof PasswordField))
                                .findFirst().orElseThrow();
                        identifier.requestFocus();
                        assertInstanceOf(PasswordField.class, tabForward());
                        assertEquals("Hiện mật khẩu", tabForward().getAccessibleText());
                        assertEquals("Lấy lại mật khẩu", assertInstanceOf(Hyperlink.class, tabForward()).getText());
                        assertSame(root().lookup(".bm-primary"), tabForward());
                        return null;
                    });
                    login(username, UUID.randomUUID().toString());
                    waitFor(() -> hasMessage("Thông tin đăng nhập chưa đúng"));
                }
                String currentPassword = password;
                if (role == Role.RESIDENT) {
                    assertEquals("true", System.getenv("BLUEMOON_DESKTOP_DEMO_OTP"));
                    var identity = repo.listResidents(apartment).stream().map(r -> r.nationalId())
                            .filter(id -> id != null && id.matches("[0-9]{9}|[0-9]{12}")).findFirst().orElseThrow();
                    repo.verifyRecoveryPhone(repo.findLoginCredential(username).user().id(), identity, phone);
                    currentPassword = UUID.randomUUID().toString();
                    recoverPassword(identity, phone, currentPassword);
                    login(phone, password);
                    waitFor(() -> hasMessage("Thông tin đăng nhập chưa đúng"));
                }
                login(switch (role) { case ADMIN -> email; case ACCOUNTANT -> username; case RESIDENT -> phone; }, currentPassword);
                waitFor(() -> root() instanceof MainShell);
                if (role == Role.RESIDENT) checkPaymentPopup(repo, apartment, username);
                var buttons = fx(() -> {
                    // ScrollPane exposes its navigation children only after CSS creates its skin.
                    layoutViewport();
                    return root().lookupAll(".bm-nav-item").stream().map(ToggleButton.class::cast).toList();
                });
                var titles = fx(() -> buttons.stream().map(ToggleButton::getText).toList());
                assertTrue(titles.contains(role == Role.RESIDENT ? "Tổng quan" : "Bảng điều khiển"), role + " " + titles);
                assertEquals(role != Role.RESIDENT, titles.contains("Kỳ thu"));
                assertEquals(role == Role.ACCOUNTANT, titles.contains("Thu nợ"));
                assertEquals(role == Role.ADMIN, titles.contains("Tài khoản & phân quyền"));
                assertEquals(role != Role.ACCOUNTANT, titles.contains("Tài khoản hộ"));
                assertEquals(role != Role.ACCOUNTANT, titles.contains("Cộng đồng"));
                assertEquals(role != Role.RESIDENT, titles.contains("Lãi chậm nộp"));
                assertEquals(role == Role.ADMIN, titles.contains("Thẻ & nhà thầu"));
                assertEquals(role == Role.ACCOUNTANT, titles.contains("Nhà thầu"));
                assertAll(() -> assertTrue(titles.contains("Đóng góp"), role + " contributions"),
                        () -> assertEquals(role != Role.RESIDENT, titles.contains("Căn hộ"), role + " apartments"),
                        () -> assertEquals(role != Role.RESIDENT, titles.contains("Biến động cư trú"), role + " changes"));
                for (int width : List.of(1080, 1280, 1366)) {
                    resize(width, width == 1080 ? 700 : width == 1280 ? 820 : 768);
                    for (boolean night : List.of(false, true)) {
                        fx(() -> {
                            var toggle = (ToggleButton) root().lookup(".bm-theme-switch");
                            if (toggle.isSelected() != night) toggle.fire();
                            assertEquals(night, root().getStyleClass().contains("theme-dark"));
                            return null;
                        });
                        for (var button : buttons) {
                            fx(() -> { button.fire(); return null; });
                            waitFor(() -> root().lookupAll(".label").stream().noneMatch(n -> n instanceof Label l
                                    && l.isVisible() && l.getText() != null && l.getText().startsWith("Đang tải")));
                            String name = role + "-" + width + (night ? "-dark-" : "-light-") + buttons.indexOf(button);
                            fx(() -> {
                                layoutViewport();
                                var heading = (Label) root().lookup(".bm-topbar-title");
                                assertEquals(button.getText(), heading.getText(), name);
                                assertFalse(button.getAccessibleText().isBlank());
                                assertTrue(heading.localToScene(heading.getBoundsInLocal()).getMinY() > 0, name);
                                var primary = root().lookupAll(".bm-primary").stream().filter(node -> {
                                    for (Node n = node; n != null; n = n.getParent()) if (!n.isVisible()) return false;
                                    return true;
                                }).map(n -> ((ButtonBase) n).getText()).toList();
                                assertTrue(primary.size() <= 1, name + " " + primary);
                                assertTrue(root().lookupAll(".label").stream().noneMatch(n -> n instanceof Label l
                                        && l.getText() != null && l.getText().startsWith("Không tải được")), name);
                                if (role == Role.RESIDENT && button.getText().equals("Tổng quan")) {
                                    assertTrue(hasMessage("DEMO: Không chuyển tiền thật."), name);
                                }
                                if (role == Role.RESIDENT && button.getText().equals("Tài khoản hộ")) {
                                    assertTrue(root().lookupAll(".label").stream().anyMatch(n -> n instanceof Label l
                                            && l.getText() != null && l.getText().contains("Cấp lại mật khẩu")));
                                }
                                if (role == Role.RESIDENT && button.getText().equals("Đóng góp")) {
                                    var rows = ((TableView<?>) root().lookup(".table-view")).getItems();
                                    assertFalse(rows.isEmpty());
                                    assertTrue(rows.stream().allMatch(item -> ((com.bluemoon.model.Domain.ContributionRecord) item)
                                            .apartmentCode().equals("A101")));
                                    assertTrue(hasMessage("Tổng đóng góp của hộ: " + Ui.money(java.math.BigDecimal.valueOf(50000))));
                                    var received = root().lookupAll(".table-cell").stream()
                                            .filter(n -> n instanceof TableCell<?, ?> cell && !cell.isEmpty()
                                                    && "Ngày nhận".equals(cell.getTableColumn().getText()))
                                            .map(Labeled.class::cast).findFirst().orElseThrow();
                                    assertFalse(received.isTextTruncated(), name + " clipped contribution date");
                                    assertTrue(root().lookupAll(".button").stream().anyMatch(n -> n instanceof Button b
                                            && "Xuất CSV".equals(b.getText()) && !b.isDisabled()));
                                    assertNull(root().lookup(".combo-box"));
                                    assertNull(root().lookup(".bm-primary"));
                                }
                                if (button.getText().equals("Lãi chậm nộp")) {
                                    var formula = root().lookupAll(".label").stream().filter(Label.class::isInstance)
                                            .map(Label.class::cast).filter(l -> l.getText() != null && l.getText().startsWith("Lãi đơn"))
                                            .findFirst().orElseThrow();
                                    assertFalse(formula.isTextTruncated(), name + " clipped interest formula");
                                }
                                if (button.getText().equals("Biến động cư trú")) {
                                    assertEquals(role == Role.ADMIN, root().lookupAll(".button").stream()
                                            .anyMatch(n -> n instanceof Button b && "Ghi nhận biến động".equals(b.getText())));
                                }
                                if (button.getText().equals("Căn hộ")) {
                                    var edit = root().lookupAll(".button").stream().filter(n -> n instanceof Button b
                                            && "Sửa".equals(b.getText())).findFirst();
                                    assertEquals(role == Role.ADMIN, edit.isPresent());
                                    edit.ifPresent(b -> assertTrue(b.localToScene(b.getBoundsInLocal()).getMaxX() <= width - 32,
                                            name + " hidden apartment edit button"));
                                    var floor = assertInstanceOf(ComboBox.class, root().lookup(".combo-box"));
                                    var table = (PagedTable<?>) root().lookup(".table-view");
                                    var areas = table.lookupAll(".table-cell").stream().filter(TableCell.class::isInstance)
                                            .map(TableCell.class::cast).filter(c -> !c.isEmpty() && c.getText() != null
                                                    && c.getText().endsWith(" m²")).toList();
                                    assertFalse(areas.isEmpty(), name);
                                    assertTrue(areas.stream().noneMatch(Labeled::isTextTruncated), name + " clipped apartment area");
                                    int count = table.allRows().size();
                                    assertEquals(Math.min(25, count), table.getItems().size());
                                    floor.getSelectionModel().select(1);
                                    assertFalse(table.getItems().isEmpty());
                                    assertTrue(table.allRows().size() < count);
                                    assertTrue(table.allRows().stream().allMatch(item ->
                                            ((com.bluemoon.model.Domain.Apartment) item).floor() == 1));
                                    var map = root().lookupAll(".button").stream().filter(Button.class::isInstance)
                                            .map(Button.class::cast).filter(b -> "Sơ đồ theo tầng".equals(b.getText())).findFirst().orElseThrow();
                                    map.fire();
                                    var units = root().lookupAll(".floor-unit");
                                    assertEquals(table.allRows().size(), units.size());
                                    assertTrue(units.stream().anyMatch(n -> n instanceof Labeled l && l.getText().startsWith("A101")));
                                    assertTrue(units.stream().allMatch(n -> (n instanceof Button) == (role == Role.ADMIN)));
                                    map.fire();
                                    floor.getSelectionModel().selectFirst();
                                    assertEquals(count, table.allRows().size());
                                    assertEquals(Math.min(25, count), table.getItems().size());
                                }
                                if (button.getText().equals("Kỳ thu")) {
                                    var cells = root().lookupAll(".table-cell").stream().filter(TableCell.class::isInstance)
                                            .map(TableCell.class::cast).filter(c -> !c.isEmpty()).toList();
                                    assertFalse(cells.isEmpty(), name);
                                    assertTrue(cells.stream().noneMatch(Labeled::isTextTruncated), name + " clipped billing data");
                                    var ledger = root().lookupAll(".bm-row-menu").stream().filter(MenuButton.class::isInstance)
                                            .map(MenuButton.class::cast).filter(m -> m.getAccessibleText() != null
                                                    && m.getAccessibleText().startsWith("Sổ kỳ")).findFirst().orElseThrow();
                                    assertTrue(ledger.localToScene(ledger.getBoundsInLocal()).getMaxX() <= width - 32,
                                            name + " hidden period menu");
                                    for (String action : List.of("Chốt sổ tháng", "Phát hành bổ sung", "Xóa kỳ thu")) {
                                        assertEquals(role == Role.ACCOUNTANT, ledger.getItems().stream()
                                                .anyMatch(i -> action.equals(i.getText())), action);
                                    }
                                    assertEquals(role == Role.ACCOUNTANT, root().lookupAll(".button").stream()
                                            .anyMatch(n -> n instanceof Button b && b.getText().equals("Phát hành kỳ thu")));
                                }
                                return null;
                            });
                            if (buttons.indexOf(button) == 0 || List.of("Kỳ thu", "Nhân khẩu", "Phí & công nợ", "Công nợ theo hộ",
                                    "Bảng kê phải thu", "Căn hộ", "Thông báo thu phí", "Tài khoản hộ", "Cộng đồng",
                                    "Thẻ & nhà thầu", "Nhà thầu", "Lãi chậm nộp", "Đóng góp", "Sổ chi phí").contains(button.getText())) capture(name);
                        }
                    }
                }
                Files.write(output.resolve(role + "-navigation.txt"), titles);
                fx(() -> {
                    var menu = (MenuButton) root().lookup(".bm-user-card");
                    menu.getItems().stream().filter(i -> i.getText().equals("Đăng xuất")).findFirst().orElseThrow().fire();
                    return null;
                });
            }
        } finally {
            fx(() -> { app.stop(); stage.close(); return null; });
            if (dark == null) prefs.remove("darkTheme"); else prefs.put("darkTheme", dark);
        }
    }

    private int viewportWidth, viewportHeight;

    private void checkPaymentPopup(AppRepository repo, long apartment, String username) throws Exception {
        var staff = repo.findLoginCredential("le.thu.ngan").user();
        var resident = repo.findLoginCredential(username).user();
        var collections = new CollectionService(repo);
        var charge = collections.charges(resident, null, "").stream()
                .filter(c -> c.apartmentId() == apartment && c.balance().signum() > 0).findFirst().orElseThrow();
        String reference = "QA-POPUP-" + UUID.randomUUID();
        var db = DatabaseProvider.INSTANCE.getDatabase();
        try {
            collections.recordPayment(staff, charge.id(), java.math.BigDecimal.ONE, "QA", java.time.LocalDate.now(),
                    com.bluemoon.model.Domain.PaymentMethod.CASH, reference, "");
            var id = collections.payments(resident, reference).getFirst().id();
            waitFor(() -> dialog() != null && "Đã nhận tiền".equals(dialog().getHeaderText()));
            fx(() -> {
                var popup = dialog();
                assertTrue(popup.getContentText().contains("PT-" + id));
                assertEquals("Tải biên lai PDF", popup.getButtonTypes().getFirst().getText());
                ((Button) popup.lookupButton(popup.getButtonTypes().getLast())).fire();
                return null;
            });
            var notices = new com.bluemoon.dao.ResidentNoticeRepository(db);
            for (int i = 0; i < 50 && notices.pendingPayment(resident.id(), apartment) != null; i++) Thread.sleep(100);
            assertNull(notices.pendingPayment(resident.id(), apartment));
        } finally {
            try (var connection = db.openConnection(); var delete = connection.prepareStatement("DELETE FROM payments WHERE reference=?")) {
                delete.setString(1, reference);
                delete.executeUpdate();
            }
        }
    }

    private void resize(int width, int height) throws Exception {
        fx(() -> {
            viewportWidth = width;
            viewportHeight = height;
            layoutViewport();
            return null;
        });
    }

    // Test the JavaFX content area, independent of how Windows constrains an off-screen Stage.
    private void layoutViewport() {
        var page = (javafx.scene.layout.Region) root();
        page.applyCss();
        page.resize(viewportWidth, viewportHeight);
        page.layout();
        assertEquals(viewportWidth, page.getWidth());
        assertEquals(viewportHeight, page.getHeight());
    }

    private boolean hasMessage(String message) {
        return root().lookupAll(".label").stream().anyMatch(n -> n instanceof Label l && l.isVisible()
                && l.getText() != null && l.getText().contains(message));
    }

    private TextField field(String label) {
        return root().lookupAll(".bm-field-label").stream().map(Label.class::cast)
                .filter(l -> label.equals(l.getText())).map(Label::getLabelFor).map(TextField.class::cast)
                .findFirst().orElseThrow(() -> new AssertionError(label));
    }

    private void recoverPassword(String identity, String phone, String replacement) throws Exception {
        fx(() -> { ((Hyperlink) root().lookup(".hyperlink")).fire(); return null; });
        capture("UI-27-recovery");
        fx(() -> {
            field("CCCD/CMND").setText(identity);
            field("Số điện thoại").setText(phone);
            ((Button) root().lookup(".bm-primary")).fire();
            return null;
        });
        waitFor(() -> hasMessage("Xác minh mã OTP"));
        fx(() -> {
            field("Mã OTP").setText("000000");
            field("Mật khẩu mới").setText(replacement);
            field("Nhập lại mật khẩu mới").setText(replacement);
            ((Button) root().lookup(".bm-primary")).fire();
            return null;
        });
        waitFor(() -> hasMessage("Mã không hợp lệ"));
        fx(() -> {
            assertSame(field("Mã OTP"), stage.getScene().getFocusOwner());
            field("Mã OTP").setText(com.bluemoon.recovery.RecoveryService.DEMO_OTP);
            ((Button) root().lookup(".bm-primary")).fire();
            return null;
        });
        waitFor(() -> {
            for (var window : javafx.stage.Window.getWindows()) {
                if (window.getScene().getRoot() instanceof DialogPane pane
                        && "Đã đặt lại mật khẩu".equals(pane.getHeaderText())) {
                    ((Button) pane.lookupButton(ButtonType.OK)).fire();
                    return true;
                }
            }
            return false;
        });
    }

    private void login(String identifier, String password) throws Exception {
        fx(() -> {
            var fields = root().lookupAll(".bm-field-label").stream().map(Label.class::cast)
                    .map(Label::getLabelFor).filter(TextField.class::isInstance).map(TextField.class::cast).toList();
            assertEquals(2, fields.size());
            for (var field : fields) field.setText(field instanceof PasswordField ? password : identifier);
            ((Button) root().lookup(".bm-primary")).fire();
            return null;
        });
    }

    private Node tabForward() {
        var scene = stage.getScene();
        scene.getFocusOwner().fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,
                "\t", "\t", javafx.scene.input.KeyCode.TAB, false, false, false, false));
        return scene.getFocusOwner();
    }

    private Parent root() { return stage.getScene().getRoot(); }

    private void capture(String file) throws Exception {
        var image = fx(() -> {
            var viewport = new javafx.scene.SnapshotParameters();
            layoutViewport();
            viewport.setViewport(new javafx.geometry.Rectangle2D(0, 0, viewportWidth, viewportHeight));
            var result = root().snapshot(viewport, null);
            // The first snapshot can apply a pending native resize to the scene root.
            if (root().getLayoutBounds().getWidth() != viewportWidth || root().getLayoutBounds().getHeight() != viewportHeight) {
                layoutViewport();
                root().snapshot(viewport, result);
            }
            assertEquals(viewportWidth, root().getLayoutBounds().getWidth(), file);
            assertEquals(viewportHeight, root().getLayoutBounds().getHeight(), file);
            return result;
        });
        saveSnapshot(file, image);
    }

    private void saveSnapshot(String file, javafx.scene.image.Image image) throws Exception {
        Files.createDirectories(output);
        int w = (int) image.getWidth(), h = (int) image.getHeight();
        var pixels = new int[w * h];
        image.getPixelReader().getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), pixels, 0, w);
        var buffered = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        buffered.setRGB(0, 0, w, h, pixels, 0, w);
        ImageIO.write(buffered, "png", output.resolve(file + ".png").toFile());
    }

    private static <T> T fx(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(15, TimeUnit.SECONDS);
    }

    private static void waitFor(Callable<Boolean> ready) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        do {
            Thread.sleep(100);
            if (fx(ready)) return;
        } while (System.nanoTime() < end);
        fail("Timed out waiting for JavaFX");
    }
}
