package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.ResidentNotice;
import com.bluemoon.model.ResidentNotice.EmailAttempt;
import com.bluemoon.model.ResidentNotice.EmailStatus;
import com.bluemoon.model.ResidentNotice.Emergency;
import com.bluemoon.model.ResidentNotice.Kind;
import com.bluemoon.model.ResidentNotice.Schedule;
import com.bluemoon.model.ResidentNotice.Target;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.stage.Window;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.stream.Collectors;

final class ResidentNoticeView extends VBox {
    private static final DateTimeFormatter SENT_AT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private final AppServices services;
    private final AppUser user;
    private final VBox content = new VBox(12);
    private final Label feedback = Ui.label("", "muted");
    private final TableView<ResidentNotice> history = Ui.table();
    private final TableView<EmailAttempt> emailHistory = Ui.table();
    private final TableView<Emergency> emergencies = Ui.table();
    private final ComboBox<BillingPeriod> periods = new ComboBox<>();
    private final ComboBox<String> kinds = new ComboBox<>();
    private final TableView<Target> targets = Ui.table();
    private final CheckBox scheduleEnabled = new CheckBox("Bật nhắc nợ định kỳ");
    private final Spinner<Integer> days = new Spinner<>(1, 30, 7);
    private final Label scheduleStatus = Ui.label("", "muted");

    ResidentNoticeView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        feedback.setWrapText(true);
        feedback.getStyleClass().add("bm-help");
        feedback.visibleProperty().bind(feedback.textProperty().isNotEmpty());
        feedback.managedProperty().bind(feedback.visibleProperty());
        getChildren().addAll(feedback, content);
        VBox.setVgrow(content, Priority.ALWAYS);
        var tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        content.getChildren().add(tabs);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        if (user.role() == Role.RESIDENT) {
            var inbox = new Tab("Thông báo thu phí", historyPane(false));
            tabs.getTabs().add(inbox);
            inbox.setOnSelectionChanged(event -> {
                if (inbox.isSelected()) loadHistory("");
            });
            loadHistory("");
        } else {
            var composer = new Tab("Gửi thông báo", composerPane());
            var sent = new Tab("Lịch sử gửi", historyPane(true));
            var emails = new Tab("Lịch sử email", emailHistoryPane());
            var scheduled = new Tab("Lịch nhắc nợ", schedulePane());
            tabs.getTabs().addAll(composer, sent, emails, scheduled);
            tabs.getSelectionModel().selectedItemProperty().addListener((event, before, selected) -> {
                if (selected == sent) loadHistory("");
                if (selected == emails) loadEmailHistory();
                if (selected == scheduled) loadSchedule();
                if (selected == composer) feedback.setText("");
            });
            run("Đang tải kỳ thu…", () -> services.billing().list(user), available -> {
                periods.getItems().setAll(available);
                periods.getSelectionModel().selectFirst();
                if (available.isEmpty()) feedback.setText("Chưa có kỳ thu.");
                else loadTargets("");
            });
        }
        if (user.role() == Role.ADMIN || user.role() == Role.RESIDENT) {
            var emergency = new Tab("Cảnh báo khẩn cấp", emergencyPane());
            tabs.getTabs().add(emergency);
            emergency.setOnSelectionChanged(event -> {
                if (emergency.isSelected()) loadEmergencies("");
            });
        }
    }

    private Node emergencyPane() {
        var refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> loadEmergencies(""));
        var toolbar = Ui.toolbar(refresh, details(emergencies, Emergency::message));
        emergencies.setPlaceholder(Ui.empty("Chưa có cảnh báo khẩn cấp."));
        emergencies.getColumns().add(Ui.formattedColumn("Thời điểm gửi", 140, 165, e -> e.sentAt(), SENT_AT::format));
        emergencies.getColumns().add(Ui.textColumn("Người gửi", 140, 180, Emergency::sender));
        emergencies.getColumns().add(Ui.textColumn("Nội dung", 240, 520, Emergency::message));
        if (user.role() == Role.RESIDENT) return Ui.tableCard(emergencies, toolbar);

        var message = new TextArea();
        message.setWrapText(true);
        message.setPrefRowCount(3);
        message.setPromptText("Cảnh báo đến tất cả tài khoản cư dân đang hoạt động (tối đa 1.000 ký tự)");
        message.setAccessibleText("Nội dung cảnh báo khẩn cấp");
        var send = Ui.button("Gửi cảnh báo khẩn cấp", true);
        send.disableProperty().bind(message.textProperty().isEmpty());
        send.setOnAction(event -> {
            String text = message.getText().strip();
            if (text.isEmpty() || text.length() > 1000) {
                feedback.setText("Nhập nội dung cảnh báo từ 1 đến 1.000 ký tự.");
                return;
            }
            var confirm = messageDialog(getScene().getWindow(), Alert.AlertType.CONFIRMATION,
                    "Gửi cảnh báo trong ứng dụng đến tất cả cư dân đang hoạt động?", text);
            ((Button) confirm.getDialogPane().lookupButton(ButtonType.OK)).setText("Gửi cảnh báo");
            if (confirm.showAndWait().filter(ButtonType.OK::equals).isEmpty()) return;
            run("Đang gửi cảnh báo…", () -> services.notices().sendEmergency(user, text), count -> {
                message.clear();
                loadEmergencies("Đã gửi cảnh báo đến " + count + " tài khoản cư dân.");
            });
        });
        toolbar.getChildren().add(send);
        return Ui.tableCard(emergencies, message, toolbar);
    }

    private void loadEmergencies(String message) {
        run("Đang tải cảnh báo…", () -> services.notices().emergencies(user), rows -> {
            emergencies.getItems().setAll(rows);
            feedback.setText(message);
        });
    }

    private <T> Button details(TableView<T> table, java.util.function.Function<T, String> body) {
        var button = Ui.button("Xem nội dung", false);
        var selected = table.getSelectionModel().selectedItemProperty();
        button.disableProperty().bind(selected.map(row -> body.apply(row) == null).orElse(true));
        button.setOnAction(event -> messageDialog(getScene().getWindow(), Alert.AlertType.INFORMATION,
                "Nội dung thông báo", body.apply(selected.get())).showAndWait());
        return button;
    }

    static void promptPayment(Window owner, ResidentNotice.PaymentAlert payment, AppServices services, AppUser user) {
        var save = new ButtonType("Tải biên lai PDF");
        var close = new ButtonType("Đã xem", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog = new Alert(Alert.AlertType.INFORMATION, payment.message(), save, close);
        dialog.initOwner(owner);
        dialog.setTitle("Thông báo BlueMoon");
        dialog.setHeaderText("Đã nhận tiền");
        if (dialog.showAndWait().orElse(close) == save) {
            Ui.runInBackground(() -> services.collections().payments(user, "PT-" + payment.paymentId()).stream()
                    .filter(p -> p.id() == payment.paymentId()).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy phiếu thu.")),
                    receipt -> ReceiptExporter.save(owner, receipt), failure -> Ui.error("Không tải được biên lai", failure));
        }
    }

    static void promptEmergency(Window owner, Emergency alert) {
        var dialog = messageDialog(owner, Alert.AlertType.WARNING,
                "Cảnh báo khẩn cấp · " + alert.sender() + " · " + SENT_AT.format(alert.sentAt()), alert.message());
        ((Button) dialog.getDialogPane().lookupButton(ButtonType.OK)).setText("Đã đọc");
        dialog.showAndWait();
    }

    private static Alert messageDialog(Window owner, Alert.AlertType type, String title, String text) {
        var dialog = new Alert(type);
        dialog.initOwner(owner);
        dialog.setTitle("Thông báo BlueMoon");
        dialog.setHeaderText(title);
        var body = new TextArea(text);
        body.setEditable(false);
        body.setWrapText(true);
        body.setPrefRowCount(10);
        body.setPrefColumnCount(52);
        dialog.getDialogPane().setContent(body);
        dialog.setResizable(true);
        return dialog;
    }

    private Node composerPane() {
        periods.setPromptText("Chọn kỳ thu");
        periods.setAccessibleText("Kỳ thu");
        periods.getStyleClass().add("bm-input");
        periods.setCellFactory(ignored -> periodCell());
        periods.setButtonCell(periodCell());
        kinds.getItems().addAll("Thông báo kỳ thu", "Nhắc nợ quá hạn");
        kinds.getSelectionModel().selectFirst();
        kinds.setAccessibleText("Loại thông báo");
        kinds.getStyleClass().add("bm-input");
        var email = new CheckBox("Mô phỏng email");
        email.disableProperty().bind(kinds.getSelectionModel().selectedIndexProperty().isNotEqualTo(0));
        periods.setOnAction(event -> targets.getItems().clear());
        kinds.setOnAction(event -> {
            email.setSelected(false);
            targets.getItems().clear();
        });
        targets.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        targets.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_NEXT_COLUMN);
        targets.setPlaceholder(Ui.empty("Không có căn hộ phù hợp. Hãy kiểm tra kỳ thu hoặc loại thông báo."));
        targets.getColumns().add(Ui.textColumn("Căn hộ", 80, 100, Target::apartmentCode));
        targets.getColumns().add(Ui.textColumn("Người liên hệ", 150, 240, Target::householdName));
        var amount = Ui.<Target>moneyColumn("Số tiền thông báo", Target::amount);
        amount.setPrefWidth(165);
        targets.getColumns().add(amount);
        var load = Ui.button("Tải danh sách", false);
        load.disableProperty().bind(periods.valueProperty().isNull());
        load.setOnAction(event -> loadTargets(""));
        var selectAll = Ui.button("Chọn tất cả", false);
        selectAll.setOnAction(event -> targets.getSelectionModel().selectAll());
        var send = Ui.button("Gửi trong ứng dụng", true);
        send.textProperty().bind(javafx.beans.binding.Bindings.when(email.selectedProperty())
                .then("Gửi thông báo").otherwise("Gửi trong ứng dụng"));
        var selected = targets.getSelectionModel().getSelectedItems();
        send.disableProperty().bind(javafx.beans.binding.Bindings.isEmpty(selected));
        send.setOnAction(event -> {
            var period = periods.getValue();
            var kind = selectedKind();
            var recipients = selected.stream().map(Target::apartmentId).collect(Collectors.toSet());
            boolean withEmail = email.isSelected();
            String details = "Kỳ " + period.label() + " · " + kinds.getValue();
            if (withEmail) details += "\nEmail được mô phỏng và ghi vào lịch sử. Không gửi thư thật.";
            var confirm = new Alert(Alert.AlertType.CONFIRMATION, details);
            confirm.initOwner(getScene().getWindow());
            confirm.setHeaderText("Gửi thông báo trong ứng dụng đến " + recipients.size() + " căn hộ");
            ((Button) confirm.getDialogPane().lookupButton(ButtonType.OK)).setText("Gửi thông báo");
            ((Button) confirm.getDialogPane().lookupButton(ButtonType.CANCEL)).setText("Quay lại");
            if (confirm.showAndWait().filter(ButtonType.OK::equals).isEmpty()) return;
            if (withEmail) {
                run("Đang lưu thông báo và mô phỏng email…",
                        () -> services.notices().simulateFeeEmails(user, period.id(), recipients),
                        result -> loadTargets(result.inApp() + " thông báo mới trong ứng dụng. "
                                + result.queued() + " email đã mô phỏng. "
                                + (result.missingContact() == 0 ? "" : result.missingContact()
                                        + " căn hộ chưa có tài khoản cư dân đang hoạt động có email. ")));
            } else {
                run("Đang gửi thông báo…", () -> services.notices().send(user, period.id(), recipients, kind),
                        count -> loadTargets(count == 0 ? "Không có thông báo mới. " : "Đã gửi đến " + count + " căn hộ. "));
            }
        });
        return Ui.tableCard(targets, Ui.toolbar(periods, kinds, load, selectAll, email, send));
    }

    private void loadTargets(String message) {
        if (periods.getValue() == null) return;
        long periodId = periods.getValue().id();
        Kind kind = selectedKind();
        run("Đang tải căn hộ…", () -> services.notices().targets(user, periodId, kind), rows -> {
            targets.getSelectionModel().clearSelection();
            targets.getItems().setAll(rows);
            feedback.setText(message + rows.size() + " căn hộ phù hợp với kỳ thu và loại thông báo.");
        });
    }

    private Kind selectedKind() {
        return kinds.getSelectionModel().getSelectedIndex() == 0 ? Kind.FEE_NOTICE : Kind.DEBT_REMINDER;
    }

    private Node historyPane(boolean staff) {
        var refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> loadHistory(""));
        history.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        history.setPlaceholder(Ui.empty("Chưa có thông báo."));
        if (staff) history.getColumns().add(Ui.textColumn("Căn hộ", 78, 90, ResidentNotice::apartmentCode));
        history.getColumns().add(Ui.textColumn("Thông báo", 160, 190, notice -> switch (notice.kind()) {
            case FEE_NOTICE -> "Thông báo kỳ thu";
            case DEBT_REMINDER -> "Nhắc nợ quá hạn";
            case PAYMENT_RECEIVED -> "Đã nhận tiền · PT-" + notice.paymentId();
        }));
        history.getColumns().add(Ui.periodColumn("Kỳ thu", 80, 95, ResidentNotice::period));
        var amount = Ui.<ResidentNotice>moneyColumn("Số tiền lúc gửi", ResidentNotice::amount);
        amount.setPrefWidth(140);
        history.getColumns().add(amount);
        history.getColumns().add(Ui.dateColumn("Hạn nộp", 98, 112, notice -> notice.paymentId() == null ? notice.dueOn() : null));
        history.getColumns().add(Ui.formattedColumn("Thời điểm gửi", 130, 145, notice -> notice.sentAt(), SENT_AT::format));
        if (staff) history.getColumns().add(Ui.textColumn("Người gửi", 135, 170,
                notice -> notice.sender() == null ? "Lịch nhắc tự động" : notice.sender()));
        return Ui.tableCard(history, Ui.toolbar(refresh, details(history, ResidentNotice::body)));
    }

    private void loadHistory(String message) {
        run("Đang tải thông báo…", () -> services.notices().list(user), rows -> {
            history.getItems().setAll(rows);
            feedback.setText(message + rows.size() + " thông báo trong ứng dụng.");
        });
    }

    private Node emailHistoryPane() {
        var refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> loadEmailHistory());
        emailHistory.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        emailHistory.setPlaceholder(Ui.empty("Chưa có lịch sử email."));
        emailHistory.getColumns().add(Ui.textColumn("Căn hộ", 78, 82, EmailAttempt::apartmentCode));
        emailHistory.getColumns().add(Ui.periodColumn("Kỳ thu", 75, 80, EmailAttempt::period));
        emailHistory.getColumns().add(Ui.textColumn("Email nhận", 150, 182, EmailAttempt::address));
        emailHistory.getColumns().add(Ui.textColumn("Trạng thái", 195, 205, row -> emailStatus(row.status())));
        emailHistory.getColumns().add(Ui.formattedColumn("Tạo lúc", 120, 128, row -> row.queuedAt(), SENT_AT::format));
        emailHistory.getColumns().add(Ui.formattedColumn("Kết quả lúc", 120, 128,
                EmailAttempt::finishedAt, time -> time == null ? "—" : SENT_AT.format(time)));
        emailHistory.getColumns().add(Ui.textColumn("Người yêu cầu", 118, 125,
                row -> row.sender() == null ? "—" : row.sender()));
        return Ui.tableCard(emailHistory, Ui.toolbar(refresh, details(emailHistory, EmailAttempt::body)));
    }

    private void loadEmailHistory() {
        run("Đang tải lịch sử email…", () -> services.notices().emailHistory(user), rows -> {
            emailHistory.getItems().setAll(rows);
            feedback.setText("");
        });
    }

    private static String emailStatus(EmailStatus status) {
        return switch (status) {
            case QUEUED -> "Đang chờ gửi";
            case SENDING -> "Đang gửi hoặc chưa rõ kết quả";
            case ACCEPTED -> "Máy chủ thư đã nhận";
            case FAILED -> "Gửi thất bại";
            case UNKNOWN -> "Chưa rõ kết quả gửi";
            case SIMULATED -> "Gửi giả lập";
        };
    }

    private Node schedulePane() {
        days.setAccessibleText("Số ngày giữa hai lần nhắc");
        days.getStyleClass().add("bm-input");
        days.setPrefWidth(75);
        var save = Ui.button("Lưu lịch nhắc", true);
        save.setOnAction(event -> {
            boolean enabled = scheduleEnabled.isSelected();
            int interval = days.getValue();
            run("Đang lưu lịch nhắc…", () -> {
                services.notices().configure(user, enabled, interval);
                services.notices().runScheduledReminders();
                return services.notices().schedule(user);
            }, schedule -> {
                showSchedule(schedule);
                feedback.setText("Đã lưu lịch nhắc nợ.");
            });
        });
        var instructions = Ui.label("Khi BlueMoon đang mở, lịch gửi nhắc nợ trong ứng dụng cho các căn hộ quá hạn. "
                + "Mỗi căn hộ nhận tối đa một thông báo nhắc nợ mỗi ngày cho một kỳ.", "bm-help");
        instructions.setWrapText(true);
        VBox box = new VBox(12, instructions, Ui.toolbar(scheduleEnabled, new Label("Nhắc lại sau"), days,
                new Label("ngày"), save), scheduleStatus);
        box.getStyleClass().add("bm-card");
        box.setPadding(new Insets(20));
        return box;
    }

    private void loadSchedule() {
        run("Đang tải lịch nhắc…", () -> services.notices().schedule(user), schedule -> {
            showSchedule(schedule);
            feedback.setText("");
        });
    }

    private void showSchedule(Schedule schedule) {
        scheduleEnabled.setSelected(schedule.enabled());
        days.getValueFactory().setValue(schedule.intervalDays());
        scheduleStatus.setText(schedule.lastRun() == null ? "Lịch chưa chạy lần nào."
                : "Lần chạy gần nhất " + Ui.date(schedule.lastRun()));
    }

    private <T> void run(String progress, Callable<T> work, Consumer<T> done) {
        content.setDisable(true);
        feedback.setText(progress);
        var task = new Task<T>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(event -> {
            content.setDisable(false);
            done.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            content.setDisable(false);
            Throwable failure = task.getException();
            feedback.setText(failure instanceof IllegalArgumentException || failure instanceof SecurityException
                    ? failure.getMessage() : "Không cập nhật được thông báo. Hãy tải lại và thử lại.");
        });
        Thread.startVirtualThread(task);
    }

    private static ListCell<BillingPeriod> periodCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(BillingPeriod period, boolean empty) {
                super.updateItem(period, empty);
                setText(empty || period == null ? null : period.label());
            }
        };
    }

}
