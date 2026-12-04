package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.ResidenceChange;
import com.bluemoon.model.Domain.ResidenceStatus;
import com.bluemoon.model.Domain.ResidentDirectoryEntry;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.ResidenceChangeService;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

final class ResidenceChangeView extends VBox {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private final AppServices services;
    private final AppUser user;
    private final TableView<ResidenceChange> table = Ui.table();
    private final SimpleBooleanProperty busy = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("", "muted");
    private final Label actionStatus = Ui.label("", "muted");

    ResidenceChangeView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        Button refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        var toolbar = Ui.toolbar(refresh);
        if (user.role() == Role.ADMIN) {
            Button add = Ui.button("Ghi nhận biến động", true);
            add.setOnAction(event -> addChange());
            toolbar.getChildren().add(add);
        }
        toolbar.disableProperty().bind(busy);
        tableStatus.setWrapText(true);
        actionStatus.visibleProperty().bind(actionStatus.textProperty().isNotEmpty());
        actionStatus.managedProperty().bind(actionStatus.visibleProperty());
        getChildren().addAll(Ui.pageHeader("Biến động cư trú", ""), Ui.tableCard(table, toolbar, actionStatus));
        table.setSelectionModel(null);
        configureTable();
        load();
    }

    private void configureTable() {
        table.setPlaceholder(Ui.empty(tableStatus));
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        table.getColumns().add(Ui.textColumn("Nhân khẩu", 132, 168, ResidenceChange::residentName));
        table.getColumns().add(Ui.textColumn("Căn hộ", 64, 76, ResidenceChange::apartmentCode));
        table.getColumns().add(Ui.textColumn("Trạng thái", 92, 104, change -> statusName(change.status())));
        table.getColumns().add(Ui.textColumn("Từ ngày", 88, 100, change -> DATE.format(change.startDate())));
        table.getColumns().add(Ui.textColumn("Đến ngày", 96, 116,
                change -> change.endDate() == null ? "Không xác định" : DATE.format(change.endDate())));
        table.getColumns().add(Ui.textColumn("Lý do", 180, 280, ResidenceChange::reason));
        table.getColumns().add(Ui.textColumn("Người ghi nhận", 128, 160, ResidenceChange::recordedBy));
    }

    private void load() {
        if (busy.get()) return;
        busy.set(true);
        table.getItems().clear();
        tableStatus.setText("Đang tải biến động cư trú…");
        Ui.runInBackground(() -> services.residenceChanges().list(user), changes -> {
            tableStatus.setText("Chưa có biến động cư trú.");
            table.getItems().setAll(changes);
            busy.set(false);
        }, failure -> {
            tableStatus.setText("Không tải được biến động cư trú. Bấm Làm mới để thử lại.");
            busy.set(false);
        });
    }

    private void addChange() {
        var scene = getScene();
        if (busy.get() || scene == null || scene.getWindow() == null) return;
        var owner = scene.getWindow();
        busy.set(true);
        actionStatus.setText("Đang tải danh sách nhân khẩu…");
        Ui.runInBackground(() -> services.residents().search(user, "").stream()
                .filter(entry -> entry.resident() != null).toList(), entries -> {
            actionStatus.setText("");
            busy.set(false);
            if (getScene() != scene || !owner.isShowing()) return;
            if (entries.isEmpty()) {
                Ui.info("Chưa có nhân khẩu", "Hãy thêm nhân khẩu trước khi ghi nhận biến động.");
                return;
            }
            showChangeDialog(entries);
        }, failure -> {
            actionStatus.setText("");
            busy.set(false);
            if (getScene() == scene && owner.isShowing()) Ui.error("Không tải được danh sách nhân khẩu", failure);
        });
    }

    private void showChangeDialog(List<ResidentDirectoryEntry> entries) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Ghi nhận biến động cư trú");
        dialog.setHeaderText("Cập nhật trạng thái cư trú");
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Lưu biến động", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);

        ComboBox<ResidentDirectoryEntry> resident = new ComboBox<>();
        resident.getItems().setAll(entries);
        resident.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(ResidentDirectoryEntry value) {
                return value == null ? "" : value.resident().fullName() + " · " + value.apartment().code();
            }
            @Override public ResidentDirectoryEntry fromString(String value) { return null; }
        });
        resident.setValue(entries.getFirst());
        resident.getStyleClass().add("bm-input");
        ComboBox<ResidenceStatus> status = new ComboBox<>();
        status.getItems().setAll(ResidenceStatus.values());
        status.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(ResidenceStatus value) { return value == null ? "" : statusName(value); }
            @Override public ResidenceStatus fromString(String value) { return null; }
        });
        status.setValue(ResidenceStatus.TEMPORARY_RESIDENCE);
        status.getStyleClass().add("bm-input");
        DatePicker start = new DatePicker(LocalDate.now());
        start.getStyleClass().add("bm-input");
        DatePicker end = new DatePicker();
        end.getStyleClass().add("bm-input");
        TextArea reason = new TextArea();
        reason.setPromptText("Ví dụ: đi công tác, chuyển đến tạm thời...");
        reason.setWrapText(true);
        reason.setPrefRowCount(3);
        reason.getStyleClass().add("bm-input");
        GridPane form = new GridPane();
        form.setHgap(14); form.setVgap(12); form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Nhân khẩu", resident); addRow(form, 1, "Trạng thái", status);
        addRow(form, 2, "Từ ngày", start); addRow(form, 3, "Đến ngày", end); addRow(form, 4, "Lý do", reason);
        Label error = Ui.label("", "inline-error");
        error.setWrapText(true);
        form.add(error, 0, 5, 2, 1);
        dialog.getDialogPane().setContent(form); dialog.getDialogPane().setMinWidth(590);
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            ResidentDirectoryEntry selected = resident.getValue();
            long residentId = selected == null || selected.resident() == null ? 0 : selected.resident().id();
            ResidenceStatus selectedStatus = status.getValue();
            LocalDate startDate = start.getValue();
            LocalDate endDate = end.getValue();
            String changeReason = reason.getText();
            if (residentId == 0) {
                error.setText("Chọn nhân khẩu.");
                return;
            }
            try {
                ResidenceChangeService.validate(residentId, selectedStatus, startDate, endDate, changeReason);
            } catch (IllegalArgumentException exception) {
                error.setText(exception.getMessage());
                return;
            }
            error.setText("");
            Ui.submitInBackground(dialog, save, "Đang lưu biến động…", () -> {
                services.residenceChanges().record(user, residentId, selectedStatus, startDate, endDate, changeReason);
                return null;
            }, ignored -> {}, failure -> Ui.error("Không lưu được biến động cư trú", failure));
        });
        dialog.showAndWait().filter(save::equals).ifPresent(ignored -> load());
    }

    static String statusName(ResidenceStatus status) {
        return switch (status) {
            case null -> "Chưa ghi nhận";
            case PERMANENT_RESIDENCE -> "Thường trú";
            case TEMPORARY_RESIDENCE -> "Tạm trú";
            case TEMPORARY_ABSENCE -> "Tạm vắng";
        };
    }

    private static void addRow(GridPane form, int row, String title, javafx.scene.Node field) {
        Label label = new Label(title); label.getStyleClass().add("bm-field-label"); label.setLabelFor(field);
        form.add(label, 0, row); form.add(field, 1, row); GridPane.setHgrow(field, Priority.ALWAYS);
    }
}
