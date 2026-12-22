# AuthForgotPassword

Màn Quên mật khẩu: đặt mật khẩu mới bằng email hoặc số điện thoại đã đăng ký, cùng bố cục với AuthLogin.

**Người dùng cung cấp:** email hoặc số điện thoại, mật khẩu mới, nhập lại mật khẩu mới.

- Đầu form: liên kết “‹ Quay lại đăng nhập” (`.bm-auth__back`).
- Ô Email hoặc số điện thoại: khi khớp một tài khoản, dòng gợi ý dưới ô xác nhận (“Khớp với tài khoản căn A101 · Nguyễn Minh An”); không khớp → lỗi dưới ô “Không tìm thấy tài khoản với thông tin này.”
- Mật khẩu mới có thanh độ mạnh `.bm-strength` (4 vạch; `warning` khi chưa đủ mạnh, `.is-strong` → `success`) và chữ (“Yếu”, “Trung bình”, “Khá mạnh”, “Mạnh”).
- Alert `info` nói rõ: ứng dụng chưa gửi mã xác minh qua email/SMS; xác minh dựa trên thông tin liên hệ đã lưu. Bỏ Alert này khi app có OTP.
- Thành công → quay về AuthLogin kèm Alert `success` “Đã đặt mật khẩu mới. Hãy đăng nhập lại.”
