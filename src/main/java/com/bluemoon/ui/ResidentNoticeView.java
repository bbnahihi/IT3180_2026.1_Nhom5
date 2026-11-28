package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.ResidentNotice;
import com.bluemoon.model.ResidentNotice.Kind;
import com.bluemoon.model.ResidentNotice.Schedule;
import com.bluemoon.model.ResidentNotice.Target;
import javafx.beans.property.ReadOnlyStringWrapper;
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
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

final class ResidentNoticeView extends VBox {
    private static final DateTimeFormatter SENT_AT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private final AppServices services;
    private final AppUser user;
    private final VBox content = new VBox(12);
    private final Label feedback = Ui.label("", "muted");
    private final TableView<ResidentNotice> history = new TableView<>();
    private final ComboBox<BillingPeriod> periods = new ComboBox<>();
    private final ComboBox<String> kinds = new ComboBox<>();
    private final TableView<Target> targets = new TableView<>();
    private final CheckBox scheduleEnabled = new CheckBox("Bật nhắc nợ định kỳ");
    private final Spinner<Integer> days = new Spinner<>(1, 30, 7);
    private final Label scheduleStatus = Ui.label("", "muted");

    ResidentNoticeView(AppServices services, AppUser user) {
        this.services = services;
        this.user = user;
        setSpacing(18);
        setPadding(new Insets(28, 32, 32, 32));
        getStyleClass().add("page");
        feedback.setWrapText(true);
        getChildren().addAll(Ui.pageHeader("Thông báo thu phí", ""), feedback, content);
        VBox.setVgrow(content, Priority.ALWAYS);
        if (user.role() == Role.RESIDENT) {
            content.getChildren().add(historyPane(false));
            VBox.setVgrow(content.getChildren().getFirst(), Priority.ALWAYS);
            loadHistory("");
        } else {
            var composer = new Tab("Gửi thông báo", composerPane());
            var sent = new Tab("Lịch sử gửi", historyPane(true));
            var scheduled = new Tab("Lịch nhắc nợ", schedulePane());
            var tabs = new TabPane(composer, sent, scheduled);
            tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
            tabs.getSelectionModel().selectedItemProperty().addListener((event, before, selected) -> {
                if (selected == sent) loadHistory("");
                if (selected == scheduled) loadSchedule();
            });
            content.getChildren().add(tabs);
            VBox.setVgrow(tabs, Priority.ALWAYS);
            run("Đang tải kỳ thu…", () -> services.billing().list(user), available -> {
                periods.getItems().setAll(available);
                periods.getSelectionModel().selectFirst();
                if (available.isEmpty()) feedback.setText("Chưa có kỳ thu.");
                else loadTargets("");
            });
        }
    }

    private Node composerPane() {
        periods.setPromptText("Chọn kỳ thu");
        periods.setAccessibleText("Kỳ thu");
        periods.getStyleClass().add("form-field");
        periods.setCellFactory(ignored -> periodCell());
        periods.setButtonCell(periodCell());
        kinds.getItems().addAll("Thông báo kỳ thu", "Nhắc nợ quá hạn");
        kinds.getSelectionModel().selectFirst();
        kinds.setAccessibleText("Loại thông báo");
        kinds.getStyleClass().add("form-field");
        periods.setOnAction(event -> targets.getItems().clear());
        kinds.setOnAction(event -> targets.getItems().clear());
        targets.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        targets.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        targets.setPlaceholder(new Label("Không có căn hộ phù hợp. Hãy kiểm tra kỳ thu hoặc loại thông báo."));
        targets.getColumns().add(column("Căn hộ", Target::apartmentCode));
        targets.getColumns().add(column("Người liên hệ", Target::householdName));
        targets.getColumns().add(column("Số tiền thông báo", target -> Ui.money(target.amount())));
        var load = Ui.button("Tải danh sách", false);
        load.disableProperty().bind(periods.valueProperty().isNull());
        load.setOnAction(event -> loadTargets(""));
        var selectAll = Ui.button("Chọn tất cả", false);
        selectAll.setOnAction(event -> targets.getSelectionModel().selectAll());
        var send = Ui.button("Gửi trong ứng dụng", true);
        var selected = targets.getSelectionModel().getSelectedItems();
        send.disableProperty().bind(javafx.beans.binding.Bindings.isEmpty(selected));
        send.setOnAction(event -> {
            var period = periods.getValue();
            var kind = selectedKind();
            var recipients = selected.stream().map(Target::apartmentId).collect(Collectors.toSet());
            var confirm = new Alert(Alert.AlertType.CONFIRMATION, "Kỳ " + period.label() + " · " + kinds.getValue());
            confirm.initOwner(getScene().getWindow());
            confirm.setHeaderText("Gửi thông báo trong ứng dụng đến " + recipients.size() + " căn hộ?");
            ((Button) confirm.getDialogPane().lookupButton(ButtonType.OK)).setText("Gửi thông báo");
            ((Button) confirm.getDialogPane().lookupButton(ButtonType.CANCEL)).setText("Quay lại");
            if (confirm.showAndWait().filter(ButtonType.OK::equals).isPresent()) {
                run("Đang gửi thông báo…", () -> services.notices().send(user, period.id(), recipients, kind),
                        count -> loadTargets(count == 0 ? "Không có thông báo mới. " : "Đã gửi đến " + count + " căn hộ. "));
            }
        });
        VBox box = new VBox(12, Ui.toolbar(periods, kinds, load, selectAll, send), targets);
        box.setPadding(new Insets(14, 0, 0, 0));
        VBox.setVgrow(targets, Priority.ALWAYS);
        return box;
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
        history.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        history.setPlaceholder(new Label("Chưa có thông báo."));
        if (staff) history.getColumns().add(column("Căn hộ", ResidentNotice::apartmentCode));
        history.getColumns().add(column("Thông báo", notice -> switch (notice.kind()) {
            case FEE_NOTICE -> "Thông báo kỳ thu";
            case DEBT_REMINDER -> "Nhắc nợ quá hạn";
            case PAYMENT_RECEIVED -> "Đã nhận tiền · PT-" + notice.paymentId();
        }));
        history.getColumns().add(column("Kỳ thu", ResidentNotice::period));
        history.getColumns().add(column("Số tiền lúc gửi", notice -> Ui.money(notice.amount())));
        history.getColumns().add(column("Hạn nộp", notice -> notice.paymentId() == null ? Ui.date(notice.dueOn()) : "—"));
        history.getColumns().add(column("Thời điểm gửi", notice -> SENT_AT.format(notice.sentAt())));
        if (staff) history.getColumns().add(column("Người gửi", notice -> notice.sender() == null ? "Lịch nhắc tự động" : notice.sender()));
        VBox box = new VBox(10, Ui.toolbar(refresh), history);
        if (staff) box.setPadding(new Insets(14, 0, 0, 0));
        VBox.setVgrow(history, Priority.ALWAYS);
        return box;
    }

    private void loadHistory(String message) {
        run("Đang tải thông báo…", () -> services.notices().list(user), rows -> {
            history.getItems().setAll(rows);
            feedback.setText(message + rows.size() + " thông báo trong ứng dụng.");
        });
    }

    private Node schedulePane() {
        days.setAccessibleText("Số ngày giữa hai lần nhắc");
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
                + "Mỗi căn hộ nhận tối đa một thông báo nhắc nợ mỗi ngày cho một kỳ.", "muted");
        instructions.setWrapText(true);
        VBox box = new VBox(12, instructions, Ui.toolbar(scheduleEnabled, new Label("Nhắc lại sau"), days,
                new Label("ngày"), save), scheduleStatus);
        box.setPadding(new Insets(16, 0, 0, 0));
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

    private static <T> TableColumn<T, String> column(String title, Function<T, String> value) {
        var column = new TableColumn<T, String>(title);
        column.setCellValueFactory(row -> new ReadOnlyStringWrapper(value.apply(row.getValue())));
        return column;
    }
}
