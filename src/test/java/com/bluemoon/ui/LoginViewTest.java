package com.bluemoon.ui;

import javafx.application.Platform;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.Test;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class LoginViewTest {
    @Test
    void identifierLabelAndPromptAdvertiseAllLoginMethods() throws Exception {
        assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
        var check = new FutureTask<>(() -> {
            var view = new LoginView(null, null, ignored -> {}, null);
            var form = ((ScrollPane) view.lookup(".scroll-pane")).getContent();
            return form.lookupAll(".bm-field-label").stream().anyMatch(node -> node instanceof Label label
                    && label.getLabelFor() instanceof TextField input
                    && label.getText().equals("Tên đăng nhập, email hoặc số điện thoại")
                    && input.getPromptText().contains("tên đăng nhập, email hoặc số điện thoại"));
        });
        try {
            Platform.startup(check);
        } catch (IllegalStateException alreadyStarted) {
            Platform.runLater(check);
        }
        assertTrue(check.get(15, TimeUnit.SECONDS));
    }
}
