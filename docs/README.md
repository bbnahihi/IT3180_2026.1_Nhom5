# Tài liệu BlueMoon

[README của dự án](../README.md) hướng dẫn chạy desktop, web cục bộ và web HTTPS độc lập. Chọn mục dưới đây theo công việc cần thực hiện.

## Sử dụng ứng dụng

| Vai trò | Hướng dẫn |
|---|---|
| Ban quản trị | [Hồ sơ và đơn giá](user-guide/USER_GUIDE.md#ban-quản-trị) · [Tài khoản hộ và bàn giao](user-guide/USER_GUIDE.md#tài-khoản-hộ-và-cộng-đồng) |
| Kế toán | [Phát hành kỳ thu](user-guide/USER_GUIDE.md#chuẩn-bị-và-phát-hành-kỳ-thu) · [Ghi nhận thanh toán](user-guide/USER_GUIDE.md#ghi-nhận-thanh-toán) · [Nhập CSV và đối soát](user-guide/USER_GUIDE.md#nhập-và-đối-chiếu-sao-kê) · [Chốt sổ](user-guide/USER_GUIDE.md#chốt-sổ-và-mở-lại) |
| Cư dân | [Công nợ, chuyển khoản và sao kê phí](user-guide/USER_GUIDE.md#cư-dân) |

## Cài đặt và vận hành

- [Cài đặt, kết nối MySQL và nâng cấp dữ liệu](operations/SETUP_AND_OPERATIONS.md)
- [Docker và Cloudflare Named Tunnel](operations/NAMED_TUNNEL.md) cho bản demo dùng tên miền cố định, gồm cách kiểm tra kết nối, sao lưu và quay lui.
- [Kiểm thử trên môi trường riêng](qa/QA.md) và [kịch bản đối soát trước khi chốt sổ](qa/QA.md#kiểm-tra-đối-soát-ngân-hàng).

## Thiết kế

- [Wireframe](wireframe/README.md) trình bày bố cục và các bước thao tác theo vai trò.
- [Prototype](prototype/README.md) gồm mẫu HTML/CSS, ảnh màn hình và quy chuẩn giao diện.
- [Sơ đồ draw.io và Mermaid](diagram/BlueMoon.md) mô tả nghiệp vụ, kiến trúc và cơ sở dữ liệu.
- [Singleton, Strategy và Observer](guides/DESIGN_PATTERNS.md) giải thích cách ứng dụng sử dụng từng mẫu và vị trí mã nguồn.

## Phát triển và nghiệm thu

- [Đặc tả yêu cầu](srs/REQUIREMENTS.md) và [quy tắc nghiệp vụ](guides/NGHIEP_VU.md)
- [Cấu trúc mã nguồn](guides/DEV.md), [từ điển dữ liệu](data/DATA_DICTIONARY.md) và [sơ đồ hệ thống](diagram/README.md)
- [Phân công và điều kiện nghiệm thu](guides/PM.md)
