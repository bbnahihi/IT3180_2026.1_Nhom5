# AppShellAccountant

Màn Tổng quan của Kế toán (vai trò kế toán): tập trung vào thu tiền hằng ngày — ai còn nợ, hôm nay đã thu được bao nhiêu.

**Khác Ban quản trị:**
- Menu 8 mục, 3 nhóm: TỔNG QUAN: Bảng điều khiển · THU PHÍ: Khoản thu, Hóa đơn dịch vụ, Kỳ thu, Bảng kê phải thu · CÔNG NỢ & THU TIỀN: Công nợ theo hộ (huy hiệu số căn còn nợ), Lịch sử thu, Đóng góp. Không có Cư trú và Hệ thống.
- Ban quản trị thiết lập khoản thu, đơn giá và phát hành kỳ; Kế toán xem các trang Thu phí nhưng không thấy nút Phát hành kỳ thu, Thêm/Sửa khoản thu (ẩn, không làm mờ). Kế toán ghi nhận thanh toán và đóng góp.
- Quyền thật nằm trong code (`AuthorizationTest`, `docs/NGHIEP_VU.md`); nếu khác danh sách trên, làm theo code.
- Topbar không có nút Cài đặt; vẫn có tìm kiếm căn hộ/cư dân.
- KPI: Thu hôm nay · Đã thu kỳ này · Còn phải thu · Tỉ lệ thu.
- Bảng “Cần thu” chỉ gồm căn chưa nộp đủ; nút chính duy nhất “Ghi nhận thanh toán” (mở FormDialog). Nút phụ “Xuất CSV” ở đầu trang.
- Cột phải: “Giao dịch hôm nay” để đối chiếu cuối ngày.
