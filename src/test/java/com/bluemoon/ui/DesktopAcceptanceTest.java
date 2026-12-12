package com.bluemoon.ui;

import com.bluemoon.config.Database;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.Role;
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

    @Test
    void roleNavigationAtSupportedSizes() throws Exception {
        assertEquals(System.getenv("BLUEMOON_IT_DB_URL"), System.getenv("BLUEMOON_DB_URL"));
        assertTrue(System.getenv("BLUEMOON_DB_URL").startsWith("jdbc:mysql://127.0.0.1:"));
        var repo = new AppRepository(new Database());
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
                                if (button.getText().equals("Căn hộ")) {
                                    var edit = root().lookupAll(".button").stream().filter(n -> n instanceof Button b
                                            && b.getText().equals("Sửa")).findFirst().orElseThrow();
                                    assertTrue(edit.localToScene(edit.getBoundsInLocal()).getMaxX() <= width - 32,
                                            name + " hidden apartment edit button");
                                    var floor = assertInstanceOf(ComboBox.class, root().lookup(".combo-box"));
                                    var table = (TableView<?>) root().lookup(".table-view");
                                    var areas = table.lookupAll(".table-cell").stream().filter(TableCell.class::isInstance)
                                            .map(TableCell.class::cast).filter(c -> !c.isEmpty() && c.getText() != null
                                                    && c.getText().endsWith(" m²")).toList();
                                    assertFalse(areas.isEmpty(), name);
                                    assertTrue(areas.stream().noneMatch(Labeled::isTextTruncated), name + " clipped apartment area");
                                    int count = table.getItems().size();
                                    floor.getSelectionModel().select(1);
                                    assertFalse(table.getItems().isEmpty());
                                    assertTrue(table.getItems().size() < count);
                                    assertTrue(table.getItems().stream().allMatch(item ->
                                            ((com.bluemoon.model.Domain.Apartment) item).floor() == 1));
                                    floor.getSelectionModel().selectFirst();
                                    assertEquals(count, table.getItems().size());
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
                                    assertEquals(role == Role.ACCOUNTANT, ledger.getItems().stream()
                                            .anyMatch(i -> i.getText().equals("Chốt sổ tháng")));
                                    assertEquals(role == Role.ACCOUNTANT, root().lookupAll(".button").stream()
                                            .anyMatch(n -> n instanceof Button b && b.getText().equals("Phát hành kỳ thu")));
                                }
                                return null;
                            });
                            if (buttons.indexOf(button) == 0 || List.of("Kỳ thu", "Nhân khẩu", "Phí & công nợ", "Công nợ theo hộ",
                                    "Bảng kê phải thu", "Căn hộ", "Thông báo thu phí", "Tài khoản hộ", "Cộng đồng",
                                    "Thẻ & nhà thầu", "Nhà thầu", "Lãi chậm nộp").contains(button.getText())) capture(name);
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
