# Button

Nút: chính nền đặc, phụ dạng viền, ẩn (ghost) và nguy hiểm. Mỗi trang chỉ một nút chính.

**Người dùng cung cấp:** nhãn (động từ + đối tượng), icon (tùy chọn), loại, kích thước, trạng thái vô hiệu.

- `.bm-btn--primary` `blue-600` → hover `blue-700` → nhấn `blue-800`; chữ `ink-inverse`.
- `.bm-btn--secondary` nền `surface`, viền `border-strong`; hover nền `blue-50`, viền `blue-600`.
- `.bm-btn--ghost` cho Hủy, thao tác hàng; `.bm-btn--danger` chỉ trong hộp thoại xác nhận xóa.
- Cao: `--sm` 32 · mặc định `control-height` 36 · `--lg` `control-height-lg` 44 (Cư dân). Bo `radius-md`, chữ 14/600.
- Vô hiệu: nền `surface-sunken`, chữ `ink-subtle`. Focus: viền 2px `focus-ring`.
- Thứ tự trong hộp thoại: nút phụ trái, nút chính phải.
