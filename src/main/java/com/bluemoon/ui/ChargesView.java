package com.bluemoon.ui;

import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.PaymentApplication;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.ResidentNotice;
import com.bluemoon.service.BillingRules;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.Tooltip;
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
    private final TableView<ChargeSummary> table = Ui.table();
    private final Button printAll = Ui.button("In cả kỳ", false);
    private final Button exportCsv = Ui.button("Xuất CSV", false);
    private final SimpleBooleanProperty loading = new SimpleBooleanProperty();
    private static final int PAGE_SIZE = 6;
    private final Label tableStatus = Ui.label("", "muted");
    private final Label creditStatus = Ui.inlineStatus();
    private final javafx.collections.ObservableList<ChargeSummary> rows = FXCollections.observableArrayList();
    private final SortedList<ChargeSummary> sortedRows = new SortedList<>(rows);
    private final HBox pager = new HBox();
    private final Label pageTotal = Ui.label("", "bm-money-strong");
    private int pageIndex;

    ChargesView(AppServices services, AppUser user) {
        this(services, user, null);
    }

    ChargesView(AppServices services, AppUser user, Long initialPeriodId) {
        this(services, user, initialPeriodId, false);
    }

    ChargesView(AppServices services, AppUser user, boolean paymentPage) {
        this(services, user, null, paymentPage);
    }

    ChargesView(AppServices services, AppUser user, Long initialPeriodId, boolean paymentPage) {
        this.services = services;
        this.user = user;
        this.initialPeriodId = initialPeriodId;
        this.paymentPage = paymentPage;
        setSpacing(18);
        periodFilter.setPromptText("Tất cả kỳ thu");
        periodFilter.getStyleClass().add("bm-input");
        var refresh = Ui.button("Tìm kiếm", true);
        refresh.setOnAction(event -> refresh());
        search.setOnAction(event -> refresh());
        printAll.setDisable(true);
        printAll.setOnAction(event -> printAllNotices(printAll));
        exportCsv.setDisable(true);
        exportCsv.setOnAction(event -> exportVisibleRows());
        table.setPlaceholder(Ui.empty(tableStatus));
        periodFilter.valueProperty().addListener((observable, oldValue, value) -> {
            printAll.setDisable(value == null || periodIds.get(value) == null);
            if (!loading.get()) load();
        });
        String description = "";
        search.setAccessibleText("Tìm mã căn, người liên hệ hoặc khoản thu");
        var toolbar = Ui.toolbar(periodFilter, search, refresh);
        if (paymentPage) {
            search.setPromptText("Tìm khoản thu");
            if (user.role() == Role.RESIDENT) {
                description = "Chọn khoản còn nợ để xem mã QR hoặc báo chuyển khoản.";
            } else {
                description = "Tìm các khoản còn nợ và ghi nhận phiếu thu.";
            }
        } else {
            if (user.role() != Role.RESIDENT) toolbar.getChildren().add(printAll);
            toolbar.getChildren().add(exportCsv);
        }
        toolbar.getStyleClass().add("bm-toolbar");
        toolbar.disableProperty().bind(loading);
        table.disableProperty().bind(loading);
        pager.getStyleClass().add("bm-pager");
        var totals = new HBox(pageTotal);
        totals.getStyleClass().add("bm-table-total");
        totals.visibleProperty().bind(javafx.beans.binding.Bindings.isNotEmpty(rows));
        totals.managedProperty().bind(totals.visibleProperty());
        VBox card = new VBox(toolbar, table, totals, pager);
        card.getStyleClass().add("bm-card");
        table.getStyleClass().add("bm-table-embedded");
        if (!description.isBlank()) getChildren().add(AuthLayout.wrapped(description, "bm-muted"));
        getChildren().addAll(creditStatus, card);
        table.setPrefHeight(42 + PAGE_SIZE * (user.role() == Role.RESIDENT ? 50 : 44));
        configureTable();
        sortedRows.comparatorProperty().bind(table.comparatorProperty());
        table.setSortPolicy(ignored -> {
            showPage(0);
            return true;
        });
        showPage(0);
        refresh();
    }

    private void configureTable() {
        var apartment = detailColumn("Căn hộ", ChargeSummary::apartmentCode);
        apartment.setPrefWidth(180);
        apartment.setMinWidth(158);
        apartment.setCellFactory(ignored -> new TableCell<>() {
            @Override protected void updateItem(ChargeSummary charge, boolean empty) {
                super.updateItem(charge, empty);
                setGraphic(null);
                setTooltip(null);
                if (empty || charge == null) return;
                String code = charge.apartmentCode();
                String household = charge.householdName();
                Label avatar = Ui.label(code, "bm-avatar");
                avatar.getStyleClass().addAll("apt", "blue");
                var identity = new HBox(8, avatar, new VBox(Ui.label(code, "bm-table-identity"),
                        Ui.label(household, "bm-table-detail")));
                identity.setAlignment(Pos.CENTER_LEFT);
                setGraphic(identity);
                setTooltip(new Tooltip(code + " · " + household));
            }
        });
        table.getColumns().add(apartment);
        var fee = detailColumn("Khoản thu", ChargeSummary::feeName);
        fee.setMinWidth(144);
        fee.setCellFactory(ignored -> new TableCell<>() {
            @Override protected void updateItem(ChargeSummary charge, boolean empty) {
                super.updateItem(charge, empty);
                setGraphic(null);
                setTooltip(null);
                if (empty || charge == null) return;
                String name = charge.feeName();
                String calculation = formula(charge);
                setGraphic(new VBox(Ui.label(name, "bm-table-identity"), Ui.label(calculation, "bm-table-detail")));
                setTooltip(new Tooltip(name + "\n" + calculation));
            }
        });
        table.getColumns().add(fee);
        table.getColumns().add(Ui.periodColumn("Kỳ", 82, 82, ChargeSummary::period));
        if (!paymentPage) {
            table.getColumns().add(Ui.moneyColumn("Phải thu", ChargeSummary::amount));
            table.getColumns().add(Ui.moneyColumn("Đã thu", ChargeSummary::paid));
        }
        var balance = Ui.<ChargeSummary>moneyColumn("Còn nợ", ChargeSummary::balance);
        balance.getStyleClass().add("balance");
        table.getColumns().add(balance);
        if (!paymentPage) table.getColumns().add(Ui.chargeStatusColumn(ChargeSummary::status));
        table.getColumns().add(Ui.dateColumn("Hạn nộp", 112, 112, ChargeSummary::dueDate));
        var actions = Ui.<ChargeSummary>actionColumn("Thao tác", this::rowMenu);
        actions.setMinWidth(96);
        actions.setMaxWidth(96);
        table.getColumns().add(paymentPage ? table.getColumns().size() : 1, actions);
        Ui.fitTableColumns(table);
    }

    private static TableColumn<ChargeSummary, ChargeSummary> detailColumn(String title,
                                                                             Function<ChargeSummary, String> sortKey) {
        var column = new TableColumn<ChargeSummary, ChargeSummary>(title);
        column.setCellValueFactory(cell -> new javafx.beans.property.ReadOnlyObjectWrapper<>(cell.getValue()));
        column.setComparator(java.util.Comparator.comparing(sortKey));
        return column;
    }

    private MenuButton rowMenu(ChargeSummary charge) {
        var menu = new MenuButton("", new org.kordamp.ikonli.javafx.FontIcon("fth-more-horizontal"));
        menu.getStyleClass().add("bm-row-menu");
        menu.setAccessibleText("Thao tác cho căn " + charge.apartmentCode() + ", " + charge.feeName());
        menu.getItems().add(action("Xem bảng kê", () -> loadForAction("Không tải được bảng kê căn hộ",
                () -> services.collections().chargesForApartment(user, charge.periodId(), charge.apartmentId()),
                items -> showStatement(charge, items))));
        if (!paymentPage) {
            menu.getItems().add(action("In thông báo", () -> loadForAction("Không tải được thông báo",
                    () -> services.collections().chargesForApartment(user, charge.periodId(), charge.apartmentId()),
                    items -> FeeNoticePrinter.print(getScene().getWindow(), items.isEmpty() ? List.of() : List.of(items)))));
        }
        if (user.role() == Role.RESIDENT && !paymentPage && charge.amount().signum() > 0) {
            menu.getItems().add(action("Xem giao dịch", () -> loadForAction("Không tải được giao dịch",
                    () -> services.collections().paymentsForCharge(user, charge.id()),
                    items -> showPaymentDetails(charge, items))));
        }
        if (charge.balance().signum() > 0 && user.role() == Role.RESIDENT) {
            menu.getItems().add(action("Chuyển khoản", () -> TransferView.submit(
                    getScene().getWindow(), services.transfers(), user, charge)));
        } else if (charge.balance().signum() > 0 && user.role() == Role.ACCOUNTANT) {
            menu.getItems().add(action("Ghi nhận thanh toán", () -> recordPayment(charge)));
        }
        return menu;
    }

    private static MenuItem action(String title, Runnable operation) {
        MenuItem item = new MenuItem(title);
        item.setOnAction(event -> operation.run());
        return item;
    }

    private void showPage(int requestedIndex) {
        int total = sortedRows.size();
        int pageCount = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        pageIndex = Math.clamp(requestedIndex, 0, pageCount - 1);
        int start = pageIndex * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, total);
        var visibleRows = sortedRows.subList(start, end);
        table.getItems().setAll(visibleRows);
        if (!visibleRows.isEmpty()) table.scrollTo(0);
        BigDecimal balance = visibleRows.stream().map(ChargeSummary::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal due = visibleRows.stream().map(ChargeSummary::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = visibleRows.stream().map(ChargeSummary::paid).reduce(BigDecimal.ZERO, BigDecimal::add);
        pageTotal.setText(paymentPage ? "Tổng còn nợ trên trang  " + Ui.money(balance)
                : "Tổng trên trang  ·  Phải thu " + Ui.money(due) + "  ·  Đã thu " + Ui.money(paid)
                        + "  ·  Còn nợ " + Ui.money(balance));
        pager.setVisible(total > 0);
        pager.setManaged(total > 0);
        pager.getChildren().setAll(Ui.label("Hiển thị " + (start + 1) + "–" + end + " trong " + total + " khoản thu", "bm-muted"),
                Ui.spacer(), pageButton("chevron-left", "Trang trước", pageIndex - 1, pageIndex == 0));
        int firstButton = Math.clamp(pageIndex - 1, 0, Math.max(0, pageCount - 3));
        for (int index = firstButton; index < Math.min(pageCount, firstButton + 3); index++) {
            pager.getChildren().add(pageButton(null, Integer.toString(index + 1), index, index == pageIndex));
        }
        pager.getChildren().add(pageButton("chevron-right", "Trang sau", pageIndex + 1, pageIndex == pageCount - 1));
    }

    private Button pageButton(String icon, String title, int target, boolean unavailable) {
        Button button = new Button(icon == null ? title : "");
        button.getStyleClass().add("bm-page");
        if (icon != null) {
            button.setGraphic(new org.kordamp.ikonli.javafx.FontIcon("fth-" + icon));
            button.setAccessibleText(title);
            button.setTooltip(new Tooltip(title));
            button.getStyleClass().add("nav");
            button.setDisable(unavailable);
        } else if (unavailable) {
            button.getStyleClass().add("current");
            button.setAccessibleText("Trang hiện tại " + title);
        }
        if (!unavailable) button.setOnAction(event -> {
            showPage(target);
            pager.getChildren().stream().filter(node -> node.getStyleClass().contains("current"))
                    .findFirst().ifPresent(javafx.scene.Node::requestFocus);
        });
        return button;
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
        creditStatus.setText("");
        Long periodId = periodIds.get(periodFilter.getValue());
        String term = search.getText();
        loading.set(true);
        rows.clear();
        showPage(0);
        tableStatus.setText("Đang tải khoản phải thu…");
        Ui.runInBackground(() -> {
            var charges = services.collections().charges(user, periodId, term);
            if (!paymentPage) return charges;
            return charges.stream().filter(charge -> charge.balance().signum() > 0).toList();
        }, charges -> {
            tableStatus.setText(paymentPage ? "Không có khoản còn nợ phù hợp." : "Không có khoản phải thu phù hợp.");
            rows.setAll(charges);
            showPage(0);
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
        if (sortedRows.isEmpty()) return;
        String period = periodFilter.getValue();
        String fileName = periodIds.containsKey(period) ? "bang-ke-" + period.replace('/', '-') + ".csv"
                : "bang-ke-phai-thu.csv";
        List<List<String>> rows = sortedRows.stream().map(charge -> List.of(
                charge.period(), charge.apartmentCode(), charge.householdName(), charge.feeName(),
                formula(charge), charge.quantity().stripTrailingZeros().toPlainString(),
                charge.unitPrice().toPlainString(), charge.amount().toPlainString(), charge.paid().toPlainString(),
                charge.balance().toPlainString(), status(charge.status()), Ui.date(charge.dueDate()))).toList();
        CsvExporter.save(getScene().getWindow(), "Xuất bảng kê", fileName,
                List.of("Kỳ", "Căn hộ", "Người liên hệ", "Khoản thu", "Cách tính", "Số lượng", "Đơn giá (VND)",
                        "Phải thu (VND)", "Đã thanh toán (VND)", "Còn nợ (VND)", "Trạng thái", "Hạn nộp"), rows);
    }

    private void showStatement(ChargeSummary selected, List<ChargeSummary> items) {
        TableView<ChargeSummary> statement = Ui.table();
        statement.setPrefHeight(240);
        statement.setPlaceholder(Ui.empty("Không có khoản thu trong kỳ."));
        statement.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        statement.getColumns().add(column("Khoản thu", FeeNoticePrinter::transferDescription));
        statement.getColumns().add(column("Công thức", ChargesView::formula));
        statement.getColumns().add(Ui.moneyColumn("Phải thu", charge -> charge.amount()));
        statement.getColumns().add(Ui.moneyColumn("Đã thanh toán", charge -> charge.paid()));
        statement.getColumns().add(Ui.moneyColumn("Còn nợ", charge -> charge.balance()));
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
        Label transfer = Ui.label(ResidentNotice.TRANSFER_GUIDANCE, "muted");
        transfer.setWrapText(true);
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
        TableView<PaymentApplication> table = Ui.table();
        table.setPrefHeight(210);
        table.setPlaceholder(Ui.empty("Chưa có giao dịch cho khoản thu này."));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        var dateTime = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        var appliedDate = Ui.<PaymentApplication, PaymentApplication>formattedColumn("Ngày ghi nhận", 112, 144,
                Function.identity(), item -> item.fromCredit()
                        ? item.appliedAt().format(dateTime) : Ui.date(item.appliedAt().toLocalDate()));
        appliedDate.setComparator(java.util.Comparator.comparing(PaymentApplication::appliedAt));
        table.getColumns().add(appliedDate);
        table.getColumns().add(Ui.formattedColumn("Phiếu thu", 80, 90, PaymentApplication::receiptId, id -> "PT-" + id));
        table.getColumns().add(column("Hình thức", item -> item.fromCredit() ? "Số dư nộp trước"
                : item.method() == PaymentMethod.CASH ? "Tiền mặt" : "Chuyển khoản"));
        table.getColumns().add(Ui.moneyColumn("Đã cấn trừ", item -> item.appliedAmount()));
        table.getColumns().add(column("Mã giao dịch", item -> item.reference() == null ? "—" : item.reference()));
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
        runRowAction(errorTitle, operation, done, () -> button.setText(originalText));
    }

    private <T> void loadForAction(String errorTitle, Callable<T> operation, Consumer<T> done) {
        runRowAction(errorTitle, operation, done, () -> {});
    }

    private <T> void runRowAction(String errorTitle, Callable<T> operation, Consumer<T> done, Runnable restore) {
        loading.set(true);
        Ui.runInBackground(operation, result -> {
            loading.set(false);
            restore.run();
            if (getScene() != null) done.accept(result);
        }, failure -> {
            loading.set(false);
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
        var paidOn = Ui.datePicker(java.time.LocalDate.now(VIETNAM));
        paidOn.getStyleClass().add("bm-input");
        var method = new ComboBox<PaymentMethod>();
        method.getItems().setAll(PaymentMethod.values());
        method.setValue(PaymentMethod.CASH);
        method.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(PaymentMethod value) {
                return value == PaymentMethod.CASH ? "Tiền mặt" : "Chuyển khoản";
            }
            @Override public PaymentMethod fromString(String value) { return PaymentMethod.CASH; }
        });
        method.getStyleClass().add("bm-input");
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
                received = Ui.parseVnd(amount.getText());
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
                        if (receipt.credit().signum() > 0) creditStatus.setText("Đã lưu số dư nộp trước "
                                + Ui.money(receipt.credit()) + " cho căn " + charge.apartmentCode()
                                + ". Số tiền này sẽ được trừ vào kỳ tiếp theo.");
                    }, failure -> {
                        Ui.error("Không ghi nhận được thanh toán", failure);
                        if (failure instanceof IllegalStateException) {
                            dialog.close();
                            load();
                        }
                    });
        });
        dialog.show();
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
        if (charge.vehicleDays() != null) return charge.vehicleDays().formula(charge.basis(), Ui.money(charge.unitPrice()));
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
        label.getStyleClass().add("bm-field-label");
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
