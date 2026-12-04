package com.bluemoon.ui;

import com.bluemoon.service.AccountService;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Shape;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import org.kordamp.ikonli.javafx.FontIcon;

final class AuthLayout extends GridPane {
    enum Screen { LOGIN, RECOVERY, FIRST_ADMIN }

    private final StackPane centered = new StackPane();
    private final BorderPane panel;
    private final ScrollPane scroll;

    AuthLayout(Screen screen, VBox form, Node header, Label footer) {
        getStyleClass().add("bm-auth");
        setHgap(12);
        getColumnConstraints().setAll(halfWidth(), halfWidth());
        RowConstraints row = new RowConstraints();
        row.setPercentHeight(100);
        getRowConstraints().add(row);

        centered.setPadding(new Insets(8));
        scroll = new ScrollPane(centered);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: -bm-surface; -fx-padding: 0;");
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setFocusTraversable(false);

        panel = new BorderPane(scroll);
        panel.getStyleClass().add("bm-auth-panel");
        if (header != null) {
            panel.setTop(header);
            BorderPane.setMargin(header, new Insets(0, 0, 8, 0));
        }
        show(screen, form, footer);
    }

    void show(Screen screen, VBox form, Label footer) {
        form.getStyleClass().add("bm-auth-form");
        form.setPrefWidth(420);
        form.setMaxWidth(420);
        form.setMaxHeight(Region.USE_PREF_SIZE);
        centered.getChildren().setAll(form);
        scroll.setVvalue(0);
        panel.setBottom(footer);
        if (footer != null) {
            BorderPane.setAlignment(footer, Pos.CENTER);
            BorderPane.setMargin(footer, new Insets(8, 0, 0, 0));
        }
        getChildren().clear();
        addRow(0, brand(screen), panel);
    }

    static ColumnConstraints halfWidth() {
        ColumnConstraints column = new ColumnConstraints();
        column.setPercentWidth(50);
        return column;
    }

    private static BorderPane brand(Screen screen) {
        HBox phases = new HBox(10, phase(3, "-bm-moon-700"), phase(7, "-bm-moon-700"),
                phase(0, "-bm-moon-700"), phase(0, "-bm-gold-400"));
        phases.setAlignment(Pos.CENTER_RIGHT);
        HBox logo = new HBox(12, new MoonMark(true), Ui.label("BlueMoon", "bm-auth-logo-text"),
                Ui.spacer(), phases);
        logo.setAlignment(Pos.CENTER_LEFT);

        TextFlow headline = switch (screen) {
            case LOGIN -> new TextFlow(headline("Thu phí ", false), headline("rõ ràng", true),
                    headline(",\nquản lý nhẹ nhàng.", false));
            case RECOVERY -> new TextFlow(headline("Lấy lại quyền truy cập\n", false),
                    headline("tài khoản BlueMoon", true), headline(".", false));
            case FIRST_ADMIN -> new TextFlow(headline("Chào mừng đến với\n", false),
                    headline("BlueMoon", true), headline(".", false));
        };
        Label lead = wrapped(switch (screen) {
            case LOGIN -> "Mọi khoản phí, công nợ và hồ sơ cư trú của tòa nhà ở một nơi. Xem ngay căn nào đã nộp và căn nào còn nợ.";
            case RECOVERY -> "Xác minh danh tính bằng thông tin đã đăng ký với Ban quản trị để đặt lại mật khẩu.";
            case FIRST_ADMIN -> "Bắt đầu bằng tài khoản Ban quản trị: thêm căn hộ và cư dân, khai báo khoản thu, rồi phát hành kỳ thu đầu tiên.";
        }, "bm-auth-lead");
        lead.setMaxWidth(435);
        VBox introduction = new VBox(32, logo, new VBox(12, headline, lead));

        HBox dots = new HBox(6);
        for (int i = 0; i < 3; i++) {
            Region dot = new Region();
            dot.getStyleClass().add("bm-auth-dot");
            if (i == screen.ordinal()) dot.getStyleClass().add("on");
            dots.getChildren().add(dot);
        }
        StackPane preview = preview();
        BorderPane brand = new BorderPane(preview, introduction, null, dots, null);
        brand.getStyleClass().add("bm-auth-brand");
        BorderPane.setMargin(preview, new Insets(12, 0, 12, 0));
        return brand;
    }

    private static Shape phase(double cut, String fill) {
        Circle disc = new Circle(10);
        Shape phase = cut == 0 ? disc : Shape.subtract(disc, new Circle(-cut, 0, 10));
        phase.setStyle("-fx-fill: " + fill + ";");
        return phase;
    }

    private static Text headline(String value, boolean accent) {
        Text text = new Text(value);
        text.getStyleClass().add(accent ? "bm-auth-headline-accent" : "bm-auth-headline");
        if (!accent) text.setStyle("-fx-fill: -bm-ink-inverse;");
        return text;
    }

    private static StackPane preview() {
        StackPane chip = new StackPane(new FontIcon("fth-moon"));
        chip.getStyleClass().addAll("bm-kpi-chip", "moon");
        HBox heading = new HBox(8, Ui.label("Tỉ lệ thu kỳ 12/2026", "bm-kpi-label"), Ui.spacer(), chip);
        heading.setAlignment(Pos.CENTER_LEFT);
        ProgressBar progress = new ProgressBar(0.771);
        progress.getStyleClass().add("bm-progress");
        progress.setMaxWidth(Double.MAX_VALUE);
        Label trend = Ui.label("+8,6%", "bm-trend");
        trend.getStyleClass().add("good");
        HBox change = new HBox(6, trend, Ui.label("so với kỳ trước", "bm-caption"));
        change.setAlignment(Pos.CENTER_LEFT);
        VBox metric = new VBox(heading, Ui.label("77,1%", "bm-kpi-value"), progress, change);
        metric.getStyleClass().addAll("bm-card", "bm-kpi");
        metric.setMaxSize(290, Region.USE_PREF_SIZE);

        VBox list = new VBox(7,
                payment("A103", "Trần Thị Hồng Nhung", "blue", "Đã thanh toán", "paid"), new Separator(),
                payment("A105", "Lê Quốc Huy", "peach", "Thu một phần", "partial"), new Separator(),
                payment("B302", "Đặng Thu Hương", "butter", "Nộp thừa", "over"));
        list.getStyleClass().add("bm-card");
        list.setPadding(new Insets(14));
        list.setMaxSize(348, Region.USE_PREF_SIZE);

        Label caption = Ui.label("Dữ liệu minh họa", "bm-auth-lead");
        StackPane preview = new StackPane(metric, list, caption);
        preview.setMaxSize(590, 340);
        preview.setPrefHeight(340);
        preview.setMouseTransparent(true);
        StackPane.setAlignment(metric, Pos.TOP_LEFT);
        StackPane.setAlignment(list, Pos.BOTTOM_RIGHT);
        StackPane.setAlignment(caption, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(list, new Insets(0, 0, 24, 0));
        return preview;
    }

    private static HBox payment(String apartment, String resident, String color, String status, String state) {
        Label avatar = Ui.label(apartment, "bm-avatar");
        avatar.getStyleClass().addAll("apt", color);
        Label pill = Ui.label(status, "bm-pill");
        pill.getStyleClass().add(state);
        Circle dot = new Circle(3);
        dot.getStyleClass().add("bm-pill-dot");
        pill.setGraphic(dot);
        HBox row = new HBox(8, avatar,
                new VBox(2, Ui.label(apartment, "bm-strong"), Ui.label(resident, "bm-caption")), Ui.spacer(), pill);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    static VBox formHeading(String title, String subtitle) {
        return new VBox(8, wrapped(title, "bm-auth-title"), wrapped(subtitle, "bm-muted"));
    }

    static Label wrapped(String text, String style) {
        Label label = Ui.label(text, style);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    static TextField textField(String prompt) {
        TextField input = new TextField();
        input.setPromptText(prompt);
        return input;
    }

    static VBox field(String title, TextField input, String icon) {
        return field(title, input, icon, false);
    }

    static VBox field(String title, TextField input, String icon, boolean reveal) {
        Label label = Ui.label(title, "bm-field-label");
        label.setLabelFor(input);
        input.getStyleClass().addAll("bm-input", "bm-lg");
        input.setMaxWidth(Double.MAX_VALUE);
        input.setMinWidth(0);
        input.setMinHeight(Region.USE_PREF_SIZE);
        VBox field = new VBox(6, label, input);
        field.getStyleClass().add("bm-field");
        if (icon == null) return field;

        input.setStyle(reveal ? "-fx-padding: 0 48 0 36;" : "-fx-padding: 0 12 0 36;");
        FontIcon leading = new FontIcon("fth-" + icon);
        leading.setStyle("-fx-font-family: 'FeatherIcons'; -fx-icon-size: 16; -fx-icon-color: -bm-ink-muted;");
        leading.setMouseTransparent(true);
        field.getChildren().remove(input);
        StackPane decorated = new StackPane(input, leading);
        StackPane.setAlignment(leading, Pos.CENTER_LEFT);
        StackPane.setMargin(leading, new Insets(0, 0, 0, 12));
        field.getChildren().add(decorated);
        if (reveal) addReveal(decorated, label, input);
        return field;
    }

    private static void addReveal(StackPane decorated, Label label, TextField masked) {
        TextField plain = new TextField() {
            @Override public void copy() { }
            @Override public void cut() { }
        };
        plain.setPromptText(masked.getPromptText());
        plain.getStyleClass().addAll("bm-input", "bm-lg");
        masked.getStyleClass().addListener((javafx.collections.ListChangeListener<String>) change -> {
            if (masked.getStyleClass().contains("error")) {
                if (!plain.getStyleClass().contains("error")) plain.getStyleClass().add("error");
            } else {
                plain.getStyleClass().remove("error");
            }
        });
        plain.setStyle(masked.getStyle());
        plain.setMinWidth(0);
        plain.setMinHeight(Region.USE_PREF_SIZE);
        plain.setMaxWidth(Double.MAX_VALUE);
        plain.textProperty().bindBidirectional(masked.textProperty());
        plain.onActionProperty().bind(masked.onActionProperty());
        plain.setVisible(false);
        plain.managedProperty().bind(plain.visibleProperty());
        masked.managedProperty().bind(masked.visibleProperty());
        Button reveal = new Button();
        reveal.getStyleClass().addAll("bm-btn", "bm-ghost", "bm-icon-only", "bm-sm");
        FontIcon eye = new FontIcon("fth-eye");
        reveal.setGraphic(eye);
        Tooltip tooltip = new Tooltip("Hiện mật khẩu");
        reveal.setTooltip(tooltip);
        reveal.accessibleTextProperty().bind(tooltip.textProperty());
        reveal.setOnAction(event -> {
            boolean show = !plain.isVisible();
            TextField previous = show ? masked : plain;
            TextField current = show ? plain : masked;
            current.setVisible(true);
            current.selectRange(previous.getAnchor(), previous.getCaretPosition());
            previous.setVisible(false);
            label.setLabelFor(current);
            eye.setIconLiteral(show ? "fth-eye-off" : "fth-eye");
            tooltip.setText(show ? "Ẩn mật khẩu" : "Hiện mật khẩu");
        });
        decorated.getChildren().add(1, plain);
        decorated.getChildren().add(reveal);
        StackPane.setAlignment(reveal, Pos.CENTER_RIGHT);
        StackPane.setMargin(reveal, new Insets(0, 6, 0, 0));
    }

    static void focusField(VBox field) {
        ((Label) field.getChildren().getFirst()).getLabelFor().requestFocus();
    }

    static VBox passwordRequirements(PasswordField password) {
        HBox bars = new HBox(4);
        bars.getStyleClass().add("bm-strength");
        for (int i = 0; i < 4; i++) {
            Region bar = new Region();
            bar.getStyleClass().add("bm-strength-bar");
            HBox.setHgrow(bar, Priority.ALWAYS);
            bars.getChildren().add(bar);
        }
        Label hint = wrapped("Tối thiểu 8 ký tự", "bm-help");
        password.textProperty().addListener((observable, previous, value) -> {
            boolean meetsRequirements;
            try {
                AccountService.validatePassword(value, value);
                meetsRequirements = true;
            } catch (IllegalArgumentException exception) {
                meetsRequirements = false;
            }
            hint.setText(meetsRequirements ? "Đủ độ dài"
                    : value.length() < 8 ? "Tối thiểu 8 ký tự" : "Mật khẩu quá dài");
            bars.getStyleClass().remove("strong");
            if (meetsRequirements) bars.getStyleClass().add("strong");
            int filled = Math.min(4, value.length() / 2);
            for (int i = 0; i < 4; i++) {
                var classes = bars.getChildren().get(i).getStyleClass();
                classes.remove("on");
                if (i < filled) classes.add("on");
            }
        });
        return new VBox(4, bars, hint);
    }

    static Label fieldError(TextField input, Label error) {
        error.getStyleClass().add("bm-error-text");
        error.setWrapText(true);
        error.setMinHeight(Region.USE_PREF_SIZE);
        error.visibleProperty().bind(error.textProperty().isNotEmpty());
        error.managedProperty().bind(error.visibleProperty());
        error.visibleProperty().addListener((observable, previous, visible) -> {
            if (visible) input.getStyleClass().add("error");
            else input.getStyleClass().remove("error");
        });
        return error;
    }

    static boolean isConfirmationError(Exception exception) {
        return exception instanceof IllegalArgumentException
                && "Mật khẩu xác nhận chưa khớp.".equals(exception.getMessage());
    }

    static HBox alert(Label message, boolean danger) {
        message.getStyleClass().add("bm-alert-text");
        message.setWrapText(true);
        message.setMinWidth(0);
        message.setMinHeight(Region.USE_PREF_SIZE);
        HBox box = new HBox(new FontIcon(danger ? "fth-alert-circle" : "fth-info"), message);
        HBox.setHgrow(message, Priority.ALWAYS);
        box.getStyleClass().add("bm-alert");
        if (danger) box.getStyleClass().add("danger");
        box.visibleProperty().bind(message.textProperty().isNotEmpty());
        box.managedProperty().bind(box.visibleProperty());
        return box;
    }

    static Button primary(String text) {
        Button button = new Button(text);
        button.getStyleClass().addAll("bm-btn", "bm-primary", "bm-lg", "bm-block");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setDefaultButton(true);
        return button;
    }

    static void focusOnAttach(TextField input) {
        input.sceneProperty().addListener((observable, oldScene, scene) -> {
            if (scene != null) Platform.runLater(input::requestFocus);
        });
    }
}
