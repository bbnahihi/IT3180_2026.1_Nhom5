# ChangePasswordDialog

Hộp thoại Đổi mật khẩu, mở từ menu người dùng (UserMenu) ở mọi vai trò; yêu cầu mật khẩu hiện tại.

**Người dùng cung cấp:** mật khẩu hiện tại, mật khẩu mới, nhập lại mật khẩu mới.

- FormDialog rộng 460px: ô vuông `.bm-kpi__chip.is-moon` với icon key + tiêu đề + dòng phụ (email · vai trò).
- Mật khẩu hiện tại sai → viền `danger` và “Mật khẩu hiện tại không đúng.” ngay dưới ô.
- Mật khẩu mới có thanh độ mạnh; nhập lại kiểm tra khi rời ô.
- Chân: “Hủy” (phụ) · “Đổi mật khẩu” (chính). Thành công → đóng hộp thoại, Alert `success` trên trang.
