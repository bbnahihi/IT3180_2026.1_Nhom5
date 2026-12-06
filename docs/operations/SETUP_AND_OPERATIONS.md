# Cài đặt và vận hành BlueMoon

Hướng dẫn chạy BlueMoon trong môi trường học tập hoặc demo trên Windows. Đây không phải hướng dẫn đưa hệ thống lên máy chủ dùng dữ liệu thật.

## Yêu cầu

- Windows với PowerShell.
- JDK 25.
- Docker Desktop đang chạy.
- Git và mạng cho lần build đầu để tải thư viện Maven.

Dự án có Maven Wrapper nên không cần cài Maven riêng.

## Chạy lần đầu

Mở PowerShell trong thư mục repo:

```powershell
.\mvnw.cmd -version
docker compose up -d mysql
docker compose ps
```

Chờ MySQL báo `healthy` rồi chạy ứng dụng:

```powershell
.\mvnw.cmd javafx:run
```

MySQL chạy ở `localhost:3307`, database `bluemoon`. Volume mới thì Docker nạp cấu trúc từ `src/main/resources/db/schema.sql` và dữ liệu demo từ `database/demo-data.sql`. Tài khoản mẫu ghi trong README gốc.

## Chạy lại

```powershell
docker compose up -d mysql
docker compose ps
.\mvnw.cmd javafx:run
```

Ứng dụng không kết nối được thì kiểm tra Docker Desktop, trạng thái MySQL và cổng `3307`. Cấu hình đọc từ `BLUEMOON_DB_URL`, `BLUEMOON_DB_USER`, `BLUEMOON_DB_PASSWORD`; không đặt biến nào thì ứng dụng dùng cấu hình local mặc định.

## Giữ và tạo lại dữ liệu

Volume `bluemoon-nhom5-data` chứa database. `docker compose down` dừng và xóa container nhưng giữ volume. **Đừng chạy `docker compose down -v` nếu cần giữ dữ liệu**, vì `-v` xóa volume.

Trước khi đổi schema hoặc xóa dữ liệu, sao lưu bằng `mysqldump` hoặc công cụ quản trị MySQL. Lưu bản sao ngoài repo và thử đọc lại trước khi xóa dữ liệu gốc.

Muốn xóa sạch và tạo lại database demo từ đầu thì chắc chắn không còn dữ liệu cần giữ, rồi chạy:

```powershell
docker compose down -v
docker compose up -d mysql
```

Volume mới sẽ được khởi tạo lại từ schema và dữ liệu demo. Dữ liệu demo không phải bản sao lưu.

## Kết nối tới MySQL riêng

Đặt thông tin kết nối trong đúng cửa sổ PowerShell chạy ứng dụng:

```powershell
$env:BLUEMOON_DB_URL = 'jdbc:mysql://localhost:3307/bluemoon?connectionTimeZone=Asia/Ho_Chi_Minh'
$env:BLUEMOON_DB_USER = 'bluemoon_app'
$env:BLUEMOON_DB_PASSWORD = 'mat-khau-cua-ban'
.\mvnw.cmd javafx:run
```

Thay bằng cấu hình database bạn quản lý. Không đưa mật khẩu thật vào file được commit. Xong việc thì xóa biến:

```powershell
Remove-Item Env:BLUEMOON_DB_URL, Env:BLUEMOON_DB_USER, Env:BLUEMOON_DB_PASSWORD
```

Thông tin trong `compose.yaml` chỉ dùng cho local/demo, không dùng với dữ liệu thật.

## Gửi thông báo kỳ thu qua email

Trên máy chủ chạy dịch vụ gửi thư, cấu hình các biến `BLUEMOON_DB_*` để kết nối cùng MySQL với ứng dụng. Đặt các biến SMTP trong môi trường của dịch vụ.

| Biến | Giá trị |
|---|---|
| `BLUEMOON_SMTP_HOST` | Tên máy chủ SMTP hỗ trợ STARTTLS. |
| `BLUEMOON_SMTP_PORT` | Cổng SMTP. Mặc định `587`. |
| `BLUEMOON_SMTP_USER` | Tên đăng nhập SMTP. |
| `BLUEMOON_SMTP_PASSWORD` | Mật khẩu SMTP hoặc mật khẩu ứng dụng của nhà cung cấp. |
| `BLUEMOON_SMTP_FROM` | Địa chỉ gửi được phép dùng với tài khoản SMTP. |

Chạy dịch vụ bằng JDK 25 rồi giữ tiến trình hoạt động.

```powershell
.\mvnw.cmd '-Dbluemoon.mainClass=com.bluemoon.notification.NoticeEmailWorker' javafx:run
```

Dịch vụ yêu cầu STARTTLS và xác minh chứng thư của nhà cung cấp. Email chờ trong MySQL khi tiến trình dừng. **Lịch sử email** hiển thị kết quả máy chủ SMTP trả về. Nếu tiến trình dừng giữa lần gửi hoặc mất kết nối trước khi có phản hồi cuối, kiểm tra kết quả với nhà cung cấp trước khi gửi lại. Khi kiểm thử, dùng MySQL riêng, SMTP nội bộ và địa chỉ giả lập.

## Ký số báo cáo PDF năm

Trên máy được đơn vị giao quyền ký, cấu hình ba biến môi trường trước khi mở BlueMoon.

| Biến | Giá trị |
|---|---|
| `BLUEMOON_REPORT_KEYSTORE` | Đường dẫn đến tệp `.p12` hoặc `.pfx` có khóa ký RSA hoặc EC và chuỗi chứng thư. |
| `BLUEMOON_REPORT_KEYSTORE_PASSWORD` | Mật khẩu kho khóa và mục khóa riêng. |
| `BLUEMOON_REPORT_KEY_ALIAS` | Bí danh của mục khóa riêng dùng để ký. |

Giữ kho khóa ngoài repo và giới hạn quyền đọc cho tài khoản hệ điều hành được giao quyền ký. Khi xuất PDF năm, BlueMoon nhúng chữ ký CMS và chuỗi chứng thư vào PDF. Dùng trình đọc PDF để kiểm tra chữ ký và độ tin cậy của chứng thư. Để nghiệm thu mộc điện tử, cần kiểm tra trên chứng thư được đơn vị phê duyệt. Nếu bỏ cả ba biến, ứng dụng xuất PDF có ghi rõ trạng thái chưa ký. Nếu cấu hình thiếu hoặc không hợp lệ, lần xuất báo lỗi và giữ lại tệp đích hiện có.

## Cập nhật và kiểm tra

- Sao lưu database trước khi đổi schema hoặc cập nhật phiên bản.
- Đọc thay đổi trong `src/main/resources/db/schema.sql` và `DatabaseBootstrap` trước khi cập nhật dữ liệu cũ. Script khởi tạo của Docker chỉ chạy lúc tạo volume mới.
- Kiểm tra theo [hướng dẫn QA](../qa/QA.md). Quy trình hiện tại dùng database demo ở cổng `3307`; đừng chạy test có ghi dữ liệu khi người khác đang dùng database đó.
- Báo lỗi thì ghi phiên bản Java, commit đang chạy, trạng thái container và thao tác dẫn tới lỗi. Đừng gửi mật khẩu hay thông tin cá nhân vào báo cáo.
