package com.bluemoon.ui;

import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.HouseholdDebt;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.ResidentRequest;
import com.bluemoon.model.Domain.Role;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.kordamp.ikonli.javafx.FontIcon;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.LongConsumer;
import java.util.stream.Collectors;

final class DashboardView extends VBox {
    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi-VN");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final int DEBT_PAGE_SIZE = 4;
    private static final int BILL_VISIBLE_ROWS = 6;
    private static final int ROW_HEIGHT = 44;

    record Navigation(LongConsumer recordPayment, Runnable openDebts, Runnable openHistory,
                      Runnable openFees, Runnable openRequests, Runnable newRequest) {}

    private final AppServices services;
    private final AppUser user;
    private final Runnable createPeriod;
    private final Navigation navigation;
    private final VBox page = new VBox(12);
    private final VBox body = new VBox(12);
    private final BooleanBinding compactLayout = widthProperty().lessThan(900);
    private final HBox context = new HBox(8);
    private final HBox heading;
    private final ComboBox<BillingPeriod> periods = new ComboBox<>();
    private int staffLoad;

    DashboardView(AppServices services, AppUser user, Runnable createPeriod, Navigation navigation) {
        this.services = services;
        this.user = user;
        this.createPeriod = createPeriod;
        this.navigation = Objects.requireNonNull(navigation);
        getStyleClass().add("bm-dashboard");
        getStylesheets().add(Objects.requireNonNull(getClass().getResource("/css/dashboard.css")).toExternalForm());
        var scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setFocusTraversable(false);
        scroll.getStyleClass().add("dashboard-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        getChildren().add(scroll);

        context.setAlignment(Pos.CENTER_LEFT);
        heading = new HBox(new VBox(4, Ui.label(greeting(user.displayName()), "bm-display"), context), Ui.spacer());
        heading.getStyleClass().add("bm-pagehead");
        page.getChildren().addAll(heading, body);
        if (user.role() == Role.RESIDENT) {
            loadResident();
        } else {
            periods.getStyleClass().addAll("bm-input", "dashboard-period");
            periods.setAccessibleText("Chọn kỳ thu");
            periods.setConverter(new StringConverter<>() {
                @Override public String toString(BillingPeriod period) {
                    return period == null ? "" : "Kỳ thu tháng " + period.label();
                }

                @Override public BillingPeriod fromString(String value) { return null; }
            });
            loadPeriods();
        }
    }

    private void loadPeriods() {
        showLoading();
        Ui.runInBackground(() -> services.billing().list(user), items -> {
            periods.getItems().setAll(items);
            periods.setValue(items.isEmpty() ? null : items.getFirst());
            periods.setOnAction(event -> loadStaff(periods.getValue()));
            loadStaff(periods.getValue());
        }, failure -> showError(this::loadPeriods));
    }

    private void loadStaff(BillingPeriod period) {
        int load = ++staffLoad;
        boolean accountant = user.role() == Role.ACCOUNTANT;
        LocalDate today = LocalDate.now();
        if (period == null) {
            context.getChildren().setAll(Ui.label("Chưa phát hành kỳ thu", "bm-muted"));
        } else {
            if (!context.getChildren().contains(periods)) {
                context.getChildren().setAll(Ui.label("Bạn đang xem", "bm-muted"), periods, Ui.label("", "bm-muted"));
            }
            ((Label) context.getChildren().getLast()).setText(accountant ? "Hôm nay " + Ui.date(today)
                    : "Hạn nộp " + Ui.date(period.dueDate()));
        }
        if (heading.getChildren().size() > 2) heading.getChildren().removeLast();
        showLoading();
        Ui.runInBackground(() -> {
            var debts = period == null ? List.<HouseholdDebt>of()
                    : services.collections().debts(user, period.id(), null, null, null);
            var payments = services.collections().payments(user, "");
            return new StaffData(debts, accountant ? payments.stream()
                    .filter(payment -> payment.paidAt().toLocalDate().equals(today)).toList()
                    : payments.stream().limit(4).toList());
        }, data -> {
            if (load == staffLoad) showStaff(period, today, accountant, data);
        }, failure -> {
            if (load == staffLoad) showError(() -> loadStaff(period));
        });
    }

    private void showStaff(BillingPeriod period, LocalDate today, boolean accountant, StaffData data) {
        BigDecimal total = sum(data.debts(), HouseholdDebt::totalDue);
        BigDecimal paid = sum(data.debts(), HouseholdDebt::paid);
        BigDecimal balance = sum(data.debts(), HouseholdDebt::balance);
        long billed = data.debts().stream().filter(debt -> debt.totalDue().signum() > 0).count();
        long complete = data.debts().stream().filter(debt -> debt.status() == ChargeStatus.PAID).count();
        var due = data.debts().stream().filter(debt -> debt.balance().signum() > 0).toList();
        var followUp = accountant ? due : data.debts().stream()
                .filter(debt -> debt.balance().signum() > 0 || debt.creditBalance().signum() > 0).toList();
        long transfers = data.payments().stream().filter(payment -> payment.method() == PaymentMethod.BANK_TRANSFER).count();
        String noPeriod = "Chưa phát hành kỳ thu";
        String areaCount = data.debts().size() + " căn có bảng kê";
        Node first = accountant
                ? kpi("Thu hôm nay", Ui.money(sum(data.payments(), PaymentRecord::amount)), "dollar-sign", "moon",
                        data.payments().size() + " phiếu thu · " + transfers + " chuyển khoản", null)
                : kpi("Tổng phải thu", period == null ? "—" : Ui.money(total), "file-text", "",
                        period == null ? noPeriod : areaCount, null);
        String paidNote = period == null ? noPeriod : "Đã cấn trừ vào các khoản thu";
        String debtNote = period == null ? noPeriod : due.size() + " căn còn nợ";
        String rateNote = total.signum() == 0 ? "Chưa có số tiền phải thu" : complete + " / " + billed + " căn đã nộp đủ";
        var cards = columns(0, 2, first,
                kpi(accountant ? "Đã thu kỳ này" : "Đã thu", period == null ? "—" : Ui.money(paid),
                        "check-circle", "success", paidNote, null),
                kpi("Còn phải thu", period == null ? "—" : Ui.money(balance), "alert-circle", "danger", debtNote, null),
                kpi("Tỉ lệ thu", total.signum() == 0 ? "—" : rate(paid, total), accountant ? "file-text" : "moon",
                        accountant ? "" : "moon", rateNote, progress(paid, total)));

        if (accountant && period == null) {
            heading.getChildren().add(action("Tạo kỳ thu", "plus", true, createPeriod));
        } else if (accountant && !data.payments().isEmpty()) {
            heading.getChildren().add(action("Xuất CSV", "download", false, () -> exportToday(today, data.payments())));
        } else if (!accountant && period != null && !data.debts().isEmpty()) {
            var print = action("In thông báo phí", "printer", false, null);
            print.setOnAction(event -> printNotices(period, print));
            heading.getChildren().add(print);
        }
        var recent = paymentFeed(accountant ? "Giao dịch hôm nay" : "Giao dịch gần đây", accountant ? "Lịch sử thu" : "Xem tất cả",
                data.payments(), false, accountant, today);
        body.getChildren().setAll(cards, columns(62, 1, debtSnapshot(period, accountant, followUp), recent));
    }

    private VBox debtSnapshot(BillingPeriod period, boolean accountant, List<HouseholdDebt> debts) {
        var search = Ui.textField("Tìm căn hộ…");
        search.setAccessibleText("Tìm căn hộ theo mã hoặc tên hộ");
        search.getStyleClass().add("dashboard-debt-search");
        search.setPrefWidth(148);
        search.setMinWidth(104);
        var title = Ui.label(accountant ? "Cần thu" : "Cần theo dõi", "bm-h3");
        var count = Ui.label(debts.size() + " căn", "bm-count-tag");
        var bar = row(title, count, Ui.spacer());
        if (period != null && !debts.isEmpty()) bar.getChildren().add(search);
        if (accountant && period != null && navigation.recordPayment() != null) {
            bar.getChildren().add(action("Ghi nhận thanh toán", "plus", true,
                    () -> navigation.recordPayment().accept(period.id())));
        }
        bar.getStyleClass().add("dashboard-toolbar");

        TableView<HouseholdDebt> table = dashboardTable(title.getText());
        var apartment = identityColumn("Căn hộ", HouseholdDebt::apartmentCode, HouseholdDebt::householdName, true);
        var balance = Ui.<HouseholdDebt>moneyColumn(accountant ? "Còn nợ" : "Còn nợ / Số dư",
                debt -> debt.balance().signum() > 0 ? debt.balance() : debt.creditBalance().negate());
        balance.getStyleClass().add("balance");
        balance.setPrefWidth(132);
        var status = new TableColumn<HouseholdDebt, HouseholdDebt>("Trạng thái");
        status.setMinWidth(142);
        status.setPrefWidth(152);
        status.setMaxWidth(172);
        status.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        status.setCellFactory(ignored -> new TableCell<>() {
            @Override protected void updateItem(HouseholdDebt debt, boolean empty) {
                super.updateItem(debt, empty);
                boolean credit = !empty && debt != null && debt.balance().signum() <= 0 && debt.creditBalance().signum() > 0;
                setGraphic(empty || debt == null ? null : credit ? Ui.pill("Nộp thừa", "over") : Ui.chargePill(debt.status()));
                setTooltip(credit ? new Tooltip("Số dư nộp trước " + Ui.money(debt.creditBalance())) : null);
            }
        });
        table.getColumns().add(apartment);
        table.getColumns().add(balance);
        table.getColumns().add(status);
        table.getColumns().forEach(column -> column.setSortable(false));
        setTableHeight(table, DEBT_PAGE_SIZE);

        var empty = Ui.label("", "bm-muted");
        table.setPlaceholder(Ui.empty(empty));
        var range = Ui.label("", "bm-caption");
        var previous = pagerButton("chevron-left", "Trang trước");
        var next = pagerButton("chevron-right", "Trang sau");
        var footer = row(range, Ui.spacer());
        if (navigation.openDebts() != null) footer.getChildren().add(link("Công nợ theo hộ", navigation.openDebts()));
        footer.getChildren().addAll(previous, next);
        footer.getStyleClass().add("dashboard-toolbar");

        class Pager {
            private List<HouseholdDebt> filtered = debts;
            private int index;

            void show(int target) {
                index = target;
                int from = index * DEBT_PAGE_SIZE;
                int to = Math.min(from + DEBT_PAGE_SIZE, filtered.size());
                table.getItems().setAll(filtered.subList(from, to));
                table.scrollTo(0);
                range.setText(filtered.isEmpty() ? "0 căn" : "Hiển thị %d–%d trong %d căn".formatted(from + 1, to, filtered.size()));
                previous.setDisable(from == 0);
                next.setDisable(to == filtered.size());
                empty.setText(period == null ? "Chưa có kỳ thu để theo dõi."
                        : debts.isEmpty() ? "Không có căn hộ cần theo dõi trong kỳ này." : "Không tìm thấy căn hộ phù hợp.");
            }
        }
        var pager = new Pager();
        search.textProperty().addListener((observable, before, value) -> {
            var term = value.strip().toLowerCase(VIETNAMESE);
            pager.filtered = debts.stream().filter(debt -> debt.apartmentCode().toLowerCase(VIETNAMESE).contains(term)
                    || debt.householdName() != null && debt.householdName().toLowerCase(VIETNAMESE).contains(term)).toList();
            pager.show(0);
        });
        previous.setOnAction(event -> {
            pager.show(pager.index - 1);
            if (previous.isDisabled()) next.requestFocus();
        });
        next.setOnAction(event -> {
            pager.show(pager.index + 1);
            if (next.isDisabled()) previous.requestFocus();
        });
        pager.show(0);
        return card("dashboard-debt", bar, table, footer);
    }

    private void loadResident() {
        showLoading();
        Ui.runInBackground(() -> {
            var apartments = services.apartments().list(user);
            if (apartments.isEmpty()) return new ResidentData(null, 0, null, List.of(), List.of(), List.of(), List.of());
            Apartment apartment = apartments.getFirst();
            int residents = services.residents().list(user, apartment.id()).size();
            var published = services.billing().list(user);
            BillingPeriod period = published.isEmpty() ? null : published.getFirst();
            var charges = period == null ? List.<ChargeSummary>of() : services.collections().charges(user, period.id(), "");
            var debts = services.collections().debts(user, null, null, null, null, "");
            var payments = services.collections().payments(user, "").stream().limit(2).toList();
            var requests = services.residentRequests().list(user).stream()
                    .sorted(Comparator.comparing(ResidentRequest::createdAt).reversed()).limit(1).toList();
            return new ResidentData(apartment, residents, period, charges, debts, payments, requests);
        }, this::showResident, failure -> showError(this::loadResident));
    }

    private void showResident(ResidentData data) {
        if (data.apartment() == null) {
            body.getChildren().setAll(card("dashboard-panel", Ui.empty("Tài khoản chưa được liên kết với căn hộ.")));
            return;
        }
        var apartment = data.apartment();
        String area = apartment.areaM2() == null ? "" : " · " + NumberFormat.getNumberInstance(VIETNAMESE).format(apartment.areaM2()) + " m²";
        var profile = Ui.label("Căn hộ " + apartment.code() + area + " · " + data.residents() + " nhân khẩu", "bm-muted");
        profile.getStyleClass().add("dashboard-resident-profile");
        context.getChildren().setAll(profile);
        if (navigation.newRequest() != null) {
            heading.getChildren().add(action("Gửi yêu cầu mới", "message-square", true, navigation.newRequest()));
        }

        var bill = residentBill(data);
        var payments = paymentFeed("Nộp tiền gần đây", "Lịch sử nộp tiền", data.payments(), true, false, LocalDate.now());
        var details = billDetails(data);
        var requests = card("dashboard-panel", panelTitle("Yêu cầu của tôi", "Xem tất cả", navigation.openRequests()));
        if (data.requests().isEmpty()) {
            requests.getChildren().add(Ui.label("Chưa có yêu cầu nào.", "bm-caption"));
        } else {
            var request = data.requests().getFirst();
            var status = switch (request.status()) {
                case RECEIVED -> Ui.pill("Mới tiếp nhận", "neutral");
                case IN_PROGRESS -> Ui.pill("Đang xử lý", "info");
                case RESOLVED -> Ui.pill("Đã hoàn tất", "success");
            };
            requests.getChildren().add(row(growing(identity(request.subject(), "Gửi " + Ui.date(request.createdAt().toLocalDate()))), status));
        }
        body.getChildren().setAll(columns(50, 2, new VBox(12, bill, payments), new VBox(12, details, requests)));
    }

    private VBox residentBill(ResidentData data) {
        var period = data.period();
        var bill = card("bm-bill");
        var current = data.debts().stream().filter(debt -> period != null && debt.period().equals(period.label())).findFirst();
        BigDecimal older = sum(data.debts().stream().filter(debt -> period == null || !debt.period().equals(period.label()))
                .filter(debt -> debt.balance().signum() > 0).toList(), HouseholdDebt::balance);
        BigDecimal credit = data.debts().isEmpty() ? BigDecimal.ZERO : data.debts().getFirst().creditBalance();
        String title = period == null ? "Phí căn hộ" : "Phí tháng " + period.label();
        if (current.isEmpty()) {
            bill.getChildren().addAll(Ui.label(title, "bm-h2"), Ui.label(period == null ? "Chưa phát hành kỳ thu."
                    : "Căn hộ chưa có khoản thu trong kỳ này.", "bm-muted"));
        } else {
            HouseholdDebt debt = current.get();
            boolean settled = debt.balance().signum() <= 0;
            boolean prepaid = settled && credit.signum() > 0;
            var status = prepaid ? Ui.pill("Nộp thừa", "over") : Ui.chargePill(debt.status());
            var amount = Ui.label(Ui.money(prepaid ? credit : debt.balance().max(BigDecimal.ZERO)), "bm-bill-amount");
            if (prepaid) amount.getStyleClass().add("over");
            else if (settled) amount.getStyleClass().add("paid");
            var top = row(growing(new VBox(2, Ui.label(title, "bm-h2"),
                    Ui.label("Hạn nộp " + Ui.date(period.dueDate()), "bm-muted"))), status);
            bill.getChildren().addAll(top, amount, Ui.label(prepaid ? "Số dư nộp trước" : "Còn phải nộp", "bm-muted"));
            var progress = progress(debt.paid(), debt.totalDue());
            if (progress != null) bill.getChildren().add(progress);
            bill.getChildren().addAll(moneyLine("Tổng phí kỳ này", debt.totalDue()), moneyLine("Đã thanh toán", debt.paid()));
            if (!prepaid && credit.signum() > 0) bill.getChildren().add(moneyLine("Số dư nộp trước", credit));
        }
        if (current.isEmpty() && credit.signum() > 0) bill.getChildren().add(moneyLine("Số dư nộp trước", credit));
        if (older.signum() > 0) bill.getChildren().add(moneyLine("Còn nợ các kỳ trước", older));
        bill.getChildren().add(bankInformation(data.charges()));
        return bill;
    }

    private VBox billDetails(ResidentData data) {
        var panel = card("dashboard-bill-details", panelTitle("Chi tiết khoản thu", "Xem các kỳ trước", navigation.openFees()));
        if (data.charges().isEmpty()) {
            panel.getChildren().add(Ui.empty("Chưa có khoản thu để hiển thị."));
            return panel;
        }
        TableView<ChargeSummary> table = dashboardTable("Chi tiết khoản thu của kỳ");
        table.getStyleClass().add("dashboard-bill-table");
        table.setFixedCellSize(40);
        var fee = identityColumn("Khoản thu", ChargeSummary::feeName, ChargesView::formula, false);
        var amount = Ui.moneyColumn("Phải thu", ChargeSummary::amount);
        amount.setPrefWidth(132);
        table.getColumns().add(fee);
        table.getColumns().add(amount);
        table.getColumns().forEach(column -> column.setSortable(false));
        table.getItems().setAll(data.charges());
        setTableHeight(table, Math.min(BILL_VISIBLE_ROWS, data.charges().size()));
        var total = moneyLine("Tổng cộng", sum(data.charges(), ChargeSummary::amount));
        total.getStyleClass().add("dashboard-total");
        panel.getChildren().addAll(table, total);
        return panel;
    }

    private VBox paymentFeed(String title, String linkText, List<PaymentRecord> payments, boolean resident,
                             boolean showCount, LocalDate today) {
        var header = panelTitle(title, linkText, navigation.openHistory());
        if (showCount) header.getChildren().add(1, Ui.label(Integer.toString(payments.size()), "bm-count-tag"));
        var feed = card("dashboard-panel", header);
        if (payments.isEmpty()) {
            feed.getChildren().add(Ui.label(showCount ? "Chưa có giao dịch hôm nay." : "Chưa có giao dịch.", "bm-caption"));
            return feed;
        }
        for (var payment : payments.stream().limit(resident ? 2 : 4).toList()) {
            LocalDate date = payment.paidAt().toLocalDate();
            String day = date.equals(today) ? payment.paidAt().format(TIME) : Ui.date(date);
            String name = resident ? "Kỳ " + payment.period() : payment.payerName();
            String detail = resident ? Ui.date(date) + " · " + paymentMethod(payment)
                    : payment.apartmentCode() + " · " + paymentMethod(payment);
            var value = new VBox(Ui.label(Ui.money(payment.amount()), "bm-money-strong"));
            if (!resident) value.getChildren().add(Ui.label(day, "bm-caption"));
            value.setAlignment(Pos.CENTER_RIGHT);
            var item = row(growing(identity(name, detail)), value);
            if (!resident) item.getChildren().addFirst(avatar(initials(name), name, false));
            item.getStyleClass().add("bm-feed-row");
            feed.getChildren().add(item);
        }
        feed.getChildren().getLast().getStyleClass().add("dashboard-last-row");
        return feed;
    }

    private static HBox bankInformation(List<ChargeSummary> charges) {
        String bank = setting("BLUEMOON_BANK_NAME");
        String account = setting("BLUEMOON_BANK_ACCOUNT");
        String holder = setting("BLUEMOON_BANK_HOLDER");
        if (bank.isEmpty() || account.isEmpty() || holder.isEmpty()) {
            return Ui.alert("Liên hệ Ban quản trị để biết thông tin chuyển khoản.", "warning", "alert-triangle");
        }
        var open = charges.stream().filter(charge -> charge.balance().signum() > 0).toList();
        String reference = open.size() == 1 ? "Nội dung chuyển khoản " + PaymentQr.reference(open.getFirst().id())
                : "Xem nội dung chuyển khoản của từng khoản tại Phí & công nợ.";
        return Ui.alert("Chuyển khoản: " + bank + " · " + account + "\nChủ tài khoản: " + holder + "\n" + reference,
                "info", "info");
    }

    private void printNotices(BillingPeriod period, Button print) {
        var window = getScene().getWindow();
        int load = staffLoad;
        print.setDisable(true);
        Ui.runInBackground(() -> List.copyOf(services.collections().charges(user, period.id(), "").stream()
                .collect(Collectors.groupingBy(ChargeSummary::apartmentId, LinkedHashMap::new, Collectors.toList())).values()),
                households -> {
                    print.setDisable(false);
                    if (getScene() != null && load == staffLoad) FeeNoticePrinter.print(window, households);
                }, failure -> {
                    print.setDisable(false);
                    if (getScene() != null && load == staffLoad) Ui.error("Không tải được thông báo phí", failure);
                });
    }

    private void exportToday(LocalDate today, List<PaymentRecord> payments) {
        CsvExporter.save(getScene().getWindow(), "Xuất phiếu thu trong ngày", "phieu-thu-" + today + ".csv",
                List.of("Phiếu thu", "Ngày thu", "Căn hộ", "Người nộp", "Khoản thu", "Kỳ", "Số tiền (VND)", "Hình thức"),
                payments.stream().map(payment -> List.of("PT-" + payment.id(), Ui.date(today), payment.apartmentCode(),
                        payment.payerName(), payment.feeName(), payment.period(), payment.amount().toPlainString(),
                        paymentMethod(payment))).toList());
    }

    private void showLoading() {
        body.getChildren().setAll(Ui.alert("Đang tải tổng quan…", "info", "loader"));
    }

    private void showError(Runnable reload) {
        var retry = action("Thử lại", "refresh-cw", false, reload);
        body.getChildren().setAll(row(Ui.alert("Không tải được tổng quan.", "danger", "alert-circle"), retry));
    }

    private static VBox kpi(String title, String value, String icon, String variant, String note, ProgressBar progress) {
        var chip = Ui.label("", "bm-kpi-chip");
        if (!variant.isEmpty()) chip.getStyleClass().add(variant);
        chip.setGraphic(new FontIcon("fth-" + icon));
        var amount = Ui.label(value, "bm-kpi-value");
        amount.setMinWidth(0);
        amount.setMaxWidth(Double.MAX_VALUE);
        amount.setTooltip(new Tooltip(value));
        var card = card("bm-kpi", row(Ui.label(title, "bm-kpi-label"), Ui.spacer(), chip), amount);
        if (progress != null) card.getChildren().add(progress);
        var caption = Ui.label(note, "bm-caption");
        caption.setWrapText(true);
        card.getChildren().add(caption);
        return card;
    }

    private static ProgressBar progress(BigDecimal paid, BigDecimal total) {
        if (total.signum() <= 0) return null;
        double fraction = paid.divide(total, 8, RoundingMode.HALF_UP).doubleValue();
        var progress = new ProgressBar(Math.clamp(fraction, 0, 1));
        progress.getStyleClass().add("bm-progress");
        if (paid.compareTo(total) >= 0) progress.getStyleClass().add("done");
        progress.setMaxWidth(Double.MAX_VALUE);
        progress.setAccessibleText("Tỉ lệ thu " + rate(paid, total));
        return progress;
    }

    private static String rate(BigDecimal paid, BigDecimal total) {
        var percent = NumberFormat.getNumberInstance(VIETNAMESE);
        percent.setMinimumFractionDigits(1);
        percent.setMaximumFractionDigits(1);
        return percent.format(paid.movePointRight(2).divide(total, 1, RoundingMode.HALF_UP)) + "%";
    }

    private static <T> BigDecimal sum(List<T> rows, Function<T, BigDecimal> value) {
        return rows.stream().map(value).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String greeting(String displayName) {
        int hour = LocalTime.now().getHour();
        String greeting = hour < 11 ? "Chào buổi sáng" : hour < 13 ? "Chào buổi trưa"
                : hour < 18 ? "Chào buổi chiều" : "Chào buổi tối";
        String name = displayName == null ? "" : displayName.strip();
        return name.isEmpty() ? greeting : greeting + ", " + name.substring(name.lastIndexOf(' ') + 1);
    }

    private static String setting(String name) {
        String value = System.getenv(name);
        return value == null ? "" : value.strip();
    }

    private static String paymentMethod(PaymentRecord payment) {
        return payment.method() == PaymentMethod.BANK_TRANSFER ? "Chuyển khoản" : "Tiền mặt";
    }

    private static String initials(String name) {
        if (name == null || name.isBlank()) return "?";
        String[] words = name.strip().split("\\s+");
        return (words[0].substring(0, words[0].offsetByCodePoints(0, 1))
                + (words.length == 1 ? "" : words[words.length - 1].substring(0, words[words.length - 1].offsetByCodePoints(0, 1))))
                .toUpperCase(VIETNAMESE);
    }

    private static Label avatar(String text, String key, boolean apartment) {
        String[] colors = {"blue", "peach", "mint", "lilac", "butter", "aqua", "rose"};
        var avatar = Ui.label(text, "bm-avatar");
        avatar.getStyleClass().add(colors[Math.floorMod(Objects.hashCode(key), colors.length)]);
        if (apartment) avatar.getStyleClass().add("apt");
        return avatar;
    }

    private static Button action(String title, String icon, boolean primary, Runnable handler) {
        var button = Ui.button(title, primary);
        button.setGraphic(new FontIcon("fth-" + icon));
        if (handler != null) button.setOnAction(event -> handler.run());
        return button;
    }

    private static Button pagerButton(String icon, String title) {
        var button = new Button("", new FontIcon("fth-" + icon));
        button.getStyleClass().addAll("bm-page", "nav");
        button.setAccessibleText(title);
        button.setTooltip(new Tooltip(title));
        return button;
    }

    private static Hyperlink link(String title, Runnable handler) {
        var link = new Hyperlink(title);
        link.getStyleClass().add("bm-link");
        link.setOnAction(event -> handler.run());
        return link;
    }

    private static HBox panelTitle(String title, String linkText, Runnable handler) {
        var header = row(growing(Ui.label(title, "bm-h3")));
        if (handler != null) header.getChildren().add(link(linkText, handler));
        return header;
    }

    private static HBox moneyLine(String title, BigDecimal amount) {
        return row(growing(Ui.label(title, "bm-muted")), Ui.label(Ui.money(amount), "bm-money-strong"));
    }

    private static HBox row(Node... content) {
        var row = new HBox(8, content);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static <T extends javafx.scene.layout.Region> T growing(T region) {
        region.setMinWidth(0);
        region.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(region, Priority.ALWAYS);
        return region;
    }

    private static VBox card(String style, Node... content) {
        var card = new VBox(content);
        card.getStyleClass().addAll("bm-card", style);
        card.setMinWidth(0);
        return card;
    }

    private GridPane columns(double firstColumn, int compactColumns, Node... content) {
        var grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(12);
        grid.getChildren().addAll(content);
        if (compactColumns == content.length) {
            arrangeColumns(grid, content.length, firstColumn);
        } else {
            ChangeListener<Boolean> resize = (observable, before, compact) ->
                    arrangeColumns(grid, compact ? compactColumns : content.length, compact ? 0 : firstColumn);
            grid.parentProperty().addListener((observable, previous, parent) -> {
                if (previous != null) compactLayout.removeListener(resize);
                if (parent != null) {
                    boolean compact = compactLayout.get();
                    arrangeColumns(grid, compact ? compactColumns : content.length, compact ? 0 : firstColumn);
                    compactLayout.addListener(resize);
                }
            });
        }
        return grid;
    }

    private static void arrangeColumns(GridPane grid, int count, double firstColumn) {
        grid.getColumnConstraints().clear();
        for (int index = 0; index < count; index++) {
            var column = new ColumnConstraints();
            column.setPercentWidth(firstColumn == 0 ? 100.0 / count : index == 0 ? firstColumn : 100 - firstColumn);
            grid.getColumnConstraints().add(column);
        }
        for (int index = 0; index < grid.getChildren().size(); index++) {
            GridPane.setConstraints(grid.getChildren().get(index), index % count, index / count);
        }
    }

    private static VBox identity(String title, String detail) {
        var name = Ui.label(title, "bm-table-identity");
        var subtitle = Ui.label(detail, "bm-table-detail");
        name.setMinWidth(0);
        subtitle.setMinWidth(0);
        if (title != null && detail != null) Tooltip.install(name, new Tooltip(title + "\n" + detail));
        return new VBox(1, name, subtitle);
    }

    private static <T> TableColumn<T, T> identityColumn(String title, Function<T, String> name,
                                                        Function<T, String> detail, boolean apartment) {
        var column = new TableColumn<T, T>(title);
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        column.setPrefWidth(230);
        column.setCellFactory(ignored -> new TableCell<>() {
            @Override protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(null);
                setAccessibleText(null);
                if (empty || item == null) return;
                String identity = name.apply(item);
                String subtitle = detail.apply(item);
                VBox text = identity(identity, subtitle);
                setGraphic(apartment ? row(avatar(identity, identity, true), growing(text)) : text);
                setAccessibleText(identity + ", " + (subtitle == null ? "" : subtitle));
            }
        });
        return column;
    }

    private static <T> TableView<T> dashboardTable(String title) {
        TableView<T> table = Ui.table();
        table.getStyleClass().addAll("bm-table-embedded", "dashboard-table");
        table.setAccessibleText(title);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setFixedCellSize(ROW_HEIGHT);
        return table;
    }

    private static void setTableHeight(TableView<?> table, int rows) {
        double height = 36 + table.getFixedCellSize() * rows + 2;
        table.setMinHeight(height);
        table.setPrefHeight(height);
        table.setMaxHeight(height);
    }

    private record StaffData(List<HouseholdDebt> debts, List<PaymentRecord> payments) {}

    private record ResidentData(Apartment apartment, int residents, BillingPeriod period,
                                List<ChargeSummary> charges, List<HouseholdDebt> debts,
                                List<PaymentRecord> payments, List<ResidentRequest> requests) {}
}
