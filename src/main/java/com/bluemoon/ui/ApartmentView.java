package com.bluemoon.ui;

import static com.bluemoon.model.Domain.VIETNAM;

import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.OccupancyStatus;
import com.bluemoon.model.Domain.Role;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

final class ApartmentView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private static final String ALL_FLOORS = "Tất cả tầng";
    private final javafx.scene.control.TextField search = Ui.textField("Mã căn, vị trí, mã hộ, liên hệ");
    private final ComboBox<String> floor = new ComboBox<>();
    private List<Apartment> matches = List.of();
    private final TableView<Apartment> table = Ui.table();
    private final VBox floors = new VBox(8);
    private final javafx.scene.control.ScrollPane plan = new javafx.scene.control.ScrollPane(floors);
    private final Label tableStatus = Ui.label("", "muted");
    private final SimpleBooleanProperty loading = new SimpleBooleanProperty();

    ApartmentView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        search.setPrefWidth(240);
        search.setAccessibleText("Tìm theo mã căn, vị trí, mã hộ khẩu, tên, số điện thoại hoặc tầng");
        search.setTooltip(new javafx.scene.control.Tooltip(search.getAccessibleText()));
        search.setOnAction(event -> load());
        var find = Ui.button("Tìm kiếm", user.role() != Role.ADMIN);
        find.setOnAction(event -> load());
        var refresh = Ui.button("Xóa lọc", false);
        refresh.setOnAction(event -> {
            search.clear();
            floor.setValue(ALL_FLOORS);
            load();
        });
        var toolbar = Ui.toolbar(search, find, refresh);
        if (user.role() != Role.RESIDENT) {
            floor.setAccessibleText("Lọc căn hộ theo tầng");
            floor.getStyleClass().add("bm-input");
            floor.setValue(ALL_FLOORS);
            floor.valueProperty().addListener((observable, previous, current) -> {
                if (!loading.get()) applyFloor();
            });
            toolbar.getChildren().add(1, floor);
        }
        if (user.role() == Role.ADMIN) {
            var add = Ui.button("Thêm căn hộ", true);
            add.setOnAction(event -> edit(null));
            toolbar.getChildren().add(add);
        }
        plan.setVisible(false);
        plan.managedProperty().bind(plan.visibleProperty());
        plan.setFitToWidth(true);
        plan.setPrefViewportHeight(180);
        plan.setMaxHeight(200);
        var map = Ui.button("Sơ đồ theo tầng", false);
        map.setOnAction(event -> {
            plan.setVisible(!plan.isVisible());
            map.setText(plan.isVisible() ? "Ẩn sơ đồ" : "Sơ đồ theo tầng");
            renderFloors();
        });
        toolbar.getChildren().add(map);
        toolbar.disableProperty().bind(loading);
        getChildren().add(Ui.tableCard(table, toolbar, plan));
        configureTable();
        load();
    }

    private void configureTable() {
        table.setPlaceholder(Ui.empty(tableStatus));
        table.setAccessibleText("Danh sách căn hộ");
        Ui.fitTableColumns(table);
        table.getColumns().add(Ui.textColumn("Mã căn", 80, 84, Apartment::code));
        table.getColumns().add(Ui.textColumn("Tầng", 60, 64,
                apartment -> apartment.floor() == 0 ? "Chưa xác định" : Integer.toString(apartment.floor())));
        table.getColumns().add(Ui.textColumn("Vị trí", 84, 108, Apartment::location));
        table.getColumns().add(Ui.textColumn("Mã hộ khẩu", 104, 104, Apartment::householdCode));
        table.getColumns().add(Ui.textColumn("Diện tích", 104, 106,
                apartment -> apartment.areaM2().stripTrailingZeros().toPlainString() + " m²"));
        table.getColumns().add(Ui.textColumn("Người liên hệ", 176, 188, Apartment::householdName));
        if (user.role() == Role.ADMIN) {
            var actions = Ui.<Apartment>actionColumn("Thao tác", apartment -> {
                Button edit = Ui.button("Sửa", false);
                edit.setAccessibleText("Sửa căn hộ " + apartment.code());
                edit.setOnAction(event -> edit(apartment));
                return new HBox(edit);
            });
            actions.setMinWidth(88);
            actions.setPrefWidth(92);
            table.getColumns().add(actions);
        }
        table.getColumns().add(Ui.textColumn("Số điện thoại", 128, 144, Apartment::contactPhone));
        table.getColumns().add(Ui.textColumn("Tình trạng", 126, 136,
                apartment -> statusName(apartment.occupancyStatus())));
        table.setSelectionModel(null);
    }

    private void load() {
        String term = search.getText().strip().toLowerCase(Locale.ROOT);
        loading.set(true);
        matches = List.of();
        table.getItems().clear();
        floors.getChildren().clear();
        tableStatus.setText("Đang tải danh sách căn hộ…");
        Ui.runInBackground(() -> services.apartments().list(user).stream()
                .filter(apartment -> term.isEmpty() || apartment.code().toLowerCase(Locale.ROOT).contains(term)
                        || apartment.householdCode().toLowerCase(Locale.ROOT).contains(term)
                        || apartment.location() != null && apartment.location().toLowerCase(Locale.ROOT).contains(term)
                        || apartment.householdName().toLowerCase(Locale.ROOT).contains(term)
                        || apartment.contactPhone().contains(term)
                        || Integer.toString(apartment.floor()).equals(term))
                .toList(), apartments -> {
            matches = apartments;
            if (user.role() != Role.RESIDENT && (term.isEmpty() || floor.getItems().isEmpty())) {
                String previous = floor.getValue();
                floor.getItems().setAll(ALL_FLOORS);
                apartments.stream().mapToInt(Apartment::floor).distinct().sorted()
                        .mapToObj(ApartmentView::floorLabel).forEach(floor.getItems()::add);
                floor.setValue(floor.getItems().contains(previous) ? previous : ALL_FLOORS);
            }
            applyFloor();
            tableStatus.setText("Không có căn hộ phù hợp.");
            loading.set(false);
        }, failure -> {
            tableStatus.setText("Không tải được danh sách căn hộ. Bấm Tìm kiếm để thử lại.");
            loading.set(false);
        });
    }

    private static String floorLabel(int number) {
        return number == 0 ? "Chưa xác định" : "Tầng " + number;
    }

    private void applyFloor() {
        String selected = floor.getValue();
        table.getItems().setAll(selected == null || ALL_FLOORS.equals(selected) ? matches
                : matches.stream().filter(a -> selected.equals(floorLabel(a.floor()))).toList());
        table.sort();
        renderFloors();
    }

    private void renderFloors() {
        floors.getChildren().clear();
        if (!plan.isVisible()) return;
        com.bluemoon.service.ApartmentService.byFloor(table.getItems()).forEach((number, units) -> {
            var row = Ui.toolbar();
            for (Apartment unit : units) {
                String label = unit.code() + " · " + statusName(unit.occupancyStatus());
                if (user.role() == Role.ADMIN) {
                    var button = Ui.button(label, false);
                    button.getStyleClass().add("floor-unit");
                    button.setOnAction(event -> edit(unit));
                    row.getChildren().add(button);
                } else {
                    row.getChildren().add(Ui.label(label, "floor-unit"));
                }
            }
            floors.getChildren().addAll(Ui.label(floorLabel(number), "muted"), row);
        });
    }

    private void edit(Apartment current) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(current == null ? "Thêm căn hộ" : "Cập nhật căn hộ");
        dialog.setHeaderText("Thông tin căn hộ");
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Lưu thông tin", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);

        var code = Ui.textField("Một chữ cái và 3–4 chữ số");
        var householdCode = Ui.textField("Nhập mã hộ");
        var location = Ui.textField("Tòa, sảnh hoặc địa chỉ (tối đa 255 ký tự)");
        var area = Ui.textField("Nhập diện tích theo m²");
        var household = Ui.textField("Tên người liên hệ");
        var phone = Ui.textField("Số điện thoại");
        var moveInDate = Ui.datePicker(LocalDate.now(VIETNAM));
        moveInDate.getStyleClass().add("bm-input");
        var householdMoveInDate = Ui.datePicker(null);
        householdMoveInDate.setPromptText("Bỏ trống nếu chưa xác nhận");
        householdMoveInDate.getStyleClass().add("bm-input");
        var occupancy = new ComboBox<OccupancyStatus>();
        occupancy.getItems().setAll(OccupancyStatus.values());
        occupancy.setValue(OccupancyStatus.OCCUPIED);
        occupancy.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(OccupancyStatus value) { return statusName(value); }
            @Override public OccupancyStatus fromString(String value) { return OccupancyStatus.OCCUPIED; }
        });
        occupancy.getStyleClass().add("bm-input");
        var active = new CheckBox("Đang hoạt động và tính phí cho kỳ mới");
        active.setSelected(true);
        if (current != null) {
            code.setText(current.code());
            householdCode.setText(current.householdCode());
            location.setText(current.location());
            area.setText(current.areaM2().stripTrailingZeros().toPlainString());
            household.setText(current.householdName());
            phone.setText(current.contactPhone());
            moveInDate.setValue(current.moveInDate());
            householdMoveInDate.setValue(current.householdMoveInDate());
            occupancy.setValue(current.occupancyStatus());
            active.setSelected(current.active());
        }

        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Mã căn hộ", code);
        form.add(Ui.label("Tầng lấy từ phần số phía trước hai chữ số cuối của mã căn.", "muted"), 1, 1);
        addRow(form, 2, "Mã hộ khẩu", householdCode);
        addRow(form, 3, "Diện tích (m²)", area);
        addRow(form, 4, "Người liên hệ", household);
        addRow(form, 5, "Điện thoại", phone);
        addRow(form, 6, "Ngày nhận nhà", moveInDate);
        addRow(form, 7, "Ngày hộ thực tế chuyển đến", householdMoveInDate);
        addRow(form, 8, "Tình trạng căn hộ", occupancy);
        addRow(form, 9, "Vị trí căn hộ", location);
        form.add(active, 1, 10);
        if (current != null && current.active()) {
            var warning = Ui.label("Bỏ chọn sẽ khóa tài khoản cư dân của căn này.\nKích hoạt lại căn hộ không tự mở khóa tài khoản.", "muted");
            warning.visibleProperty().bind(active.selectedProperty().not());
            warning.managedProperty().bind(warning.visibleProperty());
            form.add(warning, 1, 11);
        }
        Label feedback = Ui.label("", "inline-error");
        feedback.setWrapText(true);
        feedback.visibleProperty().bind(feedback.textProperty().isNotEmpty());
        feedback.managedProperty().bind(feedback.visibleProperty());
        dialog.getDialogPane().setContent(new VBox(6, form, feedback));
        dialog.getDialogPane().setMinWidth(520);

        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            feedback.setText("");
            BigDecimal areaValue;
            try {
                areaValue = new BigDecimal(area.getText().trim().replace(',', '.'));
            } catch (NumberFormatException invalid) {
                feedback.setText("Nhập diện tích bằng số. Dùng dấu phẩy hoặc dấu chấm cho phần thập phân.");
                area.requestFocus();
                return;
            }
            var input = new Apartment(current == null ? null : current.id(), code.getText(), householdCode.getText(),
                    areaValue, household.getText(), phone.getText(), moveInDate.getValue(), occupancy.getValue(),
                    active.isSelected(), householdMoveInDate.getValue(), location.getText());
            Ui.submitInBackground(dialog, save, "Đang lưu căn hộ…", () -> {
                services.apartments().save(user, input);
                return null;
            }, ignored -> {}, failure -> feedback.setText(failure instanceof IllegalArgumentException
                    ? failure.getMessage() : "Không lưu được căn hộ. Vui lòng thử lại."));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load();
    }

    private static String statusName(OccupancyStatus status) {
        return switch (status) {
            case OCCUPIED -> "Đang ở";
            case VACANT -> "Căn hộ trống";
            case RENTED -> "Cho thuê";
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
