# BlueMoon

BlueMoon chạy dưới dạng ứng dụng JavaFX trên máy hoặc trang web cho ban quản trị và kế toán quản lý chung cư, thu phí và theo dõi công nợ. Cư dân có thể xem hồ sơ hộ, tra cứu các khoản phải nộp, báo chuyển khoản và gửi yêu cầu hỗ trợ.

![Bảng điều khiển Ban quản trị BlueMoon với dữ liệu minh họa](docs/images/tong-quan.png)

## Chức năng

- Tra cứu căn hộ theo tầng, quản lý nhân khẩu, biến động cư trú, phương tiện và thẻ ra vào.
- Thiết lập đơn giá, nhập hóa đơn tiện ích, phát hành kỳ thu và chốt sổ. Chính sách lãi chậm nộp mặc định tắt.
- In thông báo theo căn hoặc cả kỳ, tạo VietQR cho từng khoản, đối soát sao kê, theo dõi công nợ và số dư nộp trước.
- Quản lý đợt đóng góp, nhà thầu và lịch sử sửa khoản chi. Xuất CSV, biên lai PDF và báo cáo thu chi theo tháng hoặc năm.
- Gửi cảnh báo, tiếp nhận phản ánh, đánh giá bảo trì, duyệt khách qua đêm và tổ chức bỏ phiếu theo căn.
- Quản lý tài khoản, phân quyền, xác minh cư dân, khôi phục mật khẩu và bàn giao tài khoản hộ.

## Cài đặt và chạy

Cần **JDK 25**, Git và Docker Desktop đang chạy. Dự án dùng Maven Wrapper, không cần cài Maven riêng. Lần chạy đầu cần mạng để tải các thư viện.

```powershell
git clone https://github.com/tmd64/IT3180_2026.1_Nhom5.git
Set-Location IT3180_2026.1_Nhom5
.\mvnw.cmd -version
docker compose up -d
docker compose ps
```

Kiểm tra Maven đang dùng Java 25 và chờ MySQL chuyển sang `healthy`, rồi mở ứng dụng:

```powershell
.\mvnw.cmd javafx:run
```

Docker Compose chạy MySQL; cửa sổ desktop được chạy bằng Java trên máy.

Khi tạo volume mới, Docker nạp cấu trúc bảng từ `src/main/resources/db/schema.sql` rồi dữ liệu khởi tạo từ `database/demo-data.sql`. Ứng dụng mở màn hình đăng nhập với các tài khoản dưới đây; đổi mật khẩu sau lần đăng nhập đầu.

| Vai trò | Email | Số điện thoại | Mật khẩu ban đầu |
|---|---|---|---|
| Ban quản trị | `admin@bluemoon.vn` | `0901000001` | `admin123` |
| Kế toán | `ngan@bluemoon.vn` | `0901000002` | `accountant123` |
| Cư dân | `minhan@gmail.com` | `0901000003` | `resident123` |

Màn hình đăng nhập nhận tên đăng nhập, email hoặc số điện thoại. Tên tài khoản nội bộ `admin` được giữ cho Ban quản trị. Cư dân đã được xác minh số điện thoại có thể chọn **Lấy lại mật khẩu**, nhập CCCD/CMND và số điện thoại, rồi nhập mã OTP để đặt lại mật khẩu. Nếu cần hỗ trợ trực tiếp, quản trị viên mở **Tài khoản & phân quyền → Thao tác → Cấp lại mật khẩu**, xác minh danh tính và nhập lại mật khẩu quản trị.

## Chạy web và triển khai Cloudflare

**JavaFX vẫn chạy độc lập như trên.** Để mở web trên cùng máy, dùng chung tài khoản và dữ liệu với desktop, chạy trong cửa sổ PowerShell thứ hai với JDK 25 và cùng cấu hình MySQL:

```powershell
$env:BLUEMOON_WEB_DEMO_OTP = 'true'
.\mvnw.cmd '-Dbluemoon.mainClass=com.bluemoon.web.WebApp' javafx:run
```

Mở `http://127.0.0.1:8090`. Không chuyển tiếp cổng này ra Internet.

**Web độc lập**: chạy `powershell -ExecutionPolicy Bypass -File .\start-web.ps1` rồi mở `https://localhost:8443`. Caddy dùng chứng chỉ cục bộ, trình duyệt có thể cảnh báo. Đăng nhập lớp ngoài bằng `preview` và khóa trong `.tools/web/access.txt`. Lần đầu tạo quản trị viên tại `/setup`. Database web riêng, **không tự sao chép dữ liệu hoặc tài khoản mẫu của desktop**.

[Xem hướng dẫn triển khai](docs/operations/SETUP_AND_OPERATIONS.md#triển-khai-web): **Cloudflare Containers** để chạy độc lập với máy cá nhân, hoặc **Cloudflare Tunnel** để chia sẻ web từ máy đang bật. Đây là bản demo: OTP cố định, email mô phỏng, chỉ dùng dữ liệu giả.

## Khôi phục mật khẩu trong bản demo

Chạy JavaFX với chế độ OTP demo trên cơ sở dữ liệu thử nghiệm.

```powershell
$env:BLUEMOON_DESKTOP_DEMO_OTP = 'true'
.\mvnw.cmd javafx:run
```

Quản trị viên dùng **Tài khoản & phân quyền → Thao tác → Xác minh số nhận OTP** để đối chiếu hồ sơ và số điện thoại của tài khoản cư dân. Sau đó, cư dân có thể tự đặt lại mật khẩu bằng mã `111111`. Mã có hiệu lực trong 5 phút và dùng một lần. Toàn bộ luồng chạy trong ứng dụng và không gửi SMS. Chỉ bật biến này với dữ liệu thử nghiệm.

## Bật khôi phục mật khẩu qua SMS

Mở **Tài khoản & phân quyền → Thao tác → Xác minh số nhận OTP** ở dòng tài khoản cư dân. Đối chiếu giấy tờ và xác nhận cư dân sở hữu số điện thoại hiển thị. Tài khoản và hồ sơ cư dân phải thuộc cùng căn hộ.

Trên máy chủ, đặt `BLUEMOON_DB_URL`, `BLUEMOON_DB_USER` và `BLUEMOON_DB_PASSWORD` của cùng database, cùng các biến `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_MESSAGING_SERVICE_SID` và `BLUEMOON_RECOVERY_HMAC_KEY`. Khóa HMAC cần là ít nhất 32 byte ngẫu nhiên được mã hóa Base64. Chạy dịch vụ bằng JDK 25:

```powershell
.\mvnw.cmd '-Dbluemoon.mainClass=com.bluemoon.recovery.RecoveryServer' javafx:run
```

Dịch vụ nghe trên `127.0.0.1:8091`. Có thể đổi cổng qua `BLUEMOON_RECOVERY_PORT`. Khi máy cư dân kết nối từ xa, cấu hình reverse proxy HTTPS chuyển hai tuyến `POST /request` và `POST /complete` tới dịch vụ, giới hạn body ở 4 KB và đặt timeout đọc yêu cầu. Tránh ghi body chứa CCCD, OTP và mật khẩu vào log. Đặt `BLUEMOON_RECOVERY_URL` trên máy cư dân thành URL HTTPS của proxy, gồm tiền tố tuyến nếu có. Khi kiểm thử cùng máy, có thể dùng `http://127.0.0.1:8091`. Cấu hình Twilio và khóa HMAC chỉ đặt trên máy chủ.

OTP có hiệu lực 5 phút, dùng một lần và bị khóa sau 5 lần nhập sai. Sau 5 phút có thể chọn **Yêu cầu mã mới**. Màn hình **Lấy lại mật khẩu** luôn có ô nhập CCCD/CMND và số điện thoại. Nếu bỏ trống `BLUEMOON_RECOVERY_URL`, ứng dụng thử kết nối `http://127.0.0.1:8091` và báo lỗi ngay trên biểu mẫu nếu dịch vụ chưa chạy. Chạy `MySqlRecoveryTest` để kiểm tra luồng bằng số tổng hợp và bộ gửi SMS giả lập.

## Mô phỏng email thông báo kỳ thu

Trong **Thu phí → Thông báo thu phí**, quản trị viên và kế toán có thể chọn **Mô phỏng email** khi gửi thông báo kỳ thu. BlueMoon gửi thông báo trong ứng dụng và ghi địa chỉ người nhận cùng trạng thái **Gửi giả lập** vào **Lịch sử email**. Luồng này không cần SMTP.

## Xem báo cáo thu - chi trên điện thoại

Quản trị viên và kế toán có thể mở trang báo cáo BlueMoon trên trình duyệt điện thoại, chọn tháng và xem biểu đồ thu - chi cùng tỷ lệ thu hồi công nợ. Cư dân dùng cùng địa chỉ để tải sao kê phí cả năm của hộ mình khi máy chủ đã cấu hình ký số. Trang dùng cùng dữ liệu và tài khoản với BlueMoon desktop. Xem [cấu hình HTTPS](docs/operations/SETUP_AND_OPERATIONS.md#báo-cáo-thu--chi-trên-điện-thoại) và [cấu hình ký số](docs/operations/SETUP_AND_OPERATIONS.md#ký-số-báo-cáo-pdf-năm).

## Nâng cấp dữ liệu

Sao lưu trước khi mở bản mới. Ứng dụng tự bổ sung bảng, cột và ràng buộc còn thiếu; không cần xóa volume hoặc nạp lại dữ liệu mẫu. Nếu có mã giao dịch trùng sau khi bỏ khoảng trắng đầu/cuối và chuẩn hóa chữ hoa, hoặc tài khoản liên kết sai căn hộ, cần đối soát dữ liệu cũ trước khi nâng cấp. Ứng dụng không tự xóa phiếu hay gán lại căn hộ.

`BLUEMOON_PROFILE` mặc định là `demo`. Với `production`, bắt buộc đặt cả ba biến kết nối bên dưới; ứng dụng từ chối tài khoản root, mật khẩu mẫu của dự án và cờ OTP demo. Cấu hình Docker Compose trong repo dành cho demo, không phải cấu hình triển khai thật.

## Cấu hình kết nối

Ứng dụng đọc cấu hình từ biến môi trường, mặc định trỏ tới MySQL trong Docker tại `localhost:3307`.

```powershell
$env:BLUEMOON_DB_URL = 'jdbc:mysql://localhost:3307/bluemoon?connectionTimeZone=Asia/Ho_Chi_Minh'
$env:BLUEMOON_DB_USER = 'bluemoon_app'
$env:BLUEMOON_DB_PASSWORD = 'mat-khau-cua-ban'
```

Để dùng MySQL riêng, tạo database và cấp quyền cho user trước, sau đó đặt các biến trên trong cùng cửa sổ PowerShell chạy ứng dụng. Thay biến kết nối không đổi mật khẩu của MySQL trong Docker.

### VietQR cho khoản còn nợ trên JavaFX và web

Chế độ `demo` mặc định luôn dùng VietQR mẫu của **Ban Quản lý Chung cư BlueMoon**, kể cả khi máy có sẵn thông tin ngân hàng. Mã dùng BIN mô phỏng `000000`, số tài khoản mẫu `0000000001`, số tiền còn nợ và nội dung `BM` kèm ID khoản thu. **DEMO – Không chuyển tiền thật.** BlueMoon tạo ảnh ngay trong ứng dụng.

`compose.web.yaml` chạy ở chế độ demo. Chỉ `BLUEMOON_PROFILE=production` mới dùng người nhận cấu hình qua `BLUEMOON_BANK_NAME`, `BLUEMOON_BANK_HOLDER`, `BLUEMOON_BANK_ACCOUNT` và `BLUEMOON_BANK_BIN`. Chỉ dùng thông tin đã được ban quản trị xác minh. Khi cấu hình production thiếu, sai định dạng hoặc dùng BIN mẫu, ứng dụng ẩn mã QR và hướng dẫn liên hệ ban quản trị.

Kế toán có thể nhập giao dịch tiền vào và xử lý giao dịch chưa tự khớp tại **Công nợ & thu tiền → Sao kê ngân hàng**. Xem [định dạng CSV và cách kiểm tra kết quả](docs/user-guide/USER_GUIDE.md#nhập-và-đối-chiếu-sao-kê).

Quản trị viên và kế toán có thể gửi thông báo kỳ thu, nhắc nợ quá hạn và đặt lịch gửi trong BlueMoon. Cư dân bấm biểu tượng chuông để xem thông báo của căn mình và mở **Lịch sử nộp tiền** để tải PDF hoặc in biên lai. Xem [hướng dẫn sử dụng](docs/user-guide/USER_GUIDE.md#thông-báo-thu-phí-và-nhắc-nợ).

## Kiểm tra và tài liệu

Xem [mục lục tài liệu](docs/README.md) để tìm hướng dẫn, kiểm thử và sơ đồ hệ thống.

Chạy các test không cần MySQL:

```powershell
.\mvnw.cmd "-Dtest=AuthorizationTest,BillingRulesTest,ResidenceChangeServiceTest,CsvExporterTest,FeeNoticePrinterTest,DemoDataSqlTest" test
```

Chạy toàn bộ test bằng `powershell.exe -NoProfile -File .\test-isolated.ps1` với JDK 25, Docker Desktop và phiên Windows có giao diện. Script tạo MySQL tạm trên cổng localhost ngẫu nhiên, không ghi vào volume demo. Xem [hướng dẫn QA](docs/qa/QA.md).

Kiểm tra thêm đăng nhập HTTPS, phân quyền menu, bàn phím và xuất PDF/XLSX trên Chrome và Edge đã cài sẵn (Node.js 24, Docker Compose ≥ 2.24.4, cổng 18443 trống):

```powershell
npm.cmd install --prefix .tools/web-qa --no-save playwright@1.65.2
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\test-web.ps1
```

Script dùng database riêng trên RAM, không cần chạy `start-web.ps1`. Ảnh giao diện JavaFX nằm ở `target/ui-review`, ảnh web và cây trợ năng ở `target/web-review`. Chúng không thay thế kiểm tra thủ công bằng trình đọc màn hình.

Các tài liệu hay dùng:

- [PM: quyết định merge và điều kiện nghiệm thu](docs/guides/PM.md)
- [QA: cách kiểm tra và căn cứ đạt](docs/qa/QA.md)
- [Dev: cấu trúc, nghiệp vụ và cách sửa](docs/guides/DEV.md)
- [Quy tắc nghiệp vụ chi tiết](docs/guides/NGHIEP_VU.md)
- [Đặc tả yêu cầu](docs/srs/REQUIREMENTS.md)
- [Hướng dẫn sử dụng](docs/user-guide/USER_GUIDE.md)
- [Cài đặt và vận hành](docs/operations/SETUP_AND_OPERATIONS.md)
- [Từ điển dữ liệu](docs/data/DATA_DICTIONARY.md)

Chi tiết từng file nằm trong [mục lục tài liệu](docs/README.md).

Chứng từ mới dùng mã căn và tên người liên hệ đã lưu lúc phát hành (R-04, R-05). Chứng từ cũ thiếu dữ liệu này dùng hồ sơ hiện tại. Độ trễ khi truy cập MySQL vẫn là mục theo dõi R-06. Chống gửi trùng (R-02) dựa vào mã giao dịch ngân hàng. Chi tiết tại [đối chiếu yêu cầu](docs/qa/SPRINT1_COVERAGE_REVIEW.md).
