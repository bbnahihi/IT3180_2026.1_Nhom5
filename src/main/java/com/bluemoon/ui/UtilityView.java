package com.bluemoon.ui;

import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.UtilityBill;
import com.bluemoon.model.Domain.UtilityBillInput;
import com.bluemoon.model.Domain.UtilityType;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

final class UtilityView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final TextField search = Ui.textField("Tìm căn hộ, nhà cung cấp hoặc mã đối chiếu");
    private final TableView<UtilityBill> table = Ui.table();
    private final Button exportCsv = Ui.button("Xuất CSV", false);
    private final SimpleBooleanProperty busy = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("", "muted");
    private final Label actionStatus = Ui.label("", "muted");

    UtilityView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        Button add = Ui.button("Nhập hóa đơn", true);
        add.setOnAction(event -> edit(null));
        Button refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        exportCsv.setDisable(true);
        exportCsv.setOnAction(event -> exportVisibleRows());
        search.setAccessibleText(search.getPromptText());
        search.setPrefWidth(320);
        search.setOnAction(event -> load());
        var toolbar = Ui.toolbar(search, refresh, exportCsv, add);
        toolbar.disableProperty().bind(busy);
        table.disableProperty().bind(busy);
        actionStatus.visibleProperty().bind(actionStatus.textProperty().isNotEmpty());
        actionStatus.managedProperty().bind(actionStatus.visibleProperty());
        actionStatus.setWrapText(true);
        getChildren().add(Ui.tableCard(table, toolbar, actionStatus));
        configureTable();
        load();
    }

    private void configureTable() {
        table.setPlaceholder(Ui.empty(tableStatus));
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        table.getColumns().add(Ui.periodColumn("Kỳ", 80, 90, bill -> "%02d/%d".formatted(bill.month(), bill.year())));
        table.getColumns().add(Ui.textColumn("Căn hộ", 78, 88, UtilityBill::apartmentCode));
        table.getColumns().add(Ui.textColumn("Dịch vụ", 80, 95, bill -> typeName(bill.type())));
        table.getColumns().add(Ui.textColumn("Nhà cung cấp", 130, 180, UtilityBill::provider));
        var amount = Ui.<UtilityBill>moneyColumn("Số tiền", UtilityBill::amount);
        amount.setPrefWidth(125);
        table.getColumns().add(amount);
        table.getColumns().add(Ui.textColumn("Mã đối chiếu", 120, 140, bill -> bill.reference() == null ? "—" : bill.reference()));
        table.getColumns().add(Ui.textColumn("Trạng thái", 128, 140, bill -> bill.issued() ? "Đã phát hành" : "Chưa phát hành"));
        var actions = Ui.<UtilityBill>actionColumn("Thao tác", bill -> {
            var change = new MenuItem("Sửa hóa đơn");
            var remove = new MenuItem("Xóa hóa đơn");
            change.setOnAction(event -> edit(bill));
            remove.setOnAction(event -> delete(bill));
            var menu = new MenuButton("", new FontIcon("fth-more-horizontal"), change, remove);
            menu.getStyleClass().add("bm-row-menu");
            menu.setAccessibleText("Thao tác cho hóa đơn " + typeName(bill.type()) + " của " + bill.apartmentCode());
            menu.setDisable(bill.issued());
            return menu;
        });
        actions.setMinWidth(90);
        actions.setPrefWidth(90);
        table.getColumns().add(actions);
        table.setSelectionModel(null);
    }

    private void load() {
        if (busy.get()) return;
        String term = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
        busy.set(true);
        actionStatus.setText("");
        table.getItems().clear();
        exportCsv.setDisable(true);
        tableStatus.setText("Đang tải hóa đơn tiện ích…");
        Ui.runInBackground(() -> services.utilities().list(user).stream()
                .filter(bill -> term.isEmpty() || bill.apartmentCode().toLowerCase(Locale.ROOT).contains(term)
                        || bill.provider().toLowerCase(Locale.ROOT).contains(term)
                        || bill.reference() != null && bill.reference().toLowerCase(Locale.ROOT).contains(term))
                .toList(), bills -> {
            tableStatus.setText(term.isEmpty() ? "Chưa có hóa đơn tiện ích."
                    : "Không tìm thấy hóa đơn tiện ích phù hợp.");
            table.getItems().setAll(bills);
            exportCsv.setDisable(bills.isEmpty());
            busy.set(false);
        }, failure -> {
            tableStatus.setText("Không tải được hóa đơn tiện ích. Bấm Làm mới để thử lại.");
            busy.set(false);
        });
    }

    private void exportVisibleRows() {
        if (table.getItems().isEmpty()) return;
        List<List<String>> rows = table.getItems().stream().map(bill -> List.of(
                "%02d/%d".formatted(bill.month(), bill.year()), bill.apartmentCode(), typeName(bill.type()),
                bill.provider(), bill.amount().toPlainString(), bill.reference() == null ? "—" : bill.reference(),
                bill.issued() ? "Đã phát hành" : "Chưa phát hành")).toList();
        CsvExporter.save(getScene().getWindow(), "Xuất hóa đơn tiện ích", "hoa-don-tien-ich.csv",
                List.of("Kỳ", "Căn hộ", "Dịch vụ", "Nhà cung cấp", "Số tiền (VND)", "Mã đối chiếu", "Trạng thái"), rows);
    }

    private void edit(UtilityBill current) {
        if (busy.get()) return;
        busy.set(true);
        actionStatus.setText("Đang tải danh sách căn hộ…");
        Ui.runInBackground(() -> services.apartments().list(user).stream()
                .filter(apartment -> apartment.active()
                        || current != null && apartment.id().equals(current.apartmentId()))
                .toList(), apartments -> {
            actionStatus.setText("");
            busy.set(false);
            if (getScene() != null) showEditor(current, apartments);
        }, failure -> {
            actionStatus.setText("Không tải được danh sách căn hộ. Thử lại thao tác nhập hoặc sửa hóa đơn.");
            busy.set(false);
            if (getScene() != null) Ui.error("Không tải được danh sách căn hộ", failure);
        });
    }

    private void showEditor(UtilityBill current, List<Apartment> apartments) {
        if (apartments.isEmpty()) {
            Ui.info("Chưa có căn hộ hoạt động", "Thêm hoặc kích hoạt căn hộ trước khi nhập hóa đơn.");
            return;
        }

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(current == null ? "Nhập hóa đơn tiện ích" : "Cập nhật hóa đơn tiện ích");
        dialog.setHeaderText("Thông tin hóa đơn của căn hộ");
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Lưu hóa đơn", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);

        ComboBox<Apartment> apartment = new ComboBox<>();
        apartment.getItems().setAll(apartments);
        apartment.setValue(current == null ? apartments.getFirst()
                : apartments.stream().filter(item -> item.id().equals(current.apartmentId())).findFirst().orElse(null));
        apartment.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Apartment value) {
                return value == null ? "" : value.code() + " · " + value.householdName();
            }
            @Override public Apartment fromString(String value) { return null; }
        });
        apartment.getStyleClass().add("bm-input");
        ComboBox<UtilityType> type = new ComboBox<>();
        type.getItems().setAll(UtilityType.values());
        type.setValue(current == null ? UtilityType.ELECTRICITY : current.type());
        type.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(UtilityType value) { return value == null ? "" : typeName(value); }
            @Override public UtilityType fromString(String value) { return UtilityType.ELECTRICITY; }
        });
        type.getStyleClass().add("bm-input");
        ComboBox<Integer> month = new ComboBox<>();
        month.getItems().setAll(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
        month.setValue(current == null ? LocalDate.now(VIETNAM).getMonthValue() : current.month());
        month.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Integer value) { return value == null ? "" : "%02d".formatted(value); }
            @Override public Integer fromString(String value) { return null; }
        });
        month.getStyleClass().add("bm-input");
        Spinner<Integer> year = new Spinner<>();
        year.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(2000, 2200,
                current == null ? LocalDate.now(VIETNAM).getYear() : current.year()));
        year.setEditable(false);
        year.getStyleClass().add("bm-input");
        HBox period = new HBox(8, Ui.label("Tháng", "bm-field-label"), month,
                Ui.label("Năm", "bm-field-label"), year);
        period.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        TextField amount = Ui.textField("Nhập số tiền hóa đơn");
        amount.getStyleClass().add("money");
        TextField provider = Ui.textField("Tên đơn vị cung cấp");
        TextField reference = Ui.textField("Mã hóa đơn (không bắt buộc)");
        if (current != null) {
            apartment.setDisable(true);
            type.setDisable(true);
            month.setDisable(true);
            year.setDisable(true);
            amount.setText(current.amount().toPlainString());
            provider.setText(current.provider());
            reference.setText(current.reference() == null ? "" : current.reference());
        }

        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Kỳ hóa đơn", period);
        addRow(form, 1, "Căn hộ", apartment);
        addRow(form, 2, "Dịch vụ", type);
        addRow(form, 3, "Số tiền (VND)", amount);
        addRow(form, 4, "Nhà cung cấp", provider);
        addRow(form, 5, "Mã đối chiếu", reference);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(540);
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            BigDecimal enteredAmount;
            try {
                enteredAmount = new BigDecimal(amount.getText().trim());
            } catch (NumberFormatException exception) {
                Ui.error("Không lưu được hóa đơn tiện ích",
                        new IllegalArgumentException("Số tiền phải là một số hợp lệ."));
                return;
            }
            Apartment selectedApartment = apartment.getValue();
            var input = new UtilityBillInput(current == null ? null : current.id(),
                    current == null ? year.getValue() : current.year(), month.getValue(),
                    selectedApartment == null ? 0 : selectedApartment.id(), type.getValue(),
                    enteredAmount, provider.getText(), reference.getText());
            Ui.submitInBackground(dialog, save, "Đang lưu hóa đơn…", () -> {
                services.utilities().save(user, input);
                return null;
            }, ignored -> {}, failure -> Ui.error("Không lưu được hóa đơn tiện ích", failure));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load();
    }

    private void delete(UtilityBill bill) {
        if (busy.get() || bill.issued()) return;
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        Label message = new Label("Hóa đơn " + typeName(bill.type()) + " của căn hộ " + bill.apartmentCode() + " sẽ bị xóa.");
        message.setWrapText(true);
        confirmation.getDialogPane().setContent(message);
        confirmation.setTitle("Xóa hóa đơn tiện ích");
        confirmation.setHeaderText("Kỳ " + "%02d/%d".formatted(bill.month(), bill.year()));
        confirmation.initOwner(getScene().getWindow());
        var confirm = (Button) confirmation.getDialogPane().lookupButton(ButtonType.OK);
        confirm.setText("Xóa hóa đơn");
        confirm.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            Ui.submitInBackground(confirmation, ButtonType.OK, "Đang xóa hóa đơn…", () -> {
                services.utilities().delete(user, bill.id());
                return null;
            }, ignored -> {}, failure -> Ui.error("Không xóa được hóa đơn tiện ích", failure));
        });
        if (confirmation.showAndWait().filter(ButtonType.OK::equals).isPresent()) load();
    }

    private static String typeName(UtilityType type) {
        return switch (type) {
            case ELECTRICITY -> "Điện";
            case WATER -> "Nước";
            case INTERNET -> "Internet";
        };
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
