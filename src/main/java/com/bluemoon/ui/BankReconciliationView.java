package com.bluemoon.ui;

import com.bluemoon.model.BankTransaction;
import com.bluemoon.model.BankVariance;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.ChargeSummary;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.time.YearMonth;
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
    private final SimpleBooleanProperty busy = new SimpleBooleanProperty();
    private final Label varianceNotes = Ui.label("", "muted");
    private final Label varianceDifference = Ui.label("", "section-title");
    private final TableView<BankVariance.Item> exceptions = new TableView<>();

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
        var toolbar = Ui.toolbar(importButton, matchButton, refresh, pendingOnly);
        toolbar.disableProperty().bind(busy);
        table.disableProperty().bind(busy);
        status.setWrapText(true);
        var statements = new VBox(14, toolbar, status, table);
        statements.setPadding(new Insets(14, 0, 0, 0));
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
        var tabs = new TabPane(new Tab("Giao dịch sao kê", statements),
                new Tab("Kiểm tra chênh lệch", variancePanel()));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        getChildren().addAll(Ui.pageHeader("Sao kê ngân hàng",
                "Nhập sao kê, xử lý giao dịch chưa khớp và kiểm tra chênh lệch theo tháng."), tabs);
        load();
    }

    private VBox variancePanel() {
        var month = new ComboBox<YearMonth>();
        month.getStyleClass().add("form-field");
        YearMonth currentMonth = YearMonth.now();
        for (YearMonth option = currentMonth; option.getYear() >= 1970; option = option.minusMonths(1)) {
            month.getItems().add(option);
        }
        month.setValue(currentMonth.minusMonths(1));
        month.valueProperty().addListener((event, before, selected) -> clearVariance());
        month.setConverter(new StringConverter<>() {
            @Override public String toString(YearMonth value) {
                return value == null ? "" : "Tháng %02d/%d".formatted(value.getMonthValue(), value.getYear());
            }
            @Override public YearMonth fromString(String value) { return null; }
        });
        month.setAccessibleText("Tháng kiểm tra chênh lệch");
        var check = Ui.button("Kiểm tra chênh lệch", true);
        check.setOnAction(event -> checkVariance(month.getValue()));
        var controls = Ui.toolbar(month, check);
        controls.disableProperty().bind(busy);
        var intro = Ui.label("So sánh các dòng tiền vào đã nhập với phiếu thu chuyển khoản theo ngày thu và"
                + " khoản đóng góp chuyển khoản theo ngày nhận. Bỏ qua phiếu đã hủy và các khoản hoàn tiền."
                + " Dữ liệu có thể thiếu giao dịch và không xác nhận được số dư tài khoản.", "muted");
        for (var label : List.of(intro, varianceDifference, varianceNotes)) {
            label.setWrapText(true);
            label.setMinHeight(Region.USE_PREF_SIZE);
        }
        varianceNotes.managedProperty().bind(varianceNotes.textProperty().isNotEmpty());
        var summary = new VBox(6, varianceDifference, varianceNotes);
        summary.getStyleClass().add("surface");
        exceptions.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        exceptions.getColumns().add(column("Nguồn", item -> switch (item.source()) {
            case STATEMENT -> "Sao kê";
            case RECEIPT -> "Phiếu #" + item.id();
            case CONTRIBUTION -> "Đóng góp #" + item.id();
        }, 112));
        exceptions.getColumns().add(column("Mã tham chiếu", item -> item.reference() == null || item.reference().isBlank()
                ? "—" : item.reference(), 125));
        exceptions.getColumns().add(column("Ngày", item -> Ui.date(item.date()), 86));
        exceptions.getColumns().add(column("Số tiền", item -> Ui.money(item.amount()), 96));
        exceptions.getColumns().add(column("Tình trạng", item -> switch (item.source()) {
            case STATEMENT -> item.linkedReceiptId() == null ? "Chưa ghép khoản thu"
                    : "Kiểm tra phiếu #" + item.linkedReceiptId() + " đã ghép";
            case RECEIPT -> "Chưa có dòng sao kê khớp";
            case CONTRIBUTION -> "Chưa hỗ trợ ghép đóng góp";
        }, 206));
        VBox panel = new VBox(12, controls, intro, summary, Ui.label("Giao dịch cần kiểm tra", "section-title"), exceptions);
        panel.setPadding(new Insets(14, 0, 0, 0));
        VBox.setVgrow(exceptions, Priority.ALWAYS);
        clearVariance();
        return panel;
    }

    private void checkVariance(YearMonth month) {
        if (month == null) return;
        clearVariance();
        varianceDifference.setText("Đang kiểm tra chênh lệch…");
        exceptions.setPlaceholder(new Label("Đang tải giao dịch…"));
        busy.set(true);
        Ui.runInBackground(() -> services.bankReconciliation().variance(user, month), result -> {
            showVariance(result);
            busy.set(false);
        }, error -> {
            varianceDifference.setText("Không kiểm tra được chênh lệch.");
            varianceNotes.setText(error instanceof IllegalArgumentException || error instanceof SecurityException
                    ? error.getMessage() : "Hãy bấm Kiểm tra chênh lệch để thử lại.");
            exceptions.setPlaceholder(new Label("Chưa tải được giao dịch cần kiểm tra."));
            busy.set(false);
        });
    }

    private void clearVariance() {
        varianceDifference.setText("Chọn tháng rồi bấm Kiểm tra chênh lệch.");
        varianceNotes.setText("");
        exceptions.getItems().clear();
        exceptions.setPlaceholder(new Label("Chưa có kết quả."));
    }

    private void showVariance(BankVariance result) {
        String month = "Tháng %02d/%d".formatted(result.month().getMonthValue(), result.month().getYear());
        varianceNotes.setText(result.importedCount() + " giao dịch sao kê đã nhập · " + Ui.money(result.importedTotal())
                + "\n" + result.recognizedCount() + " khoản chuyển khoản đã ghi nhận · " + Ui.money(result.recognizedTotal()));
        exceptions.getItems().setAll(result.exceptions());
        exceptions.setPlaceholder(new Label("Không có giao dịch cần kiểm tra trong dữ liệu của tháng."));
        if (result.difference().isEmpty()) {
            varianceDifference.setText(month + " · Chưa có dòng sao kê để so sánh");
            return;
        }
        var difference = result.difference().orElseThrow();
        String amount = Ui.money(difference.abs());
        String comparison = switch (difference.signum()) {
            case 0 -> "Hai tổng bằng nhau trong phạm vi đã nhập";
            case 1 -> "Tiền vào trên sao kê cao hơn " + amount;
            default -> "Tiền chuyển khoản đã ghi nhận cao hơn " + amount;
        };
        varianceDifference.setText(month + " · " + comparison);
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
                count -> reloadAfterChange("Đã nhập " + count + " giao dịch mới. "));
    }

    private void chooseCharge(BankTransaction row) {
        run("Đang tải khoản phải thu…", () -> services.collections().charges(user, null, ""), charges -> {
            display(rows, "");
            if (getScene() == null) return;
            var selected = selectCharge(row, charges);
            if (selected == null) return;
            run("Đang đối chiếu giao dịch…", () -> services.bankReconciliation().match(user, row.id(),
                            selected.id(), selected.balance()),
                    receipt -> reloadAfterChange("Đã đối chiếu với phiếu #" + receipt + ". "));
        });
    }

    private void reloadAfterChange(String message) {
        clearVariance();
        run("Đang tải kết quả…", () -> services.bankReconciliation().list(user), result -> display(result, message));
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
        busy.set(true);
        status.setText(progress);
        var task = new Task<T>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(event -> {
            busy.set(false);
            done.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            busy.set(false);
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
