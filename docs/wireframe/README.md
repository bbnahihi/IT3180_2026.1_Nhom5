# Wireframe BlueMoon

[Mở 12 trang draw.io](BlueMoon-Wireframes.drawio) · [Xem prototype](../prototype/README.md) · [Đối chiếu các luồng nghiệp vụ](../diagram/BlueMoon.md)

Các bản phác thảo mô tả thứ tự thao tác và vùng thông tin chính trên màn hình desktop. Khung xám biểu thị vùng điều hướng hoặc dữ liệu, nút tô đậm là hành động chính. Menu chỉ liệt kê các mục liên quan. Dữ liệu dùng để minh họa.

| Mã | Vai trò | Màn hình |
|---|---|---|
| WF-01 | Mọi vai trò | [Đăng nhập](WF-01-dang-nhap.svg) |
| WF-02 | Mọi vai trò | [Khôi phục mật khẩu](WF-02-khoi-phuc.svg) |
| WF-03 | Ban quản trị | [Bảng điều khiển](WF-03-quan-tri.svg) |
| WF-04 | Ban quản trị | [Phương tiện](WF-04-phuong-tien.svg) |
| WF-05 | Kế toán | [Bảng điều khiển](WF-05-ke-toan.svg) |
| WF-06 | Kế toán | [Phát hành kỳ thu](WF-06-ky-thu.svg) |
| WF-07 | Kế toán | [Xem trước kỳ thu](WF-07-xem-truoc.svg) |
| WF-08 | Kế toán | [Bảng kê phải thu](WF-08-bang-ke.svg) |
| WF-09 | Kế toán | [Ghi nhận thanh toán](WF-09-phieu-thu.svg) |
| WF-10 | Cư dân | [Tổng quan](WF-10-cu-dan.svg) |
| WF-11 | Cư dân | [Phí & công nợ](WF-11-chuyen-khoan.svg) |
| WF-12 | Cư dân | [Yêu cầu của tôi](WF-12-yeu-cau.svg) |

## Luồng thao tác

- **Đăng nhập** đi từ WF-01 đến trang của từng vai trò. WF-02 là bước yêu cầu mã khôi phục.
- **Ban quản trị** mở WF-03 rồi đăng ký phương tiện ở WF-04.
- **Kế toán** mở WF-05, lập kỳ tại WF-06, kiểm tra WF-07, xem bảng kê WF-08 và ghi phiếu thu WF-09.
- **Cư dân** từ WF-10 tra cứu phí và báo chuyển khoản tại WF-11 hoặc gửi phản ánh tại WF-12.

## Bản xem nhanh

### WF-01 · Đăng nhập

![Mọi vai trò · Đăng nhập](WF-01-dang-nhap.svg)

### WF-02 · Khôi phục mật khẩu

![Mọi vai trò · Khôi phục mật khẩu](WF-02-khoi-phuc.svg)

### WF-03 · Bảng điều khiển

![Ban quản trị · Bảng điều khiển](WF-03-quan-tri.svg)

### WF-04 · Phương tiện

![Ban quản trị · Phương tiện](WF-04-phuong-tien.svg)

### WF-05 · Bảng điều khiển

![Kế toán · Bảng điều khiển](WF-05-ke-toan.svg)

### WF-06 · Phát hành kỳ thu

![Kế toán · Phát hành kỳ thu](WF-06-ky-thu.svg)

### WF-07 · Xem trước kỳ thu

![Kế toán · Xem trước kỳ thu](WF-07-xem-truoc.svg)

### WF-08 · Bảng kê phải thu

![Kế toán · Bảng kê phải thu](WF-08-bang-ke.svg)

### WF-09 · Ghi nhận thanh toán

![Kế toán · Ghi nhận thanh toán](WF-09-phieu-thu.svg)

### WF-10 · Tổng quan

![Cư dân · Tổng quan](WF-10-cu-dan.svg)

### WF-11 · Phí & công nợ

![Cư dân · Phí & công nợ](WF-11-chuyen-khoan.svg)

### WF-12 · Yêu cầu của tôi

![Cư dân · Yêu cầu của tôi](WF-12-yeu-cau.svg)
