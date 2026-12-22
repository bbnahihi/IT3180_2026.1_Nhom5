# BlueMoon — Bàn giao giao diện mới (Design System → app JavaFX)

Tài liệu này dành cho dev và Claude Code. Mục tiêu: **thay giao diện cũ của app BlueMoon bằng giao diện mới**, giữ nguyên toàn bộ nghiệp vụ.

Gói bàn giao được lưu tại [docs/prototype](README.md). Các đường dẫn đến tài nguyên dưới đây tính từ thư mục này. Đối chiếu hành vi và quyền hiện hành trong [tài liệu triển khai giao diện](../guides/BLUEMOON_DESIGN.md).

---

## 0. Quy tắc bắt buộc

1. **Chỉ đổi giao diện**: FXML/code dựng giao diện, CSS, icon, font, chữ hiển thị. **Không** sửa logic tính tiền, truy vấn SQL, schema, phân quyền, service, test.
2. **Quyền lấy theo code, không theo thiết kế.** Menu của từng vai trò trong thiết kế phải khớp với quy tắc phân quyền hiện có (`AuthorizationTest`, `docs/NGHIEP_VU.md`). Nếu khác nhau → làm theo code và ghi lại chỗ lệch.
3. Mục không có quyền thì **ẩn hẳn** (không làm mờ).
4. Mỗi trang chỉ **một nút chính** (`bm-primary`).
5. Sau mỗi bước, chạy lại test không cần MySQL:
   `.\mvnw.cmd "-Dtest=AuthorizationTest,BillingRulesTest,ResidenceChangeServiceTest,CsvExporterTest,FeeNoticePrinterTest,DemoDataSqlTest" test`
6. Làm từng bước nhỏ, **mỗi bước một commit**, chạy `.\mvnw.cmd javafx:run` và so với ảnh trong `screens/`.

---

## 1. Nội dung gói

| Thư mục / file | Là gì | Dùng thế nào |
| --- | --- | --- |
| `HANDOFF.md` | Tài liệu này | Đọc trước |
| `javafx/bluemoon.css` | Stylesheet JavaFX dịch sẵn từ Design System | Chép vào `src/main/resources/css/` |
| `javafx/BlueMoonTheme.java` | Mẫu nạp font + stylesheet, định dạng tiền, màu avatar | Chép vào package UI, sửa tên package |
| `fonts/*.ttf` | Be Vietnam Pro (400/500/600/700), IBM Plex Sans (500/600) + giấy phép OFL | Chép vào `src/main/resources/fonts/` |
| `icons/*.svg` | 49 icon Feather đang dùng (MIT) | Tham chiếu tên icon; trong app dùng Ikonli (mục 3) |
| `logo/*.svg` | Logo 3 phiên bản | Đổi sang PNG 2× nếu app chưa hỗ trợ SVG (mục 3) |
| `screens/*.png` | Ảnh chụp thiết kế (2×) | Đích để so sánh |
| `design-system/README.md` | Quy chuẩn thương hiệu: màu, chữ, bố cục, giọng văn | Nguồn quy tắc |
| `design-system/tokens.json` | Mọi giá trị màu/chữ/khoảng cách/bo góc | Nguồn giá trị |
| `design-system/components/*/README.md` | Hướng dẫn từng thành phần và màn hình | Đọc khi làm thành phần đó |
| `web-reference/` | Bản HTML/CSS gốc — mở `web-reference/index.html` bằng trình duyệt | Xem chi tiết, đo kích thước |

---

## 2. Tóm tắt thiết kế

- **Khung ứng dụng**: cửa sổ nền xanh đêm `#0E1838`; sidebar trái 248px (thu gọn 72px); khung nội dung sáng `#F4F6FB` bo góc 24, cách mép 12px; trên cùng là **thanh điều hướng ngang** (tên trang, tìm kiếm, cài đặt, thông báo, người dùng).
- **Menu**: có icon + chữ, chia nhóm có tiêu đề nhỏ. Mục đang chọn = **tab vàng trăng `#F5B83D`, cạnh phải vát**, chữ xanh đêm.
- **Màu chính** `#2B56D9`; trạng thái thu phí: Đã thanh toán (xanh lá), Thu một phần (cam), Chưa thu (đỏ), Nộp thừa / số dư nộp trước (xanh dương) — luôn có chữ.
- **Chữ**: Be Vietnam Pro cho giao diện; **IBM Plex Sans cho số tiền** (chữ số đều độ rộng — JavaFX không hỗ trợ `font-feature-settings`).
- **Số tiền**: `10.905.500 ₫`, căn phải trong bảng. Ngày `dd/MM/yyyy`. Mã căn đúng như dữ liệu (`A101`).
- **Màn hình chuẩn 1366×768**: mọi màn Tổng quan vừa khít không cuộn.

---

## 3. Cài đặt nền tảng (bước 1 — một commit)

1. Chép `fonts/*.ttf` → `src/main/resources/fonts/`, `javafx/bluemoon.css` → `src/main/resources/css/`.
2. Thêm `BlueMoonTheme` (hoặc tích hợp vào lớp khởi tạo hiện có). Gọi `BlueMoonTheme.apply(scene)` cho **mọi** Scene/Stage (cửa sổ chính, hộp thoại, cửa sổ in thông báo nếu có).
3. **Kiểm tra tên font**: lần chạy đầu, console in `family="..."` cho từng file. `bluemoon.css` đang dùng:
   `Be Vietnam Pro`, `Be Vietnam Pro Medium`, `Be Vietnam Pro SemiBold`, `IBM Plex Sans Medm`, `IBM Plex Sans SmBld`.
   Nếu tên in ra khác → tìm-thay trong `bluemoon.css`.
4. **Icon**: thêm Ikonli vào `pom.xml` (`org.kordamp.ikonli:ikonli-javafx` và `org.kordamp.ikonli:ikonli-feather-pack`, cùng một phiên bản mới nhất ổn định) và `requires org.kordamp.ikonli.javafx; requires org.kordamp.ikonli.feather;` nếu có `module-info.java`. Tạo icon: `new FontIcon("fth-home")` — tên = `fth-` + tên file trong `icons/`. Màu/size đã có trong CSS (`.ikonli-font-icon`). Nếu không muốn thêm thư viện: dùng `SVGPath` + `setStroke`, lấy path từ `icons/*.svg`.
5. **Logo**: JavaFX `Image` không đọc SVG. Xuất `logo/bluemoon-mark-on-dark.svg` và `bluemoon-mark-tile.svg` sang PNG 2× (68×68 và 256×256) bằng bất kỳ công cụ nào (Inkscape, trình duyệt), hoặc dùng `SVGPath` với các path trong file.
6. Chạy app: giao diện cũ sẽ đã đổi font và màu cơ bản (Modena được trỏ sang màu BlueMoon trong `.root`). Chưa cần đẹp — chỉ cần không vỡ.

---

## 4. Ánh xạ thành phần → JavaFX

| Thiết kế (README) | Node JavaFX | Style class |
| --- | --- | --- |
| AppShell | `BorderPane` (left = sidebar, center = `VBox` nội dung) | `bm-app`, nội dung `bm-main` |
| Sidebar | `VBox` > brand `HBox` + các nhóm (`Label` + `ToggleButton` trong 1 `ToggleGroup`) | `bm-sidebar` (+`bm-collapsed`), `bm-brand`, `bm-brand-name`, `bm-sidebar-toggle`, `bm-nav-label`, `bm-nav-item`, `bm-nav-badge`, `bm-nav-separator` |
| Sidebar thu gọn | Thêm `bm-collapsed` vào sidebar, `ContentDisplay.GRAPHIC_ONLY`, **`Tooltip` cho mọi mục** | `bm-nav-dot` thay badge |
| Topbar | `HBox` (VBox tiêu đề + Region giãn + search + nút + divider + `MenuButton`) | `bm-topbar`, `bm-topbar-crumb`, `bm-topbar-title`, `bm-topbar-search`, `bm-icon-button`, `bm-count-badge`, `bm-topbar-divider`, `bm-user-card`, `bm-user-name`, `bm-role-tag` |
| UserMenu | `MenuButton` items: Đổi mật khẩu, Đăng xuất (`bm-danger`) | `context-menu` đã style sẵn |
| PageHeader | `HBox` | `bm-pagehead`, `bm-display`, `bm-period-chip` |
| Button | `Button` | `bm-btn` + `bm-primary` / `bm-secondary` / `bm-ghost` / `bm-danger`, cỡ `bm-sm` / `bm-lg`, `bm-icon-only`, `bm-block` |
| StatusPill | `Label` (graphic `Circle(3)` class `bm-pill-dot`) | `bm-pill` + `paid` / `partial` / `unpaid` / `over` (hoặc `success`/`warning`/`danger`/`info`) |
| Avatar | `Label` chữ cái tắt | `bm-avatar` + màu (`BlueMoonTheme.avatarColor`) + `apt` cho căn hộ, cỡ `sm`/`lg`/`xl` |
| KpiCard | `VBox` | `bm-card` `bm-kpi`, `bm-kpi-label`, `bm-kpi-value`, `bm-kpi-unit`, `bm-kpi-chip` (+`success`/`danger`/`moon`), `bm-trend good|bad`, `ProgressBar` `bm-progress` |
| DataTable | `VBox.bm-card` > `HBox.bm-toolbar` + `TableView.bm-table` + `HBox.bm-pager` | cột tiền: `column.getStyleClass().add("money")`; ô còn nợ thêm `debt`; tìm kiếm `bm-search`; `bm-count-tag`; trang `bm-page` (+`current`/`nav`) |
| EmptyState | `TableView.setPlaceholder(VBox.bm-empty)` | `bm-empty`, `bm-empty-art` |
| TextField | `VBox.bm-field` > `Label.bm-field-label` + control + `Label.bm-help` / `Label.bm-error-text` | control: `bm-input` (+`money`, `error`) |
| FormDialog, ChangePasswordDialog | Stage modal: `StackPane.bm-scrim` > `VBox.bm-dialog` (hoặc `Dialog` — đã có style `.dialog-pane`) | `bm-dialog-head`, `bm-dialog-title`, `bm-dialog-sub`, `bm-dialog-body`, `bm-dialog-foot`, `bm-summary`, `bm-segment` |
| Alert | `HBox` icon + VBox | `bm-alert` + `success`/`warning`/`danger` (mặc định info), `bm-alert-title`, `bm-alert-text` |
| Auth screens | `HBox.bm-auth` hai nửa bằng nhau | `bm-auth-brand`, `bm-auth-headline` (+`TextFlow` với `bm-auth-headline-accent`), `bm-auth-lead`, `bm-auth-dot`, `bm-auth-panel`, `bm-auth-form`, `bm-auth-title`, `bm-auth-foot`, mật khẩu `bm-strength` |
| Vai trò Cư dân | thêm `bm-resident` vào root của cửa sổ chính | chữ 16px, mục menu và nút 44px |

**Không làm được bằng JavaFX CSS** (đã xử lý sẵn hoặc cần code): letter-spacing (bỏ qua), viết HOA tiêu đề nhóm menu (viết hoa chuỗi trong code), tooltip ở sidebar thu gọn (bắt buộc thêm bằng code), chấm số lượng chồng lên icon (dùng `StackPane`), hình tab vát (đã dùng `-fx-shape`).

---

## 5. Menu theo vai trò

Đối chiếu với `AuthorizationTest` trước khi làm. Tên trang trên thanh điều hướng = tên mục menu; dòng nhỏ phía trên = tên nhóm.

**Ban quản trị (`admin@bluemoon.vn`) — 14 mục** (`screens/AppShell.png`)
- TỔNG QUAN: Bảng điều khiển
- CƯ TRÚ: Căn hộ · Nhân khẩu · Biến động cư trú · Phương tiện · Yêu cầu – phản ánh
- THU PHÍ: Khoản thu · Hóa đơn dịch vụ · Kỳ thu · Bảng kê phải thu
- CÔNG NỢ & THU TIỀN: Công nợ theo hộ · Lịch sử thu · Đóng góp
- HỆ THỐNG: Tài khoản & phân quyền
- “Ghi nhận thanh toán” là **nút chính mở hộp thoại**, không phải mục menu.

**Kế toán (`ngan@bluemoon.vn`) — 8 mục** (`screens/AppShellAccountant.png`)
- TỔNG QUAN: Bảng điều khiển · THU PHÍ (chỉ xem; ẩn Phát hành kỳ thu, Thêm/Sửa khoản thu) · CÔNG NỢ & THU TIỀN
- Không có nút Cài đặt trên thanh điều hướng.

**Cư dân / RESIDENT (`minhan@gmail.com`, căn A101) — 5 mục** (`screens/AppShellResident.png`)
- CĂN HỘ CỦA TÔI: Tổng quan · Thông tin hộ (căn hộ + nhân khẩu trong hộ) · Phí & công nợ (bảng kê, công nợ của hộ) · Lịch sử nộp tiền
- HỖ TRỢ: Yêu cầu của tôi (xem + gửi yêu cầu mới)
- Không tìm kiếm, không Cài đặt, không nút thu gọn sidebar. Root có class `bm-resident`.
- Thẻ “Phí tháng …”: thông tin chuyển khoản lấy từ `BLUEMOON_BANK_NAME`, `BLUEMOON_BANK_ACCOUNT`, `BLUEMOON_BANK_HOLDER`; nội dung chuyển khoản = mã căn + kỳ (ví dụ `A101 T12`). Thiếu biến → Alert `warning` “Liên hệ Ban quản trị để biết thông tin chuyển khoản.”

Mọi vai trò: menu người dùng có **Đổi mật khẩu** (yêu cầu mật khẩu hiện tại — `screens/ChangePasswordDialog.png`) và **Đăng xuất**.

---

## 6. Màn xác thực

- **Đăng nhập** (`screens/AuthLogin.png`): một ô “Email hoặc số điện thoại” + mật khẩu (nút hiện/ẩn) + “Ghi nhớ đăng nhập” + “Quên mật khẩu?”. **Không có đăng ký**, không đăng nhập qua Google/Facebook. Giữ nguyên logic đăng nhập hiện tại; chỉ thay giao diện. Nếu app chưa có “Ghi nhớ đăng nhập” → bỏ checkbox, không thêm chức năng mới.
- **Quên mật khẩu** (`screens/AuthForgotPassword.png`): email/SĐT + mật khẩu mới + nhập lại; Alert thông tin “chưa gửi mã xác minh qua email/SMS” (đúng với README hiện tại). Dùng lại luồng đặt lại mật khẩu đang có.
- **Tạo quản trị đầu tiên** (`screens/AuthFirstAdmin.png`): hiển thị khi database chưa có tài khoản — dùng lại luồng hiện có, chỉ thay giao diện. Các trường thiết kế (họ tên, email, SĐT, mật khẩu) chỉ là gợi ý: **giữ đúng các trường mà code hiện yêu cầu**.
- Lỗi đăng nhập: Alert `danger` chung chung, không nói sai trường nào.

---

## 7. Thứ tự thực hiện (mỗi dòng một commit)

1. Nền tảng: font, CSS, Ikonli, logo (mục 3).
2. Khung ứng dụng: `bm-app`, sidebar (mở rộng + thu gọn, ghi nhớ trạng thái), thanh điều hướng, menu người dùng, ẩn/hiện mục theo vai trò.
3. Thành phần dùng chung: nút, ô nhập + báo lỗi dưới ô, nhãn trạng thái, avatar, Alert, hộp thoại, bảng (`bm-table` + cột tiền + phân trang + trạng thái trống).
4. Màn đăng nhập, quên mật khẩu, tạo quản trị đầu tiên, đổi mật khẩu.
5. Tổng quan của 3 vai trò.
6. Các màn còn lại, theo nhóm menu: Cư trú → Thu phí → Công nợ & thu tiền → Hệ thống → các màn của Cư dân. Áp cùng mẫu: thanh điều hướng → PageHeader (thông tin + nút) → `bm-card` chứa bảng/biểu mẫu.
7. Thông báo phí khi in (`FeeNoticePrinter`): chỉ đổi font/màu nếu đơn giản; không đổi nội dung chứng từ.
8. Cập nhật `docs/images/tong-quan.png` bằng ảnh chụp app mới.

---

## 8. Kiểm tra trước khi merge

- [ ] Chạy ở cửa sổ **1366×768**: Tổng quan của 3 vai trò không cuộn, sidebar thấy đủ mục.
- [ ] Tiếng Việt có dấu hiển thị đúng ở mọi cỡ chữ (ầ, ữ, ợ, ỹ, đ) — không còn font hệ thống.
- [ ] Mọi số tiền dạng `10.905.500 ₫`, căn phải trong bảng, chữ số thẳng cột.
- [ ] Mỗi trang đúng một nút chính; trạng thái thu phí luôn có chữ.
- [ ] Đăng nhập lần lượt 3 tài khoản demo: menu khớp mục 5 và khớp quyền trong code; mục không có quyền bị ẩn.
- [ ] Sidebar thu gọn có tooltip ở mọi icon; trạng thái thu gọn được ghi nhớ.
- [ ] Ô nhập lỗi: viền đỏ + thông báo ngay dưới ô; Tab/Enter/Esc hoạt động trong hộp thoại.
- [ ] Bộ test không cần MySQL (mục 0) vẫn xanh; không có thay đổi ở SQL, service, phân quyền.

---

## 9. Lời nhắn mẫu cho Claude Code

> Đọc `design/HANDOFF.md`. Áp giao diện BlueMoon mới cho app theo đúng thứ tự ở mục 7, mỗi bước một commit. Trước khi sửa, đọc `docs/DEV.md` để nắm cấu trúc UI hiện tại (FXML hay dựng bằng code, các lớp màn hình, cách điều hướng). Chỉ thay đổi giao diện; không sửa logic, SQL, phân quyền. Với mỗi màn hình, đọc README thành phần tương ứng trong `design/design-system/components/` và so kết quả với ảnh trong `design/screens/`. Bắt đầu với bước 1 và báo lại tên font JavaFX in ra console.

Có thể thêm vào `CLAUDE.md` của repo một dòng:
`Giao diện: theo design/HANDOFF.md và design/javafx/bluemoon.css — không tự đặt màu, cỡ chữ, bo góc ngoài các giá trị này.`
