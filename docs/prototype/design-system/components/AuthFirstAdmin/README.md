# AuthFirstAdmin

Màn thiết lập lần đầu: khi cơ sở dữ liệu chưa có tài khoản nào, ứng dụng yêu cầu tạo tài khoản Ban quản trị đầu tiên.

**Người dùng cung cấp:** họ tên, email, số điện thoại, mật khẩu, nhập lại mật khẩu.

- Cùng bố cục với AuthLogin; nhãn `.bm-pill.is-info.bm-pill--plain` “Thiết lập lần đầu” trên tiêu đề.
- Hai ô ngắn đặt cạnh nhau (`.bm-grid-2`, khe 14px): Email | Số điện thoại, Mật khẩu | Nhập lại mật khẩu. Lỗi hiện ngay dưới ô.
- Nút chính “Tạo tài khoản và bắt đầu” → vào AppShell của Ban quản trị.
- Chỉ xuất hiện một lần; không có liên kết quay lại.
