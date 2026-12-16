package com.bluemoon.ui;

import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Expense;
import com.bluemoon.service.ExpenseService;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

final class ExpenseView extends VBox {
    private final ExpenseService service;
    private final AppUser user;
    private final TableView<Expense> table = Ui.table();
    private final Label total = Ui.label("Tổng chi: 0 ₫", "section-title");
    private final DatePicker fromDate = Ui.datePicker(null);
    private final DatePicker toDate = Ui.datePicker(null);
    private final SimpleBooleanProperty loading = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("", "muted");

    ExpenseView(ExpenseService service, AppUser user) {
        this.service = service;
        this.user = user;
        setSpacing(18);
        Button record = Ui.button("Ghi nhận chi", true);
        record.setOnAction(event -> showExpenseForm(null));
        Button edit = Ui.button("Sửa khoản chi", false);
        edit.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        edit.setOnAction(event -> showExpenseForm(table.getSelectionModel().getSelectedItem()));
        Button history = Ui.button("Lịch sử sửa", false);
        history.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        history.setOnAction(event -> showHistory(table.getSelectionModel().getSelectedItem()));
        Button refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        fromDate.setPromptText("Từ ngày");
        fromDate.getStyleClass().add("bm-input");
        fromDate.valueProperty().addListener((ignored, old, value) -> load());
        toDate.setPromptText("Đến ngày");
        toDate.getStyleClass().add("bm-input");
        toDate.valueProperty().addListener((ignored, old, value) -> load());
        table.setPlaceholder(Ui.empty(tableStatus));
        total.getStyleClass().add("bm-card");
        total.setPadding(new Insets(14, 16, 14, 16));
        var toolbar = Ui.toolbar(fromDate, toDate, refresh, history, edit, record);
        toolbar.disableProperty().bind(loading);
        getChildren().addAll(total, Ui.tableCard(table, toolbar));
        configureTable();
        load();
    }

    private void configureTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_NEXT_COLUMN);
        table.getColumns().add(Ui.textColumn("Ngày chi", 100, 112, row -> Ui.date(row.date())));
        table.getColumns().add(Ui.textColumn("Loại", 105, 140, Expense::category));
        table.getColumns().add(Ui.textColumn("Nội dung", 200, 300, Expense::description));
        var amount = Ui.<Expense>moneyColumn("Số tiền", Expense::amount);
        amount.setPrefWidth(140);
        table.getColumns().add(amount);
        table.getColumns().add(Ui.textColumn("Người ghi nhận", 130, 160, Expense::recordedBy));
    }

    private void load() {
        LocalDate from = fromDate.getValue();
        LocalDate to = toDate.getValue();
        loading.set(true);
        table.getItems().clear();
        total.setText("Tổng chi: —");
        tableStatus.setText("Đang tải sổ chi…");
        Ui.runInBackground(() -> service.list(user, from, to), rows -> {
            tableStatus.setText("Chưa có khoản chi phù hợp.");
            table.getItems().setAll(rows);
            BigDecimal spent = rows.stream().map(Expense::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            total.setText("Tổng chi: " + Ui.money(spent));
            loading.set(false);
        }, failure -> {
            tableStatus.setText(failure instanceof IllegalArgumentException ? failure.getMessage()
                    : "Không tải được sổ chi. Bấm Làm mới để thử lại.");
            loading.set(false);
        });
    }

    private void showHistory(Expense expense) {
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle("Lịch sử sửa khoản chi #" + expense.id());
        dialog.setHeaderText(expense.category() + " · " + Ui.date(expense.date()));
        var content = new TextArea("Đang tải lịch sử…");
        content.setAccessibleHelp(dialog.getTitle());
        content.setEditable(false);
        content.setWrapText(true);
        content.setPrefColumnCount(56);
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        Ui.runInBackground(() -> service.history(user, expense.id()),
                changes -> content.setText(historyText(changes)),
                failure -> content.setText("Không tải được lịch sử. Hãy đóng và mở lại để thử lại."));
        dialog.showAndWait();
    }

    static String historyText(List<Expense.Change> changes) {
        if (changes.isEmpty()) return "Chưa có lần chỉnh sửa nào.";
        var time = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
        return changes.stream().map(change -> time.format(change.editedAt()) + " · Người sửa: " + change.editor()
                + "\nTrước khi sửa: " + snapshot(change.before()) + "\nSau khi sửa: " + snapshot(change.after()))
                .collect(Collectors.joining("\n\n"));
    }

    private static String snapshot(Expense row) {
        return Ui.date(row.date()) + " · " + row.category() + " · " + Ui.money(row.amount()) + "\n" + row.description();
    }

    private void showExpenseForm(Expense original) {
        boolean editing = original != null;
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(editing ? "Sửa khoản chi" : "Ghi nhận khoản chi");
        dialog.setHeaderText(editing ? "Cập nhật khoản chi đã ghi nhận" : "Nhập thông tin khoản chi thực tế");
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Lưu khoản chi", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);

        DatePicker spentOn = Ui.datePicker(LocalDate.now(VIETNAM));
        spentOn.getStyleClass().add("bm-input");
        TextField category = Ui.textField("Nhập nhóm chi phí");
        TextArea description = new TextArea();
        description.setPromptText("Nội dung chi");
        description.setPrefRowCount(3);
        description.setWrapText(true);
        description.getStyleClass().add("bm-input");
        TextField amount = Ui.textField("Số tiền VND");
        amount.getStyleClass().add("money");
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
            throw new IllegalArgumentException("Số tiền chi chỉ gồm chữ số.");
        }
    }

    private static void addRow(GridPane grid, int row, String title, javafx.scene.Node field) {
        Label label = new Label(title);
        label.getStyleClass().add("bm-field-label");
        label.setLabelFor(field);
        grid.add(label, 0, row);
        grid.add(field, 1, row);
        GridPane.setHgrow(field, Priority.ALWAYS);
    }

}
