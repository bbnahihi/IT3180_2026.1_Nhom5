package com.bluemoon.ui;

import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.OccupancyStatus;
import com.bluemoon.model.Domain.Role;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;
import java.util.function.Function;

final class ApartmentView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final javafx.scene.control.TextField search = Ui.textField("Tìm căn hộ, hộ khẩu, cư dân hoặc tầng");
    private final TableView<Apartment> table = Ui.table();
    private final Label tableStatus = Ui.label("", "muted");
    private final SimpleBooleanProperty loading = new SimpleBooleanProperty();

    ApartmentView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        var add = Ui.button("Thêm căn hộ", true);
        add.setVisible(user.role() == Role.ADMIN);
        add.setManaged(user.role() == Role.ADMIN);
        add.setOnAction(event -> edit(null));
        var find = Ui.button("Tìm kiếm", user.role() != Role.ADMIN);
        find.setOnAction(event -> load());
        search.setOnAction(event -> load());
        var refresh = Ui.button("Xóa lọc", false);
        refresh.setOnAction(event -> {
            search.clear();
            load();
        });
        var toolbar = Ui.toolbar(search, find, refresh, add);
        toolbar.disableProperty().bind(loading);
        getChildren().addAll(Ui.pageHeader("Căn hộ", ""), toolbar, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        configureTable();
        load();
    }

    private void configureTable() {
        table.setPlaceholder(Ui.empty(tableStatus));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Mã căn", Apartment::code));
        table.getColumns().add(column("Tầng", apartment -> apartment.floor() == 0 ? "Chưa xác định" : Integer.toString(apartment.floor())));
        table.getColumns().add(column("Mã hộ khẩu", Apartment::householdCode));
        table.getColumns().add(column("Diện tích", apartment -> apartment.areaM2().stripTrailingZeros().toPlainString() + " m²"));
        table.getColumns().add(column("Người liên hệ", Apartment::householdName));
        table.getColumns().add(column("Số điện thoại", Apartment::contactPhone));
        table.getColumns().add(column("Tình trạng", apartment -> statusName(apartment.occupancyStatus())));
        if (user.role() == Role.ADMIN) {
            table.getColumns().add(Ui.actionColumn("Thao tác", apartment -> {
                Button edit = Ui.button("Sửa", false);
                edit.setOnAction(event -> edit(apartment));
                return new HBox(edit);
            }));
        }
        table.setSelectionModel(null);
    }

    private void load() {
        String term = search.getText().strip().toLowerCase(Locale.ROOT);
        loading.set(true);
        table.getItems().clear();
        tableStatus.setText("Đang tải danh sách căn hộ…");
        Ui.runInBackground(() -> services.apartments().list(user).stream()
                .filter(apartment -> term.isEmpty() || apartment.code().toLowerCase(Locale.ROOT).contains(term)
                        || apartment.householdCode().toLowerCase(Locale.ROOT).contains(term)
                        || apartment.householdName().toLowerCase(Locale.ROOT).contains(term)
                        || apartment.contactPhone().contains(term)
                        || Integer.toString(apartment.floor()).equals(term))
                .toList(), apartments -> {
            table.getItems().setAll(apartments);
            tableStatus.setText("Không có căn hộ phù hợp.");
            loading.set(false);
        }, failure -> {
            tableStatus.setText("Không tải được danh sách căn hộ. Bấm Tìm kiếm để thử lại.");
            loading.set(false);
        });
    }

    private void edit(Apartment current) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(current == null ? "Thêm căn hộ" : "Cập nhật căn hộ");
        dialog.setHeaderText("Thông tin căn hộ");
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Lưu thông tin", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);

        var code = Ui.textField("Ví dụ: P1002");
        var householdCode = Ui.textField("Ví dụ: HK-1002");
        var area = Ui.textField("Ví dụ: 65 hoặc 65,5");
        var household = Ui.textField("Tên người liên hệ");
        var phone = Ui.textField("Số điện thoại");
        var moveInDate = new DatePicker(LocalDate.now());
        moveInDate.getStyleClass().add("bm-input");
        var householdMoveInDate = new DatePicker();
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
        var active = new CheckBox("Tính phí cho các kỳ mới");
        active.setSelected(true);
        if (current != null) {
            code.setText(current.code());
            householdCode.setText(current.householdCode());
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
        form.add(active, 1, 9);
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
                feedback.setText("Nhập diện tích bằng số, ví dụ 65,5.");
                area.requestFocus();
                return;
            }
            var input = new Apartment(current == null ? null : current.id(), code.getText(), householdCode.getText(),
                    areaValue, household.getText(), phone.getText(), moveInDate.getValue(), occupancy.getValue(),
                    active.isSelected(), householdMoveInDate.getValue());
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

    private static TableColumn<Apartment, String> column(String title, Function<Apartment, String> value) {
        TableColumn<Apartment, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }
}
