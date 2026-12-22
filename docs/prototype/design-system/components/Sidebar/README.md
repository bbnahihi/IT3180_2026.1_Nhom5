# Sidebar

Menu trái có cả icon và chữ, chia 5 nhóm có tiêu đề nhỏ; mục đang chọn là tab vàng trăng vát cạnh phải, sát mép trái cửa sổ. Có trạng thái thu gọn chỉ còn icon.

**Người dùng cung cấp:** danh sách nhóm theo vai trò, mục đang chọn, số chờ xử lý (tùy chọn), trạng thái mở rộng/thu gọn.

- Đầu sidebar: logo 34px + “BlueMoon” + nút thu gọn `.bm-sidebar__toggle` (viền `moon-700`).
- Nhóm & mục (Ban quản trị, 14 mục): TỔNG QUAN: Bảng điều khiển · CƯ TRÚ: Căn hộ, Nhân khẩu, Biến động cư trú, Phương tiện, Yêu cầu – phản ánh · THU PHÍ: Khoản thu, Hóa đơn dịch vụ, Kỳ thu, Bảng kê phải thu · CÔNG NỢ & THU TIỀN: Công nợ theo hộ, Lịch sử thu, Đóng góp · HỆ THỐNG: Tài khoản & phân quyền (tách bằng đường kẻ `moon-700`, `.is-sep`).
- Kế toán: 8 mục (AppShellAccountant). Cư dân: 5 mục riêng (AppShellResident). Ẩn hẳn mục không có quyền — không làm mờ. Quyền thật nằm trong code (`AuthorizationTest`); menu phải khớp với nó.
- `.bm-nav__item` cao `nav-item-height`, đệm trái `space-5`, chữ `sidebar-ink`. Nền là lớp `::before` vát 14° (`skewX(-14deg)`), sát mép trái, bo `radius-md` cạnh phải. Hover: nền `moon-800`, chữ `ink-inverse`.
- `.is-active`: nền `gold-400`, chữ và icon `moon-900`, chữ 600 (9,8:1).
- **Thu gọn** (`.is-collapsed`, rộng `sidebar-width-collapsed`): chỉ logo, nút mở rộng, icon. Tiêu đề nhóm thành vạch ngắn `moon-700`; mục đang chọn là ô vàng hình bình hành 44×36 (vát 8°); số chờ xử lý thành chấm `gold-400`. Bắt buộc tooltip `.bm-tooltip` (nền `moon-800`) hiện tên mục.
- Focus bàn phím: viền trong 2px `ink-inverse`.
- JavaFX: hình tab vát dùng `-fx-shape: "M0 0 H200 Q210 0 207 9 L198 36 H0 Z"; -fx-scale-shape: true;` trên nền mục; thu gọn bằng cách đổi `prefWidth` và ẩn `Label` (`setManaged(false)`), thêm `Tooltip` cho mỗi nút.
- Không: nhiều hơn một mục active; tô màu trạng thái lên menu; thu gọn mà không có tooltip.
