# DataTable

Bảng dữ liệu — thành phần quan trọng nhất: thoáng, dễ quét mắt, cột tiền căn phải, có hover, chọn, tổng và phân trang.

**Người dùng cung cấp:** cột (nhãn, kiểu chữ/tiền/trạng thái), hàng, hàng đang chọn, tổng (tùy chọn), tổng số bản ghi và trang hiện tại.

- Thanh công cụ: tiêu đề `heading-3` + số lượng, ô tìm kiếm, nút Lọc, nút phụ (Xuất CSV) và tối đa một nút chính.
- Tiêu đề cột: nền `surface-sunken`, chữ `label` `ink-muted`, cao `table-header-height`. Cột đang sắp xếp hiện mũi tên `blue-600`.
- Hàng cao `table-row-height`, kẻ `border`; hover nền `canvas`; chọn nền `blue-50` + checkbox `blue-600`.
- Cột tiền `.is-num`: IBM Plex Sans 500, căn phải, tiêu đề cột cũng căn phải. Số còn nợ > 0 dùng `.is-debt` (`danger`).
- Cột căn hộ: avatar vuông bo (`.bm-avatar--apt`, mã căn) + mã căn + tên chủ hộ.
- Trạng thái luôn là StatusPill. Thao tác hàng gom vào nút “⋯” ẩn ở cuối.
- Hàng tổng `tfoot` nền `canvas`, chữ 600. Phân trang `.bm-pager`: “Hiển thị 1–6 trong 248 căn hộ” + số trang.
- Bảng trống: thay `tbody` bằng EmptyState.
