package com.bluemoon.ui;

import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.ChargeSummary;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.application.Platform;
import javafx.print.PageLayout;
import javafx.print.PrinterJob;
import javafx.scene.Scene;
import javafx.scene.transform.Scale;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

final class FeeNoticePrinter {
    private FeeNoticePrinter() {}

    static void print(Window owner, List<List<ChargeSummary>> households) {
        if (households.isEmpty()) {
            Ui.info("Không có thông báo", "Kỳ thu này chưa có bảng kê để in.");
            return;
        }
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) {
            Ui.info("Không tìm thấy máy in", "Kết nối máy in hoặc chọn máy in PDF trong cài đặt hệ thống.");
            return;
        }
        job.getJobSettings().setJobName("Thông báo thu phí BlueMoon");
        if (!job.showPrintDialog(owner)) {
            job.cancelJob();
            return;
        }
        Thread.ofPlatform().daemon().name("bluemoon-fee-notice-print").start(() -> {
            try {
                send(job, households);
            } catch (Exception failure) {
                job.cancelJob();
                Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
                Platform.runLater(() -> Ui.error("Không in được thông báo", cause));
            }
        });
    }

    private static void send(PrinterJob job, List<List<ChargeSummary>> households)
            throws InterruptedException, ExecutionException {
        PageLayout layout = job.getJobSettings().getPageLayout();
        for (List<ChargeSummary> charges : households) {
            var page = new FutureTask<>(() -> layoutPage(charges, layout));
            Platform.runLater(page);
            if (!job.printPage(page.get())) throw new IllegalStateException("Không gửi được một trang đến máy in.");
        }
        if (!job.endJob()) throw new IllegalStateException("Không hoàn tất được lệnh in.");
    }

    private static VBox layoutPage(List<ChargeSummary> charges, PageLayout layout) {
        VBox page = page(charges);
        Scene scene = new Scene(page, 700, 1200);
        // Use the light palette for paper regardless of the owner's theme.
        AppTheme.applyStylesheets(scene);
        page.applyCss();
        page.resize(700, page.prefHeight(700));
        page.layout();
        double scale = Math.min(1, Math.min(layout.getPrintableWidth() / page.getLayoutBounds().getWidth(),
                layout.getPrintableHeight() / page.getLayoutBounds().getHeight()));
        page.getTransforms().setAll(new Scale(scale, scale, 0, 0));
        return page;
    }

    private static VBox page(List<ChargeSummary> charges) {
        ChargeSummary first = charges.getFirst();
        BigDecimal total = charges.stream().map(ChargeSummary::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = charges.stream().map(ChargeSummary::paid).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal balance = total.subtract(paid);
        String area = charges.stream().filter(charge -> charge.basis() == CalculationBasis.PER_M2)
                .map(charge -> charge.quantity().stripTrailingZeros().toPlainString()).findFirst().orElse("—");
        String residents = charges.stream().filter(charge -> charge.basis() == CalculationBasis.PER_RESIDENT)
                .map(charge -> charge.quantity().stripTrailingZeros().toPlainString()).findFirst().orElse("—");
        VBox page = new VBox(14);
        page.setStyle("-fx-background-color: -bm-surface;");
        page.setPadding(new Insets(36));
        page.setMinWidth(700);
        page.setPrefWidth(700);
        page.setMaxWidth(700);
        Label organization = label("BAN QUẢN TRỊ TÒA NHÀ CHUNG CƯ BLUEMOON", "bm-h3");
        organization.setStyle("-fx-text-fill: -bm-blue-600;");
        organization.setAlignment(Pos.CENTER);
        organization.setMaxWidth(Double.MAX_VALUE);
        Label title = label("GIẤY THÔNG BÁO THU PHÍ THÁNG " + first.period(), "bm-h1");
        title.setAlignment(Pos.CENTER);
        title.setMaxWidth(Double.MAX_VALUE);
        Label household = label("Căn hộ " + first.apartmentCode() + "    Người liên hệ: " + first.householdName(), "bm-h3");
        String detailsText = "Diện tích tính phí: " + area + " m²";
        if (!residents.equals("—")) detailsText += "    Nhân khẩu tính phí: " + residents + " người";
        Label details = label(detailsText, "bm-body");

        GridPane rows = new GridPane();
        rows.setHgap(10);
        rows.setVgap(8);
        rows.add(label("Khoản thu", "bm-label", "bm-muted"), 0, 0);
        rows.add(label("Cách tính", "bm-label", "bm-muted"), 1, 0);
        rows.add(label("Số tiền", "bm-label", "bm-muted"), 2, 0);
        rows.getColumnConstraints().setAll(column(210), column(240), column(130));
        for (int index = 0; index < charges.size(); index++) {
            ChargeSummary charge = charges.get(index);
            int row = index + 1;
            rows.add(label(charge.feeName(), "bm-body"), 0, row);
            rows.add(label(ChargesView.formula(charge), "bm-body"), 1, row);
            Label amount = label(Ui.money(charge.amount()), "bm-money");
            amount.setAlignment(Pos.CENTER_RIGHT);
            rows.add(amount, 2, row);
        }

        Label bank = label(bankInformation(), "bm-body");
        Label transferText = label("Nội dung chuyển khoản: " + transferDescription(first), "bm-body");
        Label due = label("Hạn nộp: " + Ui.date(first.dueDate()), "bm-h3");
        VBox totals = new VBox(6,
                label("Tổng phải nộp: " + Ui.money(total), "bm-money-strong"),
                label("Đã thanh toán: " + Ui.money(paid), "bm-money"),
                label("Còn phải nộp: " + Ui.money(balance), "bm-money-strong"));
        VBox signature = new VBox(6);
        signature.setAlignment(Pos.CENTER_RIGHT);
        Label signSpace = label(" ", "bm-body");
        signSpace.setMinHeight(54);
        signature.getChildren().addAll(label("ĐẠI DIỆN BAN QUẢN TRỊ", "bm-h3"), signSpace,
                label("Ban quản trị BlueMoon", "bm-body"));
        page.getChildren().addAll(organization, title, new Separator(), household, details,
                rows, new Separator(), totals, due, bank, transferText,
                label("Có thể nộp tại Văn phòng Ban quản trị (Tầng 1).", "bm-body"), signature);
        return page;
    }

    private static ColumnConstraints column(double width) {
        ColumnConstraints column = new ColumnConstraints(width);
        column.setHgrow(Priority.ALWAYS);
        return column;
    }

    private static Label label(String text, String... styles) {
        Label label = new Label(text);
        label.getStyleClass().addAll(styles);
        label.setWrapText(true);
        return label;
    }

    static String bankInformation() {
        String bankName = setting("BLUEMOON_BANK_NAME");
        String bankAccount = setting("BLUEMOON_BANK_ACCOUNT");
        String bankHolder = setting("BLUEMOON_BANK_HOLDER");
        return bankName.isEmpty() || bankAccount.isEmpty() || bankHolder.isEmpty()
                ? "Thông tin chuyển khoản: Liên hệ Ban quản trị."
                : "Chuyển khoản: " + bankName + " · " + bankAccount + " · " + bankHolder;
    }

    static String transferDescription(ChargeSummary charge) {
        return "%s Dong phi thang %s".formatted(charge.apartmentCode(), charge.period());
    }

    private static String setting(String name) {
        String value = System.getenv(name);
        return value == null ? "" : value.trim();
    }
}
