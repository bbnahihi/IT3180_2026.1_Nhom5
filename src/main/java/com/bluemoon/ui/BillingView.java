package com.bluemoon.ui;

import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.BillingPreview;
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
    private final Label issued = Ui.label("", "bm-field-label");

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
        issued.setWrapText(true);
        issued.visibleProperty().bind(issued.textProperty().isNotEmpty());
        issued.managedProperty().bind(issued.visibleProperty());
        getChildren().addAll(issued, Ui.tableCard(table, toolbar));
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
                var supplement = new MenuItem("Phát hành bổ sung");
                supplement.setOnAction(event -> supplement(period));
                var delete = new MenuItem("Xóa kỳ thu");
                delete.setOnAction(event -> deletePeriod(period));
                menu.getItems().add(0, supplement);
                menu.getItems().addAll(annual, delete);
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
        issued.setText("");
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

    private void deletePeriod(BillingPeriod period) {
        var delete = new ButtonType("Xóa kỳ thu", ButtonBar.ButtonData.OK_DONE);
        var cancel = new ButtonType("Hủy", ButtonBar.ButtonData.CANCEL_CLOSE);
        var confirm = new Alert(Alert.AlertType.WARNING, "Xóa " + period.chargeCount() + " khoản phải thu, tổng "
                + Ui.money(period.totalAmount()) + ". Chỉ xóa kỳ chưa có thanh toán, bù trừ hoặc chứng từ liên quan.", cancel, delete);
        confirm.initOwner(getScene().getWindow());
        confirm.setTitle("Xóa kỳ thu");
        confirm.setHeaderText("Xóa kỳ " + period.label() + " và toàn bộ bảng kê của kỳ?");
        ((Button) confirm.getDialogPane().lookupButton(delete)).setDefaultButton(false);
        if (confirm.showAndWait().orElse(cancel) != delete) return;
        loading.set(true);
        Ui.runInBackground(() -> {
            services.billing().deleteUnpaid(user, period.id(), period.chargeCount());
            return true;
        }, ignored -> load(), error -> {
            loading.set(false);
            Ui.error("Không thể xóa kỳ thu", error);
        });
    }

    private void supplement(BillingPeriod period) {
        loading.set(true);
        Ui.runInBackground(() -> services.billing().previewSupplement(user, period.id()), preview -> {
            loading.set(false);
            if (getScene() == null) return;
            confirmIssue(preview, period.label(), period.dueDate(), true, () -> {
                services.billing().supplement(user, period.id(), preview.token());
                return true;
            });
        }, error -> {
            loading.set(false);
            Ui.error("Phát hành bổ sung", error);
        });
    }

    private void confirmIssue(BillingPreview preview, String period, LocalDate due, boolean supplement,
                              java.util.concurrent.Callable<?> publish) {
        String action = supplement ? "Phát hành bổ sung" : "Phát hành kỳ thu";
        var save = new ButtonType(action, ButtonBar.ButtonData.OK_DONE);
        var cancel = new ButtonType("Hủy", ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle("Xem trước kỳ thu");
        dialog.setHeaderText(action + " " + period);
        var totals = Ui.label("Sẽ tạo " + preview.chargeCount() + " khoản cho " + preview.apartments().size()
                + " căn hộ. Hạn nộp " + Ui.date(due) + ".\nTổng phải thu trước bù trừ " + Ui.money(preview.totalAmount()) + ".", "bm-field-label");
        totals.setWrapText(true);
        var content = new VBox(12, totals);
        content.setPrefWidth(460);
        if (supplement) {
            var homes = new TextArea(String.join(", ", preview.apartments()));
            homes.setWrapText(true);
            homes.setEditable(false);
            homes.setPrefRowCount(3);
            homes.setAccessibleText("Căn hộ bổ sung");
            content.getChildren().add(homes);
        }
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().setAll(save, cancel);
        dialog.getDialogPane().lookupButton(save).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            Ui.submitInBackground(dialog, save, "Đang phát hành…", publish, ignored -> {
                load();
                issued.setText((supplement ? "Đã phát hành bổ sung kỳ " : "Đã phát hành kỳ ") + period
                        + ". Đã tạo " + preview.chargeCount() + " khoản phải thu, tổng cộng " + Ui.money(preview.totalAmount()) + ".");
            }, error -> showIssueError(dialog, action + " " + period, error));
        });
        dialog.show();
    }

    private void issue() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Phát hành kỳ thu");
        dialog.setHeaderText("Tạo bảng kê cho các căn hộ đang hoạt động");
        dialog.initOwner(getScene().getWindow());
        ButtonType publish = new ButtonType("Xem trước", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(publish, ButtonType.CANCEL);

        LocalDate today = LocalDate.now(VIETNAM);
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
            Ui.submitInBackground(dialog, publish, "Đang tính…",
                    () -> services.billing().preview(user, selectedYear, selectedMonth, issuedOn, dueOn),
                    preview -> confirmIssue(preview, "%02d/%d".formatted(selectedMonth, selectedYear), dueOn, false,
                            () -> services.billing().issue(user, selectedYear, selectedMonth, issuedOn, dueOn, preview.token())),
                    failure -> showIssueError(dialog, "Không thể xem trước kỳ thu", failure));
        });
        // Opening the preview while showAndWait is unwinding can stall JavaFX on Windows.
        dialog.show();
    }

    private static void showIssueError(Dialog<?> dialog, String title, Throwable error) {
        String message = error instanceof IllegalArgumentException || error instanceof IllegalStateException
                ? error.getMessage() : "Hãy kiểm tra kết nối và tải lại danh sách kỳ thu trước khi thử lại.";
        dialog.setHeaderText(title + "\n" + message);
        dialog.getDialogPane().getScene().getWindow().sizeToScene();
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
