package com.bluemoon.ui;

import com.bluemoon.config.Database;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.HouseholdService;
import com.bluemoon.service.HouseholdService.Candidate;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

final class HouseholdView extends VBox {
    private final HouseholdService service;
    private final AppUser user;
    private final boolean admin;
    private final ComboBox<Candidate> people = new ComboBox<>();
    private final TextField phone = Ui.textField("Số điện thoại của thành viên");
    private final PasswordField current = new PasswordField();
    private final CheckBox confirm = new CheckBox("Thu hồi tất cả tài khoản cư dân khác của căn này");
    private final Label status = Ui.label("", "muted");

    HouseholdView(Database database, AppUser user) {
        super(14);
        this.user = user;
        service = new HouseholdService(database);
        admin = user.role() == Role.ADMIN;
        var description = Ui.label(admin
                ? "Chỉ bàn giao cho người cùng hộ đã xác minh số nhận OTP. Tên và điện thoại liên hệ sẽ thay đổi. Các phiên cũ sẽ kết thúc. Giữ công nợ và số dư của căn hộ, không chuyển phiếu thu cũ hoặc dữ liệu khôi phục. Ghi nhận chuyển đi riêng trong Nhân khẩu."
                : "Thành viên có quyền cư dân, xem thông báo, công nợ và phiếu thu chung của hộ hiện tại, kể cả tên người nộp và ghi chú. Yêu cầu và báo chuyển khoản được tách theo tài khoản. Sau khi đối chiếu giấy tờ và xác minh số điện thoại, thành viên có thể dùng Lấy lại mật khẩu nếu có OTP hoặc nhờ quản trị viên chọn Cấp lại mật khẩu. Đăng nhập bằng số điện thoại rồi đổi mật khẩu.", "muted");
        description.setWrapText(true);
        status.setWrapText(true);
        people.setPromptText(admin ? "Chọn căn hộ và người nhận" : "Chọn thành viên");
        people.setMaxWidth(460);
        current.getStyleClass().add("bm-input");
        current.setMaxWidth(460);
        phone.setMaxWidth(460);
        confirm.setWrapText(true);
        getChildren().addAll(description, status);
        field(admin ? "Người nhận bàn giao" : "Thành viên", people);
        if (admin) getChildren().add(confirm);
        else field("Số điện thoại riêng của thành viên", phone);
        field("Mật khẩu hiện tại", current);
        Button save = Ui.button(admin ? "Xác nhận bàn giao" : "Tạo tài khoản phụ", true);
        var incomplete = people.valueProperty().isNull().or(current.textProperty().isEmpty());
        save.disableProperty().bind(incomplete.or(admin ? confirm.selectedProperty().not() : phone.textProperty().isEmpty()));
        save.setOnAction(event -> submit());
        Button refresh = Ui.button("Làm mới", false);
        refresh.setOnAction(event -> load());
        people.valueProperty().addListener((observable, old, value) -> clear());
        getChildren().add(Ui.toolbar(save, refresh));
        load();
    }

    private void field(String name, javafx.scene.control.Control input) {
        var label = new Label(name);
        label.setLabelFor(input);
        getChildren().addAll(label, input);
    }

    private void clear() {
        phone.clear();
        current.clear();
        confirm.setSelected(false);
    }

    private void load() {
        setDisable(true);
        people.getItems().clear();
        clear();
        status.setText("Đang tải danh sách…");
        Ui.runInBackground(() -> service.candidates(user), choices -> {
            people.getItems().setAll(choices);
            status.setText(!choices.isEmpty() ? "" : admin ? "Chưa có thành viên đủ điều kiện nhận bàn giao."
                    : "Chỉ chủ hộ đã xác minh mới được thêm thành viên đang ở cùng hộ, có giấy tờ và chưa có tài khoản.");
            setDisable(false);
        }, this::failed);
    }

    private void submit() {
        var person = people.getValue();
        String password = current.getText();
        String number = phone.getText();
        setDisable(true);
        clear();
        Ui.runInBackground(() -> {
            if (admin) service.handover(user, person.apartmentId(), person.residentId(), password);
            else service.create(user, person.residentId(), number, password);
            return null;
        }, ignored -> {
            load();
            Ui.success("Tài khoản hộ gia đình", admin ? "Đã bàn giao. Chủ hộ mới cần đăng nhập lại bằng tài khoản riêng."
                    : "Đã tạo tài khoản. Thành viên cần gặp quản trị viên để xác minh số điện thoại và nhận hướng dẫn đặt mật khẩu.");
        }, this::failed);
    }

    private void failed(Throwable error) {
        status.setText("Không thể hoàn tất. Vui lòng kiểm tra và thử lại.");
        setDisable(false);
        Ui.error("Tài khoản hộ gia đình", error);
    }
}
