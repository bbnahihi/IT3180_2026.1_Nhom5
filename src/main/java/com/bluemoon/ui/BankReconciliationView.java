package com.bluemoon.ui;

import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.model.BankTransaction;
import com.bluemoon.model.BankVariance;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.ChargeSummary;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import javafx.concurrent.Task;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

final class BankReconciliationView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final TableView<BankTransaction> table = Ui.table();
    private final CheckBox pendingOnly = new CheckBox("Chỉ hiện giao dịch chờ xử lý");
    private final Label status = Ui.label("", "muted");
    private final ResultPager pager = new ResultPager(index -> load(index, ""));
    private final SimpleBooleanProperty busy = new SimpleBooleanProperty();
    private final Label varianceNotes = Ui.label("", "muted");
    private final Label varianceDifference = Ui.label("", "section-title");
    private final TableView<BankVariance.Item> exceptions = Ui.table();

    BankReconciliationView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        var importButton = Ui.button("Nhập sao kê CSV", true);
        var matchButton = Ui.button("Ghép khoản thu", false);
        var contributionButton = Ui.button("Ghép đóng góp", false);
        var refresh = Ui.button("Làm mới", false);
        matchButton.setDisable(true);
        contributionButton.setDisable(true);
        contributionButton.setOnAction(event -> matchContribution(table.getSelectionModel().getSelectedItem()));
        importButton.setOnAction(event -> importStatement());
        matchButton.setOnAction(event -> chooseCharge(table.getSelectionModel().getSelectedItem()));
        refresh.setOnAction(event -> load(0, ""));
        pendingOnly.setSelected(true);
        pendingOnly.setOnAction(event -> load(0, ""));
        var toolbar = Ui.toolbar(importButton, matchButton, contributionButton, refresh, pendingOnly);
        toolbar.disableProperty().bind(busy);
        table.disableProperty().bind(busy);
        status.setWrapText(true);
        var statements = Ui.tableCard(table, toolbar, status);
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        table.setPlaceholder(Ui.empty("Không có giao dịch trong danh sách này."));
        table.getColumns().add(Ui.textColumn("Ngày giao dịch", 132, 132, row -> Ui.date(row.input().date())));
        table.getColumns().add(Ui.textColumn("Mã giao dịch", 110, 130, row -> row.input().reference()));
        table.getColumns().add(Ui.textColumn("Người chuyển", 120, 150, row -> row.input().payer()));
        var amount = Ui.<BankTransaction>moneyColumn("Số tiền", row -> row.input().amount());
        amount.setPrefWidth(135);
        table.getColumns().add(amount);
        table.getColumns().add(Ui.textColumn("Nội dung", 150, 220, row -> row.input().description()));
        table.getColumns().add(Ui.textColumn("Đối chiếu", 140, 165, BankTransaction::matchLabel));
        table.getSelectionModel().selectedItemProperty().addListener((event, before, selected) -> {
            boolean report = selected != null && selected.transfer() != null;
            matchButton.setDisable(selected == null || !selected.pending());
            matchButton.setText(report ? selected.transfer().action() : "Ghép khoản thu");
            contributionButton.setDisable(matchButton.isDisabled() || report);
            if (report) status.setText(selected.matchLabel());
            else if (before != null && before.transfer() != null) status.setText("");
        });
        var tabs = new TabPane(new Tab("Giao dịch sao kê", statements),
                new Tab("Kiểm tra chênh lệch", variancePanel()));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        getChildren().add(tabs);
        table.getColumns().forEach(column -> column.setSortable(false));
        table.setAccessibleText("Giao dịch sao kê. Chọn một dòng chờ xử lý để ghép.");
        statements.getChildren().add(pager);
        pager.disableProperty().bind(busy);
        pager.show(0, 0);
        load(0, "");
    }

    private VBox variancePanel() {
        var month = new ComboBox<YearMonth>();
        month.getStyleClass().add("bm-input");
        YearMonth currentMonth = YearMonth.now(VIETNAM);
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
        summary.getStyleClass().add("bm-summary");
        exceptions.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        exceptions.getColumns().add(Ui.textColumn("Nguồn", 100, 115, item -> switch (item.source()) {
            case STATEMENT -> "Sao kê";
            case RECEIPT -> "Phiếu #" + item.id();
            case CONTRIBUTION -> "Đóng góp #" + item.id();
        }));
        exceptions.getColumns().add(Ui.textColumn("Mã tham chiếu", 115, 135, item -> item.reference() == null || item.reference().isBlank()
                ? "—" : item.reference()));
        exceptions.getColumns().add(Ui.textColumn("Ngày", 92, 105, item -> Ui.date(item.date())));
        var amount = Ui.<BankVariance.Item>moneyColumn("Số tiền", BankVariance.Item::amount);
        amount.setPrefWidth(135);
        exceptions.getColumns().add(amount);
        exceptions.getColumns().add(Ui.textColumn("Tình trạng", 200, 250, BankVariance.Item::status));
        var panel = Ui.tableCard(exceptions, controls, intro, summary,
                Ui.label("Giao dịch cần kiểm tra", "section-title"));
        clearVariance();
        return panel;
    }

    private void checkVariance(YearMonth month) {
        if (month == null) return;
        clearVariance();
        varianceDifference.setText("Đang kiểm tra chênh lệch…");
        exceptions.setPlaceholder(Ui.empty("Đang tải giao dịch…"));
        busy.set(true);
        Ui.runInBackground(() -> services.bankReconciliation().variance(user, month), result -> {
            showVariance(result);
            busy.set(false);
        }, error -> {
            varianceDifference.setText("Không kiểm tra được chênh lệch.");
            varianceNotes.setText(error instanceof IllegalArgumentException || error instanceof SecurityException
                    ? error.getMessage() : "Hãy bấm Kiểm tra chênh lệch để thử lại.");
            exceptions.setPlaceholder(Ui.empty("Chưa tải được giao dịch cần kiểm tra."));
            busy.set(false);
        });
    }

    private void clearVariance() {
        varianceDifference.setText("Chọn tháng rồi bấm Kiểm tra chênh lệch.");
        varianceNotes.setText("");
        exceptions.getItems().clear();
        exceptions.setPlaceholder(Ui.empty("Chưa có kết quả."));
    }

    private void showVariance(BankVariance result) {
        String month = "Tháng %02d/%d".formatted(result.month().getMonthValue(), result.month().getYear());
        varianceNotes.setText(result.importedCount() + " giao dịch sao kê đã nhập · " + Ui.money(result.importedTotal())
                + "\n" + result.recognizedCount() + " khoản chuyển khoản đã ghi nhận · " + Ui.money(result.recognizedTotal()));
        exceptions.getItems().setAll(result.exceptions());
        exceptions.setPlaceholder(Ui.empty("Không có giao dịch cần kiểm tra trong dữ liệu của tháng."));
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

    private void load(int index, String message) {
        boolean pending = pendingOnly.isSelected();
        table.getSelectionModel().clearSelection();
        table.getItems().clear();
        run("Đang tải sao kê…", () -> services.bankReconciliation().page(user, pending, index, ResultPager.SIZE), page -> {
            if (index > 0 && page.rows().isEmpty()) {
                load(0, message);
                return;
            }
            table.getItems().setAll(page.rows());
            pager.show(index, page.total());
            status.setText(message + (page.total() == 0 ? "" : "Chọn một dòng chờ xử lý để ghép khoản thu hoặc đóng góp."));
        });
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

    private void matchContribution(BankTransaction row) {
        var confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Chỉ ghép với đóng góp chuyển khoản đã ghi nhận trùng mã, ngày và số tiền. Không tạo phiếu thu mới.");
        confirm.initOwner(getScene().getWindow());
        confirm.setTitle("Ghép đóng góp");
        confirm.setHeaderText(row.input().reference() + " · " + Ui.date(row.input().date()) + " · " + Ui.money(row.input().amount()));
        if (confirm.showAndWait().filter(ButtonType.OK::equals).isEmpty()) return;
        run("Đang đối chiếu đóng góp…", () -> services.bankReconciliation().matchContribution(user, row.id()),
                id -> reloadAfterChange("Đã đối chiếu với đóng góp #" + id + ". "));
    }

    private void chooseCharge(BankTransaction row) {
        if (row.transfer() != null) {
            var confirm = new Alert(Alert.AlertType.CONFIRMATION, row.matchLabel());
            confirm.initOwner(getScene().getWindow());
            confirm.setHeaderText(row.input().payer() + " · " + Ui.date(row.input().date()) + " · " + Ui.money(row.input().amount()));
            if (confirm.showAndWait().filter(ButtonType.OK::equals).isEmpty()) return;
            run("Đang đối chiếu giao dịch…", () -> services.transfers().confirm(user, row.transfer().submissionId(), row.id()),
                    receipt -> reloadAfterChange("Đã đối chiếu với phiếu #" + receipt + ". "));
            return;
        }
        var selected = selectCharge(row);
        if (selected == null) return;
        run("Đang đối chiếu giao dịch…", () -> services.bankReconciliation().match(user, row.id(),
                        selected.id(), selected.balance()),
                receipt -> reloadAfterChange("Đã đối chiếu với phiếu #" + receipt + ". "));
    }

    private void reloadAfterChange(String message) {
        clearVariance();
        load(0, message);
    }

    private ChargeSummary selectCharge(BankTransaction row) {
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
        var options = Ui.<ChargeSummary>table();
        options.setAccessibleText("Khoản thu phù hợp");
        options.setPrefHeight(265);
        options.setPlaceholder(Ui.empty("Không có khoản phải thu phù hợp."));
        options.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_NEXT_COLUMN);
        options.getColumns().add(Ui.<ChargeSummary>textColumn("Mã", 70, 75, charge -> PaymentQr.reference(charge.id())));
        options.getColumns().add(Ui.textColumn("Căn hộ", 75, 80, ChargeSummary::apartmentCode));
        options.getColumns().add(Ui.textColumn("Khoản thu", 135, 150, ChargeSummary::feeName));
        options.getColumns().add(Ui.textColumn("Kỳ", 75, 80, ChargeSummary::period));
        var balance = Ui.<ChargeSummary>moneyColumn("Còn nợ", ChargeSummary::balance);
        balance.setPrefWidth(115);
        options.getColumns().add(balance);
        options.getColumns().forEach(column -> column.setSortable(false));
        class Candidates {
            final ResultPager pages = new ResultPager(this::load);
            int revision;

            void clear() {
                revision++;
                options.getSelectionModel().clearSelection();
                options.getItems().clear();
                options.setPlaceholder(Ui.empty("Đang tìm khoản thu…"));
                pages.setDisable(true);
            }

            void load(int index) {
                clear();
                int request = revision;
                String term = search.getText();
                Ui.runInBackground(() -> services.collections().matchCandidates(user, term, index, ResultPager.SIZE), page -> {
                    if (request != revision || !dialog.isShowing()) return;
                    options.setPlaceholder(Ui.empty("Không có khoản phải thu phù hợp."));
                    options.getItems().setAll(page.rows());
                    pages.show(index, page.total());
                    pages.setDisable(false);
                }, failure -> {
                    if (request != revision || !dialog.isShowing()) return;
                    options.setPlaceholder(Ui.empty("Không thể tải dữ liệu. Nhấn Enter để thử lại."));
                });
            }
        }
        var candidates = new Candidates();
        var delay = new PauseTransition(Duration.millis(300));
        delay.setOnFinished(event -> candidates.load(0));
        search.textProperty().addListener((event, before, term) -> {
            candidates.clear();
            delay.playFromStart();
        });
        search.setOnAction(event -> { delay.stop(); candidates.load(0); });
        dialog.setOnShown(event -> candidates.load(0));
        dialog.setOnHidden(event -> delay.stop());
        var effect = Ui.label("Chọn khoản phải thu để xem cách ghi nhận.", "bm-help");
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
        dialog.getDialogPane().setContent(new VBox(10, details, search, options, candidates.pages, effect));
        dialog.setResultConverter(button -> button == ButtonType.OK ? options.getSelectionModel().getSelectedItem() : null);
        return dialog.showAndWait().orElse(null);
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

}
