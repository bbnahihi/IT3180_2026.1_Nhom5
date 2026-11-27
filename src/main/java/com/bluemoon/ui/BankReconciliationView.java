package com.bluemoon.ui;

import com.bluemoon.model.BankTransaction;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.ChargeSummary;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

final class BankReconciliationView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final TableView<BankTransaction> table = new TableView<>();
    private final CheckBox pendingOnly = new CheckBox("Chỉ hiện giao dịch chờ xử lý");
    private final Label status = Ui.label("", "muted");
    private List<BankTransaction> rows = List.of();
    private final javafx.scene.layout.FlowPane toolbar;

    BankReconciliationView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");

        var importButton = Ui.button("Nhập sao kê CSV", true);
        var matchButton = Ui.button("Ghép khoản thu", false);
        var refresh = Ui.button("Làm mới", false);
        matchButton.setDisable(true);
        importButton.setOnAction(event -> importStatement());
        matchButton.setOnAction(event -> chooseCharge(table.getSelectionModel().getSelectedItem()));
        refresh.setOnAction(event -> load());
        pendingOnly.setSelected(true);
        pendingOnly.setOnAction(event -> filter());
        toolbar = Ui.toolbar(importButton, matchButton, refresh, pendingOnly);
        status.setWrapText(true);
        getChildren().addAll(Ui.pageHeader("Sao kê ngân hàng",
                "Nhập giao dịch đã vào tài khoản và kiểm tra các khoản chưa tự khớp."), toolbar, status, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("Không có giao dịch trong danh sách này."));
        table.getColumns().add(column("Ngày giao dịch", row -> Ui.date(row.input().date()), 98));
        table.getColumns().add(column("Mã giao dịch", row -> row.input().reference(), 110));
        table.getColumns().add(column("Người chuyển", row -> row.input().payer(), 105));
        table.getColumns().add(column("Số tiền", row -> Ui.money(row.input().amount()), 92));
        table.getColumns().add(column("Nội dung", row -> row.input().description(), 115));
        table.getColumns().add(column("Đối chiếu", row -> row.paymentId() == null ? "Chờ xử lý"
                : "BM" + row.chargeId() + " · Phiếu #" + row.paymentId(), 135));
        table.getSelectionModel().selectedItemProperty().addListener((event, before, selected) ->
                matchButton.setDisable(selected == null || selected.paymentId() != null));
        load();
    }

    private void load() {
        run("Đang tải sao kê…", () -> services.bankReconciliation().list(user), result -> display(result, ""));
    }

    private void importStatement() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Chọn sao kê ngân hàng");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Sao kê CSV", "*.csv"));
        var source = chooser.showOpenDialog(getScene().getWindow());
        if (source == null) return;
        var confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Các dòng đủ điều kiện sẽ được ghi thu tự động. Chỉ nhập giao dịch tiền vào đã xác nhận trên sao kê.");
        confirm.initOwner(getScene().getWindow());
        confirm.setTitle("Nhập sao kê ngân hàng");
        confirm.setHeaderText(source.getName());
        if (confirm.showAndWait().filter(ButtonType.OK::equals).isEmpty()) return;
        run("Đang nhập và đối chiếu sao kê…", () -> services.bankReconciliation().importStatement(user, source.toPath()),
                count -> run("Đang tải kết quả…", () -> services.bankReconciliation().list(user),
                        result -> display(result, "Đã nhập " + count + " giao dịch mới. ")));
    }

    private void chooseCharge(BankTransaction row) {
        run("Đang tải khoản phải thu…", () -> services.collections().charges(user, null, ""), charges -> {
            display(rows, "");
            if (getScene() == null) return;
            var selected = selectCharge(row, charges);
            if (selected == null) return;
            run("Đang đối chiếu giao dịch…", () -> services.bankReconciliation().match(user, row.id(),
                            selected.id(), selected.balance()),
                    receipt -> run("Đang tải kết quả…", () -> services.bankReconciliation().list(user),
                            result -> display(result, "Đã đối chiếu với phiếu #" + receipt + ". ")));
        });
    }

    private ChargeSummary selectCharge(BankTransaction row, List<ChargeSummary> charges) {
        var dialog = new Dialog<ChargeSummary>();
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle("Ghép giao dịch với khoản thu");
        dialog.setHeaderText(row.input().reference() + " · " + Ui.money(row.input().amount()));
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        var accept = (javafx.scene.control.Button) dialog.getDialogPane().lookupButton(ButtonType.OK);
        ((javafx.scene.control.Button) dialog.getDialogPane().lookupButton(ButtonType.CANCEL)).setText("Quay lại");
        accept.setText("Xác nhận ghép");
        accept.setDisable(true);
        accept.setDefaultButton(false);
        var search = Ui.textField("Tìm theo căn hộ, khoản thu, kỳ hoặc mã BM");
        search.setAccessibleText(search.getPromptText());
        var candidates = new FilteredList<>(FXCollections.observableArrayList(charges));
        var options = new TableView<>(candidates);
        options.setPrefHeight(265);
        options.setPlaceholder(new Label("Không có khoản phải thu phù hợp."));
        options.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        options.getColumns().add(column("Mã", charge -> PaymentQr.reference(charge.id()), 70));
        options.getColumns().add(column("Căn hộ", ChargeSummary::apartmentCode, 75));
        options.getColumns().add(column("Khoản thu", ChargeSummary::feeName, 135));
        options.getColumns().add(column("Kỳ", ChargeSummary::period, 80));
        options.getColumns().add(column("Còn nợ", charge -> Ui.money(charge.balance()), 95));
        search.textProperty().addListener((event, before, term) -> {
            String key = term.strip().toLowerCase(Locale.ROOT);
            options.getSelectionModel().clearSelection();
            candidates.setPredicate(charge -> (charge.apartmentCode() + " " + charge.feeName() + " "
                    + charge.period() + " " + PaymentQr.reference(charge.id())).toLowerCase(Locale.ROOT).contains(key));
        });
        var effect = Ui.label("Chọn khoản phải thu để xem cách ghi nhận.", "muted");
        effect.setWrapText(true);
        options.getSelectionModel().selectedItemProperty().addListener((event, before, charge) -> {
            accept.setDisable(charge == null);
            if (charge == null) {
                effect.setText("Chọn khoản phải thu để xem cách ghi nhận.");
            } else if (charge.balance().signum() == 0) {
                effect.setText("Khoản này đã hết dư nợ. Chỉ có thể ghép với phiếu thu đã ghi có cùng thông tin giao dịch.");
            } else if (row.input().amount().compareTo(charge.balance()) > 0) {
                effect.setText("Nếu tạo phiếu mới, thu " + Ui.money(charge.balance()) + " và lưu "
                        + Ui.money(row.input().amount().subtract(charge.balance())) + " làm số dư nộp trước.");
            } else {
                effect.setText("Đối chiếu với " + charge.apartmentCode() + " · " + charge.feeName() + " · " + charge.period() + ".");
            }
        });
        var details = new Label(Ui.date(row.input().date()) + " · " + row.input().payer() + "\n" + row.input().description());
        details.setWrapText(true);
        dialog.getDialogPane().setPrefWidth(670);
        dialog.getDialogPane().setContent(new VBox(10, details, search, options, effect));
        dialog.setResultConverter(button -> button == ButtonType.OK ? options.getSelectionModel().getSelectedItem() : null);
        return dialog.showAndWait().orElse(null);
    }

    private void display(List<BankTransaction> result, String message) {
        rows = result;
        filter();
        long pending = rows.stream().filter(row -> row.paymentId() == null).count();
        status.setText(message + pending + " chờ xử lý · " + (rows.size() - pending) + " đã đối chiếu");
    }

    private void filter() {
        table.getItems().setAll(rows.stream().filter(row -> !pendingOnly.isSelected() || row.paymentId() == null).toList());
    }

    private <T> void run(String progress, Callable<T> work, Consumer<T> done) {
        toolbar.setDisable(true);
        table.setDisable(true);
        status.setText(progress);
        var task = new Task<T>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(event -> {
            toolbar.setDisable(false);
            table.setDisable(false);
            done.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            toolbar.setDisable(false);
            table.setDisable(false);
            Throwable error = task.getException();
            if (error instanceof IllegalArgumentException || error instanceof IllegalStateException || error instanceof SecurityException) {
                status.setText(error.getMessage());
            } else if (error instanceof java.io.IOException) {
                status.setText("Không đọc được tệp. Kiểm tra định dạng CSV UTF-8 và thử lại.");
            } else {
                status.setText("Không thể hoàn tất thao tác. Hãy làm mới danh sách rồi thử lại.");
            }
        });
        Thread.startVirtualThread(task);
    }

    private static <T> TableColumn<T, String> column(String title, Function<T, String> value, int width) {
        var column = new TableColumn<T, String>(title);
        column.setMinWidth(width);
        column.setCellValueFactory(row -> new ReadOnlyStringWrapper(value.apply(row.getValue())));
        return column;
    }
}
