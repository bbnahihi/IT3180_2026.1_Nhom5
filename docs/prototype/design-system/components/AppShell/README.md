# AppShell

Khung ứng dụng của Ban quản trị (đủ 14 mục menu): sidebar `moon-900` bên trái ôm lấy khung nội dung `canvas` bo `radius-xl`; trên cùng khung nội dung là thanh điều hướng ngang (Topbar).

**Cấu trúc:** `.bm.bm-app` > `aside.bm-sidebar` + `main.bm-main` (đệm `space-4` trên, `space-6` ba cạnh còn lại; các khối cách `space-5`). Thứ tự trong `main`: Topbar → PageHeader → nội dung.

**Màn Tổng quan:** Topbar (“Tổng quan / Bảng điều khiển”) → lời chào + kỳ thu → 4 thẻ KpiCard → `.bm-twocol`: bảng “Cần theo dõi” + “Giao dịch gần đây”.

- Thiết kế cho 1366×768 tối thiểu; rộng hơn thì khung nội dung giãn, sidebar giữ `sidebar-width`.
- Sidebar thu gọn: thêm `.is-collapsed` vào `.bm-app` và `.bm-sidebar` → cột `sidebar-width-collapsed` 72px (xem AppShellCollapsed).
- JavaFX: `BorderPane` nền `moon-900`; `left` là sidebar; `center` là `VBox` nền `canvas`, `-fx-background-radius: 24`, `BorderPane.setMargin(content, new Insets(12,12,12,0))`, phần tử đầu là Topbar.
- Các vai trò khác dùng cùng khung với menu và nội dung riêng: xem AppShellAccountant (Kế toán) và AppShellResident (Cư dân).
