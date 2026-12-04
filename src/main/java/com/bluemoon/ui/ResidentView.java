package com.bluemoon.ui;

import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.Gender;
import com.bluemoon.model.Domain.HouseholdRelationship;
import com.bluemoon.model.Domain.OccupancyStatus;
import com.bluemoon.model.Domain.ResidenceStatus;
import com.bluemoon.model.Domain.Resident;
import com.bluemoon.model.Domain.ResidentDirectoryEntry;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.HouseholdHeadExistsException;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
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
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

final class ResidentView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final javafx.scene.control.TextField search = Ui.textField("Mã căn, họ tên, CCCD, điện thoại hoặc tầng");
    private final ComboBox<ResidenceStatus> statusFilter = new ComboBox<>();
    private final CheckBox includeDeparted = new CheckBox("Gồm người đã chuyển đi");
    private final TableView<ResidentDirectoryEntry> table = Ui.table();
    private final SimpleBooleanProperty busy = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("", "muted");
    private final Label actionStatus = Ui.label("", "muted");

    ResidentView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        statusFilter.getItems().setAll(ResidenceStatus.values());
        statusFilter.setPromptText("Mọi trạng thái cư trú");
        statusFilter.setAccessibleText("Trạng thái cư trú");
        statusFilter.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(ResidenceStatus value) {
                return value == null ? "" : ResidenceChangeView.statusName(value);
            }
            @Override public ResidenceStatus fromString(String value) { return null; }
        });
        var find = Ui.button("Tìm kiếm", user.role() != Role.ADMIN);
        find.setOnAction(event -> load());
        search.setOnAction(event -> load());
        var clear = Ui.button("Xóa lọc", false);
        clear.setOnAction(event -> {
            search.clear();
            statusFilter.setValue(null);
            includeDeparted.setSelected(false);
            load();
        });
        var toolbar = Ui.toolbar(search, statusFilter, find, clear);
        if (user.role() == Role.ADMIN) {
            Button add = Ui.button("Thêm nhân khẩu", true);
            add.setOnAction(event -> edit(null));
            Button export = Ui.button("Xuất Excel", false);
            export.setTooltip(new Tooltip("Xuất nhân khẩu đang hiển thị; không phải biểu mẫu nhà nước."));
            export.disableProperty().bind(Bindings.createBooleanBinding(
                    () -> table.getItems().stream().noneMatch(entry -> entry.resident() != null), table.getItems()));
            export.setOnAction(event -> exportRoster());
            includeDeparted.setOnAction(event -> {
                if (includeDeparted.isSelected()) statusFilter.setValue(null);
                load();
            });
            toolbar.getChildren().addAll(includeDeparted, export, add);
        }
        toolbar.disableProperty().bind(busy);
        tableStatus.setWrapText(true);
        actionStatus.visibleProperty().bind(actionStatus.textProperty().isNotEmpty());
        actionStatus.managedProperty().bind(actionStatus.visibleProperty());
        getChildren().addAll(Ui.pageHeader("Cư dân", ""), toolbar, actionStatus, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        configureTable();
        load();
    }

    private void configureTable() {
        table.setPlaceholder(Ui.empty(tableStatus));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        directoryColumn("Căn hộ", 56, entry -> entry.apartment().code());
        directoryColumn("Tầng", 48, entry -> floorName(entry.apartment())).visibleProperty()
                .bind(table.widthProperty().greaterThanOrEqualTo(900));
        directoryColumn("Mã hộ", 72, entry -> entry.apartment().householdCode());
        directoryColumn("Họ tên", 128, entry -> entry.resident() == null ? "Chưa đăng ký" : entry.resident().fullName())
                .setPrefWidth(164);
        directoryColumn("Quan hệ", 66, entry -> entry.resident() == null ? "" : relationshipName(entry.resident().relationship()));
        directoryColumn("Ngày sinh", 82, entry -> entry.resident() == null ? "" : Ui.date(entry.resident().dateOfBirth()));
        directoryColumn("CCCD / CMND", 96, entry -> entry.resident() == null || entry.resident().nationalId() == null
                ? "" : entry.resident().nationalId());
        directoryColumn("Liên hệ", 96, entry -> entry.apartment().contactPhone()).visibleProperty()
                .bind(table.widthProperty().greaterThanOrEqualTo(900));
        directoryColumn("Cư trú", 100, entry -> {
            Resident resident = entry.resident();
            if (resident == null) return "";
            return resident.moveOutDate() == null ? ResidenceChangeView.statusName(entry.residenceStatus())
                    : "Đã chuyển đi · " + Ui.date(resident.moveOutDate());
        }).setPrefWidth(158);
        var actions = Ui.<ResidentDirectoryEntry>actionColumn("Thao tác", entry -> {
            Button details = Ui.button("Chi tiết", false);
            details.disableProperty().bind(busy);
            details.setOnAction(event -> showDetails(entry));
            if (user.role() != Role.ADMIN || entry.resident() == null || entry.resident().moveOutDate() != null) {
                return new HBox(details);
            }
            Button edit = Ui.button("Sửa", false);
            edit.disableProperty().bind(busy);
            edit.setOnAction(event -> edit(entry));
            Button depart = Ui.button("Chuyển đi", false);
            depart.disableProperty().bind(busy);
            depart.setOnAction(event -> prepare("Đang tải nhân khẩu trong hộ…", "Không tải được hồ sơ căn hộ",
                    () -> services.residents().list(user, entry.apartment().id()),
                    residents -> showDepartureDialog(entry, residents)));
            return new HBox(8, details, edit, depart);
        });
        if (user.role() == Role.ADMIN) actions.setMinWidth(226);
        table.getColumns().add(actions);
        table.setSelectionModel(null);
    }

    private TableColumn<ResidentDirectoryEntry, String> directoryColumn(
            String title, double minWidth, Function<ResidentDirectoryEntry, String> value) {
        var column = column(title, value);
        column.setMinWidth(minWidth);
        table.getColumns().add(column);
        return column;
    }

    private void load() {
        if (busy.get()) return;
        String term = search.getText();
        ResidenceStatus status = statusFilter.getValue();
        boolean showDeparted = includeDeparted.isSelected();
        busy.set(true);
        table.getItems().clear();
        tableStatus.setText("Đang tải hồ sơ cư dân…");
        Ui.runInBackground(() -> services.residents().search(user, term, status, showDeparted), rows -> {
            tableStatus.setText("Không tìm thấy hồ sơ phù hợp.");
            table.getItems().setAll(rows);
            busy.set(false);
        }, failure -> {
            tableStatus.setText("Không tải được hồ sơ cư dân. Bấm Tìm kiếm để thử lại.");
            busy.set(false);
        });
    }

    private void exportRoster() {
        if (busy.get() || user.role() != Role.ADMIN || getScene() == null) return;
        var rows = List.copyOf(table.getItems());
        var date = LocalDate.now();
        var target = MonthlyReportExporter.chooseTarget(getScene().getWindow(), "Xuất danh sách nhân khẩu",
                "danh-sach-nhan-khau-" + date + ".xlsx", "Bảng tính Excel (*.xlsx)", "*.xlsx");
        if (target == null) return;
        prepare("Đang xuất danh sách nhân khẩu…", "Không xuất được danh sách nhân khẩu", () -> {
            ResidentRosterExporter.write(user, target, rows, date);
            return target;
        }, saved -> Ui.info("Đã xuất Excel", "Tệp đã được lưu tại:\n" + saved.toAbsolutePath()));
    }

    private <T> void prepare(String pending, String error, Callable<T> read, Consumer<T> ready) {
        if (busy.get()) return;
        busy.set(true);
        actionStatus.setText(pending);
        Ui.runInBackground(read, result -> {
            actionStatus.setText("");
            busy.set(false);
            if (getScene() != null) ready.accept(result);
        }, failure -> {
            actionStatus.setText("");
            busy.set(false);
            if (getScene() != null) Ui.error(error, failure);
        });
    }

    private void edit(ResidentDirectoryEntry selected) {
        if (busy.get()) return;
        if (selected != null) {
            showEditor(selected, List.of(selected.apartment()));
        } else {
            prepare("Đang tải danh sách căn hộ…", "Không tải được danh sách căn hộ",
                    () -> services.apartments().list(user), apartments -> showEditor(null, apartments));
        }
    }

    private void showEditor(ResidentDirectoryEntry selected, List<Apartment> apartments) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(selected == null ? "Thêm nhân khẩu" : "Cập nhật nhân khẩu");
        dialog.setHeaderText("Thông tin nhân khẩu");
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Lưu hồ sơ", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);

        ComboBox<Apartment> apartment = new ComboBox<>();
        apartment.getItems().setAll(apartments);
        apartment.setPromptText("Chọn căn hộ");
        apartment.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Apartment value) {
                return value == null ? "" : value.code() + " · " + value.householdName();
            }
            @Override public Apartment fromString(String value) { return null; }
        });
        apartment.getStyleClass().add("bm-input");
        var fullName = Ui.textField("Họ và tên");
        var dateOfBirth = new DatePicker(LocalDate.now().minusYears(18));
        dateOfBirth.getStyleClass().add("bm-input");
        ComboBox<Gender> gender = new ComboBox<>();
        gender.getItems().setAll(Gender.values());
        gender.setPromptText("Chọn giới tính");
        gender.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Gender value) { return value == null ? "" : value == Gender.MALE ? "Nam" : "Nữ"; }
            @Override public Gender fromString(String value) { return Gender.FEMALE; }
        });
        gender.getStyleClass().add("bm-input");
        var nationalId = Ui.textField("9 hoặc 12 chữ số; bắt buộc từ 14 tuổi");
        ComboBox<HouseholdRelationship> relationship = new ComboBox<>();
        relationship.getItems().setAll(HouseholdRelationship.values());
        relationship.setPromptText("Chọn quan hệ");
        relationship.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(HouseholdRelationship value) { return value == null ? "" : relationshipName(value); }
            @Override public HouseholdRelationship fromString(String value) { return HouseholdRelationship.OTHER; }
        });
        relationship.getStyleClass().add("bm-input");
        var moveIn = new DatePicker(LocalDate.now());
        moveIn.getStyleClass().add("bm-input");
        if (selected == null) {
            apartment.setValue(apartments.isEmpty() ? null : apartments.getFirst());
        } else {
            Resident resident = selected.resident();
            apartment.setValue(selected.apartment());
            apartment.setDisable(true);
            fullName.setText(resident.fullName());
            dateOfBirth.setValue(resident.dateOfBirth());
            gender.setValue(resident.gender());
            nationalId.setText(resident.nationalId() == null ? "" : resident.nationalId());
            relationship.setValue(resident.relationship());
            moveIn.setValue(resident.moveInDate());
        }

        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Căn hộ", apartment);
        addRow(form, 1, "Họ và tên", fullName);
        addRow(form, 2, "Ngày sinh", dateOfBirth);
        addRow(form, 3, "Giới tính", gender);
        addRow(form, 4, "CCCD / CMND", nationalId);
        addRow(form, 5, "Quan hệ với chủ hộ", relationship);
        addRow(form, 6, "Ngày chuyển đến", moveIn);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(540);
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            Apartment selectedApartment = apartment.getValue();
            if (selectedApartment == null) {
                Ui.error("Không lưu được hồ sơ nhân khẩu", new IllegalArgumentException("Chọn căn hộ."));
                return;
            }
            Resident resident = new Resident(selected == null ? null : selected.resident().id(),
                    selectedApartment.id(), fullName.getText(), dateOfBirth.getValue(), gender.getValue(),
                    nationalId.getText(), relationship.getValue(), moveIn.getValue());
            saveResident(dialog, save, resident, false);
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load();
    }

    private void saveResident(Dialog<ButtonType> dialog, ButtonType save, Resident resident, boolean replaceHead) {
        Ui.submitInBackground(dialog, save, "Đang lưu hồ sơ…", () -> {
            services.residents().save(user, resident, replaceHead);
            return null;
        }, ignored -> {}, failure -> {
            if (!replaceHead && failure instanceof HouseholdHeadExistsException conflict) {
                Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
                confirm.setTitle("Thay đổi chủ hộ");
                confirm.setHeaderText("Hộ đã có chủ hộ là " + conflict.headName() + ".");
                confirm.setContentText("Chuyển người này sang quan hệ Khác và đặt nhân khẩu mới làm chủ hộ?");
                confirm.initOwner(dialog.getDialogPane().getScene().getWindow());
                if (confirm.showAndWait().filter(ButtonType.OK::equals).isPresent()) {
                    saveResident(dialog, save, resident, true);
                }
            } else {
                Ui.error("Không lưu được hồ sơ nhân khẩu", failure);
            }
        });
    }

    private void showDepartureDialog(ResidentDirectoryEntry selected, List<Resident> household) {
        Resident resident = household.stream().filter(member -> member.id().equals(selected.resident().id()))
                .findFirst().orElse(null);
        if (resident == null) {
            Ui.info("Hồ sơ đã thay đổi", "Nhân khẩu này đã chuyển đi. Danh sách sẽ được cập nhật.");
            load();
            return;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Ghi nhận chuyển đi");
        dialog.setHeaderText(resident.fullName() + " · " + selected.apartment().code());
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Xác nhận chuyển đi", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);

        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        var moveOut = new DatePicker(LocalDate.now());
        moveOut.getStyleClass().add("bm-input");
        addRow(form, 0, "Ngày chuyển đi", moveOut);
        var successor = new ComboBox<Resident>();
        boolean needsSuccessor = resident.relationship() == HouseholdRelationship.HEAD && household.size() > 1;
        if (needsSuccessor) {
            successor.getItems().setAll(household.stream().filter(member -> !member.id().equals(resident.id())).toList());
            successor.setPromptText("Chọn nhân khẩu còn lại");
            successor.setConverter(new javafx.util.StringConverter<>() {
                @Override public String toString(Resident member) {
                    return member == null ? "" : member.fullName() + " · " + Ui.date(member.dateOfBirth());
                }
                @Override public Resident fromString(String value) { return null; }
            });
            successor.getStyleClass().add("bm-input");
            addRow(form, 1, "Chủ hộ mới", successor);
            dialog.getDialogPane().lookupButton(save).disableProperty().bind(successor.valueProperty().isNull());
        }
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().lookupButton(save).addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            LocalDate date = moveOut.getValue();
            Resident replacement = successor.getValue();
            Ui.submitInBackground(dialog, save, "Đang ghi nhận…", () -> {
                services.residents().recordDeparture(user, selected.apartment().id(), resident.id(), date,
                        replacement == null ? null : replacement.id());
                return null;
            }, ignored -> {}, failure -> Ui.error("Không ghi nhận được ngày chuyển đi", failure));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load();
    }

    private void showDetails(ResidentDirectoryEntry selected) {
        Apartment apartment = selected.apartment();
        prepare("Đang tải hồ sơ căn hộ…", "Không tải được hồ sơ căn hộ",
                () -> readDetails(apartment.id()), details -> showDetailsDialog(apartment, details));
    }

    private record ApartmentDetails(List<Resident> residents, BillingPeriod period, BigDecimal balance) {}

    private ApartmentDetails readDetails(long apartmentId) throws SQLException {
        List<Resident> residents = services.residents().list(user, apartmentId);
        List<BillingPeriod> periods = services.billing().list(user);
        if (periods.isEmpty()) return new ApartmentDetails(residents, null, BigDecimal.ZERO);
        BillingPeriod latest = periods.getFirst();
        BigDecimal balance = services.collections().chargesForApartment(user, latest.id(), apartmentId).stream()
                .map(charge -> charge.balance()).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ApartmentDetails(residents, latest, balance);
    }

    private void showDetailsDialog(Apartment apartment, ApartmentDetails details) {
        List<Resident> residents = details.residents();
        TableView<Resident> members = Ui.table();
        members.setPlaceholder(Ui.empty("Chưa có nhân khẩu trong căn hộ này."));
        members.setPrefHeight(210);
        members.setSelectionModel(null);
        members.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        members.getColumns().add(column("Họ tên", Resident::fullName));
        members.getColumns().add(column("Giới tính", resident -> resident.gender() == Gender.MALE ? "Nam" : "Nữ"));
        members.getColumns().add(column("Ngày sinh", resident -> Ui.date(resident.dateOfBirth())));
        members.getColumns().add(column("Quan hệ", resident -> relationshipName(resident.relationship())));
        members.getColumns().add(column("CCCD / CMND", resident -> resident.nationalId() == null ? "" : resident.nationalId()));
        members.getColumns().add(column("Chuyển đến", resident -> Ui.date(resident.moveInDate())));
        members.getItems().setAll(residents);
        String headName = residents.stream().filter(resident -> resident.relationship() == HouseholdRelationship.HEAD)
                .map(Resident::fullName).findFirst().orElse("Chưa đăng ký chủ hộ");
        Label title = Ui.label(apartment.code() + " · " + headName, "section-title");
        Label summary = Ui.label("Mã hộ " + apartment.householdCode() + " · Tầng " + floorName(apartment)
                + " · " + apartment.areaM2().stripTrailingZeros().toPlainString() + " m² · "
                + occupancyName(apartment.occupancyStatus()), "muted");
        Label phone = Ui.label("Liên hệ " + apartment.contactPhone() + " · Nhận nhà " + Ui.date(apartment.moveInDate()), "muted");
        Label debt = Ui.label(details.period() == null ? "Chưa có kỳ thu"
                : "Công nợ kỳ " + details.period().label() + ": " + Ui.money(details.balance()), "section-title");
        VBox content = new VBox(12, title, summary, phone, members, debt);
        content.setPadding(new Insets(8, 0, 2, 0));
        Alert dialog = new Alert(Alert.AlertType.INFORMATION);
        dialog.setTitle("Hồ sơ căn hộ");
        dialog.setHeaderText("Thông tin căn hộ và nhân khẩu");
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setMinWidth(850);
        dialog.initOwner(getScene().getWindow());
        dialog.showAndWait();
    }

    static String relationshipName(HouseholdRelationship relationship) {
        return switch (relationship) {
            case HEAD -> "Chủ hộ";
            case WIFE -> "Vợ";
            case HUSBAND -> "Chồng";
            case CHILD -> "Con";
            case PARENT -> "Bố/Mẹ";
            case TENANT -> "Người thuê";
            case OTHER -> "Khác";
        };
    }

    private static String occupancyName(OccupancyStatus status) {
        return switch (status) {
            case OCCUPIED -> "Đang ở";
            case VACANT -> "Căn hộ trống";
            case RENTED -> "Cho thuê";
        };
    }

    private static String floorName(Apartment apartment) {
        return apartment.floor() == 0 ? "Chưa xác định" : Integer.toString(apartment.floor());
    }

    private static void addRow(GridPane form, int row, String title, javafx.scene.Node field) {
        Label label = new Label(title);
        label.getStyleClass().add("bm-field-label");
        label.setLabelFor(field);
        form.add(label, 0, row);
        form.add(field, 1, row);
        GridPane.setHgrow(field, Priority.ALWAYS);
    }

    private static <T> TableColumn<T, String> column(String title, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }
}
