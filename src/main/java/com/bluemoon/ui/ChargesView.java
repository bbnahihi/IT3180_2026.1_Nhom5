package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.PaymentApplication;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.BillingRules;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

final class ChargesView extends VBox {
    private final AppServices services;
    private final AppUser user;
    private final Long initialPeriodId;
    private final boolean paymentPage;
    private final ComboBox<String> periodFilter = new ComboBox<>();
    private final Map<String, Long> periodIds = new HashMap<>();
    private final javafx.scene.control.TextField search = Ui.textField("Tìm mã căn, người liên hệ, khoản thu");
    private final TableView<ChargeSummary> table = new TableView<>();
    private final Button printAll = Ui.button("In cả kỳ", false);
    private final Button exportCsv = Ui.button("Xuất CSV", false);
    private final SimpleBooleanProperty loading = new SimpleBooleanProperty();
    private final Label tableStatus = Ui.label("", "muted");

    ChargesView(AppServices services, AppUser user) {
        this(services, user, null);
    }

    ChargesView(AppServices services, AppUser user, Long initialPeriodId) {
        this(services, user, initialPeriodId, false);
    }

    ChargesView(AppServices services, AppUser user, boolean paymentPage) {
        this(services, user, null, paymentPage);
    }

    private ChargesView(AppServices services, AppUser user, Long initialPeriodId, boolean paymentPage) {
        this.services = services;
        this.user = user;
        this.initialPeriodId = initialPeriodId;
        this.paymentPage = paymentPage;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        periodFilter.setPromptText("Tất cả kỳ thu");
        periodFilter.getStyleClass().add("form-field");
        var refresh = Ui.button("Tìm kiếm", true);
        refresh.setOnAction(event -> refresh());
        search.setOnAction(event -> refresh());
        printAll.setDisable(true);
        printAll.setOnAction(event -> printAllNotices(printAll));
        exportCsv.setDisable(true);
        exportCsv.setOnAction(event -> exportVisibleRows());
        table.setPlaceholder(tableStatus);
        periodFilter.valueProperty().addListener((observable, oldValue, value) -> {
            printAll.setDisable(value == null || periodIds.get(value) == null);
            if (!loading.get()) load();
        });
        String title = "Bảng kê phải thu";
        String description = "";
        search.setAccessibleText("Tìm mã căn, người liên hệ hoặc khoản thu");
        var toolbar = Ui.toolbar(periodFilter, search, refresh);
        if (paymentPage) {
            search.setPromptText("Tìm khoản thu");
            if (user.role() == Role.RESIDENT) {
                title = "Thanh toán";
                description = "Chọn khoản còn nợ để xem mã QR hoặc báo chuyển khoản.";
            } else {
                title = "Thu nợ";
                description = "Tìm các khoản còn nợ và ghi nhận phiếu thu.";
            }
        } else {
            toolbar.getChildren().addAll(printAll, exportCsv);
        }
        toolbar.disableProperty().bind(loading);
        table.disableProperty().bind(loading);
        getChildren().addAll(Ui.pageHeader(title, description), toolbar, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        configureTable();
        refresh();
    }

    private void configureTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Căn hộ", ChargeSummary::apartmentCode));
        table.getColumns().add(column("Khoản thu", ChargeSummary::feeName));
        table.getColumns().add(column("Kỳ", ChargeSummary::period));
        if (!paymentPage) {
            table.getColumns().add(column("Cách tính", ChargesView::formula));
            table.getColumns().add(column("Phải thu", charge -> Ui.money(charge.amount())));
            table.getColumns().add(column("Đã thanh toán", charge -> Ui.money(charge.paid())));
        }
        table.getColumns().add(column("Còn nợ", charge -> Ui.money(charge.balance())));
        if (!paymentPage) {
            TableColumn<ChargeSummary, String> status = column("Trạng thái", charge -> status(charge.status()));
            status.setCellFactory(column -> new TableCell<>() {
                @Override protected void updateItem(String value, boolean empty) {
                    super.updateItem(value, empty);
                    setText(empty ? null : value);
                    getStyleClass().removeAll("muted", "status-paid", "status-partial", "status-unpaid");
                    if (empty) return;
                    ChargeSummary item = getTableRow() == null ? null : getTableRow().getItem();
                    if (item != null) getStyleClass().add(switch (item.status()) {
                        case NO_CHARGE -> "muted";
                        case PAID -> "status-paid";
                        case PARTIALLY_PAID -> "status-partial";
                        case UNPAID -> "status-unpaid";
                    });
                }
            });
            table.getColumns().add(status);
        }
        table.getColumns().add(column("Hạn nộp", charge -> Ui.date(charge.dueDate())));
        var actions = Ui.<ChargeSummary>actionColumn("Thao tác", charge -> {
            Button statement = Ui.button("Bảng kê", false);
            statement.setOnAction(event -> loadForAction(statement, "Đang tải bảng kê…", "Không tải được bảng kê căn hộ",
                    () -> services.collections().chargesForApartment(user, charge.periodId(), charge.apartmentId()),
                    items -> showStatement(charge, items)));
            HBox buttons = new HBox(8, statement);
            if (!paymentPage) {
                Button printNotice = Ui.button("In", false);
                printNotice.setOnAction(event -> loadForAction(printNotice, "Đang tải…", "Không tải được thông báo",
                        () -> services.collections().chargesForApartment(user, charge.periodId(), charge.apartmentId()),
                        items -> FeeNoticePrinter.print(getScene().getWindow(), items.isEmpty() ? List.of() : List.of(items))));
                buttons.getChildren().add(printNotice);
            }
            if (user.role() == Role.RESIDENT && !paymentPage && charge.amount().signum() > 0) {
                Button paymentDetails = Ui.button("Giao dịch", false);
                paymentDetails.setOnAction(event -> loadForAction(paymentDetails, "Đang tải…", "Không tải được giao dịch",
                        () -> services.collections().paymentsForCharge(user, charge.id()),
                        items -> showPaymentDetails(charge, items)));
                buttons.getChildren().add(paymentDetails);
            }
            if (user.role() == Role.RESIDENT && charge.balance().signum() > 0) {
                Button transfer = Ui.button("Chuyển khoản", true);
                transfer.setOnAction(event -> TransferView.submit(getScene().getWindow(), services.transfers(), user, charge));
                buttons.getChildren().add(transfer);
            } else if (user.role() == Role.ACCOUNTANT) {
                Button pay = Ui.button("Thu", true);
                pay.setDisable(charge.balance().signum() <= 0);
                pay.setOnAction(event -> recordPayment(charge));
                buttons.getChildren().add(pay);
            }
            return buttons;
        });
        if (user.role() == Role.RESIDENT) actions.setMinWidth(paymentPage ? 250 : 360);
        else if (paymentPage) actions.setMinWidth(165);
        table.getColumns().add(actions);
        table.setSelectionModel(null);
    }

    private void refresh() {
        if (!periodFilter.getItems().isEmpty()) {
            load();
            return;
        }
        loading.set(true);
        tableStatus.setText("Đang tải kỳ thu…");
        Ui.runInBackground(() -> services.billing().list(user), periods -> {
            periodFilter.getItems().add("Tất cả các kỳ");
            for (BillingPeriod period : periods) {
                periodFilter.getItems().add(period.label());
                periodIds.put(period.label(), period.id());
            }
            periodFilter.setValue(initialPeriodId == null ? "Tất cả các kỳ"
                    : periods.stream().filter(period -> period.id() == initialPeriodId).map(BillingPeriod::label)
                    .findFirst().orElse("Tất cả các kỳ"));
            load();
        }, failure -> showLoadFailure("Không tải được kỳ thu."));
    }

    private void load() {
        Long periodId = periodIds.get(periodFilter.getValue());
        String term = search.getText();
        loading.set(true);
        table.getItems().clear();
        tableStatus.setText("Đang tải khoản phải thu…");
        Ui.runInBackground(() -> {
            var charges = services.collections().charges(user, periodId, term);
            if (!paymentPage) return charges;
            return charges.stream().filter(charge -> charge.balance().signum() > 0).toList();
        }, charges -> {
            tableStatus.setText(paymentPage ? "Không có khoản còn nợ phù hợp." : "Không có khoản phải thu phù hợp.");
            table.getItems().setAll(charges);
            exportCsv.setDisable(charges.isEmpty());
            loading.set(false);
        }, failure -> showLoadFailure("Không tải được bảng kê."));
    }

    private void showLoadFailure(String message) {
        tableStatus.setText(message + " Bấm Tìm kiếm để thử lại.");
        exportCsv.setDisable(true);
        loading.set(false);
    }

    private void exportVisibleRows() {
        if (table.getItems().isEmpty()) return;
        String period = periodFilter.getValue();
        String fileName = periodIds.containsKey(period) ? "bang-ke-" + period.replace('/', '-') + ".csv"
                : "bang-ke-phai-thu.csv";
        List<List<String>> rows = table.getItems().stream().map(charge -> List.of(
                charge.period(), charge.apartmentCode(), charge.householdName(), charge.feeName(),
                formula(charge), charge.quantity().stripTrailingZeros().toPlainString(),
                charge.unitPrice().toPlainString(), charge.amount().toPlainString(), charge.paid().toPlainString(),
                charge.balance().toPlainString(), status(charge.status()), Ui.date(charge.dueDate()))).toList();
        CsvExporter.save(getScene().getWindow(), "Xuất bảng kê", fileName,
                List.of("Kỳ", "Căn hộ", "Người liên hệ", "Khoản thu", "Cách tính", "Số lượng", "Đơn giá (VND)",
                        "Phải thu (VND)", "Đã thanh toán (VND)", "Còn nợ (VND)", "Trạng thái", "Hạn nộp"), rows);
    }

    private void showStatement(ChargeSummary selected, List<ChargeSummary> items) {
        TableView<ChargeSummary> statement = new TableView<>();
        statement.setPrefHeight(240);
        statement.setPlaceholder(new Label("Không có khoản thu trong kỳ."));
        statement.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        statement.getColumns().add(column("Khoản thu", ChargeSummary::feeName));
        statement.getColumns().add(column("Công thức", ChargesView::formula));
        statement.getColumns().add(column("Phải thu", charge -> Ui.money(charge.amount())));
        statement.getColumns().add(column("Đã thanh toán", charge -> Ui.money(charge.paid())));
        statement.getColumns().add(column("Còn nợ", charge -> Ui.money(charge.balance())));
        statement.getItems().setAll(items);
        statement.setSelectionModel(null);
        BigDecimal total = items.stream().map(ChargeSummary::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = items.stream().map(ChargeSummary::paid).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal balance = items.stream().map(ChargeSummary::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
        String area = items.stream().filter(charge -> charge.basis() == CalculationBasis.PER_M2)
                .map(charge -> charge.quantity().stripTrailingZeros().toPlainString()).findFirst().orElse("—");
        String residents = items.stream().filter(charge -> charge.basis() == CalculationBasis.PER_RESIDENT)
                .map(charge -> charge.quantity().stripTrailingZeros().toPlainString()).findFirst().orElse("—");
        Label title = Ui.label(selected.apartmentCode() + "  ·  " + selected.householdName(), "section-title");
        Label due = Ui.label("Kỳ " + selected.period() + "  ·  Hạn nộp " + Ui.date(selected.dueDate()), "muted");
        String profileText = "Diện tích tính phí " + area + " m²";
        if (!residents.equals("—")) profileText += "  ·  Nhân khẩu tính phí " + residents;
        Label profile = Ui.label(profileText, "muted");
        Label totals = Ui.label("Tổng phải nộp " + Ui.money(total) + "  ·  Đã thanh toán " + Ui.money(paid)
                + "  ·  Còn phải nộp " + Ui.money(balance), "section-title");
        Label bank = Ui.label(FeeNoticePrinter.bankInformation(), "muted");
        Label transfer = Ui.label("Nội dung chuyển khoản: " + FeeNoticePrinter.transferDescription(selected), "muted");
        VBox content = new VBox(12, title, due, profile, statement, totals, bank, transfer,
                Ui.label("Có thể nộp tại Văn phòng Ban quản trị (Tầng 1).", "muted"));
        content.setPadding(new Insets(8, 0, 2, 0));
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Bảng kê căn hộ");
        alert.setHeaderText("Bảng kê khoản thu");
        alert.getDialogPane().setContent(content);
        alert.getDialogPane().setMinWidth(820);
        alert.initOwner(getScene().getWindow());
        alert.showAndWait();
    }

    private void showPaymentDetails(ChargeSummary charge, List<PaymentApplication> items) {
        TableView<PaymentApplication> table = new TableView<>();
        table.setPrefHeight(210);
        table.setPlaceholder(new Label("Chưa có giao dịch cho khoản thu này."));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        var dateTime = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        table.getColumns().add(column("Ngày ghi nhận", item -> item.appliedAt().format(dateTime)));
        table.getColumns().add(column("Phiếu thu", item -> "PT-" + item.receiptId()));
        table.getColumns().add(column("Hình thức", item -> item.fromCredit() ? "Số dư nộp trước"
                : item.method() == PaymentMethod.CASH ? "Tiền mặt" : "Chuyển khoản"));
        table.getColumns().add(column("Đã cấn trừ", item -> Ui.money(item.appliedAmount())));
        table.getColumns().add(column("Mã giao dịch", item -> item.reference() == null ? "—" : item.reference()));
        table.getColumns().get(0).setPrefWidth(144);
        table.getColumns().get(2).setPrefWidth(120);
        table.getColumns().get(3).setPrefWidth(110);
        table.getItems().setAll(items);
        table.setSelectionModel(null);
        BigDecimal applied = items.stream().map(PaymentApplication::appliedAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        Label totals = Ui.label("Đã cấn trừ " + Ui.money(applied) + " / " + Ui.money(charge.amount())
                + "  ·  Còn nợ " + Ui.money(charge.amount().subtract(applied)), "section-title");
        VBox content = new VBox(12, table, totals);
        content.setPadding(new Insets(8, 0, 2, 0));
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Giao dịch của khoản thu");
        alert.setHeaderText(charge.apartmentCode() + "  ·  " + charge.feeName() + "  ·  " + charge.period());
        alert.setResizable(true);
        alert.getDialogPane().setContent(content);
        alert.getDialogPane().setMinWidth(760);
        alert.initOwner(getScene().getWindow());
        alert.showAndWait();
    }

    private void printAllNotices(Button button) {
        Long periodId = periodIds.get(periodFilter.getValue());
        if (periodId == null) {
            Ui.info("Chọn kỳ thu", "Chọn một kỳ thu trước khi in thông báo cho toàn bộ căn hộ.");
            return;
        }
        loadForAction(button, "Đang tải thông báo…", "Không tải được thông báo", () -> {
            var byApartment = services.collections().charges(user, periodId, "").stream()
                    .collect(Collectors.groupingBy(ChargeSummary::apartmentId, LinkedHashMap::new, Collectors.toList()));
            return List.copyOf(byApartment.values());
        }, households -> FeeNoticePrinter.print(getScene().getWindow(), households));
    }

    private <T> void loadForAction(Button button, String pendingText, String errorTitle,
                                   Callable<T> operation, Consumer<T> done) {
        String originalText = button.getText();
        button.setText(pendingText);
        loading.set(true);
        Runnable restore = () -> {
            loading.set(false);
            button.setText(originalText);
        };
        Ui.runInBackground(operation, result -> {
            restore.run();
            if (getScene() != null) done.accept(result);
        }, failure -> {
            restore.run();
            if (getScene() != null) Ui.error(errorTitle, failure);
        });
    }

    private void recordPayment(ChargeSummary charge) {
        if (charge.balance().signum() <= 0) {
            Ui.info("Không có khoản cần thu", "Khoản này không còn công nợ.");
            return;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Ghi nhận thanh toán");
        dialog.setHeaderText(charge.apartmentCode() + "  ·  " + charge.feeName() + "  ·  " + charge.period());
        dialog.initOwner(getScene().getWindow());
        ButtonType save = new ButtonType("Lưu phiếu thu", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(save, ButtonType.CANCEL);
        var amount = Ui.textField(charge.balance().toPlainString());
        amount.setText(charge.balance().toPlainString());
        var payer = Ui.textField(charge.householdName());
        var paidOn = new javafx.scene.control.DatePicker(java.time.LocalDate.now());
        paidOn.getStyleClass().add("form-field");
        var method = new ComboBox<PaymentMethod>();
        method.getItems().setAll(PaymentMethod.values());
        method.setValue(PaymentMethod.CASH);
        method.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(PaymentMethod value) {
                return value == PaymentMethod.CASH ? "Tiền mặt" : "Chuyển khoản";
            }
            @Override public PaymentMethod fromString(String value) { return PaymentMethod.CASH; }
        });
        method.getStyleClass().add("form-field");
        var reference = Ui.textField("Mã giao dịch");
        reference.setText("BM-" + java.util.UUID.randomUUID());
        var note = Ui.textField("Ghi chú (không bắt buộc)");
        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(12);
        form.setPadding(new Insets(8, 0, 4, 0));
        addRow(form, 0, "Còn nợ", new Label(Ui.money(charge.balance())));
        addRow(form, 1, "Số tiền nhận (VND)", amount);
        addRow(form, 2, "Người nộp", payer);
        addRow(form, 3, "Ngày thu", paidOn);
        addRow(form, 4, "Hình thức", method);
        addRow(form, 5, "Mã giao dịch", reference);
        addRow(form, 6, "Ghi chú", note);
        Label referenceHelp = Ui.label("Mã mặc định dùng cho phiếu thu; với chuyển khoản, nhập mã giao dịch ngân hàng.", "muted");
        referenceHelp.setWrapText(true);
        form.add(referenceHelp, 1, 7);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setMinWidth(560);
        dialog.getDialogPane().lookupButton(save).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            BigDecimal received;
            try {
                received = new BigDecimal(amount.getText().trim().replace(',', '.'));
                BillingRules.validatePayment(received, charge.balance());
            } catch (IllegalArgumentException exception) {
                Ui.error("Không ghi nhận được thanh toán", exception);
                return;
            }
            if (received.compareTo(charge.balance()) > 0 && !confirmOverpayment(dialog, charge.balance(), received)) return;
            String payerName = payer.getText();
            var receiptDate = paidOn.getValue();
            PaymentMethod paymentMethod = method.getValue();
            String paymentReference = reference.getText();
            String paymentNote = note.getText();
            Ui.submitInBackground(dialog, save, "Đang lưu phiếu thu…",
                    () -> services.collections().recordPayment(user, charge.id(), received, payerName,
                            receiptDate, paymentMethod, paymentReference, paymentNote, charge.balance()),
                    receipt -> {
                        load();
                        if (receipt.credit().signum() > 0) Ui.info("Đã lưu số dư nộp trước",
                                Ui.money(receipt.credit()) + " sẽ được trừ vào khoản thu của hộ ở kỳ tiếp theo.");
                    }, failure -> {
                        Ui.error("Không ghi nhận được thanh toán", failure);
                        if (failure instanceof IllegalStateException) {
                            dialog.close();
                            load();
                        }
                    });
        });
        dialog.showAndWait();
    }

    private static boolean confirmOverpayment(Dialog<?> payment, BigDecimal balance, BigDecimal received) {
        ButtonType confirm = new ButtonType("Lưu và ghi số dư", ButtonBar.ButtonData.OK_DONE);
        Alert warning = new Alert(Alert.AlertType.CONFIRMATION,
                "Cấn " + Ui.money(balance) + " vào khoản đang thu. Lưu "
                        + Ui.money(received.subtract(balance)) + " làm số dư nộp trước cho kỳ sau.",
                confirm, ButtonType.CANCEL);
        warning.setTitle("Xác nhận nộp dư");
        warning.setHeaderText("Số tiền nhận vượt dư nợ");
        warning.initOwner(payment.getDialogPane().getScene().getWindow());
        ((Button) warning.getDialogPane().lookupButton(confirm)).setDefaultButton(false);
        Button cancel = (Button) warning.getDialogPane().lookupButton(ButtonType.CANCEL);
        cancel.setText("Quay lại");
        cancel.setDefaultButton(true);
        return warning.showAndWait().orElse(ButtonType.CANCEL) == confirm;
    }

    static String formula(ChargeSummary charge) {
        return switch (charge.basis()) {
            case PER_M2 -> {
                String monthly = charge.quantity().stripTrailingZeros().toPlainString() + " m² × " + Ui.money(charge.unitPrice());
                var date = charge.prorationDate();
                yield date == null ? monthly : monthly + " × %d/%d ngày".formatted(
                        date.lengthOfMonth() - date.getDayOfMonth() + 1, date.lengthOfMonth());
            }
            case PER_RESIDENT -> charge.quantity().stripTrailingZeros().toPlainString() + " người × " + Ui.money(charge.unitPrice());
            case PER_MOTORCYCLE -> charge.quantity().stripTrailingZeros().toPlainString() + " xe máy × " + Ui.money(charge.unitPrice());
            case PER_CAR -> charge.quantity().stripTrailingZeros().toPlainString() + " ô tô × " + Ui.money(charge.unitPrice());
            case FIXED -> "Mức cố định " + Ui.money(charge.unitPrice());
            case EXTERNAL_BILL -> "Theo hóa đơn nhà cung cấp · " + Ui.money(charge.unitPrice());
            case VOLUNTARY -> "Đóng góp tự nguyện";
        };
    }

    private static String status(ChargeStatus status) {
        return switch (status) {
            case NO_CHARGE -> "Không phát sinh";
            case UNPAID -> "Chưa thu";
            case PARTIALLY_PAID -> "Thu một phần";
            case PAID -> "Đã thanh toán";
        };
    }

    private static void addRow(GridPane grid, int row, String title, javafx.scene.Node field) {
        Label label = new Label(title);
        label.getStyleClass().add("form-label");
        label.setLabelFor(field);
        grid.add(label, 0, row);
        grid.add(field, 1, row);
        GridPane.setHgrow(field, Priority.ALWAYS);
    }

    private static <T> TableColumn<T, String> column(String title, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }

}
