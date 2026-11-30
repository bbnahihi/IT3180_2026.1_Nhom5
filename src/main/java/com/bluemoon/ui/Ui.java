package com.bluemoon.ui;

import javafx.concurrent.Task;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.WindowEvent;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

final class Ui {
    private static final NumberFormat CURRENCY = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("vi-VN"));
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private Ui() {}

    static VBox page(String title, String subtitle, Node... content) {
        VBox box = new VBox(20, pageHeader(title, subtitle));
        box.getStyleClass().add("page");
        box.getChildren().addAll(content);
        return box;
    }

    static VBox pageHeader(String title, String subtitle) {
        VBox header = new VBox(4, label(title, "page-title"));
        if (subtitle != null && !subtitle.isBlank()) {
            Label intro = label(subtitle, "page-subtitle");
            intro.setWrapText(true);
            header.getChildren().add(intro);
        }
        return header;
    }

    static Label label(String value, String style) {
        Label label = new Label(value);
        if (style != null && !style.isBlank()) label.getStyleClass().add(style);
        return label;
    }

    static Button button(String text, boolean primary) {
        Button button = new Button(text);
        button.getStyleClass().add(primary ? "button-primary" : "button-secondary");
        button.setFocusTraversable(true);
        return button;
    }

    static <T> TableColumn<T, Void> actionColumn(String title, Function<T, Node> content) {
        TableColumn<T, Void> column = new TableColumn<>(title);
        column.setSortable(false);
        column.setMinWidth(116);
        column.setCellFactory(ignored -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(null);
                if (empty || getIndex() < 0 || getIndex() >= getTableView().getItems().size()) return;
                setGraphic(content.apply(getTableView().getItems().get(getIndex())));
            }
        });
        return column;
    }

    static TextField textField(String prompt) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.getStyleClass().add("form-field");
        return field;
    }

    static Region spacer() {
        Region region = new Region();
        HBox.setHgrow(region, Priority.ALWAYS);
        return region;
    }

    static String money(BigDecimal value) {
        return CURRENCY.format(value == null ? BigDecimal.ZERO : value);
    }

    static String date(LocalDate value) {
        return value == null ? "—" : DATE.format(value);
    }

    static void error(String title, Throwable error) {
        String message = error.getMessage();
        if (error instanceof java.sql.SQLIntegrityConstraintViolationException
                || (error instanceof java.sql.SQLException sql && "23000".equals(sql.getSQLState()))) {
            message = "Dữ liệu đã tồn tại hoặc đang được sử dụng trong kỳ thu.";
        } else if (message == null || message.isBlank()) {
            message = "Đã có lỗi xảy ra. Vui lòng thử lại.";
        }
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.setContentText(message);
        alert.showAndWait();
    }

    static void info(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.setContentText(message);
        alert.showAndWait();
    }

    static <T> void runInBackground(Callable<T> operation, Consumer<T> done, Consumer<Throwable> failed) {
        var task = new Task<T>() {
            @Override
            protected T call() throws Exception {
                return operation.call();
            }
        };
        task.setOnSucceeded(event -> done.accept(task.getValue()));
        task.setOnFailed(event -> failed.accept(task.getException()));
        Thread.startVirtualThread(task);
    }

    static <T> void submitInBackground(Dialog<ButtonType> dialog, ButtonType action, String pendingText,
                                       Callable<T> operation, Consumer<T> done, Consumer<Throwable> failed) {
        var pane = dialog.getDialogPane();
        Button submit = (Button) pane.lookupButton(action);
        if (submit.isDisabled()) return;
        String originalText = submit.getText();
        var window = pane.getScene().getWindow();
        var previousCloseHandler = dialog.getOnCloseRequest();
        EventHandler<WindowEvent> keepOpen = event -> event.consume();
        window.addEventFilter(WindowEvent.WINDOW_CLOSE_REQUEST, keepOpen);
        dialog.setOnCloseRequest(event -> event.consume());
        pane.setDisable(true);
        submit.setText(pendingText);
        Runnable restore = () -> {
            window.removeEventFilter(WindowEvent.WINDOW_CLOSE_REQUEST, keepOpen);
            dialog.setOnCloseRequest(previousCloseHandler);
            pane.setDisable(false);
            submit.setText(originalText);
        };
        runInBackground(operation, result -> {
            restore.run();
            dialog.setResult(action);
            done.accept(result);
        }, failure -> {
            restore.run();
            failed.accept(failure);
        });
    }

    static FlowPane toolbar(Node... nodes) {
        FlowPane box = new FlowPane(12, 10, nodes);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setPadding(new Insets(0, 0, 4, 0));
        return box;
    }
}
