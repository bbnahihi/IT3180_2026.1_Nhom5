# TextField

Ô nhập, ô chọn và ô tiền với nhãn trên, gợi ý hoặc lỗi ngay bên dưới.

**Người dùng cung cấp:** nhãn, bắt buộc hay không, giá trị/placeholder, hậu tố (₫, m², ₫ / m²), gợi ý, thông báo lỗi.

- `.bm-field` > `.bm-field__label` (13/500, dấu `*` `danger` nếu bắt buộc) > `.bm-input` > `.bm-field__help` hoặc `.bm-field__error`.
- Ô cao `control-height`, viền `border-strong`, bo `radius-md`. Focus: viền `blue-600` + quầng `blue-100`. Lỗi: viền `danger` + quầng `danger-bg`, thông báo có icon ngay dưới. Vô hiệu: nền `surface-sunken`.
- Ô tiền `.is-num`: căn phải, IBM Plex Sans, tự chèn dấu chấm nghìn khi gõ, hậu tố `₫`.
- Kiểm tra khi rời ô và khi bấm nút chính; không chặn gõ.
