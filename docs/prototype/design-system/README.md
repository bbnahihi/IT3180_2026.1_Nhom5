**BlueMoon – Thu phí rõ ràng, quản lý nhẹ nhàng.**

Phần mềm desktop (JavaFX) quản lý hộ khẩu, nhân khẩu và thu phí cho Ban quản trị chung cư BlueMoon. Giao diện phải đáng tin như phần mềm tài chính nhưng mềm mại, thân thiện: nền sáng, bo góc lớn, một màu xanh chính, một chút vàng trăng làm dấu ấn.

## Nguyên tắc

1. **Số liệu là nhân vật chính.** Mọi số tiền dùng kiểu `money` / `kpi-number` (IBM Plex Sans, chữ số đều độ rộng), căn phải trong cột, định dạng `10.905.500 ₫` — dấu chấm phân cách nghìn, dấu phẩy thập phân (`77,1%`), một khoảng trắng trước `₫`.
2. **Một nút chính mỗi trang.** Hành động quan trọng nhất (Ghi nhận thanh toán, Phát hành kỳ thu…) là nút `blue-600` nền đặc; mọi nút khác là nút phụ dạng viền hoặc nút ẩn.
3. **Trạng thái luôn có chữ.** Màu không đứng một mình: nhãn viên thuốc luôn ghi “Đã thanh toán”, “Thu một phần”, “Chưa thu”, “Nộp thừa”.
4. **Phẳng và nhẹ.** Chỉ màu, viền 1px, bo góc và bóng đổ rất nhẹ (`shadow-card`). Không gradient, không kính mờ, không ảnh người thật, không minh họa 3D, không emoji.
5. **Vừa màn 1366×768.** Sidebar `sidebar-width` 248px (thu gọn `sidebar-width-collapsed` 72px), 14 mục menu cao `nav-item-height` 36px vừa khít; thanh điều hướng `topbar-height` 60px; khung nội dung đệm `space-6`.

## Giọng văn

- Tiếng Việt có dấu đầy đủ, câu ngắn, xưng hô trung tính. Lời chào dùng tên gọi: “Chào buổi sáng, Minh”.
- Viết hoa chữ cái đầu câu, không viết HOA toàn bộ. Ngoại lệ duy nhất: tiêu đề nhóm menu dùng `overline` (TỔNG QUAN · CƯ TRÚ · THU PHÍ · CÔNG NỢ & THU TIỀN · HỆ THỐNG).
- Nút là động từ + đối tượng: “Ghi nhận thanh toán”, “Xuất CSV”, “In thông báo phí”. Hộp thoại xác nhận: “Ghi nhận”, “Hủy”.
- Thông báo lỗi nói điều cần sửa, đặt ngay dưới ô nhập: “Số tiền thu phải lớn hơn 0 ₫.”
- Ngày `dd/MM/yyyy` (04/12/2026), kỳ thu “Kỳ thu tháng 12/2026” hoặc gọn “Kỳ 12/2026”, mã căn hộ đúng như trong hệ thống (`A101`). Số điện thoại tách nhóm khi hiển thị: `0901 000 003`.

## Màu sắc

- **Khung ứng dụng:** sidebar nền `moon-900`, chữ menu `sidebar-ink`, tiêu đề nhóm `sidebar-label`, di chuột `moon-800`, mục đang chọn nền `gold-400` chữ `moon-900`. Thanh điều hướng trên cùng nền `surface`. Khung nội dung `canvas` bo `radius-xl`, cách mép sidebar `space-3`.
- **Bề mặt:** thẻ/bảng/hộp thoại `surface` + viền `border` + `shadow-card`. Hàng tiêu đề bảng, ô tìm kiếm `surface-sunken`.
- **Chữ:** `ink` cho nội dung, `ink-muted` cho nhãn và chữ phụ, `ink-subtle` chỉ cho placeholder/thời gian. Chữ trên nền màu đậm dùng `ink-inverse`.
- **Màu chính `blue-600`:** nút chính, liên kết, focus, thanh tiến độ. Hover `blue-700`, nhấn `blue-800`. Nền nhạt `blue-50` cho hàng bảng đang chọn và nhãn vai trò.
- **Vàng trăng `gold-400`:** nền tab menu đang chọn (chữ `moon-900` trên nó), ngôi sao logo, chấm trên menu thu gọn, chấm ở trạng thái trống. Không làm chữ trên nền sáng, không làm trạng thái.
- **Trạng thái thu phí** (nền nhạt, chữ đậm màu):

| Trạng thái | Nền | Chữ |
| --- | --- | --- |
| Đã thanh toán · thành công | `success-bg` | `success` |
| Thu một phần · cảnh báo | `warning-bg` | `warning` |
| Chưa thu · lỗi | `danger-bg` | `danger` |
| Nộp thừa · thông tin | `info-bg` | `info` |

- **Avatar pastel:** 7 cặp `avatar-<tên>-bg` / `avatar-<tên>-ink` (blue, peach, mint, lilac, butter, aqua, rose). Chọn theo `hash(mã) % 7` để cùng một căn hộ/cư dân luôn cùng màu.
- Mọi cặp chữ/nền đã kiểm ≥4,5:1; viền điều khiển `border-strong` ≥3:1.

## Chữ

- **Be Vietnam Pro** (`--font-sans`) cho toàn bộ giao diện — thiết kế riêng cho tiếng Việt, dấu xếp chồng (ầ, ữ, ợ) không lệch, không va dòng trên. Tiêu đề 700 có cá tính, nội dung 400/500.
- **IBM Plex Sans** (`--font-num`) cho số tiền và số liệu: chữ số mặc định đều độ rộng nên cột tiền thẳng hàng mà không cần `font-feature-settings` — điều JavaFX CSS không hỗ trợ.
- Thang chữ: `display` 28 · `heading-1` 22 · `heading-2` 18 · `heading-3` 15 · `body` 14 · `label` 13 · `caption` 12 · `overline` 11. Vai trò Cư dân dùng `body-lg` 16 và nút `control-height-lg` 44px.
- File font nằm trong `fonts/` (woff2, bộ latin + vietnamese). Bản JavaFX cần TTF cùng họ: tải Be Vietnam Pro và IBM Plex Sans từ Google Fonts, nạp bằng `Font.loadFont()` trước khi áp stylesheet.

## Bố cục

- Lưới ứng dụng: `sidebar-width` + phần còn lại. Nền cửa sổ `moon-900`; khung nội dung `canvas` bo `radius-xl`, đệm `space-6`.
- Trên cùng khung nội dung là **thanh điều hướng ngang** (Topbar): nhóm + tên mục đang đứng, ô tìm kiếm, Cài đặt, Thông báo, thẻ người dùng. Đây là nơi duy nhất hiện tên trang.
- Dưới Topbar: Tổng quan có lời chào `display` + chip kỳ thu; các trang khác có dòng thông tin + nút (một nút chính).
- Ba vai trò dùng chung khung nhưng menu và trang Tổng quan khác nhau: Ban quản trị (14 mục, AppShell), Kế toán (8 mục, AppShellAccountant), Cư dân — vai trò `RESIDENT` (5 mục, chữ lớn `body-lg`, AppShellResident). Mục không có quyền thì ẩn hẳn; quyền thật lấy theo code.
- Sidebar có hai trạng thái: mở rộng (mặc định) và thu gọn chỉ icon (bắt buộc tooltip). Người dùng tự bật bằng nút ở đầu sidebar.
- Màn xác thực (Đăng nhập, Quên mật khẩu, Tạo quản trị đầu tiên): chia đôi — panel thương hiệu `moon-900` bo `radius-xl` bên trái, form trên `surface` bên phải. Đăng nhập bằng email hoặc số điện thoại; tài khoản do Ban quản trị cấp, không có đăng ký tự do, không đăng nhập qua mạng xã hội.
- Hàng KPI 4 cột cách `space-4`; dưới là bảng (≈2/3) và Giao dịch gần đây (≈1/3).
- Khoảng cách theo bậc `space-*` (4 · 8 · 12 · 16 · 20 · 24 · 32 · 40).

## Hình khối

- Bo góc: `radius-md` 10px cho điều khiển, `radius-lg` 16px cho thẻ/bảng/hộp thoại, `radius-xl` 24px cho khung nội dung, `radius-pill` cho nhãn, avatar, tiến độ.
- **Dấu ấn BlueMoon — tab vàng trăng vát:** mục menu đang chọn là tab `gold-400` sát mép trái cửa sổ, cạnh phải vát 14° và bo `radius-md`, chữ/icon `moon-900`. Khi thu gọn, tab thành ô hình bình hành vát 8°.
- Bóng đổ chỉ ba mức: `shadow-card`, `shadow-popover`, `shadow-dialog` (giá trị JavaFX `dropshadow(...)` ghi trong token).
- Focus: viền liền 2px `focus-ring` cách 2px; ô nhập focus đổi viền `blue-600` + quầng 3px `blue-100`.

## Icon

- Bộ **Feather** (nét 1,75px, đầu tròn), 18px trong menu, 16px trong nút. Trong JavaFX dùng Ikonli (`ikonli-feather-pack`), tô màu bằng `-fx-icon-color`.
- 39 icon đang dùng nằm trong nhóm tài nguyên Icons (màu `ink`); tên file = tên Feather. Menu: grid, home, users, repeat, truck, message-square, tag, zap, calendar, file-text, book-open, clock, heart, shield.
- Không dùng emoji, không icon nhiều màu. Xu hướng KPI dùng ký tự ▲ / ▼.

## Logo

- Hình trăng khuyết ôm tòa nhà, hai ngôi sao. `assets/Logos/bluemoon-mark-tile.svg` (ô `moon-900`, nét trắng, sao `gold-400`) cho icon ứng dụng, màn đăng nhập. `bluemoon-mark-on-dark.svg` cho sidebar. `bluemoon-mark-on-light.svg` (nét `moon-900`, sao `blue-600`) cho nền sáng, phiếu in.
- Cụm logo: hình 36px + chữ “BlueMoon” Be Vietnam Pro 700 18px, cách 10px. Không kéo giãn, không đổi màu khác ba phiên bản trên.

## Ánh xạ sang JavaFX CSS

| Web (bundle.css) | JavaFX |
| --- | --- |
| `background: var(--blue-600)` | `-fx-background-color: #2B56D9;` (khai báo màu tại `.root { blue-600: #2B56D9; }` rồi dùng `-fx-background-color: blue-600;`) |
| `border-radius: 10px` | `-fx-background-radius: 10; -fx-border-radius: 10;` |
| Tab menu vát | `-fx-shape: "M0 0 H200 Q210 0 207 9 L198 36 H0 Z"; -fx-scale-shape: true;` |
| `box-shadow` | `-fx-effect: dropshadow(gaussian, …)` (giá trị trong usage của token) |
| Hàng bảng hover / chọn | `.table-row-cell:hover` → `canvas`; `:selected` → `blue-50` |
| Cột tiền | `.money-column { -fx-alignment: CENTER-RIGHT; -fx-font-family: "IBM Plex Sans"; }` |
| Quầng focus ô nhập | `-fx-background-color: blue-100, blue-600, surface; -fx-background-insets: -3, 0, 1;` |
