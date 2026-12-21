package com.bluemoon.ui;

import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.FeeType;
import com.bluemoon.service.FeeService;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

final class FeeView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final TableView<FeeType> table = Ui.table();
    private final SimpleBooleanProperty busy = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("", "muted");
    private final Label actionStatus = Ui.label("", "muted");

    FeeView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        var add = Ui.button("Thêm khoản thu", true);
        add.setOnAction(event -> createFee());
        var refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        var toolbar = Ui.toolbar(refresh, add);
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
        table.getColumns().add(Ui.textColumn("Tên khoản thu", 130, 155, FeeType::name));
        table.getColumns().add(Ui.textColumn("Mã", 65, 90, FeeType::code));
        table.getColumns().add(Ui.textColumn("Bắt buộc", 86, 90, fee -> fee.required() ? "Có" : "Không"));
        table.getColumns().add(Ui.textColumn("Cách tính", 120, 200, fee -> switch (fee.basis()) {
            case PER_M2 -> "Theo diện tích";
            case PER_RESIDENT -> "Theo nhân khẩu";
            case PER_MOTORCYCLE -> "Xe máy theo ngày gửi";
            case PER_CAR -> "Ô tô theo ngày gửi";
            case FIXED -> "Cố định theo căn hộ";
            case EXTERNAL_BILL -> "Theo hóa đơn nhà cung cấp";
            case VOLUNTARY -> "Theo số tiền thực nhận";
        }));
        var rate = Ui.formattedColumn("Đơn giá gần nhất", 140, 148, FeeType::unitPrice,
                price -> price == null ? "Chưa có đơn giá" : Ui.money(price));
        rate.getStyleClass().add("money");
        table.getColumns().add(rate);
        table.getColumns().add(Ui.dateColumn("Hiệu lực từ", 100, 110, fee -> fee.effectiveFrom()));
        table.getColumns().add(Ui.textColumn("Trạng thái", 115, 128, fee -> fee.active() ? "Đang áp dụng" : "Ngừng áp dụng"));
        var actions = Ui.<FeeType>actionColumn("Thao tác", fee -> {
            var addRate = new MenuItem("Cập nhật đơn giá");
            addRate.setDisable(!fee.required() || !fee.active());
            addRate.setOnAction(event -> addRate(fee));
            var toggleStatus = new MenuItem(fee.active() ? "Ngừng áp dụng" : "Áp dụng");
            toggleStatus.setOnAction(event -> toggleStatus(fee));
            var menu = new MenuButton("", new FontIcon("fth-more-horizontal"), addRate, toggleStatus);
            menu.getStyleClass().add("bm-row-menu");
            menu.setAccessibleText("Thao tác cho " + fee.name());
            return menu;
        });
        actions.setMinWidth(90);
        actions.setPrefWidth(90);
        table.getColumns().add(actions);
        table.setSelectionModel(null);
    }

    private void load() {
        if (busy.get()) return;
        busy.set(true);
        actionStatus.setText("");
        table.getItems().clear();
        tableStatus.setText("Đang tải khoản thu…");
        Ui.runInBackground(() -> services.fees().list(user), fees -> {
            tableStatus.setText("Chưa có khoản thu. Chọn Thêm khoản thu để bắt đầu.");
            table.getItems().setAll(fees);
            busy.set(false);
        }, failure -> {
            tableStatus.setText("Không tải được khoản thu. Bấm Làm mới để thử lại.");
            busy.set(false);
        });
    }

    private void createFee() {
        if (busy.get()) return;
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Thêm khoản thu");
        dialog.setHeaderText("Thông tin và đơn giá khởi tạo");
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Tạo khoản thu", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);
        var code = Ui.textField("Nhập mã khoản thu");
        var name = Ui.textField("Tên khoản thu");
        var price = Ui.textField("Nhập đơn giá");
        price.getStyleClass().add("money");
        var basis = basisPicker();
        ComboBox<Boolean> required = new ComboBox<>();
        required.getItems().setAll(true, false);
        required.setValue(true);
        required.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Boolean value) { return Boolean.TRUE.equals(value) ? "Bắt buộc" : "Đóng góp tự nguyện"; }
            @Override public Boolean fromString(String value) { return true; }
        });
        required.getStyleClass().add("bm-input");
        var effective = Ui.datePicker(LocalDate.now(VIETNAM));
        effective.getStyleClass().add("bm-input");
        Label basisLabel = formLabel("Cách tính");
        Label priceLabel = formLabel("Đơn giá");
        basis.valueProperty().addListener((obs, old, selected) -> priceLabel.setText(
                selected != null && selected.isParking() ? "Đơn giá tháng/xe" : "Đơn giá"));
        Label effectiveLabel = formLabel("Hiệu lực từ");
        GridPane form = form();
        addRow(form, 0, "Mã", code);
        addRow(form, 1, "Tên khoản thu", name);
        addRow(form, 2, "Phân loại", required);
        addRow(form, 3, basisLabel, basis);
        addRow(form, 4, priceLabel, price);
        addRow(form, 5, effectiveLabel, effective);
        Label hint = new Label("Khoản đóng góp được ghi nhận theo số tiền thực nhận, không tạo công nợ.");
        hint.getStyleClass().add("bm-help");
        hint.setVisible(false);
        hint.setManaged(false);
        form.add(hint, 1, 6);
        required.valueProperty().addListener((observable, oldValue, value) -> {
            boolean mandatory = Boolean.TRUE.equals(value);
            basis.getItems().setAll(mandatory ? List.of(CalculationBasis.PER_M2, CalculationBasis.PER_RESIDENT,
                    CalculationBasis.PER_MOTORCYCLE, CalculationBasis.PER_CAR, CalculationBasis.FIXED)
                    : List.of(CalculationBasis.VOLUNTARY));
            basis.setValue(mandatory ? CalculationBasis.PER_M2 : CalculationBasis.VOLUNTARY);
            price.setVisible(mandatory);
            price.setManaged(mandatory);
            effective.setVisible(mandatory);
            effective.setManaged(mandatory);
            priceLabel.setVisible(mandatory);
            priceLabel.setManaged(mandatory);
            effectiveLabel.setVisible(mandatory);
            effectiveLabel.setManaged(mandatory);
            hint.setVisible(!mandatory);
            hint.setManaged(!mandatory);
        });
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(500);
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            boolean mandatory = Boolean.TRUE.equals(required.getValue());
            CalculationBasis selectedBasis = basis.getValue();
            BigDecimal enteredPrice;
            try {
                enteredPrice = mandatory ? FeeService.parseRate(price.getText()) : null;
            } catch (IllegalArgumentException exception) {
                Ui.error("Không tạo được khoản thu", exception);
                return;
            }
            var enteredEffective = mandatory ? effective.getValue() : null;
            String enteredCode = code.getText();
            String enteredName = name.getText();
            Ui.submitInBackground(dialog, save, "Đang tạo khoản thu…", () -> {
                services.fees().create(user, enteredCode, enteredName, mandatory, selectedBasis,
                        enteredPrice, enteredEffective);
                return null;
            }, ignored -> {}, failure -> Ui.error("Không tạo được khoản thu", failure));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load();
    }

    private void addRate(FeeType fee) {
        if (busy.get()) return;
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Cập nhật đơn giá");
        dialog.setHeaderText(fee.name());
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Lưu đơn giá", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);
        var price = Ui.textField("Nhập đơn giá mới");
        price.getStyleClass().add("money");
        var effective = Ui.datePicker(LocalDate.now(VIETNAM));
        effective.getStyleClass().add("bm-input");
        GridPane form = form();
        addRow(form, 0, fee.basis().isParking() ? "Đơn giá tháng/xe" : "Đơn giá mới", price);
        addRow(form, 1, "Hiệu lực từ", effective);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(460);
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            BigDecimal enteredPrice;
            try {
                enteredPrice = FeeService.parseRate(price.getText());
            } catch (IllegalArgumentException exception) {
                Ui.error("Không lưu được đơn giá", exception);
                return;
            }
            var enteredEffective = effective.getValue();
            Ui.submitInBackground(dialog, save, "Đang lưu đơn giá…", () -> {
                services.fees().addRate(user, fee.id(), enteredPrice, enteredEffective);
                return null;
            }, ignored -> {}, failure -> Ui.error("Không lưu được đơn giá", failure));
        });
        if (dialog.showAndWait().filter(save::equals).isPresent()) load();
    }

    private void toggleStatus(FeeType fee) {
        if (busy.get()) return;
        long feeId = fee.id();
        boolean active = !fee.active();
        busy.set(true);
        actionStatus.setText("Đang cập nhật trạng thái khoản thu…");
        Ui.runInBackground(() -> {
            services.fees().setActive(user, feeId, active);
            return null;
        }, ignored -> {
            busy.set(false);
            load();
        }, failure -> {
            actionStatus.setText("");
            busy.set(false);
            if (getScene() != null) Ui.error("Không cập nhật được trạng thái khoản thu", failure);
        });
    }

    private static ComboBox<CalculationBasis> basisPicker() {
        ComboBox<CalculationBasis> basis = new ComboBox<>();
        basis.getItems().setAll(CalculationBasis.PER_M2, CalculationBasis.PER_RESIDENT,
                CalculationBasis.PER_MOTORCYCLE, CalculationBasis.PER_CAR, CalculationBasis.FIXED);
        basis.setValue(CalculationBasis.PER_M2);
        basis.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(CalculationBasis value) {
                return switch (value) {
                    case PER_M2 -> "Theo diện tích (m² × đơn giá)";
                    case PER_RESIDENT -> "Theo nhân khẩu (người × đơn giá)";
                    case PER_MOTORCYCLE -> "Xe máy theo ngày gửi";
                    case PER_CAR -> "Ô tô theo ngày gửi";
                    case FIXED -> "Mức cố định theo căn hộ";
                    case EXTERNAL_BILL -> "Theo hóa đơn nhà cung cấp";
                    case VOLUNTARY -> "Đóng góp tự nguyện";
                };
            }
            @Override public CalculationBasis fromString(String value) { return CalculationBasis.PER_M2; }
        });
        basis.getStyleClass().add("bm-input");
        return basis;
    }

    private static GridPane form() {
        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        return form;
    }

    private static void addRow(GridPane form, int row, String title, javafx.scene.Node field) {
        addRow(form, row, formLabel(title), field);
    }

    private static void addRow(GridPane form, int row, Label label, javafx.scene.Node field) {
        label.setLabelFor(field);
        form.add(label, 0, row);
        form.add(field, 1, row);
        GridPane.setHgrow(field, Priority.ALWAYS);
    }

    private static Label formLabel(String title) {
        Label label = new Label(title);
        label.getStyleClass().add("bm-field-label");
        return label;
    }
}
