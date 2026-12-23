# Mẫu thiết kế trong BlueMoon

## Singleton cho cấu hình cơ sở dữ liệu

[DatabaseProvider](../../src/main/java/com/bluemoon/config/DatabaseProvider.java) là enum có một giá trị `INSTANCE`. Trong cùng bộ nạp lớp, mọi lời gọi `DatabaseProvider.INSTANCE.getDatabase()` nhận cùng một đối tượng `Database` sau lần khởi tạo thành công đầu tiên. Phương thức `synchronized` bảo vệ thao tác kiểm tra và khởi tạo khi nhiều luồng gọi đồng thời.

[BlueMoonApplication](../../src/main/java/com/bluemoon/ui/BlueMoonApplication.java) lấy cấu hình mặc định khi khởi động và truyền vào `AppServices`. Khi kết nối lại, ứng dụng lấy chính đối tượng đó từ `services.database()`. [WebApp](../../src/main/java/com/bluemoon/web/WebApp.java), trình gửi thư, máy chủ báo cáo và máy chủ khôi phục cũng dùng `DatabaseProvider`. Các tiến trình Java độc lập có bộ nhớ riêng.

[Database.openConnection()](../../src/main/java/com/bluemoon/config/Database.java) mở một kết nối JDBC riêng cho mỗi lần gọi. Nhờ đó giao dịch này có thể đóng kết nối hoặc thay đổi `autoCommit` mà không ảnh hưởng giao dịch khác. Các bài kiểm thử có thể truyền cấu hình tường minh để dùng lược đồ riêng. [DatabaseProviderTest](../../src/test/java/com/bluemoon/config/DatabaseProviderTest.java) kiểm tra 32 lời gọi đồng thời và hai kết nối MySQL độc lập.

## Strategy khi xuất báo cáo

[MonthlyReportView](../../src/main/java/com/bluemoon/ui/MonthlyReportView.java) nhận chiến lược `MonthExport` qua tham số của `exportButton`. Cùng một thao tác lưu báo cáo gọi `export.save(...)`. Hai nút chọn `MonthlyReportExporter::saveWorkbook` hoặc `MonthlyReportExporter::saveMonthlyPdf` để xuất Excel hoặc PDF. Các phương thức nằm trong [MonthlyReportExporter](../../src/main/java/com/bluemoon/ui/MonthlyReportExporter.java).

## Observer khi đổi kỳ thu

Trong [BillingView](../../src/main/java/com/bluemoon/ui/BillingView.java), `month.valueProperty()` và `year.valueProperty()` là các thuộc tính có thể quan sát. Hai listener đăng ký bằng `addListener()` gọi `datesFor()` khi giá trị thay đổi. Màn hình cập nhật ngày phát hành về ngày đầu tháng và hạn nộp về ngày 15 tháng sau. [FeeView](../../src/main/java/com/bluemoon/ui/FeeView.java) cũng dùng listener để cập nhật nhãn đơn giá theo cách tính phí.

[Xem sơ đồ lớp](../diagram/BlueMoon.md#class) · [Wireframe](../wireframe/README.md) · [Prototype](../prototype/README.md)
