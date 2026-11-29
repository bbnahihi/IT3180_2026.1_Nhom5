package com.bluemoon.ui;

import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.ListChangeListener;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.DialogPane;
import javafx.stage.Window;

import java.util.prefs.Preferences;

final class AppTheme {
    private static final String STYLESHEET = AppTheme.class.getResource("/ui/app.css").toExternalForm();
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
        scene.getStylesheets().add(STYLESHEET);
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
        if (dark.get()) {
            if (!pane.getStylesheets().contains(STYLESHEET)) pane.getStylesheets().add(STYLESHEET);
        } else {
            pane.getStylesheets().remove(STYLESHEET);
        }
    }
}
