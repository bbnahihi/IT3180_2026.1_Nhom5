# Test case giao diện

Test case giao diện kiểm tra những gì người dùng thật nhìn thấy và thao tác: bố cục, chữ nghĩa, phản hồi khi bấm, và các trường hợp dữ liệu dài hoặc cửa sổ nhỏ.

Ảnh màn hình lưu ở `docs/images/` hoặc `target/ui-review/` làm bằng chứng.

## Màn hình đăng nhập

| Mã | Ưu tiên | Kích thước | Thao tác | Kết quả mong đợi |
|---|---|---|---|---|
| UI-01 | 1 | 1080x700, 1366x768 | Dùng Tab, Shift+Tab, Enter và Esc để mở, đóng hộp thoại đổi mật khẩu rồi đăng xuất ở từng vai trò. Thử cả sáng và tối. | Focus luôn nhìn thấy, không bị kẹt trong menu. Đóng hộp thoại trả focus về cửa sổ chính. Sau khi đăng xuất không còn dữ liệu phiên cũ. |
| UI-06 | 1 | 1280x820 | Lần lượt đăng nhập bằng tên đăng nhập, email và số điện thoại với mật khẩu đúng | Vào thẳng tổng quan, menu hiện đúng vai trò |
| UI-07 | 1 | 1280x820 | Nhập sai mật khẩu | Báo lỗi ngắn gọn, không để lộ tài khoản có tồn tại hay không |
| UI-08 | 2 | 1080x700 | Mở màn hình đăng nhập | Logo, ô nhập và nút đăng nhập không bị cắt, không tràn |
| UI-09 | 2 | 1080x700 | Bấm Tab liên tục | Focus đi từ trên xuống, có viền rõ |
| UI-10 | 1 | 1280x820 | Mở **Lấy lại mật khẩu** khi chưa đặt `BLUEMOON_DESKTOP_DEMO_OTP`, `BLUEMOON_RECOVERY_URL` và dịch vụ cục bộ đã tắt. Nhập CCCD/CMND và số điện thoại giả lập hợp lệ rồi bấm **Gửi mã OTP**. | Biểu mẫu luôn hiện. Lỗi kết nối xuất hiện ngay trên biểu mẫu, người dùng vẫn có thể thử lại hoặc quay về đăng nhập. |
| UI-26 | 1 | 1080x700 | Đăng nhập quản trị, mở Tài khoản → Thao tác → Cấp lại mật khẩu ở dòng tài khoản thử | Hộp thoại hiện đúng tên tài khoản và có ba trường mật khẩu. Mục cấp lại trên dòng tài khoản đang đăng nhập hoặc đã ngừng hoạt động bị vô hiệu hóa. |
| UI-27 | 1 | 1080x700 | Xác minh số nhận OTP cho tài khoản cư dân thử nghiệm. Đăng xuất, mở **Lấy lại mật khẩu** và chạy luồng với `BLUEMOON_DESKTOP_DEMO_OTP=true`. | Có nhãn và focus cho từng trường. Gửi yêu cầu thì màn hình chuyển sang mã OTP và mật khẩu mới. Nhập sai mã hiện lỗi dưới ô OTP. **Yêu cầu mã mới** quay về bước nhập thông tin. Sau khi đặt lại, có thể đăng nhập bằng mật khẩu mới. |

## Màn hình tổng quan

| Mã | Ưu tiên | Kích thước | Thao tác | Kết quả mong đợi |
|---|---|---|---|---|
| UI-11 | 1 | 1280x820 | Mở tổng quan với kỳ 10/2026 đã phát hành | Bốn chỉ số phải thu, đã thu, còn nợ, số hộ hiển thị đúng số liệu |
| UI-12 | 2 | 1080x700 | Mở tổng quan | Các ô chỉ số xuống dòng gọn, không mất số |
| UI-13 | 3 | 1280x820 | Mở tổng quan khi chưa có kỳ thu | Trạng thái trống dễ hiểu, không hiện lỗi |

## Màn hình căn hộ và nhân khẩu

| Mã | Ưu tiên | Kích thước | Thao tác | Kết quả mong đợi |
|---|---|---|---|---|
| UI-14 | 1 | 1280x820 | Mở danh sách căn hộ | Bảng hiện mã căn, tầng, diện tích, chủ hộ, tình trạng |
| UI-15 | 2 | 1280x820 | Nhập tên hộ dài 120 ký tự | Cột co giãn hợp lý, không cắt mất nút thao tác |
| UI-16 | 2 | 1080x700 | Mở hộp thoại thêm căn hộ | Đủ trường, nút lưu và hủy nhìn thấy, không phải cuộn ngang |
| UI-17 | 3 | 1280x820 | Lọc danh sách theo tầng | Bảng cập nhật ngay, số dòng khớp bộ lọc |

## Màn hình bảng kê và thu tiền

| Mã | Ưu tiên | Kích thước | Thao tác | Kết quả mong đợi |
|---|---|---|---|---|
| UI-02 | 1 | 1280x820 | Mở bảng kê kỳ 10/2026 | Cột khoản, số lượng, đơn giá, số tiền, đã thu, còn nợ hiện rõ |
| UI-03 | 1 | 1280x820 | Ghi nhận thu tiền cho một khoản | Hộp thoại thu tiền đủ trường, bấm lưu thì bảng cập nhật ngay |
| UI-18 | 1 | 1280x820 | Ghi nhận thu tiền với số tiền lớn hơn số còn nợ | Hộp thoại hiện số cấn và số dư trước khi lưu |
| UI-19 | 2 | 1080x700 | Mở bảng kê ở chiều rộng nhỏ | Thanh công cụ xuống dòng, không mất nút in và lọc |
| UI-20 | 2 | 1280x820 | Nhập số tiền có dấu chấm hoặc chữ | Ô nhập báo lỗi, không lưu dữ liệu sai |
| UI-21 | 3 | 1280x820 | Cuộn bảng kê 16 dòng | Cuộn mượt, tiêu đề cột giữ nguyên |

## Màn hình in thông báo

| Mã | Ưu tiên | Kích thước | Thao tác | Kết quả mong đợi |
|---|---|---|---|---|
| UI-04 | 1 | 1280x820 | Xem trước thông báo căn A101 | Bố cục đúng, không cắt chữ, số tiền thẳng cột |
| UI-05 | 1 | 1280x820 | In cả kỳ | Có chỉ báo đang xử lý, giao diện không treo, xong thì báo hoàn tất |
| UI-22 | 2 | 1280x820 | Hủy giữa lúc đang in cả kỳ | Dừng đúng, không để lại tệp dở, dùng tiếp được |

## Màn hình công nợ và lịch sử

| Mã | Ưu tiên | Kích thước | Thao tác | Kết quả mong đợi |
|---|---|---|---|---|
| UI-23 | 1 | 1280x820 | Mở công nợ, lọc theo kỳ và trạng thái | Số dòng và số tiền khớp bộ lọc, cột số dư tách khỏi đã thanh toán |
| UI-24 | 2 | 1280x820 | Mở lịch sử thu | Mới nhất trước, đủ người nộp, ngày, hình thức, số tiền |
| UI-25 | 3 | 1280x820 | Mở lịch sử khi chưa có giao dịch | Hiện trạng thái trống, không lỗi |

## Thông báo, chốt sổ và khả năng tiếp cận trên desktop

| Mã | Ưu tiên | Kích thước | Thao tác | Kết quả mong đợi |
|---|---|---|---|---|
| UI-28 | 1 | 1280x820 | Gửi thông báo có ít nhất hai khoản, chọn mô phỏng email. Ghi nhận thanh toán sau khi gửi, mở lại thông báo bằng tài khoản cư dân. | Các khoản, tổng và hạn nộp vẫn khớp bản tại lúc gửi. Căn khác không thấy nội dung. Lịch sử email ghi mô phỏng. |
| UI-29 | 1 | 1080x700 | Kế toán mở menu cạnh Bảng kê, chốt một kỳ có nợ rồi thử thu. Ban quản trị mở lại kỳ. Kiểm tra lịch sử ở cả hai vai trò. | Menu không bị che, từ chối ghi khi đã chốt. Lịch sử có người, lý do và thời điểm. Thu được sau khi mở lại. |
| UI-30 | 2 | 1366x768 | Thử hai giao diện ở tỉ lệ màn hình 125% và chế độ tương phản cao. Mở danh sách dài, hộp thoại có lỗi nhập và menu tài khoản. | Chữ, viền focus và trạng thái vẫn phân biệt được. Nút có thể tiếp cận bằng bàn phím và cuộn. |
| UI-31 | 2 | 1080x700, 1280x820 | Dùng Narrator hoặc NVDA để tìm căn theo tầng, xác định nút sửa đúng căn và đọc nội dung bảng sao kê với tài khoản kế toán. | Trình đọc phân biệt bộ lọc, hành động theo căn, tên bảng và tiêu đề cột. Ghi lại phiên bản trình đọc, thứ tự focus và điểm bất thường. |

## Quy ước chung

Case nào yêu cầu hai kích thước thì chụp ảnh ở cả hai. Đặt tên ảnh theo mã case, ví dụ `UI-05-in-ca-ky.png`.

Phát hiện lỗi giao diện thì ghi rõ màn hình, kích thước cửa sổ, bước tái hiện và ảnh chụp. Cắt chữ hoặc mất nút luôn tính là lỗi mức trung bình trở lên.
