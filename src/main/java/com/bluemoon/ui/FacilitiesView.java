package com.bluemoon.ui;

import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.config.Database;
import com.bluemoon.dao.FacilitiesRepository.*;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.service.FacilitiesService;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.time.YearMonth;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import static com.bluemoon.model.Domain.Role.*;

public final class FacilitiesView extends VBox {
    private final FacilitiesService service;
    private final AppUser user;

    public FacilitiesView(Database database, AppUser user) {
        super(12);
        if (user == null || (user.role() != ADMIN && user.role() != ACCOUNTANT)) throw new SecurityException();
        this.user = user;
        service = new FacilitiesService(database);
        if (user.role() == ADMIN) {
            var cards = Ui.button("Thẻ ra vào", false);
            var contractors = Ui.button("Nhà thầu", false);
            cards.setOnAction(event -> cards());
            contractors.setOnAction(event -> contractors());
            getChildren().add(Ui.toolbar(cards, contractors));
            cards();
        } else contractors();
    }

    private <T> void run(Callable<T> task, Consumer<T> done) {
        setDisable(true);
        Ui.runInBackground(task, result -> {
            setDisable(false);
            done.accept(result);
        }, error -> {
            setDisable(false);
            Ui.error("Không thể hoàn tất", error instanceof SQLException
                    ? new IllegalStateException("Không thể cập nhật dữ liệu. Hãy làm mới và thử lại.") : error);
        });
    }

    private void cards() {
        getChildren().remove(1, getChildren().size());
        TableView<Card> table = Ui.table();
        table.getColumns().add(Ui.textColumn("Căn hộ", 90, 120, Card::apartment));
        table.getColumns().add(Ui.textColumn("Mã thẻ", 120, 180, Card::code));
        table.getColumns().add(Ui.textColumn("Trạng thái", 120, 160, c -> c.status().label()));
        Ui.fitTableColumns(table);
        var apartment = new ComboBox<Unit>();
        apartment.setPromptText("Căn hộ");
        apartment.setAccessibleText("Căn hộ");
        var code = Ui.textField("Mã thẻ");
        code.setAccessibleText("Mã thẻ");
        var issue = Ui.button("Ghi nhận thẻ", true);
        var refresh = Ui.button("Làm mới", false);
        Runnable load = () -> run(() -> service.cards(user), data -> {
            apartment.getItems().setAll(data.units());
            table.getItems().setAll(data.cards());
        });
        refresh.setOnAction(event -> load.run());
        issue.disableProperty().bind(apartment.valueProperty().isNull());
        issue.setOnAction(event -> {
            long id = apartment.getValue().id();
            String value = code.getText();
            run(() -> { service.issue(user, id, value); return null; }, ignored -> {
                code.clear();
                load.run();
            });
        });
        var actions = Ui.toolbar(Ui.label("Đổi trạng thái thẻ đã chọn", "muted"));
        var selected = table.getSelectionModel().selectedItemProperty();
        for (Status status : Status.values()) {
            var button = Ui.button(status.label(), false);
            button.disableProperty().bind(selected.map(c -> c.status() == status).orElse(true));
            button.setOnAction(event -> {
                var card = selected.get();
                run(() -> { service.changeStatus(user, card.id(), card.status(), status); return null; }, ignored -> load.run());
            });
            actions.getChildren().add(button);
        }
        var note = Ui.label("Chỉ ghi nhận thủ công. Không điều khiển cửa hoặc tự động khóa thẻ khi nợ phí.", "muted");
        note.setWrapText(true);
        getChildren().addAll(note, Ui.tableCard(table, Ui.toolbar(apartment, code, issue, refresh), actions));
        load.run();
    }

    private void contractors() {
        if (user.role() == ADMIN) getChildren().remove(1, getChildren().size());
        TableView<Contractor> contractors = Ui.table();
        contractors.getColumns().add(Ui.textColumn("Nhà thầu", 130, 210, Contractor::name));
        contractors.getColumns().add(Ui.textColumn("Dịch vụ", 120, 180, Contractor::service));
        contractors.getColumns().add(Ui.textColumn("Điện thoại", 110, 130, Contractor::phone));
        contractors.getColumns().add(Ui.moneyColumn("Tổng chi tháng", Contractor::total));
        Ui.fitTableColumns(contractors);
        TableView<Entry> expenses = Ui.table();
        expenses.getColumns().add(Ui.textColumn("Mã chi", 70, 80, e -> Long.toString(e.id())));
        expenses.getColumns().add(Ui.textColumn("Ngày chi", 100, 115, e -> Ui.date(e.date())));
        expenses.getColumns().add(Ui.textColumn("Nội dung", 130, 220, Entry::description));
        expenses.getColumns().add(Ui.moneyColumn("Số tiền", Entry::amount));
        expenses.getColumns().add(Ui.textColumn("Nhà thầu", 130, 210,
                e -> e.contractorId() == null ? "Chưa liên kết" : e.contractor()));
        Ui.fitTableColumns(expenses);
        var period = Ui.textField("yyyy-MM");
        period.setText(YearMonth.now(VIETNAM).toString());
        period.setAccessibleText("Tháng đối soát (yyyy-MM)");
        period.setPrefColumnCount(7);
        var refresh = Ui.button("Xem tháng", false);
        var name = Ui.textField("Tên nhà thầu");
        var work = Ui.textField("Dịch vụ");
        var phone = Ui.textField("Điện thoại (tùy chọn)");
        for (var field : new javafx.scene.control.TextField[]{ name, work, phone }) field.setAccessibleText(field.getPromptText());
        var add = Ui.button("Thêm nhà thầu", true);
        var heading = Ui.label("Đối soát theo nhà thầu", "section-title");
        period.textProperty().addListener((ignored, old, value) -> {
            heading.setText("Đối soát theo nhà thầu");
            contractors.getItems().clear();
            expenses.getItems().clear();
        });
        Runnable load = () -> {
            YearMonth month;
            try { month = YearMonth.parse(period.getText().strip()); }
            catch (java.time.format.DateTimeParseException ex) {
                Ui.error("Tháng không hợp lệ", new IllegalArgumentException("Nhập tháng theo dạng yyyy-MM."));
                return;
            }
            run(() -> service.monthly(user, month), report -> {
                heading.setText("Đối soát tháng %02d/%d".formatted(month.getMonthValue(), month.getYear()));
                contractors.getItems().setAll(report.contractors());
                expenses.getItems().setAll(report.expenses());
            });
        };
        refresh.setOnAction(event -> load.run());
        period.setOnAction(event -> load.run());
        add.setOnAction(event -> {
            String company = name.getText(), job = work.getText(), contact = phone.getText();
            run(() -> { service.addContractor(user, company, job, contact); return null; }, ignored -> {
                name.clear(); work.clear(); phone.clear();
                load.run();
            });
        });
        var actions = Ui.toolbar(Ui.label("Khoản chi trong tháng", "section-title"));
        if (user.role() == ACCOUNTANT) {
            var selected = expenses.getSelectionModel().selectedItemProperty();
            var company = contractors.getSelectionModel().selectedItemProperty();
            var link = Ui.button("Gắn nhà thầu đã chọn", false);
            var unlink = Ui.button("Gỡ liên kết", false);
            link.disableProperty().bind(selected.isNull().or(company.isNull()));
            unlink.disableProperty().bind(selected.map(e -> e.contractorId() == null).orElse(true));
            link.setOnAction(event -> associate(selected.get(), company.get().id(), load));
            unlink.setOnAction(event -> associate(selected.get(), null, load));
            actions.getChildren().addAll(link, unlink);
        }
        getChildren().addAll(Ui.toolbar(heading, period, refresh),
                Ui.tableCard(contractors, Ui.toolbar(name, work, phone, add)), Ui.tableCard(expenses, actions));
        load.run();
    }

    private void associate(Entry entry, Long contractor, Runnable load) {
        run(() -> {
            service.associate(user, YearMonth.from(entry.date()), entry.id(), entry.contractorId(), contractor);
            return null;
        }, ignored -> load.run());
    }
}
