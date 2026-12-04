package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.Contribution;
import com.bluemoon.model.Domain.ContributionFund;
import com.bluemoon.model.Domain.ContributionRecord;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.Role;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;

final class ContributionView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(java.time.format.ResolverStyle.STRICT);
    private final TableView<ContributionRecord> table = Ui.table();
    private final ComboBox<ContributionFund> fundFilter = fundPicker();
    private final Label fundWindow = Ui.label("", "muted");
    private final Label total = Ui.label("Tổng quỹ đã nhận: —", "section-title");
    private final Button exportCsv = Ui.button("Xuất CSV", false);
    private final Label tableStatus = Ui.label("", "muted");
    private final SimpleBooleanProperty busy = new SimpleBooleanProperty();

    ContributionView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        boolean canRecord = user.role() == Role.ACCOUNTANT;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        Button record = Ui.button("Ghi nhận đóng góp", true);
        record.setOnAction(event -> loadRecordOptions(record));
        record.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
                () -> fundFilter.getValue() == null || !fundFilter.getValue().active(), fundFilter.valueProperty()));
        Button createCampaign = Ui.button("Tạo đợt đóng góp", false);
        createCampaign.setOnAction(event -> createCampaign());
        Button refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        fundFilter.setPromptText("Chọn quỹ đóng góp");
        fundFilter.setAccessibleText("Quỹ đóng góp tự nguyện");
        fundFilter.setPrefWidth(325);
        fundFilter.setOnAction(event -> { if (!busy.get()) showRows(); });
        fundWindow.setWrapText(true);
        fundWindow.visibleProperty().bind(fundWindow.textProperty().isNotEmpty());
        fundWindow.managedProperty().bind(fundWindow.visibleProperty());
        exportCsv.setDisable(true);
        exportCsv.setOnAction(event -> exportVisibleRows());
        table.setPlaceholder(Ui.empty(tableStatus));
        table.setSelectionModel(null);
        var toolbar = Ui.toolbar(fundFilter, refresh, exportCsv);
        if (canRecord) toolbar.getChildren().addAll(createCampaign, record);
        toolbar.disableProperty().bind(busy);
        getChildren().addAll(Ui.pageHeader("Đóng góp", "Theo dõi các quỹ tự nguyện, không phát sinh công nợ."),
                toolbar, new VBox(4, total, fundWindow), table);
        VBox.setVgrow(table, Priority.ALWAYS);
        configureTable();
        load();
    }

    private void configureTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Ngày nhận", row -> row.receivedOn().format(DAY)));
        table.getColumns().add(column("Căn hộ", ContributionRecord::apartmentCode));
        table.getColumns().add(column("Người liên hệ", ContributionRecord::householdName));
        table.getColumns().add(column("Quỹ đóng góp", ContributionRecord::feeName));
        table.getColumns().add(Ui.moneyColumn("Số tiền", row -> row.amount()));
        table.getColumns().add(column("Hình thức", row -> method(row.method())));
        table.getColumns().add(column("Mã giao dịch", row -> empty(row.reference())));
        table.getColumns().add(column("Ghi chú", row -> empty(row.note())));
    }

    private void load() {
        var selected = fundFilter.getValue();
        load(selected == null ? "" : selected.code());
    }

    private void load(String selectedCode) {
        startLoading("Đang tải danh sách quỹ…");
        fundWindow.setText("");
        Ui.runInBackground(() -> services.fees().listContributionFunds(user), funds -> {
            fundFilter.getItems().setAll(funds);
            fundFilter.setValue(funds.stream().filter(fund -> fund.code().equalsIgnoreCase(selectedCode))
                    .findFirst().orElse(funds.isEmpty() ? null : funds.getFirst()));
            showRows();
        }, failure -> {
            fundFilter.getItems().clear();
            fundFilter.setValue(null);
            showLoadFailure();
        });
    }

    private void showRows() {
        var fund = fundFilter.getValue();
        if (fund == null) {
            tableStatus.setText(user.role() == Role.ACCOUNTANT
                    ? "Chưa có quỹ. Chọn Tạo đợt đóng góp để bắt đầu." : "Chưa có quỹ đóng góp.");
            busy.set(false);
            return;
        }
        startLoading("Đang tải sổ đóng góp…");
        fundWindow.setText(fund.legacy() ? "Quỹ cũ · Không giới hạn ngày nhận" + (fund.active() ? "" : " · Ngừng áp dụng")
                : "Thời gian áp dụng: " + Ui.date(fund.startDate()) + " – " + Ui.date(fund.endDate()));
        Ui.runInBackground(() -> services.contributions().list(user, fund.feeTypeId()), rows -> {
            table.getItems().setAll(rows);
            tableStatus.setText("Quỹ này chưa có khoản đóng góp được ghi nhận.");
            BigDecimal received = rows.stream().map(ContributionRecord::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            total.setText("Tổng quỹ đã nhận: " + Ui.money(received));
            exportCsv.setDisable(rows.isEmpty());
            busy.set(false);
        }, failure -> showLoadFailure());
    }

    private void startLoading(String message) {
        busy.set(true);
        table.getItems().clear();
        exportCsv.setDisable(true);
        tableStatus.setText(message);
        total.setText("Tổng quỹ đã nhận: —");
    }

    private void showLoadFailure() {
        tableStatus.setText("Không tải được sổ đóng góp. Bấm Làm mới để thử lại.");
        busy.set(false);
    }

    private static ComboBox<ContributionFund> fundPicker() {
        ComboBox<ContributionFund> picker = new ComboBox<>();
        picker.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(ContributionFund value) {
                return value == null ? "" : value.code() + " · " + value.name();
            }
            @Override public ContributionFund fromString(String value) { return null; }
        });
        style(picker);
        return picker;
    }

    private void exportVisibleRows() {
        if (table.getItems().isEmpty()) return;
        List<List<String>> rows = table.getItems().stream().map(row -> List.of(
                row.receivedOn().format(DAY), row.apartmentCode(),
                row.householdName(), row.feeName(), row.amount().toPlainString(), method(row.method()),
                empty(row.reference()), empty(row.note()), row.recordedBy())).toList();
        CsvExporter.save(getScene().getWindow(), "Xuất khoản đóng góp", "dong-gop.csv",
                List.of("Ngày nhận", "Căn hộ", "Người liên hệ", "Quỹ đóng góp", "Số tiền (VND)",
                        "Hình thức", "Mã giao dịch", "Ghi chú", "Người ghi nhận"), rows);
    }

    private void createCampaign() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Tạo đợt đóng góp");
        dialog.setHeaderText("Đợt đóng góp tự nguyện, không tạo công nợ cho các hộ");
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Tạo đợt", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);
        var code = Ui.textField("Ví dụ: FUND_TET_2027");
        var name = Ui.textField("Tên quỹ hoặc đợt đóng góp");
        var start = datePicker(LocalDate.now());
        var end = datePicker(null);
        GridPane form = form();
        addRow(form, 0, "Mã đợt", code);
        addRow(form, 1, "Tên quỹ/đợt", name);
        addRow(form, 2, "Bắt đầu", start);
        addRow(form, 3, "Kết thúc", end);
        Label hint = new Label("Ngày nhận tiền phải nằm trong khoảng bắt đầu – kết thúc (tính cả hai ngày).");
        hint.getStyleClass().add("muted");
        hint.setWrapText(true);
        form.add(hint, 1, 4);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(540);
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            String enteredCode = code.getText();
            String enteredName = name.getText();
            if (!commitDates(start, end)) return;
            LocalDate enteredStart = start.getValue();
            LocalDate enteredEnd = end.getValue();
            Ui.submitInBackground(dialog, save, "Đang tạo đợt đóng góp…", () -> {
                services.fees().createContributionCampaign(user, enteredCode, enteredName, enteredStart, enteredEnd);
                return null;
            }, ignored -> {}, failure -> Ui.error("Không tạo được đợt đóng góp", failure));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load(code.getText().trim());
    }

    private void loadRecordOptions(Button record) {
        var fund = fundFilter.getValue();
        String originalText = record.getText();
        record.setText("Đang tải căn hộ…");
        busy.set(true);
        Runnable restore = () -> {
            record.setText(originalText);
            busy.set(false);
        };
        Ui.runInBackground(() -> services.apartments().list(user).stream().filter(Apartment::active).toList(),
                apartments -> {
                    restore.run();
                    if (getScene() != null) record(fund, apartments);
                }, failure -> {
                    restore.run();
                    if (getScene() != null) Ui.error("Không tải được căn hộ", failure);
                });
    }

    private void record(ContributionFund fund, List<Apartment> apartments) {
        if (apartments.isEmpty()) {
            Ui.info("Chưa có căn hộ", "Cần có căn hộ đang hoạt động để ghi nhận đóng góp.");
            return;
        }

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Ghi nhận đóng góp");
        dialog.setHeaderText(fund.name());
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Lưu khoản đóng góp", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);
        ComboBox<Apartment> apartment = new ComboBox<>();
        apartment.getItems().setAll(apartments);
        apartment.setValue(apartments.getFirst());
        apartment.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Apartment value) {
                return value == null ? "" : value.code() + " · " + value.householdName();
            }
            @Override public Apartment fromString(String value) { return null; }
        });
        style(apartment);
        var amount = Ui.textField("Số tiền VND");
        var receivedOn = datePicker(LocalDate.now());
        ComboBox<PaymentMethod> method = new ComboBox<>();
        method.getItems().setAll(PaymentMethod.values());
        method.setValue(PaymentMethod.CASH);
        method.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(PaymentMethod value) { return value == null ? "" : ContributionView.method(value); }
            @Override public PaymentMethod fromString(String value) { return PaymentMethod.CASH; }
        });
        style(method);
        var reference = Ui.textField("Mã giao dịch (không bắt buộc)");
        var note = Ui.textField("Ghi chú (không bắt buộc)");
        GridPane form = form();
        addRow(form, 0, "Căn hộ", apartment);
        addRow(form, 1, "Số tiền (VND)", amount);
        addRow(form, 2, "Ngày nhận", receivedOn);
        addRow(form, 3, "Hình thức", method);
        addRow(form, 4, "Mã giao dịch", reference);
        addRow(form, 5, "Ghi chú", note);
        if (!fund.legacy()) form.add(Ui.label(fundWindow.getText(), "muted"), 1, 6);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(560);
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            BigDecimal value;
            try {
                value = new BigDecimal(amount.getText().trim().replace(',', '.'));
            } catch (NumberFormatException invalid) {
                Ui.info("Kiểm tra số tiền", "Nhập số tiền bằng chữ số, ví dụ 50000.");
                return;
            }
            if (!commitDates(receivedOn)) return;
            var input = new Contribution(fund.feeTypeId(), apartment.getValue().id(), value, receivedOn.getValue(),
                    method.getValue(), reference.getText(), note.getText());
            Ui.submitInBackground(dialog, save, "Đang lưu khoản đóng góp…", () -> {
                services.contributions().record(user, input);
                return null;
            }, ignored -> {}, failure -> Ui.error("Không ghi nhận được đóng góp", failure));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load();
    }

    private static GridPane form() {
        GridPane grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(12);
        grid.setPadding(new Insets(8, 0, 4, 0));
        return grid;
    }

    private static DatePicker datePicker(LocalDate initialDate) {
        DatePicker picker = new DatePicker(initialDate);
        picker.setConverter(new javafx.util.converter.LocalDateStringConverter(DAY, DAY));
        picker.setPromptText("dd/mm/yyyy");
        style(picker);
        return picker;
    }

    private static boolean commitDates(DatePicker... dates) {
        for (DatePicker date : dates) {
            try {
                date.commitValue();
            } catch (java.time.format.DateTimeParseException invalid) {
                Ui.info("Kiểm tra ngày", "Nhập ngày theo định dạng dd/mm/yyyy hoặc chọn ngày trong lịch.");
                date.requestFocus();
                return false;
            }
        }
        return true;
    }

    private static void addRow(GridPane grid, int row, String title, javafx.scene.Node field) {
        Label label = new Label(title);
        label.getStyleClass().add("bm-field-label");
        label.setLabelFor(field);
        grid.add(label, 0, row);
        grid.add(field, 1, row);
        GridPane.setHgrow(field, Priority.ALWAYS);
    }

    private static void style(javafx.scene.control.Control control) {
        control.getStyleClass().add("bm-input");
    }

    private static String method(PaymentMethod method) {
        return method == PaymentMethod.CASH ? "Tiền mặt" : "Chuyển khoản";
    }

    private static String empty(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private static TableColumn<ContributionRecord, String> column(String title,
                                                                    Function<ContributionRecord, String> value) {
        TableColumn<ContributionRecord, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }
}
