package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Expense;
import com.bluemoon.service.ExpenseService;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.function.Function;

final class ExpenseView extends VBox {
    private final ExpenseService service;
    private final AppUser user;
    private final TableView<Expense> table = new TableView<>();
    private final Label total = Ui.label("Tổng chi: 0 ₫", "section-title");
    private final DatePicker fromDate = new DatePicker();
    private final DatePicker toDate = new DatePicker();
    private final SimpleBooleanProperty loading = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("", "muted");

    ExpenseView(ExpenseService service, AppUser user) {
        this.service = service;
        this.user = user;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        Button record = Ui.button("Ghi nhận chi", true);
        record.setOnAction(event -> showExpenseForm(null));
        Button edit = Ui.button("Sửa khoản chi", false);
        edit.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        edit.setOnAction(event -> showExpenseForm(table.getSelectionModel().getSelectedItem()));
        Button refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        fromDate.setPromptText("Từ ngày");
        fromDate.getStyleClass().add("form-field");
        fromDate.valueProperty().addListener((ignored, old, value) -> load());
        toDate.setPromptText("Đến ngày");
        toDate.getStyleClass().add("form-field");
        toDate.valueProperty().addListener((ignored, old, value) -> load());
        table.setPlaceholder(tableStatus);
        var toolbar = Ui.toolbar(fromDate, toDate, refresh, edit, record);
        toolbar.disableProperty().bind(loading);
        getChildren().addAll(Ui.pageHeader("Sổ chi phí", "Kế toán ghi nhận và đối chiếu các khoản chi của tòa nhà."),
                total, toolbar, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        configureTable();
        load();
    }

    private void configureTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Ngày chi", row -> Ui.date(row.date())));
        table.getColumns().add(column("Loại", Expense::category));
        table.getColumns().add(column("Nội dung", Expense::description));
        table.getColumns().add(column("Số tiền", row -> Ui.money(row.amount())));
        table.getColumns().add(column("Người ghi nhận", Expense::recordedBy));
    }

    private void load() {
        LocalDate from = fromDate.getValue();
        LocalDate to = toDate.getValue();
        loading.set(true);
        table.getItems().clear();
        total.setText("Tổng chi: —");
        tableStatus.setText("Đang tải sổ chi…");
        // shortcut: the ledger is filtered in memory; move the range into SQL if it grows large.
        Ui.runInBackground(() -> service.list(user).stream()
                .filter(row -> from == null || !row.date().isBefore(from))
                .filter(row -> to == null || !row.date().isAfter(to))
                .toList(), rows -> {
            tableStatus.setText("Chưa có khoản chi phù hợp.");
            table.getItems().setAll(rows);
            BigDecimal spent = rows.stream().map(Expense::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            total.setText("Tổng chi: " + Ui.money(spent));
            loading.set(false);
        }, failure -> {
            tableStatus.setText("Không tải được sổ chi. Bấm Làm mới để thử lại.");
            loading.set(false);
        });
    }

    private void showExpenseForm(Expense original) {
        boolean editing = original != null;
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(editing ? "Sửa khoản chi" : "Ghi nhận khoản chi");
        dialog.setHeaderText(editing ? "Cập nhật khoản chi đã ghi nhận" : "Nhập thông tin khoản chi thực tế");
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Lưu khoản chi", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);

        DatePicker spentOn = new DatePicker(LocalDate.now());
        spentOn.getStyleClass().add("form-field");
        TextField category = Ui.textField("Ví dụ: Điện, nước, bảo trì");
        TextArea description = new TextArea();
        description.setPromptText("Nội dung chi");
        description.setPrefRowCount(3);
        description.setWrapText(true);
        description.getStyleClass().add("form-field");
        TextField amount = Ui.textField("Số tiền VND");
        if (editing) {
            spentOn.setValue(original.date());
            category.setText(original.category());
            description.setText(original.description());
            amount.setText(original.amount().toPlainString());
        }
        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Ngày chi", spentOn);
        addRow(form, 1, "Loại chi phí", category);
        addRow(form, 2, "Nội dung", description);
        addRow(form, 3, "Số tiền (VND)", amount);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(560);
        dialog.getDialogPane().lookupButton(save).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            BigDecimal value;
            try {
                value = parseAmount(amount.getText());
            } catch (IllegalArgumentException exception) {
                Ui.info("Kiểm tra lại khoản chi", exception.getMessage());
                return;
            }
            LocalDate date = spentOn.getValue();
            String expenseCategory = category.getText();
            String detail = description.getText();
            Ui.submitInBackground(dialog, save, "Đang lưu khoản chi…", () -> {
                if (editing) {
                    service.update(user, original, date, expenseCategory, detail, value);
                } else {
                    service.record(user, date, expenseCategory, detail, value);
                }
                return null;
            }, ignored -> {}, failure -> {
                if (failure instanceof IllegalArgumentException) {
                    Ui.info("Kiểm tra lại khoản chi", failure.getMessage());
                } else if (editing && failure instanceof IllegalStateException) {
                    Ui.info("Khoản chi đã thay đổi", failure.getMessage());
                    dialog.close();
                    load();
                } else {
                    Ui.error("Không lưu được khoản chi", failure);
                }
            });
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load();
    }

    /** Accepts plain digits and Vietnamese thousands separators; the service rejects fractions. */
    private static BigDecimal parseAmount(String text) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("Nhập số tiền chi.");
        if (value.matches("\\d{1,3}([.,]\\d{3})+")) value = value.replace(".", "").replace(",", "");
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Số tiền chi chỉ gồm chữ số, ví dụ 250000.");
        }
    }

    private static void addRow(GridPane grid, int row, String title, javafx.scene.Node field) {
        Label label = new Label(title);
        label.getStyleClass().add("form-label");
        label.setLabelFor(field);
        grid.add(label, 0, row);
        grid.add(field, 1, row);
        GridPane.setHgrow(field, Priority.ALWAYS);
    }

    private static TableColumn<Expense, String> column(String title, Function<Expense, String> value) {
        TableColumn<Expense, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setSortable(false);
        return column;
    }
}
