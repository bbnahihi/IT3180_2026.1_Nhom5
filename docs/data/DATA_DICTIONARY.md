# Từ điển dữ liệu BlueMoon

Tài liệu giải thích mục đích các bảng trong database. Tên cột, kiểu dữ liệu, giá trị enum, khóa và ràng buộc chính xác nằm trong [`schema.sql`](../../src/main/resources/db/schema.sql); lệch nhau thì theo schema.

## Tài khoản và hồ sơ

| Bảng | Lưu gì | Liên hệ chính |
|---|---|---|
| `app_users` | Tài khoản, thông tin đăng nhập, vai trò và trạng thái. | Tài khoản cư dân có thể gắn với căn hộ; các bảng nghiệp vụ tham chiếu tới người ghi nhận. |
| `account_login_state` | Số lần đăng nhập sai và thời điểm hết khóa tạm. | Một dòng cho mỗi tài khoản; xóa cùng tài khoản. |
| `apartments` | Mã căn, hộ khẩu, diện tích, liên hệ, ngày nhận nhà và tình trạng căn. | Hồ sơ gốc cho cư dân, phương tiện, hóa đơn và các khoản theo căn. |
| `residents` | Hồ sơ theo từng lần cư trú tại một căn hộ, với giấy tờ, quan hệ, ngày đến và ngày đi. | Giữ hồ sơ đã chuyển đi. Mỗi số giấy tờ chỉ có một hồ sơ hiện hành và mỗi căn hộ tối đa một chủ hộ hiện hành. |
| `residence_changes` | Lịch sử thường trú, tạm trú hoặc tạm vắng và người ghi nhận. | Gắn với cư dân và tài khoản ghi nhận; hiện chưa dùng để tính số nhân khẩu. |
| `vehicles` | Loại xe, biển số, trạng thái, ngày bắt đầu `registered_from` và ngày ngừng `stopped_on`. | Mỗi biển số chỉ có một đăng ký đang hoạt động. Hồ sơ cũ dùng ngày tạo `registered_at` theo giờ Việt Nam nếu thiếu ngày bắt đầu. Xe cũ đã ngừng nhưng thiếu ngày ngừng được loại khỏi phép tính. |

## Khoản thu và kỳ thu

| Bảng | Lưu gì | Liên hệ chính |
|---|---|---|
| `fee_types` | Danh mục khoản thu, bắt buộc/tự nguyện, cách tính và trạng thái. | Có thể có nhiều đơn giá; bảng kê hoặc đóng góp tham chiếu tới. |
| `fee_rates` | Đơn giá và ngày bắt đầu áp dụng cho khoản thu. | Một khoản thu không có hai đơn giá cùng ngày hiệu lực. |
| `utility_bills` | Hóa đơn điện, nước hoặc internet theo căn và tháng. | Mỗi căn có tối đa một hóa đơn cho cùng tháng và loại tiện ích. |
| `billing_periods` | Tháng thu, ngày phát hành, hạn nộp và người tạo. | Mỗi tháng/năm chỉ có một kỳ; một kỳ có nhiều bảng kê. |
| `charges` | Khoản phải thu của căn hộ trong kỳ, gồm cách tính, số lượng, đơn giá và số tiền lúc phát hành. | Với phí xe, `quantity_snapshot` lưu số biển số khác nhau, `vehicle_days_snapshot` lưu tổng số ngày gửi cùng loại. Giá trị `0` là không có ngày gửi. Giá trị `NULL` dành cho khoản khác và phí xe cũ tính trọn tháng. |

Các trường `_snapshot` trong `charges` lưu dữ liệu dùng để tính tiền lúc phát hành, không phải bản chụp toàn bộ hồ sơ căn hộ. Mã căn và tên hộ vẫn đọc từ hồ sơ hiện tại khi hiển thị.

## Thanh toán và khoản thu riêng

| Bảng | Lưu gì | Liên hệ chính |
|---|---|---|
| `payments` | Phiếu thu, người nộp, số tiền nhận, số tiền đã cấn, hình thức và người ghi nhận. | Mỗi phiếu gắn với một khoản phải thu. `amount` là tiền nhận; `applied_amount` là phần cấn vào khoản đó. `recorded_at` là thời điểm ghi phiếu và dùng để hiện thông báo đã nhận tiền. Phiếu cũ có thể để trống trường này. |
| `pending_payment_alerts` | Phiếu thu mới đang chờ từng tài khoản cư dân xác nhận. | Ghi cùng giao dịch với phiếu thu. Khi cư dân xác nhận, chỉ xóa dòng chờ của tài khoản đó. Lịch sử vẫn lấy từ `payments`. |
| `bank_transactions` | Dòng tiền vào từ sao kê, mã ngân hàng, ngày, số tiền, người chuyển, nội dung và dấu vết đối chiếu. | Mã giao dịch duy nhất. Một dòng có thể gắn với một phiếu thu; khi chưa ghép, chưa có liên kết phiếu thu. |
| `transfer_submissions` | Báo chuyển khoản tiện ích của cư dân và kết quả xử lý. | Gắn với khoản phải thu và người gửi. Khi xác nhận, mỗi báo cáo gắn với một phiếu thu duy nhất. |
| `apartment_credits` | Phần tiền nộp dư còn lại của căn hộ. | Sinh ra từ một phiếu thu; số dư giảm dần khi được dùng cho kỳ sau. |
| `credit_applications` | Lần dùng số dư để thanh toán khoản phải thu. | Nối một khoản dư với một khoản phải thu và lưu số tiền đã dùng. |
| `contribution_campaigns` | Ngày bắt đầu, ngày kết thúc và người tạo đợt đóng góp tự nguyện. | Một đợt gắn với một loại thu tự nguyện; các loại thu tự nguyện cũ không cần bản ghi tại đây. |
| `contributions` | Tiền đóng góp tự nguyện đã nhận. | Gắn với căn hộ, loại đóng góp và người ghi nhận; không tạo công nợ bắt buộc. |

## Thông báo cư dân

| Bảng | Lưu gì | Liên hệ chính |
|---|---|---|
| `resident_notices` | Loại thông báo trong ứng dụng, mã căn và số tiền lúc gửi, người gửi và thời điểm gửi. | Gắn với căn hộ và kỳ thu. Khóa gửi phân biệt thông báo kỳ thu (`ISSUED`) và nhắc nợ theo ngày (`YYYY-MM-DD`). |
| `reminder_schedule` | Trạng thái bật, số ngày giữa các lần nhắc và ngày chạy gần nhất. | Một dòng cấu hình chung cho toàn bộ căn hộ. |

## Yêu cầu cư dân

| Bảng | Lưu gì | Liên hệ chính |
|---|---|---|
| `resident_requests` | Nội dung yêu cầu, phân loại, trạng thái, ghi chú xử lý và số phiên bản `revision`. | Mỗi lần cập nhật tăng `revision` thêm 1. Biểu mẫu đang mở trên phiên bản cũ phải tải lại để tránh ghi đè phản hồi mới. Bảng chỉ lưu trạng thái hiện tại. |

## Mối liên hệ tổng quát

```text
apartments ── residents ── residence_changes
     ├────── vehicles
     ├────── utility_bills
     ├────── charges ── billing_periods
     │            └──── payments ── apartment_credits ── credit_applications
     ├────── contributions
     └────── resident_requests

fee_types ── fee_rates
     ├────── charges
     └────── contributions
```

ERD dạng hình nằm trong [thư mục sơ đồ](../diagram/README.md). Dữ liệu demo nằm trong `database/demo-data.sql`; đổi cấu trúc bảng thì cập nhật schema và quy trình nâng cấp theo.
