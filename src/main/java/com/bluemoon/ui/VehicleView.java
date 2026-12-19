package com.bluemoon.ui;

import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Vehicle;
import com.bluemoon.model.Domain.VehicleType;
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
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.Locale;
import java.time.LocalDate;

import static com.bluemoon.model.Domain.VIETNAM;

final class VehicleView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final TextField search = Ui.textField("Tìm biển số, căn hộ hoặc liên hệ");
    private final TableView<Vehicle> table = Ui.table();
    private final SimpleBooleanProperty busy = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("", "muted");
    private final Label actionStatus = Ui.label("", "muted");

    VehicleView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        Button add = Ui.button("Đăng ký phương tiện", true);
        add.setOnAction(event -> register());
        Button refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        search.setPrefWidth(240);
        search.setAccessibleText(search.getPromptText());
        search.setOnAction(event -> load());
        var toolbar = Ui.toolbar(search, refresh, add);
        toolbar.disableProperty().bind(busy);
        tableStatus.setWrapText(true);
        actionStatus.visibleProperty().bind(actionStatus.textProperty().isNotEmpty());
        actionStatus.managedProperty().bind(actionStatus.visibleProperty());
        getChildren().add(Ui.tableCard(table, toolbar, actionStatus));
        configureTable();
        load();
    }

    private void configureTable() {
        table.setPlaceholder(Ui.empty(tableStatus));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(Ui.textColumn("Biển số", 104, 120, Vehicle::licensePlate));
        table.getColumns().add(Ui.textColumn("Loại xe", 84, 96, vehicle -> typeName(vehicle.type())));
        table.getColumns().add(Ui.textColumn("Căn hộ", 64, 76, Vehicle::apartmentCode));
        table.getColumns().add(Ui.textColumn("Người liên hệ", 105, 155, Vehicle::householdName));
        table.getColumns().add(Ui.textColumn("Ngày bắt đầu", 105, 110, v -> Ui.date(v.registeredFrom())));
        table.getColumns().add(Ui.textColumn("Trạng thái", 125, 165,
                v -> v.active() ? "Đang đăng ký" : v.stoppedOn() == null ? "Đã ngừng, thiếu ngày" : "Ngừng từ " + Ui.date(v.stoppedOn())));
        table.getColumns().add(Ui.actionColumn("Thao tác", vehicle -> {
            Button deactivate = Ui.button("Ngừng", false);
            if (vehicle.active()) deactivate.disableProperty().bind(busy);
            else deactivate.setDisable(true);
            deactivate.setOnAction(event -> deactivate(vehicle));
            return new HBox(deactivate);
        }));
        table.setSelectionModel(null);
    }

    private void load() {
        if (busy.get()) return;
        String term = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
        busy.set(true);
        table.getItems().clear();
        tableStatus.setText("Đang tải danh sách phương tiện…");
        Ui.runInBackground(() -> services.vehicles().list(user).stream()
                .filter(vehicle -> term.isEmpty() || vehicle.licensePlate().toLowerCase(Locale.ROOT).contains(term)
                        || vehicle.apartmentCode().toLowerCase(Locale.ROOT).contains(term)
                        || vehicle.householdName().toLowerCase(Locale.ROOT).contains(term))
                .toList(), vehicles -> {
            tableStatus.setText(term.isEmpty() ? "Chưa có phương tiện đăng ký." : "Không tìm thấy phương tiện phù hợp.");
            table.getItems().setAll(vehicles);
            busy.set(false);
        }, failure -> {
            tableStatus.setText("Không tải được danh sách phương tiện. Bấm Làm mới để thử lại.");
            busy.set(false);
        });
    }

    private void register() {
        if (busy.get()) return;
        busy.set(true);
        actionStatus.setText("Đang tải danh sách căn hộ…");
        Ui.runInBackground(() -> services.apartments().list(user).stream().filter(Apartment::active).toList(), apartments -> {
            actionStatus.setText("");
            busy.set(false);
            if (getScene() != null) showRegistration(apartments);
        }, failure -> {
            actionStatus.setText("");
            busy.set(false);
            if (getScene() != null) Ui.error("Không tải được danh sách căn hộ", failure);
        });
    }

    private void showRegistration(List<Apartment> apartments) {
        if (apartments.isEmpty()) {
            Ui.info("Chưa có căn hộ hoạt động", "Thêm hoặc kích hoạt căn hộ trước khi đăng ký phương tiện.");
            return;
        }

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Đăng ký phương tiện");
        dialog.setHeaderText("Thông tin phương tiện của hộ gia đình");
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Lưu đăng ký", ButtonBar.ButtonData.OK_DONE);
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
        apartment.getStyleClass().add("bm-input");
        ComboBox<VehicleType> type = new ComboBox<>();
        type.getItems().setAll(VehicleType.values());
        type.setValue(VehicleType.MOTORCYCLE);
        type.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(VehicleType value) { return value == null ? "" : typeName(value); }
            @Override public VehicleType fromString(String value) { return VehicleType.MOTORCYCLE; }
        });
        type.getStyleClass().add("bm-input");
        TextField plate = Ui.textField("Nhập biển số đăng ký");

        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Căn hộ", apartment);
        addRow(form, 1, "Loại xe", type);
        addRow(form, 2, "Biển số", plate);
        var start = Ui.datePicker(LocalDate.now(VIETNAM));
        addRow(form, 3, "Ngày bắt đầu", start);
        form.add(Ui.label("Xe đăng ký ít nhất một ngày trong tháng được tính một lần phí tháng.", "muted"), 0, 4, 2, 1);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(500);
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            Apartment selected = apartment.getValue();
            long apartmentId = selected == null ? 0 : selected.id();
            VehicleType selectedType = type.getValue();
            String licensePlate = plate.getText();
            LocalDate registeredFrom = start.getValue();
            Ui.submitInBackground(dialog, save, "Đang lưu đăng ký…", () -> {
                services.vehicles().register(user, apartmentId, selectedType, licensePlate, registeredFrom);
                return null;
            }, ignored -> {}, failure -> Ui.error("Không đăng ký được phương tiện", failure));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load();
    }

    private void deactivate(Vehicle vehicle) {
        if (busy.get() || !vehicle.active()) return;
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        var stop = Ui.datePicker(LocalDate.now(VIETNAM));
        stop.setAccessibleText("Ngừng từ ngày");
        confirmation.getDialogPane().setContent(new VBox(8, new Label("Ngừng từ ngày"), stop,
                new Label("Ngày ngừng không tính phí. Các kỳ đã phát hành giữ nguyên.")));
        confirmation.setTitle("Ngừng đăng ký phương tiện");
        confirmation.setHeaderText(vehicle.licensePlate() + " · " + vehicle.apartmentCode());
        confirmation.initOwner(getScene().getWindow());
        var confirm = (Button) confirmation.getDialogPane().lookupButton(ButtonType.OK);
        confirm.setText("Ngừng đăng ký");
        confirm.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            LocalDate stoppedOn = stop.getValue();
            Ui.submitInBackground(confirmation, ButtonType.OK, "Đang ngừng đăng ký…", () -> {
                services.vehicles().deactivate(user, vehicle.id(), stoppedOn);
                return null;
            }, ignored -> {}, failure -> Ui.error("Không ngừng đăng ký được phương tiện", failure));
        });
        if (confirmation.showAndWait().filter(ButtonType.OK::equals).isPresent()) load();
    }

    private static String typeName(VehicleType type) {
        return type == VehicleType.MOTORCYCLE ? "Xe máy" : "Ô tô";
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
