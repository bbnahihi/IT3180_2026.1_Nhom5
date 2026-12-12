package com.bluemoon.ui;

import com.bluemoon.config.Database;
import com.bluemoon.dao.CommunityRepository.Guest;
import com.bluemoon.dao.CommunityRepository.Poll;
import com.bluemoon.dao.CommunityRepository.Rating;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.CommunityService;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

final class CommunityView extends VBox {
    private final CommunityService service;
    private final AppUser user;
    private final boolean admin;
    private final TableView<Poll> polls = Ui.table();
    private final TableView<Guest> guests = Ui.table();
    private final TableView<Rating> ratings = Ui.table();
    private final TabPane tabs = new TabPane();
    private final Label status = Ui.label("", "bm-muted");

    CommunityView(Database database, AppUser user) {
        service = new CommunityService(database);
        this.user = user;
        admin = user.role() == Role.ADMIN;
        configureTables();
        var refresh = button("Làm mới", this::load);
        var add = Ui.button(admin ? "Tạo cuộc bỏ phiếu" : "Đăng ký khách", true);
        add.setOnAction(e -> { if (admin) createPoll(); else registerGuest(); });
        add.visibleProperty().bind(tabs.getSelectionModel().selectedIndexProperty().isEqualTo(admin ? 0 : 1));
        add.managedProperty().bind(add.visibleProperty());
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(tab("Bỏ phiếu", polls, "Mỗi căn hộ có một phiếu. Kết quả chỉ dùng để tham khảo."),
                tab("Khách qua đêm", guests, "Danh sách nội bộ, không thay thế khai báo lưu trú."),
                tab("Đánh giá bảo trì", ratings, "Mỗi yêu cầu bảo trì đã hoàn thành được đánh giá một lần."));
        tabs.getSelectionModel().selectedIndexProperty().addListener((o, old, current) -> load());
        setVgrow(tabs, Priority.ALWAYS);
        setSpacing(10);
        status.setWrapText(true);
        getChildren().addAll(Ui.toolbar(refresh, add, status), tabs);
        load();
    }

    private static Tab tab(String title, TableView<?> table, String hint) {
        Ui.fitTableColumns(table);
        table.setAccessibleText(title);
        return new Tab(title, Ui.tableCard(table, Ui.toolbar(note(hint))));
    }

    private void configureTables() {
        polls.getColumns().add(Ui.textColumn("Câu hỏi", 180, 300, Poll::question));
        polls.getColumns().add(Ui.textColumn("Trạng thái", 150, 180, Poll::statusLabel));
        polls.getColumns().add(Ui.textColumn("Tổng phiếu", 106, 110, p -> Long.toString(p.total())));
        polls.getColumns().add(Ui.actionColumn("Thao tác", p -> new HBox(button(
                !admin && !p.closed() && !p.voted() ? "Bỏ phiếu" : "Kết quả", () -> showPoll(p)))));

        guests.getColumns().add(Ui.textColumn("Căn hộ", 72, 90, Guest::apartment));
        guests.getColumns().add(Ui.textColumn("Họ tên khách", 140, 210, Guest::name));
        guests.getColumns().add(Ui.textColumn("Ngày đến", 112, 124, g -> Ui.date(g.arrival())));
        guests.getColumns().add(Ui.textColumn("Ngày đi", 112, 124, g -> Ui.date(g.departure())));
        guests.getColumns().add(Ui.textColumn("Trạng thái", 110, 132, Guest::statusLabel));
        if (admin) guests.getColumns().add(Ui.actionColumn("Thao tác", g -> g.status().equals("PENDING")
                ? new HBox(button("Xét duyệt", () -> reviewGuest(g))) : null));

        ratings.getColumns().add(Ui.textColumn("Căn hộ", 72, 90, Rating::apartment));
        ratings.getColumns().add(Ui.textColumn("Yêu cầu", 160, 240, r -> "#" + r.requestId() + " · " + r.subject()));
        ratings.getColumns().add(Ui.textColumn("Điểm", 120, 132, r -> r.stars() == null ? "Chưa đánh giá" : r.stars() + "/5"));
        ratings.getColumns().add(Ui.textColumn("Nhận xét", 160, 240, Rating::comment));
        ratings.getColumns().add(Ui.actionColumn("Thao tác", r -> {
            if (r.stars() != null) return new HBox(button("Chi tiết", () -> Ui.info(r.subject(), r.stars() + "/5\n" + r.comment())));
            return admin ? null : new HBox(button("Đánh giá", () -> rate(r)));
        }));
    }

    private void load() {
        switch (tabs.getSelectionModel().getSelectedIndex()) {
            case 0 -> load(polls, () -> service.polls(user));
            case 1 -> load(guests, () -> service.guests(user));
            case 2 -> load(ratings, () -> service.ratings(user));
        }
    }

    private <T> void load(TableView<T> table, Callable<List<T>> fetch) {
        setDisable(true);
        table.getItems().clear();
        status.setText("Đang tải dữ liệu…");
        Ui.runInBackground(fetch, rows -> {
            table.getItems().setAll(rows);
            status.setText("");
            setDisable(false);
        }, error -> {
            status.setText("Không tải được dữ liệu. Bấm Làm mới để thử lại.");
            setDisable(false);
        });
    }

    private void rate(Rating rating) {
        var stars = new ComboBox<Integer>();
        stars.getItems().setAll(1, 2, 3, 4, 5);
        var feedback = area(3);
        dialog("Đánh giá bảo trì", "Gửi đánh giá", () -> {
            int score = stars.getValue() == null ? 0 : stars.getValue();
            String comment = feedback.getText();
            return () -> service.rate(user, rating.requestId(), score, comment);
        }, note(rating.subject()), field("Số sao", stars), field("Nhận xét (tối đa 500 ký tự)", feedback));
    }

    private void registerGuest() {
        var name = Ui.textField("Họ tên khách");
        var arrival = Ui.datePicker(CommunityService.today());
        var departure = Ui.datePicker(arrival.getValue().plusDays(1));
        arrival.setEditable(false);
        departure.setEditable(false);
        dialog("Đăng ký khách qua đêm", "Đăng ký", () -> {
            String guest = name.getText();
            var start = arrival.getValue();
            var end = departure.getValue();
            return () -> service.registerGuest(user, guest, start, end);
        }, field("Họ tên khách", name), field("Ngày đến", arrival), field("Ngày đi", departure));
    }

    private void reviewGuest(Guest guest) {
        var decision = new ComboBox<String>();
        decision.getItems().setAll("Duyệt", "Từ chối");
        dialog("Xét duyệt khách qua đêm", "Xác nhận", () -> {
            int selected = decision.getSelectionModel().getSelectedIndex();
            return () -> {
                if (selected < 0) throw new IllegalArgumentException("Chọn kết quả xét duyệt.");
                service.reviewGuest(user, guest.id(), selected == 0);
            };
        }, note(guest.apartment() + " · " + guest.name() + "\n" + Ui.date(guest.arrival()) + " – " + Ui.date(guest.departure())),
                field("Kết quả", decision));
    }

    private void createPoll() {
        var question = Ui.textField("Câu hỏi");
        var options = area(6);
        dialog("Tạo cuộc bỏ phiếu", "Mở bỏ phiếu", () -> {
            String title = question.getText();
            String choices = options.getText();
            return () -> service.createPoll(user, title, choices);
        }, field("Câu hỏi", question), field("2–8 phương án, mỗi dòng một phương án", options));
    }

    private void showPoll(Poll poll) {
        var group = new ToggleGroup();
        boolean vote = !admin && !poll.closed() && !poll.voted();
        var body = new VBox(10, note(poll.question()));
        for (var option : poll.options()) {
            String label = option.label() + " — " + option.votes() + " phiếu";
            if (vote) {
                var radio = new RadioButton(label);
                radio.setWrapText(true);
                radio.setToggleGroup(group);
                radio.setUserData(option.id());
                body.getChildren().add(radio);
            } else body.getChildren().add(note(label));
        }
        body.getChildren().add(note("Tổng cộng " + poll.total() + " phiếu · " + poll.statusLabel()));
        if (vote) {
            dialog("Bỏ phiếu", "Gửi phiếu", () -> {
                var selected = group.getSelectedToggle();
                long id = selected == null ? 0 : (long) selected.getUserData();
                return () -> service.vote(user, poll.id(), id);
            }, body);
        } else if (admin && !poll.closed()) {
            dialog("Kết quả bỏ phiếu", "Đóng bỏ phiếu", () -> () -> service.closePoll(user, poll.id()), body,
                    note("Sau khi đóng, cư dân không thể gửi thêm phiếu."));
        } else dialog("Kết quả bỏ phiếu", null, null, body);
    }

    @FunctionalInterface private interface Save { void run() throws SQLException; }

    private void dialog(String title, String action, Supplier<Save> capture, Node... content) {
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(getScene().getWindow());
        dialog.setTitle(title);
        var pane = dialog.getDialogPane();
        var scroll = new ScrollPane(new VBox(12, content));
        scroll.setFitToWidth(true);
        scroll.setMaxHeight(400);
        pane.setPrefWidth(480);
        pane.setContent(scroll);
        var cancel = new ButtonType(action == null ? "Đóng" : "Hủy", ButtonBar.ButtonData.CANCEL_CLOSE);
        pane.getButtonTypes().add(cancel);
        if (capture != null) {
            var submit = new ButtonType(action, ButtonBar.ButtonData.OK_DONE);
            pane.getButtonTypes().add(submit);
            pane.lookupButton(submit).addEventFilter(ActionEvent.ACTION, event -> {
                event.consume();
                Save save = capture.get();
                Ui.submitInBackground(dialog, submit, "Đang lưu…", () -> { save.run(); return null; },
                        ignored -> load(), error -> Ui.error("Không thể lưu", error instanceof SQLException
                                ? new IllegalStateException("Kiểm tra kết nối và thử lại.") : error));
            });
        }
        dialog.showAndWait();
    }

    private static Button button(String label, Runnable action) {
        var button = Ui.button(label, false);
        button.setOnAction(event -> action.run());
        return button;
    }

    private static Label note(String text) {
        var label = Ui.label(text, "bm-muted");
        label.setWrapText(true);
        return label;
    }

    private static VBox field(String title, Control input) {
        var label = new Label(title);
        label.setLabelFor(input);
        input.setAccessibleText(title);
        input.setMaxWidth(Double.MAX_VALUE);
        return new VBox(4, label, input);
    }

    private static TextArea area(int rows) {
        var area = new TextArea();
        area.setPrefRowCount(rows);
        area.setWrapText(true);
        area.getStyleClass().add("bm-input");
        return area;
    }
}
