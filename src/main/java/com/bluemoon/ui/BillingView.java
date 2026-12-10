package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.Role;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextArea;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.util.function.LongConsumer;

final class BillingView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final LongConsumer viewCharges;
    private final TableView<BillingPeriod> table = Ui.table();
    private final SimpleBooleanProperty loading = new SimpleBooleanProperty();
    private final Label status = Ui.label("", "muted");

    BillingView(AppServices services, AppUser user, LongConsumer viewCharges) {
        this.services = services;
        this.user = user;
        this.viewCharges = viewCharges;
        var refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        var toolbar = Ui.toolbar(refresh);
        if (user.role() == Role.ACCOUNTANT) {
            var create = Ui.button("Phát hành kỳ thu", true);
            create.setOnAction(event -> issue());
            toolbar.getChildren().add(create);
        }
        toolbar.disableProperty().bind(loading);
        getChildren().add(Ui.tableCard(table, toolbar));
        configureTable();
        load();
    }

    private void configureTable() {
        table.setPlaceholder(Ui.empty(status));
        Ui.fitTableColumns(table);
        table.getColumns().add(Ui.textColumn("Kỳ thu", 80, 125, BillingPeriod::label));
        table.getColumns().add(Ui.textColumn("Phát hành", 112, 155, period -> Ui.date(period.issueDate())));
        table.getColumns().add(Ui.textColumn("Hạn nộp", 112, 130, period -> Ui.date(period.dueDate())));
        table.getColumns().add(Ui.textColumn("Số mục", 76, 105, period -> Integer.toString(period.chargeCount())));
        var due = Ui.<BillingPeriod>moneyColumn("Tổng phải thu", BillingPeriod::totalAmount);
        due.setMinWidth(132);
        due.setPrefWidth(150);
        table.getColumns().add(due);
        table.getColumns().add(Ui.textColumn("Sổ", 90, 110, p -> p.closed() ? "Đã chốt" : "Đang mở"));
        var actions = Ui.<BillingPeriod>actionColumn("Thao tác", period -> {
            Button details = Ui.button("Bảng kê", false);
            details.setOnAction(event -> viewCharges.accept(period.id()));
            var menu = new MenuButton("", new org.kordamp.ikonli.javafx.FontIcon("fth-more-horizontal"));
            menu.setAccessibleText("Sổ kỳ " + period.label());
            menu.getStyleClass().add("bm-row-menu");
            var history = new MenuItem("Lịch sử chốt sổ");
            history.setOnAction(event -> history(period));
            menu.getItems().add(history);
            if (user.role() == Role.ACCOUNTANT && !period.closed() || user.role() == Role.ADMIN && period.closed()) {
                var change = new MenuItem(period.closed() ? "Mở lại kỳ" : "Chốt sổ tháng");
                change.setOnAction(event -> changeLock(period, false));
                menu.getItems().add(change);
            }
            if (user.role() == Role.ACCOUNTANT && !period.closed()) {
                var annual = new MenuItem("Chốt cả năm " + period.year());
                annual.setOnAction(event -> changeLock(period, true));
                menu.getItems().add(annual);
            }
            return new HBox(4, details, menu);
        });
        actions.setMinWidth(144);
        table.getColumns().add(actions);
        table.setSelectionModel(null);
        table.disableProperty().bind(loading);
    }

    private void history(BillingPeriod period) {
        loading.set(true);
        Ui.runInBackground(() -> services.billing().history(user, period.id()), events -> {
            loading.set(false);
            var dialog = new Dialog<Void>();
            dialog.initOwner(getScene().getWindow());
            dialog.setTitle("Lịch sử chốt sổ " + period.label());
            var text = new TextArea(events.isEmpty() ? "Kỳ này chưa từng chốt sổ." : String.join("\n\n", events));
            text.setWrapText(true);
            text.setEditable(false);
            dialog.getDialogPane().setContent(text);
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.showAndWait();
        }, error -> {
            loading.set(false);
            Ui.error("Không tải được lịch sử", error);
        });
    }

    private void changeLock(BillingPeriod period, boolean year) {
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(getScene().getWindow());
        String action = period.closed() ? "Mở lại" : "Chốt sổ";
        dialog.setTitle(action + (year ? " năm " + period.year() : " kỳ " + period.label()));
        dialog.setHeaderText(period.closed() ? "Cho phép ghi nhận và điều chỉnh giao dịch trong kỳ này?"
                : "Khóa thu, chi và điều chỉnh " + (year ? "cho cả 12 tháng?" : "trong kỳ này?"));
        var reason = Ui.textField("Nhập lý do để lưu vào nhật ký");
        var form = new GridPane();
        addRow(form, 0, "Lý do", reason);
        form.setHgap(12);
        form.setPrefWidth(430);
        dialog.getDialogPane().setContent(form);
        var save = new ButtonType(action, ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);
        dialog.getDialogPane().lookupButton(save).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            String note = reason.getText();
            Ui.submitInBackground(dialog, save, "Đang lưu…", () -> {
                services.billing().changeLock(user, period, !period.closed(), year, note);
                return true;
            }, saved -> load(), failure -> Ui.error("Không thể thay đổi sổ", failure));
        });
        dialog.showAndWait();
    }

    private void load() {
        loading.set(true);
        table.getItems().clear();
        status.setText("Đang tải kỳ thu…");
        Ui.runInBackground(() -> services.billing().list(user), periods -> {
            status.setText(user.role() == Role.ACCOUNTANT
                    ? "Chưa có kỳ thu. Phát hành kỳ thu để bắt đầu." : "Chưa có kỳ thu.");
            table.getItems().setAll(periods);
            loading.set(false);
        }, failure -> {
            status.setText("Không tải được kỳ thu. Bấm Làm mới để thử lại.");
            loading.set(false);
        });
    }

    private void issue() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Phát hành kỳ thu");
        dialog.setHeaderText("Tạo bảng kê cho các căn hộ đang hoạt động");
        dialog.initOwner(getScene().getWindow());
        ButtonType publish = new ButtonType("Phát hành", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(publish, ButtonType.CANCEL);

        LocalDate today = LocalDate.now();
        var month = new Spinner<Integer>(1, 12, today.getMonthValue());
        var year = new Spinner<Integer>(2000, 2200, today.getYear());
        month.setEditable(true);
        year.setEditable(true);
        var issueDate = Ui.datePicker(today);
        var dueDate = Ui.datePicker(today.withDayOfMonth(1).plusMonths(1).withDayOfMonth(15));
        month.valueProperty().addListener((observable, oldValue, newValue) -> datesFor(newValue, year.getValue(), issueDate, dueDate));
        year.valueProperty().addListener((observable, oldValue, newValue) -> datesFor(month.getValue(), newValue, issueDate, dueDate));
        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Tháng", month);
        addRow(form, 1, "Năm", year);
        addRow(form, 2, "Ngày phát hành", issueDate);
        addRow(form, 3, "Hạn nộp", dueDate);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(480);
        dialog.getDialogPane().lookupButton(publish).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            int selectedMonth = month.getValue();
            int selectedYear = year.getValue();
            LocalDate issuedOn = issueDate.getValue();
            LocalDate dueOn = dueDate.getValue();
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
            confirm.setTitle("Xác nhận phát hành");
            confirm.setHeaderText("Phát hành kỳ thu %02d/%d".formatted(selectedMonth, selectedYear));
            confirm.setContentText("BlueMoon sẽ tạo bảng kê các khoản phí bắt buộc cho từng căn hộ đang hoạt động. Mỗi tháng có một kỳ thu.");
            ((Button) confirm.getDialogPane().lookupButton(ButtonType.OK)).setText("Phát hành kỳ thu");
            confirm.initOwner(dialog.getDialogPane().getScene().getWindow());
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
            Ui.submitInBackground(dialog, publish, "Đang phát hành…",
                    () -> services.billing().issue(user, selectedYear, selectedMonth, issuedOn, dueOn),
                    issued -> {
                        load();
                        Ui.info("Đã phát hành kỳ thu", "Đã tạo " + issued.chargeCount()
                                + " khoản phải thu, tổng cộng " + Ui.money(issued.totalAmount()) + ".");
                    }, failure -> Ui.error("Không phát hành được kỳ thu", failure));
        });
        dialog.showAndWait();
    }

    private static void datesFor(int month, int year, DatePicker issue, DatePicker due) {
        LocalDate first = LocalDate.of(year, month, 1);
        issue.setValue(first);
        due.setValue(first.plusMonths(1).withDayOfMonth(15));
    }

    private static void addRow(GridPane grid, int row, String title, javafx.scene.Node field) {
        Label label = new Label(title);
        label.getStyleClass().add("bm-field-label");
        label.setLabelFor(field);
        field.getStyleClass().add("bm-input");
        grid.add(label, 0, row);
        grid.add(field, 1, row);
        GridPane.setHgrow(field, Priority.ALWAYS);
    }
}
