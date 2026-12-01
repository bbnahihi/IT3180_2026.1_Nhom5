package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.DashboardSummary;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.Role;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;

final class DashboardView extends VBox {
    DashboardView(AppServices services, AppUser user, Runnable createPeriod) {
        setSpacing(20);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        load(services, user, createPeriod);
    }

    private void load(AppServices services, AppUser user, Runnable createPeriod) {
        var heading = Ui.pageHeader("Tổng quan", "");
        getChildren().setAll(heading, Ui.label("Đang tải tổng quan…", "muted"));
        Ui.runInBackground(() -> {
            var payments = services.collections().payments(user, "").stream().limit(6).toList();
            if (user.role() != Role.RESIDENT) {
                return new Overview(services.dashboard().summary(user), payments, List.of());
            }
            var charges = services.collections().charges(user, null, "");
            var outstanding = charges.stream().filter(charge -> charge.balance().signum() > 0).toList();
            return new Overview(new DashboardSummary("Tất cả kỳ thu",
                    charges.stream().map(ChargeSummary::amount).reduce(BigDecimal.ZERO, BigDecimal::add),
                    charges.stream().map(ChargeSummary::paid).reduce(BigDecimal.ZERO, BigDecimal::add),
                    outstanding.stream().map(ChargeSummary::balance).reduce(BigDecimal.ZERO, BigDecimal::add),
                    charges.isEmpty() ? 0 : 1,
                    (int) charges.stream().filter(charge -> charge.status() == ChargeStatus.PAID).count(),
                    outstanding.size()), payments, outstanding);
        }, data -> show(data, user, createPeriod), failure -> {
            var retry = Ui.button("Thử lại", false);
            retry.setOnAction(event -> load(services, user, createPeriod));
            getChildren().setAll(heading, Ui.toolbar(Ui.label("Không tải được tổng quan.", "inline-error"), retry));
        });
    }

    private void show(Overview data, AppUser user, Runnable createPeriod) {
        DashboardSummary summary = data.summary();
        List<PaymentRecord> payments = data.payments();
        boolean resident = user.role() == Role.RESIDENT;
        String period = resident || "Chưa phát hành".equals(summary.period()) ? summary.period() : "Kỳ " + summary.period();
        HBox heading = new HBox(12, Ui.pageHeader("Tổng quan", period), Ui.spacer());
        heading.setAlignment(Pos.CENTER_LEFT);
        if (user.role() == Role.ACCOUNTANT && "Chưa phát hành".equals(summary.period())) {
            var create = Ui.button("Tạo kỳ thu", true);
            create.setOnAction(event -> createPeriod.run());
            heading.getChildren().add(create);
        }
        HBox summaries = new HBox(12,
                metric("Tổng phải thu", Ui.money(summary.totalAmount()), ""),
                metric("Đã thanh toán", Ui.money(summary.paidAmount()), "summary-accent"),
                metric("Còn phải thu", Ui.money(summary.balance()), "summary-warn"));
        for (Node node : summaries.getChildren()) HBox.setHgrow(node, Priority.ALWAYS);

        VBox collection = new VBox(12, Ui.label("Các khoản thu gần đây", "section-title"));
        collection.getStyleClass().add("surface");
        if (payments.isEmpty()) {
            VBox empty = new VBox(8, Ui.label("Chưa có giao dịch.", "muted"));
            empty.getStyleClass().add("empty-state");
            collection.getChildren().add(empty);
        } else {
            var table = paymentTable(payments);
            if (resident) table.setPrefHeight(160);
            collection.getChildren().add(table);
        }
        var note = Ui.label(summary.apartmentCount() + " căn hộ  ·  "
                + summary.paidCharges() + " khoản hoàn tất  ·  "
                + summary.openCharges() + " khoản còn nợ", "muted");
        if (!resident) {
            getChildren().setAll(heading, summaries, note, collection);
            return;
        }
        VBox outstanding = new VBox(12, Ui.label("Khoản đang phải nộp", "section-title"));
        outstanding.getStyleClass().add("surface");
        if (data.outstanding().isEmpty()) {
            VBox empty = new VBox(8, Ui.label("Không có khoản nào đang chờ thanh toán.", "muted"));
            empty.getStyleClass().add("empty-state");
            outstanding.getChildren().add(empty);
        } else {
            var table = outstandingTable(data.outstanding());
            VBox.setVgrow(table, Priority.ALWAYS);
            VBox.setVgrow(outstanding, Priority.ALWAYS);
            outstanding.getChildren().add(table);
        }
        getChildren().setAll(heading, summaries, note, outstanding, collection);
    }

    private record Overview(DashboardSummary summary, List<PaymentRecord> payments,
                            List<ChargeSummary> outstanding) {}

    private static TableView<ChargeSummary> outstandingTable(List<ChargeSummary> rows) {
        TableView<ChargeSummary> table = new TableView<>();
        table.setMinHeight(100);
        table.setPrefHeight(Math.min(220, 62 + 38 * rows.size()));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Khoản thu", ChargeSummary::feeName));
        table.getColumns().add(column("Kỳ", ChargeSummary::period));
        table.getColumns().add(column("Phải thu", charge -> Ui.money(charge.amount())));
        table.getColumns().add(column("Còn nợ", charge -> Ui.money(charge.balance())));
        table.getColumns().add(column("Hạn nộp", charge -> Ui.date(charge.dueDate())));
        table.getItems().setAll(rows);
        table.setSelectionModel(null);
        return table;
    }

    private static VBox metric(String label, String value, String valueStyle) {
        var title = Ui.label(label, "summary-label");
        var amount = Ui.label(value, "summary-value");
        if (!valueStyle.isBlank()) amount.getStyleClass().add(valueStyle);
        VBox box = new VBox(10, title, amount);
        box.getStyleClass().add("summary-item");
        return box;
    }

    private static TableView<PaymentRecord> paymentTable(List<PaymentRecord> rows) {
        TableView<PaymentRecord> table = new TableView<>();
        table.setPrefHeight(300);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Ngày thu", row -> row.paidAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))));
        table.getColumns().add(column("Căn hộ", PaymentRecord::apartmentCode));
        table.getColumns().add(column("Người nộp", PaymentRecord::payerName));
        table.getColumns().add(column("Khoản thu", PaymentRecord::feeName));
        table.getColumns().add(column("Kỳ", PaymentRecord::period));
        table.getColumns().add(column("Số tiền", row -> Ui.money(row.amount())));
        table.getItems().setAll(rows);
        table.setSelectionModel(null);
        return table;
    }

    private static <T> TableColumn<T, String> column(String title, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }
}
