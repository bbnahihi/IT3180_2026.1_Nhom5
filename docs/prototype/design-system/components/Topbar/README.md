# Topbar

Thanh điều hướng ngang trên cùng khung nội dung: tên mục đang đứng, ô tìm kiếm, Cài đặt, Thông báo và thẻ người dùng.

**Người dùng cung cấp:** tên nhóm (crumb) và tên trang hiện tại, số thông báo chưa đọc, họ tên + vai trò người dùng.

- `.bm-topbar`: cao `topbar-height`, nền `surface`, viền `border`, bo `radius-lg`, `shadow-card`, đệm trái `space-5`.
- Trái: `.bm-topbar__crumb` (nhóm menu, `caption` `ink-muted`) trên `.bm-topbar__page` (tên mục menu đang chọn, 20/700). Tên trang ở đây là tiêu đề duy nhất của trang — PageHeader bên dưới không lặp lại.
- `.bm-topbar__search`: viên thuốc `surface-sunken` rộng 300px, placeholder “Tìm căn hộ, cư dân…”, phím tắt `Ctrl K`; focus đổi nền `surface` + viền `blue-600` + quầng `blue-100`.
- `.bm-iconbtn` tròn 40px cho Cài đặt (settings) và Thông báo (bell). Số chưa đọc: `.bm-iconbtn__count` nền `danger`; chỉ có điểm mới mà không đếm: `.bm-iconbtn__dot`.
- Vạch ngăn `.bm-topbar__divider`, rồi UserMenu (avatar, tên, nhãn vai trò `.bm-role`).
- Kế toán và Cư dân không thấy nút Cài đặt. Cư dân: ô tìm kiếm ẩn.
- JavaFX: `HBox` `-fx-alignment: CENTER_LEFT; -fx-spacing: 12;` với `Region` giãn (`HBox.setHgrow(spacer, ALWAYS)`) sau tiêu đề.
