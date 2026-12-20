package com.bluemoon.ui;

import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.ResidentRequest;
import com.bluemoon.model.Domain.ResidentRequestInput;
import com.bluemoon.model.Domain.RequestCategory;
import com.bluemoon.model.Domain.RequestStatus;
import com.bluemoon.model.Domain.Role;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

final class ResidentRequestView extends VBox {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private final AppServices services;
    private final AppUser user;
    private final TextField search = Ui.textField("Tìm theo mã căn hoặc tiêu đề");
    private final ComboBox<RequestStatus> statusFilter = new ComboBox<>();
    private final TableView<ResidentRequest> table = Ui.table();
    private final SimpleBooleanProperty busy = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("", "muted");
    private final Label actionStatus = Ui.label("", "muted");

    ResidentRequestView(AppServices services, AppUser user) {
        this(services, user, false);
    }

    ResidentRequestView(AppServices services, AppUser user, boolean openEditor) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        statusFilter.setPromptText("Tất cả trạng thái");
        statusFilter.setAccessibleText("Trạng thái yêu cầu");
        statusFilter.getItems().setAll(RequestStatus.values());
        statusFilter.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(RequestStatus value) { return value == null ? "" : statusName(value); }
            @Override public RequestStatus fromString(String value) { return null; }
        });
        statusFilter.getStyleClass().add("bm-input");
        statusFilter.setOnAction(event -> load());
        search.setPrefWidth(240);
        search.setAccessibleText("Tìm theo căn hộ, người báo, tiêu đề hoặc nội dung yêu cầu");
        search.setOnAction(event -> load());
        Button find = Ui.button("Tìm kiếm", false);
        find.setOnAction(event -> load());
        Button clear = Ui.button("Xóa lọc", false);
        clear.setOnAction(event -> {
            search.clear();
            statusFilter.getSelectionModel().clearSelection();
            load();
        });
        Button refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        var toolbar = Ui.toolbar(search, statusFilter, find, clear, refresh);
        if (user.role() == Role.ADMIN || user.role() == Role.RESIDENT) {
            Button add = Ui.button(user.role() == Role.RESIDENT ? "Gửi yêu cầu" : "Tiếp nhận yêu cầu", true);
            add.setOnAction(event -> edit(null));
            toolbar.getChildren().add(add);
        }
        toolbar.disableProperty().bind(busy);
        tableStatus.setWrapText(true);
        actionStatus.visibleProperty().bind(actionStatus.textProperty().isNotEmpty());
        actionStatus.managedProperty().bind(actionStatus.visibleProperty());
        getChildren().add(Ui.tableCard(table, toolbar, actionStatus));
        configureTable();
        load(openEditor ? () -> edit(null) : null);
    }

    private void configureTable() {
        table.setPlaceholder(Ui.empty(tableStatus));
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        table.getColumns().add(Ui.formattedColumn("Tiếp nhận", 168, 168, ResidentRequest::createdAt, ResidentRequestView::dateTime));
        table.getColumns().add(Ui.textColumn("Căn hộ", 64, 76, ResidentRequest::apartmentCode));
        table.getColumns().add(Ui.textColumn("Tiêu đề", 200, 216, ResidentRequest::subject));
        table.getColumns().add(Ui.textColumn("Trạng thái", 136, 144, request -> statusName(request.status())));
        var actions = Ui.<ResidentRequest>actionColumn("Thao tác", request -> {
            if (user.role() != Role.ADMIN) {
                Button details = Ui.button("Chi tiết", false);
                details.disableProperty().bind(busy);
                details.setOnAction(event -> showDetails(request));
                return new HBox(details);
            }
            Button update = Ui.button("Cập nhật", false);
            update.disableProperty().bind(busy);
            update.setOnAction(event -> edit(request));
            return new HBox(update);
        });
        actions.setMinWidth(132);
        table.getColumns().add(actions);
        table.getColumns().add(Ui.textColumn("Người báo", 144, 180, ResidentRequest::reporterName));
        if (user.role() == Role.ADMIN) {
            table.getColumns().add(Ui.textColumn("Tài khoản tạo", 130, 160, ResidentRequest::createdByUsername));
        }
        table.getColumns().add(Ui.textColumn("Nhóm", 88, 100, request -> categoryName(request.category())));
        table.getColumns().add(Ui.formattedColumn("Cập nhật", 168, 168, ResidentRequest::updatedAt, ResidentRequestView::dateTime));
        table.setSelectionModel(null);
    }

    private void load() {
        load(null);
    }

    private void load(Runnable afterLoad) {
        if (busy.get()) return;
        String term = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
        RequestStatus selectedStatus = statusFilter.getValue();
        busy.set(true);
        table.getItems().clear();
        tableStatus.setText("Đang tải yêu cầu cư dân…");
        Ui.runInBackground(() -> services.residentRequests().list(user).stream()
                .filter(request -> selectedStatus == null || request.status() == selectedStatus)
                .filter(request -> term.isEmpty() || request.apartmentCode().toLowerCase(Locale.ROOT).contains(term)
                        || request.reporterName().toLowerCase(Locale.ROOT).contains(term)
                        || request.subject().toLowerCase(Locale.ROOT).contains(term)
                        || request.description().toLowerCase(Locale.ROOT).contains(term))
                .toList(), requests -> {
            tableStatus.setText("Chưa có yêu cầu phù hợp.");
            table.getItems().setAll(requests);
            busy.set(false);
            if (afterLoad != null) afterLoad.run();
        }, failure -> {
            tableStatus.setText("Không tải được yêu cầu cư dân. Bấm Làm mới để thử lại.");
            busy.set(false);
        });
    }

    private void edit(ResidentRequest current) {
        var scene = getScene();
        if (busy.get() || scene == null || scene.getWindow() == null
                || user.role() != Role.ADMIN && (user.role() != Role.RESIDENT || current != null)) return;
        var owner = scene.getWindow();
        busy.set(true);
        actionStatus.setText("Đang tải danh sách căn hộ…");
        Ui.runInBackground(() -> services.apartments().list(user).stream()
                .filter(apartment -> apartment.active()
                        || current != null && apartment.id().equals(current.apartmentId()))
                .toList(), apartments -> {
            actionStatus.setText("");
            busy.set(false);
            if (getScene() != scene || !owner.isShowing()) return;
            if (apartments.isEmpty()) {
                Ui.info("Chưa có căn hộ hoạt động", user.role() == Role.RESIDENT
                        ? "Liên hệ Ban quản trị để kiểm tra căn hộ được liên kết với tài khoản."
                        : "Thêm hoặc kích hoạt căn hộ trước khi tiếp nhận yêu cầu.");
                return;
            }
            showEditor(current, apartments);
        }, failure -> {
            actionStatus.setText("");
            busy.set(false);
            if (getScene() == scene && owner.isShowing()) Ui.error("Không tải được danh sách căn hộ", failure);
        });
    }

    private void showDetails(ResidentRequest request) {
        TextArea description = new TextArea(request.description());
        description.setEditable(false);
        description.setWrapText(true);
        description.setPrefRowCount(3);
        description.getStyleClass().add("bm-input");
        TextArea response = new TextArea(request.handlingNote() == null || request.handlingNote().isBlank()
                ? "Ban quản trị chưa gửi phản hồi." : request.handlingNote());
        response.setEditable(false);
        response.setWrapText(true);
        response.setPrefRowCount(2);
        response.getStyleClass().add("bm-input");
        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Căn hộ", new Label(request.apartmentCode() + " · " + request.reporterName()));
        addRow(form, 1, "Nhóm yêu cầu", new Label(categoryName(request.category())));
        Label title = new Label(request.subject());
        title.setWrapText(true);
        addRow(form, 2, "Tiêu đề", title);
        addRow(form, 3, "Mô tả", description);
        addRow(form, 4, "Trạng thái", new Label(statusName(request.status())));
        addRow(form, 5, "Phản hồi của Ban quản trị", response);
        addRow(form, 6, "Cập nhật gần nhất", new Label(dateTime(request.updatedAt())));
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Chi tiết yêu cầu");
        dialog.setHeaderText("Yêu cầu đã gửi ngày " + dateTime(request.createdAt()));
        dialog.initOwner(getScene().getWindow());
        dialog.getDialogPane().getButtonTypes().setAll(new ButtonType("Đóng", ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(600);
        dialog.showAndWait();
    }

    private void showEditor(ResidentRequest current, List<Apartment> apartments) {
        Dialog<ButtonType> dialog = new Dialog<>();
        boolean resident = user.role() == Role.RESIDENT;
        dialog.setTitle(resident ? "Gửi yêu cầu" : current == null ? "Tiếp nhận yêu cầu" : "Cập nhật yêu cầu");
        dialog.setHeaderText(resident ? "Chỉ tài khoản của bạn và Ban quản trị có thể xem yêu cầu và phản hồi."
                : current == null ? "Thông tin phản ánh của cư dân" : "Tài khoản tạo: " + current.createdByUsername());
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType(resident ? "Gửi yêu cầu" : "Lưu yêu cầu", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);

        ComboBox<Apartment> apartment = new ComboBox<>();
        apartment.getItems().setAll(apartments);
        apartment.setValue(current == null ? apartments.getFirst()
                : apartments.stream().filter(item -> item.id() == current.apartmentId()).findFirst().orElse(null));
        apartment.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Apartment value) {
                return value == null ? "" : value.code() + " · " + value.householdName();
            }
            @Override public Apartment fromString(String value) { return null; }
        });
        apartment.getStyleClass().add("bm-input");
        apartment.setDisable(resident || current != null);
        TextField reporter = Ui.textField("Tên cư dân hoặc người liên hệ");
        if (resident) {
            reporter.setText(user.displayName());
            reporter.setEditable(false);
        }
        ComboBox<RequestCategory> category = new ComboBox<>();
        category.getItems().setAll(RequestCategory.values());
        category.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(RequestCategory value) { return value == null ? "" : categoryName(value); }
            @Override public RequestCategory fromString(String value) { return null; }
        });
        category.getStyleClass().add("bm-input");
        TextField subject = Ui.textField("Tóm tắt yêu cầu");
        TextArea description = new TextArea();
        description.setPromptText("Mô tả chi tiết vấn đề cư dân gặp phải");
        description.setWrapText(true);
        description.setPrefRowCount(3);
        description.getStyleClass().add("bm-input");
        ComboBox<RequestStatus> status = new ComboBox<>();
        status.getItems().setAll(RequestStatus.values());
        status.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(RequestStatus value) { return value == null ? "" : statusName(value); }
            @Override public RequestStatus fromString(String value) { return null; }
        });
        status.getStyleClass().add("bm-input");
        TextArea handlingNote = new TextArea();
        handlingNote.setPromptText("Phản hồi cho tài khoản đã gửi yêu cầu");
        handlingNote.setWrapText(true);
        handlingNote.setPrefRowCount(2);
        handlingNote.getStyleClass().add("bm-input");
        if (current == null) {
            category.setValue(RequestCategory.MAINTENANCE);
            status.setValue(RequestStatus.RECEIVED);
            status.setDisable(true);
        } else {
            reporter.setText(current.reporterName());
            category.setValue(current.category());
            subject.setText(current.subject());
            description.setText(current.description());
            status.setValue(current.status());
            handlingNote.setText(current.handlingNote() == null ? "" : current.handlingNote());
        }

        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Căn hộ", apartment);
        addRow(form, 1, "Người báo", reporter);
        addRow(form, 2, "Nhóm yêu cầu", category);
        addRow(form, 3, "Tiêu đề", subject);
        addRow(form, 4, "Mô tả", description);
        if (!resident) {
            addRow(form, 5, "Trạng thái", status);
            addRow(form, 6, "Phản hồi cho cư dân", handlingNote);
        }
        Label error = Ui.label("", "inline-error");
        error.setWrapText(true);
        form.add(error, 0, resident ? 5 : 7, 2, 1);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(560);
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            Apartment selectedApartment = apartment.getValue();
            var input = new ResidentRequestInput(current == null ? null : current.id(),
                    selectedApartment == null ? 0 : selectedApartment.id(), reporter.getText(), category.getValue(),
                    subject.getText(), description.getText(), status.getValue(), handlingNote.getText(),
                    current == null ? 0 : current.revision());
            error.setText("");
            Ui.submitInBackground(dialog, save, "Đang lưu yêu cầu…", () -> {
                services.residentRequests().save(user, input);
                return null;
            }, ignored -> {}, failure -> {
                if (failure instanceof IllegalArgumentException) error.setText(failure.getMessage());
                else Ui.error("Không lưu được yêu cầu cư dân", failure);
            });
        });
        dialog.showAndWait().filter(save::equals).ifPresent(ignored -> {
            if (resident) {
                search.clear();
                statusFilter.getSelectionModel().clearSelection();
            }
            load();
        });
    }

    private static String dateTime(LocalDateTime value) {
        return value == null ? "—" : DATE_TIME.format(value);
    }

    private static String categoryName(RequestCategory category) {
        return switch (category) {
            case MAINTENANCE -> "Sửa chữa";
            case CLEANING -> "Vệ sinh";
            case SECURITY -> "An ninh";
            case NOISE -> "Tiếng ồn";
            case OTHER -> "Khác";
        };
    }

    private static String statusName(RequestStatus status) {
        return switch (status) {
            case RECEIVED -> "Mới tiếp nhận";
            case IN_PROGRESS -> "Đang xử lý";
            case RESOLVED -> "Đã hoàn tất";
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
