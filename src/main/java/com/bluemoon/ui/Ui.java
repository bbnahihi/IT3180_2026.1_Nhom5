package com.bluemoon.ui;

import com.bluemoon.model.Domain.ChargeStatus;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.concurrent.Task;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import javafx.util.converter.LocalDateStringConverter;
import org.kordamp.ikonli.javafx.FontIcon;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

final class Ui {
    private static final NumberFormat CURRENCY = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("vi-VN"));
    private static final DateTimeFormatter PERIOD = DateTimeFormatter.ofPattern("MM/uuuu");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private static final DateTimeFormatter DATE_INPUT = DateTimeFormatter.ofPattern("d/M/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    static {
        // Unit prices retain fractional đồng. Settled amounts are already whole đồng.
        CURRENCY.setMaximumFractionDigits(2);
    }

    private Ui() {}

    static Label label(String value, String style) {
        Label label = new Label(value);
        if (style != null && !style.isBlank()) label.getStyleClass().add(style);
        return label;
    }

    static Button button(String text, boolean primary) {
        Button button = new Button(text);
        button.getStyleClass().addAll("bm-btn", primary ? "bm-primary" : "bm-secondary");
        return button;
    }

    static Button pagerButton(String icon, String title) {
        var button = new Button("", new FontIcon("fth-" + icon));
        button.getStyleClass().addAll("bm-page", "nav");
        button.setAccessibleText(title);
        button.setTooltip(new javafx.scene.control.Tooltip(title));
        return button;
    }

    static <T> TableView<T> table() {
        TableView<T> table = new TableView<>();
        styleTable(table);
        return table;
    }

    static void styleTable(TableView<?> table) {
        table.getStyleClass().add("bm-table");
        table.setPlaceholder(empty("Chưa có dữ liệu."));
    }

    static <T> void fitTableColumns(TableView<T> table) {
        // The constrained policy hides the horizontal scrollbar even when columns hit their minimum widths.
        table.columnResizePolicyProperty().bind(javafx.beans.binding.Bindings.createObjectBinding(() -> {
            double minimum = table.getVisibleLeafColumns().stream().mapToDouble(TableColumn::getMinWidth).sum();
            return table.getWidth() >= minimum + 16
                    ? TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN : TableView.UNCONSTRAINED_RESIZE_POLICY;
        }, table.widthProperty(), table.getVisibleLeafColumns()));
    }

    static VBox tableCard(TableView<?> table, Node... controls) {
        VBox card = new VBox();
        card.getStyleClass().add("bm-card");
        table.getStyleClass().add("bm-table-embedded");
        for (Node control : controls) {
            if (control instanceof FlowPane flow) {
                flow.setPadding(new Insets(16, 16, 12, 16));
                flow.getStyleClass().add("bm-toolbar");
            } else {
                VBox.setMargin(control, new Insets(0, 16, 8, 16));
            }
        }
        card.getChildren().addAll(controls);
        card.getChildren().add(table);
        if (table instanceof PagedTable<?> paged) card.getChildren().add(paged.pager);
        VBox.setVgrow(table, Priority.ALWAYS);
        VBox.setVgrow(card, Priority.ALWAYS);
        return card;
    }

    static VBox empty(String message) {
        return empty(label(message, "bm-muted"));
    }

    static VBox empty(Label message) {
        message.setWrapText(true);
        var icon = new javafx.scene.layout.StackPane(new FontIcon("fth-inbox"));
        icon.getStyleClass().add("bm-empty-art");
        var box = new VBox(icon, message);
        box.getStyleClass().add("bm-empty");
        return box;
    }

    static <T> TableColumn<T, String> textColumn(String title, double minWidth, double prefWidth,
                                                Function<T, String> value) {
        return formattedColumn(title, minWidth, prefWidth, value, Function.identity());
    }

    static <T> TableColumn<T, YearMonth> periodColumn(String title, double minWidth, double prefWidth,
                                                      Function<T, String> label) {
        return formattedColumn(title, minWidth, prefWidth,
                row -> YearMonth.parse(label.apply(row), PERIOD), PERIOD::format);
    }

    static <T> TableColumn<T, LocalDate> dateColumn(String title, double minWidth, double prefWidth,
                                                   Function<T, LocalDate> value) {
        return formattedColumn(title, minWidth, prefWidth, value, Ui::date);
    }

    static <T, V> TableColumn<T, V> formattedColumn(String title, double minWidth, double prefWidth,
                                                    Function<T, V> value, Function<V, String> format) {
        var column = new TableColumn<T, V>(title);
        column.setMinWidth(minWidth);
        column.setPrefWidth(prefWidth);
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(value.apply(cell.getValue())));
        column.setCellFactory(ignored -> new TableCell<>() {
            private final javafx.scene.control.Tooltip fullText = new javafx.scene.control.Tooltip();
            {
                fullText.setWrapText(true);
                fullText.setMaxWidth(360);
                fullText.textProperty().bind(textProperty());
                tooltipProperty().bind(javafx.beans.binding.Bindings.when(textTruncatedProperty())
                        .then(fullText).otherwise((javafx.scene.control.Tooltip) null));
            }

            @Override protected void updateItem(V value, boolean empty) {
                super.updateItem(value, empty);
                setText(empty ? null : format.apply(value));
            }
        });
        return column;
    }

    static <T> TableColumn<T, BigDecimal> moneyColumn(String title, Function<T, BigDecimal> value) {
        var column = new TableColumn<T, BigDecimal>(title);
        column.getStyleClass().add("money");
        column.setMinWidth(104);
        column.setCellValueFactory(cell -> {
            BigDecimal amount = value.apply(cell.getValue());
            return new ReadOnlyObjectWrapper<>(amount == null ? BigDecimal.ZERO : amount);
        });
        column.setCellFactory(ignored -> new TableCell<>() {
            @Override protected void updateItem(BigDecimal amount, boolean empty) {
                super.updateItem(amount, empty);
                setText(empty || amount == null ? null : money(amount));
                pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("debt"),
                        !empty && amount != null && amount.signum() > 0 && column.getStyleClass().contains("balance"));
            }
        });
        return column;
    }

    static String chargeStatus(ChargeStatus status) {
        return switch (status) {
            case NO_CHARGE -> "Không phát sinh";
            case PAID -> "Đã thanh toán";
            case PARTIALLY_PAID -> "Thu một phần";
            case UNPAID -> "Chưa thu";
        };
    }

    static Label chargePill(ChargeStatus status) {
        return pill(chargeStatus(status), switch (status) {
            case NO_CHARGE -> "neutral";
            case PAID -> "paid";
            case PARTIALLY_PAID -> "partial";
            case UNPAID -> "unpaid";
        });
    }

    static Label pill(String text, String variant) {
        var label = label(text, "bm-pill");
        label.getStyleClass().add(variant);
        var dot = new Circle(3);
        dot.getStyleClass().add("bm-pill-dot");
        label.setGraphic(dot);
        return label;
    }

    static <T> TableColumn<T, ChargeStatus> chargeStatusColumn(Function<T, ChargeStatus> value) {
        var column = new TableColumn<T, ChargeStatus>("Trạng thái");
        column.setMinWidth(145);
        column.setComparator(java.util.Comparator.comparing(Ui::chargeStatus));
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(value.apply(cell.getValue())));
        column.setCellFactory(ignored -> new TableCell<>() {
            @Override protected void updateItem(ChargeStatus status, boolean empty) {
                super.updateItem(status, empty);
                setGraphic(empty || status == null ? null : chargePill(status));
            }
        });
        return column;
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
                Node actions = content.apply(getTableView().getItems().get(getIndex()));
                if (actions instanceof HBox buttons) {
                    buttons.setAlignment(Pos.CENTER_LEFT);
                    for (Node child : buttons.getChildren()) {
                        if (child instanceof Button button) {
                            button.getStyleClass().add("bm-sm");
                            button.setMinWidth(Region.USE_PREF_SIZE);
                        }
                    }
                }
                setGraphic(actions);
            }
        });
        return column;
    }

    static TextField textField(String prompt) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.getStyleClass().add("bm-input");
        return field;
    }

    static Region spacer() {
        Region region = new Region();
        HBox.setHgrow(region, Priority.ALWAYS);
        return region;
    }

    static BigDecimal parseVnd(String input) {
        String value = input == null ? "" : input.strip();
        if (!value.matches("[0-9]{1,15}")) {
            throw new IllegalArgumentException("Nhập số tiền nguyên VND bằng chữ số, không dùng dấu phân cách. Ví dụ 10000.");
        }
        return new BigDecimal(value);
    }

    static String money(BigDecimal value) {
        return CURRENCY.format(value == null ? BigDecimal.ZERO : value);
    }

    static DatePicker datePicker(LocalDate initialDate) {
        var picker = new DatePicker(initialDate);
        picker.setConverter(new LocalDateStringConverter(DATE, DATE_INPUT));
        picker.setPromptText("dd/mm/yyyy");
        return picker;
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
        showAlert(title, message, "danger", "alert-circle");
    }

    static void info(String title, String message) {
        showAlert(title, message, "info", "info");
    }

    static void success(String title, String message) {
        showAlert(title, message, "success", "check-circle");
    }

    static Label inlineStatus() {
        var status = label("", "bm-field-label");
        status.setWrapText(true);
        status.visibleProperty().bind(status.textProperty().isNotEmpty());
        status.managedProperty().bind(status.visibleProperty());
        return status;
    }

    static HBox alert(String message, String variant, String icon) {
        var text = label(message, "bm-alert-text");
        text.setWrapText(true);
        HBox alert = new HBox(new FontIcon("fth-" + icon), text);
        alert.getStyleClass().addAll("bm-alert", variant);
        return alert;
    }

    static boolean confirmOverwrite(Window owner, String fileName) {
        var overwrite = new ButtonType("Ghi đè tệp", ButtonBar.ButtonData.OK_DONE);
        var dialog = new Alert(Alert.AlertType.CONFIRMATION,
                "Tệp mới sẽ thay thế nội dung tệp hiện có.", overwrite, ButtonType.CANCEL);
        dialog.setTitle("Ghi đè tệp");
        dialog.setHeaderText(fileName);
        dialog.initOwner(owner);
        return dialog.showAndWait().filter(overwrite::equals).isPresent();
    }

    private static void showAlert(String title, String message, String variant, String icon) {
        var dialog = new Dialog<ButtonType>();
        dialog.setTitle(title);
        dialog.setHeaderText(title);
        var pane = dialog.getDialogPane();
        pane.getButtonTypes().add(ButtonType.OK);
        pane.setContent(alert(message, variant, icon));
        pane.setPrefWidth(460);
        dialog.showAndWait();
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
