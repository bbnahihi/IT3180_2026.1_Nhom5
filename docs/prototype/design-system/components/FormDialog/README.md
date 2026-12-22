# FormDialog

Hộp thoại biểu mẫu, ví dụ “Ghi nhận thanh toán”: tóm tắt số liệu, các ô nhập, lỗi ngay dưới ô, nút phụ + nút chính.

**Người dùng cung cấp:** tiêu đề, ngữ cảnh (căn hộ · chủ hộ · kỳ), tóm tắt (phải thu, đã thu, còn nợ), các trường, nhãn nút.

- `.bm-dialog` rộng 520px, `surface`, `radius-lg`, `shadow-dialog` trên lớp `scrim`.
- Đầu: avatar căn hộ + `heading-2` + dòng phụ + nút đóng (ghost). Thân đệm `space-5`, các ô cách `space-4`, hai ô ngắn đặt cạnh nhau (`.bm-grid-2`).
- `.bm-summary` nền `canvas` cho Phải thu / Đã thu / Còn nợ (số `money`, còn nợ `danger`).
- Ghi nhận thanh toán: cho phép thu một phần, nhiều lần, thu thừa — số thu > còn nợ thì hiện Alert `info` “Nộp thừa … ₫ — ghi vào số dư nộp trước của hộ”. Chặn bấm hai lần (nút chính vô hiệu khi đang lưu) để tránh ghi trùng thanh toán.
- Chân: viền trên `border`, “Hủy” (phụ) rồi “Ghi nhận” (chính). Enter = nút chính, Esc = Hủy.
