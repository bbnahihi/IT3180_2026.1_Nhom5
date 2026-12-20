package com.bluemoon.ui;

import com.bluemoon.config.Database;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.LateFeeService;
import com.bluemoon.service.LateFeeService.Decision;
import com.bluemoon.service.LateFeeService.Preview;
import com.bluemoon.service.LateFeeService.Review;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.YearMonth;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

final class LateFeeView extends VBox {
    private final LateFeeService service;
    private final AppUser user;
    private final Label status = Ui.label("", "section-title");
    private final TableView<Preview> previews = Ui.table();
    private final TableView<Decision> history = Ui.table();
    private final Button configure = Ui.button("Áp dụng chính sách", true);
    private final Button disable = Ui.button("Tắt chính sách", false);
    private final Button post = Ui.button("Ghi lãi", true);
    private final Button waive = Ui.button("Miễn lãi", false);
    private Review review;

    LateFeeView(Database database, AppUser user) {
        this.service = new LateFeeService(database);
        this.user = user;
        setSpacing(12);
        status.setWrapText(true);
        var refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(e -> load());
        var toolbar = Ui.toolbar(refresh);
        if (user.role() == Role.ADMIN) {
            configure.setOnAction(e -> configurePolicy());
            disable.setOnAction(e -> confirm("Tắt chính sách", "Các khoản đã ghi và quyết định miễn được giữ nguyên.",
                    new VBox(), () -> () -> { service.disable(user); return null; }));
            toolbar.getChildren().addAll(configure, disable);
        } else if (user.role() == Role.ACCOUNTANT) {
            post.setOnAction(e -> decide(true));
            waive.setOnAction(e -> decide(false));
            post.setDisable(true);
            previews.getSelectionModel().selectedItemProperty().addListener((o, old, row) -> post.setDisable(row == null || !row.canPost()));
            waive.disableProperty().bind(previews.getSelectionModel().selectedItemProperty().isNull());
            toolbar.getChildren().addAll(post, waive);
        }
        var formula = Ui.label("Lãi đơn = dư gốc hiện tại × lãi suất năm (%) × số ngày tính lãi / 36.500, làm tròn đến đồng. "
                + "Tính sau hạn và hết ân hạn, sớm nhất từ ngày áp dụng. Mỗi khoản gốc chỉ xử lý một lần.", "muted");
        formula.setWrapText(true);
        formula.setMinHeight(Region.USE_PREF_SIZE);
        status.setMinHeight(Region.USE_PREF_SIZE);
        columns();
        var tabs = new TabPane(new Tab("Dự tính", Ui.tableCard(previews, toolbar)),
                new Tab("100 quyết định gần nhất", Ui.tableCard(history)));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        getChildren().addAll(status, formula, tabs);
        load();
    }

    private void columns() {
        previews.getColumns().add(Ui.textColumn("Căn hộ · Gốc", 115, 150, p -> p.apartment() + " · BM" + p.source()));
        previews.getColumns().add(Ui.textColumn("Kỳ gốc", 85, 95, p -> p.month().toString()));
        previews.getColumns().add(Ui.dateColumn("Hạn nộp", 105, 112, p -> p.due()));
        previews.getColumns().add(Ui.moneyColumn("Dư gốc", Preview::principal));
        previews.getColumns().add(Ui.formattedColumn("Ngày tính lãi", 105, 115, p -> p.days(), Object::toString));
        previews.getColumns().add(Ui.moneyColumn("Tiền lãi", Preview::amount));
        previews.getColumns().add(Ui.textColumn("Kỳ ghi lãi", 120, 180, p -> p.canPost() ? YearMonth.from(p.today()).toString()
                : "Cần kỳ hiện tại mở, còn hạn, cùng hộ và số tiền hợp lệ."));
        history.getColumns().add(Ui.textColumn("Thời điểm", 135, 165, d -> d.time().withNano(0).toString().replace('T', ' ')));
        history.getColumns().add(Ui.textColumn("Kế toán", 90, 120, Decision::actor));
        history.getColumns().add(Ui.textColumn("Căn hộ · Gốc", 115, 150, d -> d.apartment() + " · BM" + d.source()));
        history.getColumns().add(Ui.moneyColumn("Dư gốc", Decision::principal));
        history.getColumns().add(Ui.formattedColumn("Số ngày", 78, 90, d -> d.days(), Object::toString));
        history.getColumns().add(Ui.moneyColumn("Tiền lãi", Decision::amount));
        history.getColumns().add(Ui.textColumn("Văn bản", 100, 140, Decision::reference));
        history.getColumns().add(Ui.textColumn("Kết quả", 140, 215, Decision::outcome));
        Ui.fitTableColumns(previews);
        Ui.fitTableColumns(history);
        previews.setPlaceholder(Ui.empty("Không có khoản lãi chờ xử lý."));
    }

    private void load() {
        setDisable(true);
        status.setText("Đang kiểm tra công nợ…");
        previews.getItems().clear();
        history.getItems().clear();
        Ui.runInBackground(() -> service.review(user), result -> {
            review = result;
            String summary = "Đang tắt. Không tự động tính hoặc ghi lãi.";
            if (result.policy() != null) {
                var t = result.policy().terms();
                summary = "SERVICE · " + t.rate().stripTrailingZeros().toPlainString() + "%/năm · Ân hạn " + t.grace()
                        + " ngày · Từ " + Ui.date(t.start()) + " · " + t.reference()
                        + (result.policy().automatic() ? " · Tự ghi khi phát hành kỳ hiện tại. Miễn lãi trước khi phát hành." : " · Kế toán duyệt từng khoản.");
            }
            if (result.feeId() == null) summary += " Chưa có phí SERVICE bắt buộc theo m² đang hoạt động. Tạm ngừng xử lý.";
            status.setText("Dự tính đến " + Ui.date(result.today()) + " · " + summary);
            configure.setDisable(result.feeId() == null);
            disable.setDisable(result.policy() == null);
            previews.getItems().setAll(result.previews());
            history.getItems().setAll(result.history());
            setDisable(false);
        }, error -> {
            configure.setDisable(true);
            disable.setDisable(true);
            setDisable(false);
            status.setText("Không tải được chính sách. Bấm Làm mới để thử lại.");
            Ui.error("Không tải được lãi chậm nộp", error);
        });
    }

    private void configurePolicy() {
        var consent = new CheckBox("Áp dụng cho phí dịch vụ SERVICE theo m²");
        var start = Ui.datePicker(null);
        var grace = Ui.textField("Số ngày nguyên");
        var rate = Ui.textField("Lãi suất theo văn bản");
        var reference = Ui.textField("Số, ngày ban hành văn bản");
        var automatic = new CheckBox("Tự ghi lãi khi phát hành kỳ hiện tại theo văn bản này");
        var fields = new VBox(8, consent, new Label("Ngày bắt đầu tính lãi"), start,
                new Label("Ân hạn sau ngày đến hạn (ngày)"), grace, new Label("Lãi suất (%/năm, cơ sở 365 ngày)"),
                rate, new Label("Văn bản phê duyệt"), reference, automatic);
        confirm("Bật theo văn bản", "Áp dụng chính sách đã được phê duyệt", fields, () -> {
            long fee = consent.isSelected() ? review.feeId() : 0;
            var from = start.getValue();
            String days = grace.getText(), percent = rate.getText(), ref = reference.getText();
            boolean onIssue = automatic.isSelected();
            return () -> { service.enable(user, fee, days, percent, from, ref, onIssue); return null; };
        });
    }

    private void decide(boolean posting) {
        var row = previews.getSelectionModel().getSelectedItem();
        var reason = Ui.textField("Lý do miễn lãi");
        String action = posting ? "Ghi vào kỳ " + YearMonth.from(row.today()) : "Miễn lãi";
        confirm(action, row.apartment() + " · BM" + row.source() + " · " + Ui.money(row.amount()),
                posting ? new Label("Tạo khoản phải thu riêng. Không thay đổi nợ gốc.") : new VBox(8, new Label("Lý do miễn"), reason), () -> {
                    String note = reason.getText();
                    return () -> {
                        if (posting) service.post(user, row.source(), row.token());
                        else service.waive(user, row.source(), row.token(), note);
                        return null;
                    };
                });
    }

    private void confirm(String action, String header, Node content, Supplier<Callable<Void>> operation) {
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle("Lãi chậm nộp");
        dialog.setHeaderText(header);
        var save = new ButtonType(action, ButtonBar.ButtonData.OK_DONE);
        var pane = dialog.getDialogPane();
        pane.getButtonTypes().setAll(save, new ButtonType("Hủy", ButtonBar.ButtonData.CANCEL_CLOSE));
        pane.setContent(content);
        pane.lookupButton(save).addEventFilter(ActionEvent.ACTION, e -> {
            e.consume();
            Ui.submitInBackground(dialog, save, "Đang lưu…", operation.get(), ignored -> load(), error -> {
                Ui.error("Không thể lưu thay đổi", error);
                if (error instanceof IllegalStateException) { dialog.close(); load(); }
            });
        });
        dialog.showAndWait();
    }
}
