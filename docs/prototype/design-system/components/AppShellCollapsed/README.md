# AppShellCollapsed

Khung ứng dụng khi người dùng thu gọn sidebar: chỉ còn icon, nội dung có thêm 176px chiều ngang.

- Bật/tắt bằng nút `.bm-sidebar__toggle` (chevrons-left / chevrons-right); ghi nhớ lựa chọn theo tài khoản.
- Mặc định luôn mở rộng. Vai trò Cư dân không có nút thu gọn (menu ngắn, cần chữ rõ).
- Mọi icon bắt buộc có tooltip tên mục khi di chuột/focus, và nhãn truy cập (`title`, `aria-label`, JavaFX `Tooltip`).
- Cấu trúc như AppShell, thêm `.is-collapsed` vào `.bm-app` và `.bm-sidebar`.
