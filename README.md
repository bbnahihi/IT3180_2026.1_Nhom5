# BlueMoon

BlueMoon giúp ban quản trị quản lý hồ sơ chung cư, kế toán lập kỳ thu và đối soát tiền vào, cư dân tra cứu công nợ và gửi yêu cầu. Ứng dụng có giao diện JavaFX và giao diện web.

[Hướng dẫn theo vai trò](docs/user-guide/USER_GUIDE.md) · [Đối soát ngân hàng](docs/user-guide/USER_GUIDE.md#nhập-và-đối-chiếu-sao-kê) · [Triển khai với tên miền cố định](docs/operations/NAMED_TUNNEL.md) · [Mục lục tài liệu](docs/README.md)

## Chọn cách chạy

| Nhu cầu | Cách mở ứng dụng | Dữ liệu |
|---|---|---|
| Thử các nghiệp vụ trên Windows | [Ứng dụng desktop](#chạy-ứng-dụng-desktop) | MySQL của desktop với dữ liệu mẫu khi khởi tạo lần đầu |
| Dùng trình duyệt trên cùng máy | [Web cục bộ](#chạy-web-dùng-chung-dữ-liệu-desktop) tại `http://127.0.0.1:8090` | Chung tài khoản và sổ thu với desktop |
| Tạo hệ thống riêng cho buổi demo | [Web HTTPS độc lập](#chạy-web-https-độc-lập) tại `https://localhost:8443` | MySQL riêng, tạo quản trị viên ở `/setup` khi chạy lần đầu |
| Chia sẻ một URL cố định | [Docker và Cloudflare Named Tunnel](#link-cố-định-qua-cloudflare-tunnel) | Giữ nguyên dữ liệu của web HTTPS độc lập |

![Bảng điều khiển Ban quản trị BlueMoon với dữ liệu minh họa](docs/images/tong-quan.png)

## Chức năng

- Tra cứu căn hộ theo tầng, quản lý nhân khẩu, biến động cư trú, phương tiện và thẻ ra vào.
- Thiết lập đơn giá, nhập hóa đơn tiện ích, xem trước và phát hành kỳ thu, bổ sung căn mới rồi chốt sổ. Phí quản lý và dịch vụ theo m² tính theo số ngày thực ở trong tháng chuyển đến. Chính sách lãi chậm nộp mặc định tắt.
- In thông báo theo căn hoặc cả kỳ, tạo VietQR cho từng khoản, đối soát sao kê, theo dõi công nợ và số dư nộp trước.
- Quản lý đợt đóng góp, nhà thầu và lịch sử sửa khoản chi. Xuất CSV, biên lai PDF và báo cáo thu chi theo tháng hoặc năm.
- Gửi cảnh báo, tiếp nhận phản ánh, đánh giá bảo trì, duyệt khách qua đêm và tổ chức bỏ phiếu theo căn.
- Quản lý tài khoản, phân quyền, xác minh cư dân, khôi phục mật khẩu và bàn giao tài khoản hộ.

## Yêu cầu

Cài Git và mở Docker Desktop. Desktop và web dùng chung dữ liệu desktop cần JDK 25 trên máy. Web HTTPS độc lập và Named Tunnel dùng Java trong Docker. Để chạy Named Tunnel, dùng Docker Compose từ v2.24.4 và một tên miền quản lý DNS trên Cloudflare.

Mở PowerShell và tải dự án. Lần chạy đầu cần kết nối mạng để tải thư viện và image Docker.

```powershell
git clone https://github.com/tmd64/IT3180_2026.1_Nhom5.git
Set-Location IT3180_2026.1_Nhom5
docker compose version
```

Chạy các lệnh tiếp theo từ thư mục chứa `README.md`. `git clone` mặc định lấy nhánh `main`. Nếu đang đọc hướng dẫn trên nhánh khác, chuyển sang đúng nhánh bằng `git switch <tên-nhánh>` trước khi chạy. Với Named Tunnel, kiểm tra thư mục có cả `compose.web.yaml` và `compose.tunnel.yaml`.

Nếu dùng Maven Wrapper, kiểm tra phiên bản Java bằng `.\mvnw.cmd -version`. Khi máy có nhiều bản JDK, đặt `JAVA_HOME` trỏ tới JDK 25.

```powershell
$env:JAVA_HOME = 'C:\duong-dan\to\jdk-25'
```

## Chạy ứng dụng desktop

```powershell
docker compose up -d --wait
.\mvnw.cmd javafx:run
```

`docker compose up -d --wait` khởi động MySQL trên `127.0.0.1:3307` và chờ container chuyển sang trạng thái healthy. Với volume mới, Docker nạp cấu trúc bảng từ `src/main/resources/db/schema.sql` rồi dữ liệu khởi tạo từ `database/demo-data.sql`.

Ứng dụng mở màn hình đăng nhập với các tài khoản dưới đây. Đổi mật khẩu sau lần đăng nhập đầu.

| Vai trò | Email | Số điện thoại | Mật khẩu ban đầu |
|---|---|---|---|
| Ban quản trị | `admin@bluemoon.vn` | `0901000001` | `admin123` |
| Kế toán | `ngan@bluemoon.vn` | `0901000002` | `accountant123` |
| Cư dân | `minhan@gmail.com` | `0901000003` | `resident123` |

Màn hình đăng nhập nhận tên đăng nhập, email hoặc số điện thoại. Tên tài khoản nội bộ `admin` thuộc về Ban quản trị. Cư dân đã xác minh số điện thoại chọn **Lấy lại mật khẩu**, nhập CCCD/CMND và số điện thoại, rồi nhập mã OTP để đặt lại mật khẩu. Khi cần hỗ trợ trực tiếp, quản trị viên mở **Tài khoản & phân quyền → Thao tác → Cấp lại mật khẩu**, xác minh danh tính và nhập lại mật khẩu quản trị.

## Chạy web dùng chung dữ liệu desktop

Giữ MySQL trong Docker đang chạy, mở cửa sổ PowerShell thứ hai trong thư mục dự án và chạy:

```powershell
$env:BLUEMOON_WEB_DEMO_OTP = 'true'
.\mvnw.cmd '-Dbluemoon.mainClass=com.bluemoon.web.WebApp' javafx:run
```

Mở `http://127.0.0.1:8090` và đăng nhập bằng tài khoản ở bảng trên. Web và desktop đọc cùng cơ sở dữ liệu, nên thao tác trên một bên hiển thị ngay ở bên kia. Máy chủ web này chỉ lắng nghe trên máy cục bộ.

## Chạy web HTTPS độc lập

```powershell
powershell -ExecutionPolicy Bypass -File .\start-web.ps1
```

Mở `https://localhost:8443`. Caddy cấp chứng chỉ cục bộ cho `localhost` và đặt cổng HTTPS tại `127.0.0.1:8443`. Lớp ngoài dùng tài khoản `preview`; mật khẩu nằm trong `.tools/web/access.txt`, file `.tools/web/.env` giữ cấu hình máy chủ. Lần đầu mở web, tạo quản trị viên tại `/setup`.

Web độc lập chạy MySQL riêng trong Docker và khởi tạo dữ liệu trống, không sao chép dữ liệu hay tài khoản mẫu của desktop. Chạy lại script để khởi động lại toàn bộ stack.

## Link cố định qua Cloudflare Tunnel

Dùng [Docker Compose và Cloudflare Named Tunnel](docs/operations/NAMED_TUNNEL.md) cho bản demo riêng. Tạo quản trị viên ở máy cục bộ trước, sau đó cấu hình hostname thuộc tên miền của bạn trên Cloudflare, trỏ tới `http://proxy:80` và cấp `TUNNEL_TOKEN` cho phiên PowerShell. Thay `demo.example.org` bằng hostname đó.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\start-web.ps1 -NamedTunnel -Domain demo.example.org
```

Docker chạy cả `cloudflared`, Caddy, Java và MySQL. Chế độ này giữ nguyên volume web, không công bố cổng trên máy chủ. URL giữ nguyên khi khởi động lại. Máy chủ cần chạy và có mạng để phục vụ người dùng.

## Dữ liệu demo và VietQR

`BLUEMOON_PROFILE` mặc định là `demo`. Ở chế độ này, OTP cố định, email được mô phỏng và VietQR luôn dùng người nhận mẫu **Ban Quản lý Chung cư BlueMoon**: BIN `000000`, số tài khoản `0000000001`, số tiền còn nợ và nội dung `BM` kèm ID khoản thu. Mã QR hiển thị dòng **DEMO: Không chuyển tiền thật.** và BlueMoon tạo ảnh ngay trong ứng dụng.

Với `BLUEMOON_PROFILE=production`, ứng dụng dùng người nhận từ `BLUEMOON_BANK_NAME`, `BLUEMOON_BANK_HOLDER`, `BLUEMOON_BANK_ACCOUNT` và `BLUEMOON_BANK_BIN`. Khi cấu hình thiếu, sai định dạng hoặc dùng BIN mẫu, ứng dụng ẩn mã QR và hướng dẫn liên hệ ban quản trị. Chỉ dùng thông tin ngân hàng đã được ban quản trị xác minh.

## Quy trình thu phí và đối soát

1. **Ban quản trị** cập nhật căn hộ, ngày chuyển đến và đơn giá.
2. **Kế toán** nhập hóa đơn tiện ích, [xem trước và phát hành kỳ thu](docs/user-guide/USER_GUIDE.md#chuẩn-bị-và-phát-hành-kỳ-thu), rồi kiểm tra số phải thu trên bảng kê sau khi cấn trừ tiền nộp trước.
3. **Cư dân** xem công nợ và gửi thông tin chuyển khoản. **Kế toán** kiểm tra tiền vào trước khi xác nhận.
4. **Kế toán** [nhập sao kê CSV và kiểm tra chênh lệch](docs/user-guide/USER_GUIDE.md#nhập-và-đối-chiếu-sao-kê). Nếu đã xác nhận chuyển khoản trước khi nhập CSV, đối chiếu với số phiếu cũ để tránh thu hai lần.
5. Kiểm tra các giao dịch còn chờ và [chốt sổ](docs/user-guide/USER_GUIDE.md#chốt-sổ-và-mở-lại) sau khi đối chiếu xong.

## Khôi phục mật khẩu bằng OTP

Chạy JavaFX với chế độ OTP demo trên cơ sở dữ liệu thử nghiệm:

```powershell
$env:BLUEMOON_DESKTOP_DEMO_OTP = 'true'
.\mvnw.cmd javafx:run
```

Quản trị viên dùng **Tài khoản & phân quyền → Thao tác → Xác minh số nhận OTP** để đối chiếu hồ sơ và số điện thoại của tài khoản cư dân. Sau đó cư dân tự đặt lại mật khẩu bằng mã `111111`. Mã có hiệu lực 5 phút và dùng một lần; toàn bộ luồng chạy trong ứng dụng và không gửi SMS. Bật biến này với dữ liệu thử nghiệm.

Trên máy chủ, dịch vụ `RecoveryServer` gửi OTP qua Twilio. Đặt `BLUEMOON_DB_URL`, `BLUEMOON_DB_USER`, `BLUEMOON_DB_PASSWORD`, `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_MESSAGING_SERVICE_SID` và `BLUEMOON_RECOVERY_HMAC_KEY` (khóa ngẫu nhiên tối thiểu 32 byte, mã hóa Base64), rồi chạy:

```powershell
.\mvnw.cmd '-Dbluemoon.mainClass=com.bluemoon.recovery.RecoveryServer' javafx:run
```

Dịch vụ lắng nghe trên `127.0.0.1:8091`; đổi cổng qua `BLUEMOON_RECOVERY_PORT`. Khi cư dân kết nối từ xa, reverse proxy HTTPS chuyển `POST /request` và `POST /complete` tới dịch vụ, giới hạn body ở 4 KB và đặt timeout đọc yêu cầu. Máy cư dân nhận địa chỉ qua `BLUEMOON_RECOVERY_URL`. OTP hết hạn sau 5 phút, dùng một lần và khóa sau 5 lần nhập sai; người dùng chọn **Yêu cầu mã mới** để lấy mã khác. Ứng dụng không ghi body chứa CCCD, OTP và mật khẩu vào log.

## Mô phỏng email thông báo kỳ thu

Trong **Thu phí → Thông báo thu phí**, quản trị viên và kế toán chọn **Mô phỏng email** khi gửi thông báo kỳ thu. BlueMoon gửi thông báo trong ứng dụng và ghi địa chỉ người nhận cùng trạng thái **Gửi giả lập** vào **Lịch sử email**. Luồng này chạy độc lập, không cần SMTP.

## Báo cáo thu - chi trên điện thoại

Quản trị viên và kế toán mở trang báo cáo BlueMoon trên trình duyệt điện thoại, chọn tháng và xem biểu đồ thu - chi cùng tỷ lệ thu hồi công nợ. Cư dân dùng cùng địa chỉ để tải sao kê phí cả năm của hộ mình. Trang dùng chung dữ liệu và tài khoản với BlueMoon desktop. Xem [cấu hình HTTPS](docs/operations/SETUP_AND_OPERATIONS.md#báo-cáo-thu-chi-trên-điện-thoại) và [cấu hình ký số PDF](docs/operations/SETUP_AND_OPERATIONS.md#ký-số-báo-cáo-pdf-năm).

## Cấu hình kết nối

Ứng dụng đọc cấu hình từ biến môi trường và mặc định trỏ tới MySQL trong Docker tại `localhost:3307`. BlueMoon đặt múi giờ cho từng kết nối MySQL theo giờ Việt Nam (UTC+7).

```powershell
$env:BLUEMOON_DB_URL = 'jdbc:mysql://localhost:3307/bluemoon'
$env:BLUEMOON_DB_USER = 'bluemoon_app'
$env:BLUEMOON_DB_PASSWORD = 'mat-khau-cua-ban'
```

Với MySQL riêng, tạo database và cấp quyền cho user trước, sau đó đặt ba biến trên trong cùng cửa sổ PowerShell chạy ứng dụng. Thay biến kết nối không đổi mật khẩu của MySQL trong Docker.

Với `BLUEMOON_PROFILE=production`, ứng dụng bắt buộc đặt cả ba biến kết nối và từ chối tài khoản root, mật khẩu mẫu của dự án cùng cờ OTP demo. Cấu hình Docker Compose trong repo dành cho demo.

## Nâng cấp dữ liệu

Sao lưu dữ liệu trước khi mở bản mới. Ứng dụng tự bổ sung bảng, cột và ràng buộc còn thiếu, không yêu cầu xóa volume hay nạp lại dữ liệu mẫu. Khi dữ liệu cũ có mã giao dịch trùng sau khi bỏ khoảng trắng đầu/cuối và chuẩn hóa chữ hoa, hoặc tài khoản liên kết sai căn hộ, cần đối soát trước khi nâng cấp; ứng dụng không tự xóa phiếu thu hay gán lại căn hộ.

## Kiểm thử

Xem [mục lục tài liệu](docs/README.md) để tìm hướng dẫn, kiểm thử và sơ đồ hệ thống.

Chạy các test không cần MySQL:

```powershell
.\mvnw.cmd "-Dtest=AuthorizationTest,BillingRulesTest,ResidenceChangeServiceTest,CsvExporterTest,FeeNoticePrinterTest,DemoDataSqlTest" test
```

Chạy toàn bộ test bằng `powershell.exe -NoProfile -File .\test-isolated.ps1` với JDK 25, Docker Desktop và phiên Windows có giao diện. Script tạo MySQL tạm trên cổng localhost ngẫu nhiên và không ghi vào volume demo. Xem [hướng dẫn QA](docs/qa/QA.md).

Kiểm tra đăng nhập HTTPS, phân quyền menu, bàn phím và xuất PDF/XLSX trên Chrome và Edge đã cài sẵn (Node.js 24, Docker Compose ≥ 2.24.4, cổng 18443 trống):

```powershell
npm.cmd install --prefix .tools/web-qa --no-save playwright@1.65.2
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\test-web.ps1
```

Script dùng MySQL tạm trong RAM và tự khởi động dịch vụ kiểm thử. Ảnh giao diện JavaFX nằm ở `target/ui-review`, ảnh web và cây trợ năng ở `target/web-review`.

Để kiểm tra đường đi từ mạng Docker của `cloudflared` đến Caddy, Java và MySQL, chạy lệnh sau. Bài thử dùng hostname giả, kiểm tra cổng, xác thực và trang đăng nhập. Không cần token hay kết nối Cloudflare.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\test-web.ps1 -TunnelOrigin
```

Xem [mục lục tài liệu](docs/README.md) để tra cứu đặc tả, quy tắc nghiệp vụ, sơ đồ, dữ liệu và hướng dẫn kiểm thử.
