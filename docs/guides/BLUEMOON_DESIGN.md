# Áp dụng thiết kế BlueMoon

Menu tuân theo quyền hiện có trong `AuthorizationTest` và [hướng dẫn nghiệp vụ](NGHIEP_VU.md).

| Vai trò | Điều chỉnh so với mẫu bàn giao |
| --- | --- |
| Ban quản trị | Quản lý khoản thu, hồ sơ cư trú và tài khoản. Hóa đơn dịch vụ, phát hành kỳ thu và ghi nhận thanh toán thuộc Kế toán. Menu có Thông báo thu phí và Báo cáo thu-chi. |
| Kế toán | Nhập hóa đơn dịch vụ, phát hành kỳ thu và ghi nhận thanh toán theo quyền hiện hành. Menu có Nhân khẩu ở chế độ xem, Thông báo thu phí, Thu nợ, Đối chiếu chuyển khoản, Sao kê ngân hàng, Sổ chi phí và Báo cáo thu-chi. |
| Cư dân | Thông tin hộ chứa Căn hộ và Nhân khẩu. Phí & công nợ chứa Thanh toán, Công nợ, Bảng kê phải thu và Chuyển khoản. Thông báo thu phí mở từ biểu tượng chuông. |

Nút đổi sáng/tối và menu tài khoản có ở cả ba vai trò. Thanh công cụ tìm kiếm nằm trên các trang có chức năng tìm kiếm tương ứng.

Màn Quên mật khẩu dùng bố cục hai cột của mẫu bàn giao. Người dùng nhập CCCD/CMND và số điện thoại đã xác minh để yêu cầu mã OTP, sau đó nhập mã và mật khẩu mới. Khi chưa cấu hình dịch vụ khôi phục, màn hình hướng dẫn liên hệ Ban quản trị.

Trên bảng điều khiển Kế toán, **Ghi nhận thanh toán** mở trang Thu nợ và giữ kỳ đang xem để Kế toán chọn khoản cần thu. Trên tổng quan Cư dân, **Gửi yêu cầu mới** mở biểu mẫu của trang Yêu cầu của tôi. Thông tin chuyển khoản dùng mã tham chiếu của từng khoản thu để đối soát. Khi có nhiều khoản còn nợ, tổng quan dẫn cư dân đến Phí & công nợ để tra từng mã.

Các trang nghiệp vụ dùng chung kiểu thanh công cụ, bảng, cột tiền và hộp thoại. Ô văn bản bị rút gọn hiển thị nội dung đầy đủ khi rê chuột. Các tùy chọn theo từng dòng xuất hiện trong menu **Thao tác** nếu vai trò hiện tại có quyền.

Giấy thông báo thu phí dùng phông chữ BlueMoon trên nền trắng để in ở cả hai chế độ giao diện. Đã kiểm tra bản in ảo với dữ liệu thử, gồm cả dòng phí dịch vụ tính theo số ngày thực ở.
