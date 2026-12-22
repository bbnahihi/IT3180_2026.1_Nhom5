# AppShellResident

Màn Tổng quan của Cư dân (vai trò `RESIDENT`, “người dùng căn hộ”): trả lời “tháng này hộ tôi phải đóng bao nhiêu, đã đóng chưa, đóng bằng cách nào”.

**Khác Ban quản trị:**
- Thêm `.is-resident` vào `.bm-app`: chữ nội dung `body-lg` 16px, mục menu cao 44px, nút `control-height-lg`.
- Menu 5 mục, 2 nhóm — đúng phạm vi quyền của tài khoản căn hộ: CĂN HỘ CỦA TÔI: Tổng quan, Thông tin hộ (căn hộ + nhân khẩu trong hộ), Phí & công nợ (bảng kê, công nợ của hộ), Lịch sử nộp tiền · HỖ TRỢ: Yêu cầu của tôi (xem và gửi yêu cầu mới). Không có nút thu gọn sidebar.
- Topbar chỉ có tên trang, Thông báo và thẻ người dùng (vai trò kèm mã căn “Cư dân · A101”); không tìm kiếm, không Cài đặt.
- Đầu trang: lời chào + mã căn, diện tích, số nhân khẩu; nút chính duy nhất “Gửi yêu cầu mới”.
- Thẻ `.bm-bill` “Phí tháng …”: số còn phải nộp 40px (`danger` khi còn nợ; khi đủ đổi `success` + “Đã thanh toán”; khi có số dư nộp trước dùng `info` + “Nộp thừa” và ghi “Số dư nộp trước … ₫”), hạn nộp, thanh tiến độ, tổng phí / đã nộp.
- Alert `info` chuyển khoản lấy từ `BLUEMOON_BANK_NAME`, `BLUEMOON_BANK_ACCOUNT`, `BLUEMOON_BANK_HOLDER`; nội dung chuyển khoản = mã căn + kỳ (“A101 T12”). Thiếu biến môi trường → Alert `warning` “Liên hệ Ban quản trị để biết thông tin chuyển khoản.”
- “Chi tiết khoản thu” (cách tính từng khoản), “Nộp tiền gần đây”, “Yêu cầu của tôi”.
- Cư dân không ghi nhận thanh toán, không thấy dữ liệu hộ khác.
