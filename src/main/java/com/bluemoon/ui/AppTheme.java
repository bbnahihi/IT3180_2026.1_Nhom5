package com.bluemoon.ui;

import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.ListChangeListener;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.layout.Region;
import javafx.scene.text.Font;
import javafx.stage.Window;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.prefs.Preferences;

final class AppTheme {
    private static final List<String> STYLESHEETS = List.of(
            AppTheme.class.getResource("/ui/app.css").toExternalForm(),
            AppTheme.class.getResource("/css/bluemoon.css").toExternalForm());

    static {
        for (String resource : List.of("BeVietnamPro-Regular", "BeVietnamPro-Medium", "BeVietnamPro-SemiBold",
                "BeVietnamPro-Bold", "IBMPlexSans-Medium", "IBMPlexSans-SemiBold")) {
            String path = "/fonts/" + resource + ".ttf";
            try (var input = Objects.requireNonNull(AppTheme.class.getResourceAsStream(path), path)) {
                Font font = Objects.requireNonNull(Font.loadFont(input, 14), path);
                System.getLogger(AppTheme.class.getName()).log(System.Logger.Level.INFO,
                        "{0}: family=\"{1}\", name=\"{2}\"", resource, font.getFamily(), font.getName());
            } catch (IOException failure) {
                throw new UncheckedIOException(path, failure);
            }
        }
    }

    static void applyStylesheets(Scene scene) {
        scene.getStylesheets().addAll(STYLESHEETS);
    }

    private static final String DARK_CLASS = "theme-dark";
    private static final String DARK_KEY = "darkTheme";

    private final Scene scene;
    private final Preferences preferences = Preferences.userNodeForPackage(BlueMoonApplication.class);
    private final BooleanProperty dark = new SimpleBooleanProperty(preferences.getBoolean(DARK_KEY, false));
    private final ListChangeListener<Window> windows = change -> {
        while (change.next()) change.getAddedSubList().forEach(this::styleDialog);
    };

    AppTheme(Scene scene) {
        this.scene = scene;
        applyStylesheets(scene);
        styleRoot(scene.getRoot());
        scene.rootProperty().addListener((observable, previous, root) -> styleRoot(root));
        Window.getWindows().addListener(windows);
    }

    Button switchButton() {
        Button button = Ui.button("", false);
        button.textProperty().bind(Bindings.when(dark).then("Chế độ sáng").otherwise("Chế độ tối"));
        button.setOnAction(event -> {
            dark.set(!dark.get());
            styleRoot(scene.getRoot());
            Window.getWindows().forEach(this::styleDialog);
            preferences.putBoolean(DARK_KEY, dark.get());
        });
        return button;
    }

    void close() {
        Window.getWindows().removeListener(windows);
    }

    private void styleRoot(Parent root) {
        if (dark.get()) {
            if (!root.getStyleClass().contains(DARK_CLASS)) root.getStyleClass().add(DARK_CLASS);
        } else {
            root.getStyleClass().remove(DARK_CLASS);
        }
    }

    private void styleDialog(Window window) {
        if (window.getScene() == null || !(window.getScene().getRoot() instanceof DialogPane pane)) return;
        styleRoot(pane);
        boolean primaryAssigned = false;
        for (var type : pane.getButtonTypes()) {
            if (pane.lookupButton(type) instanceof Button button) {
                if (!button.getStyleClass().contains("bm-btn")) {
                    if (type == ButtonType.CANCEL) button.setText("Hủy");
                    ButtonBar.setButtonUniformSize(button, false);
                    // ButtonBar may have measured the button before the BlueMoon font was applied.
                    button.setPrefWidth(Region.USE_COMPUTED_SIZE);
                    button.setMinWidth(Region.USE_PREF_SIZE);
                    boolean primary = type.getButtonData().isDefaultButton() && !primaryAssigned;
                    button.getStyleClass().addAll("bm-btn", primary ? "bm-primary" : "bm-secondary");
                }
                primaryAssigned |= button.getStyleClass().contains("bm-primary");
            }
        }
        for (String stylesheet : STYLESHEETS) {
            if (!pane.getStylesheets().contains(stylesheet)) pane.getStylesheets().add(stylesheet);
        }
    }
}
