<h1 align="center">
  <img src="src/main/resources/ui/brand/bluemoon-mark-tile.png" width="84" alt="">
  <br>
  BlueMoon
</h1>

<p align="center">Quản lý chung cư trên máy tính và web</p>

<p align="center">
  <a href="#chọn-cách-chạy"><strong>Cài đặt</strong></a> ·
  <a href="#tài-khoản-mẫu">Tài khoản mẫu</a> ·
  <a href="#quy-trình-thu-phí-và-đối-soát">Đối soát</a> ·
  <a href="#phạm-vi-đáp-ứng-yêu-cầu">Phạm vi đáp ứng</a> ·
  <a href="docs/README.md">Tài liệu</a>
</p>

<p align="center">
  <img src="docs/images/tong-quan.png" width="920" alt="Bảng điều khiển của Ban quản trị hiển thị số tiền đã thu, các căn còn nợ và giao dịch gần đây">
</p>

## Chức năng theo vai trò

| Vai trò | Công việc trên BlueMoon |
| :--- | :--- |
| **[Ban quản trị](docs/user-guide/USER_GUIDE.md#ban-quản-trị)** | Quản lý căn hộ, nhân khẩu, phương tiện, thẻ ra vào và nhà thầu. Phân quyền, bàn giao tài khoản hộ, duyệt khách, xử lý phản ánh và gửi cảnh báo khẩn cấp. |
| **[Kế toán](docs/user-guide/USER_GUIDE.md#kế-toán)** | Lập kỳ thu, in thông báo, đối soát sao kê và theo dõi công nợ từng căn. Ghi nhận đóng góp, kiểm tra lịch sử sửa khoản chi và lập báo cáo thu chi. |
| **[Cư dân](docs/user-guide/USER_GUIDE.md#cư-dân)** | Xem bảng kê, báo chuyển khoản và tải sao kê phí cả năm. Đăng ký khách qua đêm, gửi phản ánh, đánh giá bảo trì và bỏ phiếu theo căn hộ. |

## Chọn cách chạy

| Phiên bản | Dữ liệu và tài khoản |
| :--- | :--- |
| [Desktop + web trên Windows](#mở-desktop-và-web-bằng-một-lệnh) | Chạy `start.cmd` để mở cả hai với 118 căn hộ và tài khoản cho từng cư dân. |
| [Desktop trên Windows](#chạy-ứng-dụng-desktop) | Có sẵn căn hộ, kỳ thu và ba tài khoản mẫu khi khởi tạo MySQL lần đầu. |
| [Web cục bộ](#chạy-web-dùng-chung-dữ-liệu-desktop) | Dùng chung tài khoản, bảng kê và phiếu thu với desktop. |
| [Web HTTPS độc lập](#chạy-web-https-độc-lập) | Dùng MySQL riêng. Bạn tạo quản trị viên đầu tiên tại `/setup`. |
| [Tên miền cố định](#tên-miền-cố-định-qua-cloudflare-tunnel) | Chia sẻ bản web độc lập qua Cloudflare Tunnel, giữ nguyên dữ liệu và tài khoản. |

### Chuẩn bị

Cài **Git**, mở **Docker Desktop** rồi chạy các lệnh sau trong PowerShell. Lần đầu khởi động, máy cần kết nối mạng để tải thư viện và các image Docker.

```powershell
git clone https://github.com/tmd64/IT3180_2026.1_Nhom5.git
Set-Location IT3180_2026.1_Nhom5
docker compose version
```

Chạy các lệnh tiếp theo từ thư mục dự án. **Desktop và web cục bộ** dùng JDK 25 trên máy. Kiểm tra phiên bản bằng `.\mvnw.cmd -version`. Nếu máy có nhiều bản Java, đặt `JAVA_HOME` trỏ tới thư mục JDK 25 trong cửa sổ PowerShell đang dùng. **Web HTTPS độc lập và Cloudflare Tunnel** chạy Java trong Docker.

### Mở desktop và web bằng một lệnh

Trên Windows, cài Docker Desktop (Compose 2.24.4 trở lên) và JDK 25. Tại thư mục dự án, nhấp đúp `start.cmd` hoặc chạy trong PowerShell

```powershell
.\start.cmd
```

Lệnh này tìm JDK 25 trong `.tools\jdk25\jdk-25*`, sau đó dùng `JAVA_HOME` hoặc `PATH` nếu cần. Lệnh tự khởi động Docker Desktop trên các phiên bản hỗ trợ `docker desktop start`, chờ MySQL demo sẵn sàng rồi mở cửa sổ JavaFX và trình duyệt. Web dùng [http://127.0.0.1:8091](http://127.0.0.1:8091). Nếu cổng này đang bận, ứng dụng chọn cổng trống và in đường dẫn cạnh `BlueMoon Web` trong cửa sổ lệnh.

Cả hai dùng chung [dữ liệu 118 căn hộ](#demo-mở-rộng-với-118-căn-hộ) trên cổng `3308` và OTP mô phỏng. Tải lại trang sau khi thao tác ở cửa sổ kia. **Đóng cửa sổ JavaFX để dừng cả hai.** MySQL giữ lại dữ liệu. Để dừng riêng MySQL demo, chạy `docker compose -f compose.demo.yaml stop`.

### Chạy ứng dụng desktop

```powershell
docker compose up -d --wait
.\mvnw.cmd javafx:run
```

Lệnh đầu khởi động MySQL tại `127.0.0.1:3307` và chờ cơ sở dữ liệu sẵn sàng. Lệnh thứ hai mở màn hình đăng nhập JavaFX.

### Tài khoản mẫu

Khi tạo volume mới, Docker nạp [cấu trúc bảng](src/main/resources/db/schema.sql) và [dữ liệu mẫu](database/demo-data.sql). Dùng các tài khoản sau trên desktop hoặc web cục bộ. Đổi mật khẩu sau lần đăng nhập đầu tiên.

| Vai trò | Email | Số điện thoại | Mật khẩu ban đầu |
| :--- | :--- | :---: | :---: |
| Ban quản trị | `admin@bluemoon.vn` | `0901000001` | `admin123` |
| Kế toán | `ngan@bluemoon.vn` | `0901000002` | `accountant123` |
| Cư dân | `minhan@gmail.com` | `0901000003` | `resident123` |

Đăng nhập bằng email, số điện thoại hoặc tên tài khoản. Ban quản trị dùng tên `admin`. Cư dân quên mật khẩu chọn [Lấy lại mật khẩu](#khôi-phục-mật-khẩu-bằng-otp).

### Chạy web dùng chung dữ liệu desktop

Khởi động MySQL bằng `docker compose up -d --wait`. Nếu desktop đang chạy, mở thêm một cửa sổ PowerShell trong thư mục dự án và chạy ngay hai lệnh dưới đây.

```powershell
$env:BLUEMOON_WEB_DEMO_OTP = 'true'
.\mvnw.cmd '-Dbluemoon.mainClass=com.bluemoon.web.WebApp' javafx:run
```

Mở **[http://127.0.0.1:8090](http://127.0.0.1:8090)** trên cùng máy và đăng nhập bằng [tài khoản mẫu](#tài-khoản-mẫu). Khi kế toán ghi phiếu thu trên desktop, cư dân xem số tiền còn nợ trên web sau khi tải lại trang.

### Demo mở rộng với 118 căn hộ

Bộ [dữ liệu giả lập mở rộng](database/demo-expanded.sql) gồm 117 căn đang sử dụng, 1 căn trống, 322 cư dân, 209 hồ sơ xe và 39 yêu cầu. Ba kỳ từ tháng 9 đến tháng 11/2026 có 2.358 khoản phải thu, 2.016 phiếu thu, 1.670 dòng sao kê đã ghép, 61 khoản đóng góp và 18 khoản chi. Kỳ tháng 12 để nhóm tự phát hành.

Dùng `.\start.cmd` để [mở cả hai giao diện](#mở-desktop-và-web-bằng-một-lệnh). [Cấu hình demo](compose.demo.yaml) nạp dữ liệu vào volume riêng ở lần khởi tạo đầu tiên. MySQL demo dùng cổng `3308`. Cơ sở dữ liệu mặc định ở cổng `3307` vẫn giữ nguyên.

**Đăng nhập với từng cư dân.** Bộ demo có 322 tài khoản cư dân, một quản trị viên và một kế toán. Ba [tài khoản mẫu](#tài-khoản-mẫu) giữ nguyên, gồm cả chủ hộ A101. Các tài khoản cư dân bổ sung dùng mật khẩu ban đầu ở dòng **Cư dân** trong bảng trên.

| Hồ sơ | Tên đăng nhập | Email mẫu |
|---|---|---|
| Chủ hộ A110 | `a110` | `a110@example.test` |
| Thành viên thứ hai A110 | `a110.2` | `a110.2@example.test` |
| Thành viên thứ hai A101 | `a101.2` | `a101.2@example.test` |

Tra cứu mã căn viết thường, thêm `.2`, `.3`… cho các thành viên theo [danh sách tài khoản](database/demo-accounts.sql). Tài khoản mới chỉ có quyền cư dân, liên kết với hồ sơ tương ứng. Email dùng miền thử nghiệm. Việc cấp tài khoản không xác minh danh tính hoặc kích hoạt nhận OTP. Nếu đã có dữ liệu demo, chạy `.\start.cmd` một lần để bổ sung tài khoản còn thiếu mà vẫn giữ mật khẩu, trạng thái khóa và dữ liệu đã nhập.

Để **chỉ chạy web** với bộ mở rộng, mở PowerShell tại thư mục dự án và chạy

```powershell
docker compose -f compose.demo.yaml up -d --wait
$env:BLUEMOON_DB_URL = 'jdbc:mysql://127.0.0.1:3308/bluemoon'
$env:BLUEMOON_WEB_PORT = '8091'
.\mvnw.cmd '-Dbluemoon.mainClass=com.bluemoon.web.WebApp' javafx:run
```

Mở **[http://127.0.0.1:8091](http://127.0.0.1:8091)** với [tài khoản mẫu](#tài-khoản-mẫu). Để chạy desktop cùng bộ dữ liệu, đặt `BLUEMOON_DB_URL` như trên trong cửa sổ PowerShell khác và chạy `.\mvnw.cmd javafx:run`.

Các tab danh sách dùng **25 dòng mỗi trang**. Chọn **Trang trước** hoặc **Trang sau** như ở mục **Nhân khẩu**. Khi xuất CSV hoặc Excel, tệp gồm toàn bộ kết quả theo bộ lọc. Ở **Lịch sử thu**, bạn có thể chọn phiếu ở nhiều trang để tải chung một tệp PDF.

| Tình huống | Dữ liệu để đối chiếu |
|---|---|
| Tra cứu nhân khẩu | Căn A613 có bốn người. Căn A204 có một lần tạm vắng trong tháng 11. |
| Tính phí theo ngày | Đăng ký thêm một xe máy cho B809 từ 16/12/2026 rồi xem trước kỳ 12. Có 800 khoản cho 117 căn, tổng 300.356.323 đ. Sau khi phát hành, riêng xe máy B809 là 36.129 đ. |
| Thu nợ và đối soát | A101 còn 380.000 đ phí dịch vụ kỳ 11. Có thể thu 150.000 đ tiền mặt rồi đối chiếu 230.000 đ còn lại bằng sao kê CSV giả lập. |
| Xem báo cáo | Tháng 9, 10, 11 có sẵn giao dịch và chi phí. Tháng 12 bắt đầu với dòng tiền bằng 0. |

Các hồ sơ bổ sung dùng tên và thông tin liên hệ hư cấu. Chỉ sử dụng trong môi trường demo cục bộ. Khi kết thúc, dừng ứng dụng rồi chạy `docker compose -f compose.demo.yaml stop`. Những thay đổi trong buổi demo được giữ cho lần mở sau. Đóng cửa sổ PowerShell để trở về cấu hình mặc định trong phiên mới.

### Chạy web HTTPS độc lập

```powershell
powershell -ExecutionPolicy Bypass -File .\start-web.ps1
```

1. Mở **[https://localhost:8443](https://localhost:8443)**. Caddy dùng chứng chỉ cục bộ cho `localhost` và chỉ mở cổng trên `127.0.0.1`.
2. Khi Caddy yêu cầu đăng nhập, nhập tên `preview` và mật khẩu trong `.tools/web/access.txt`.
3. Tạo quản trị viên đầu tiên tại [`/setup`](https://localhost:8443/setup). Bản web này bắt đầu với cơ sở dữ liệu trống.

Cấu hình máy chủ nằm trong `.tools/web/.env`. Chạy lại `start-web.ps1` để khởi động các dịch vụ với dữ liệu đã lưu.

### Tên miền cố định qua Cloudflare Tunnel

Sau khi tạo quản trị viên trên bản web độc lập, dùng **Docker Compose từ v2.24.4** và một tên miền do Cloudflare quản lý DNS.

1. [Tạo Named Tunnel](docs/operations/NAMED_TUNNEL.md) và trỏ tên miền của bản demo tới `http://proxy:80`.
2. Đặt `TUNNEL_TOKEN` trong phiên PowerShell trên máy chủ theo hướng dẫn trên.
3. Thay `demo.example.org` bằng tên miền đã cấu hình rồi chạy lệnh sau.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\start-web.ps1 -NamedTunnel -Domain demo.example.org
```

Docker chạy `cloudflared`, Caddy, Java và MySQL. Lưu lượng đi qua tunnel, các cổng dịch vụ chỉ mở trong mạng Docker. Địa chỉ truy cập giữ nguyên sau mỗi lần khởi động lại. Duy trì nguồn điện và kết nối mạng cho máy chủ trong suốt buổi demo.

## Quy trình thu phí và đối soát

1. **Lập kỳ thu.** Ban quản trị cập nhật ngày chuyển đến và đơn giá. Kế toán nhập hóa đơn tiện ích rồi [xem trước và phát hành kỳ thu](docs/user-guide/USER_GUIDE.md#chuẩn-bị-và-phát-hành-kỳ-thu). Trong tháng chuyển đến, BlueMoon tính phí quản lý và dịch vụ theo m² dựa trên số ngày thực ở. Phí gửi xe máy và ô tô tính theo số ngày đăng ký của từng xe trong tháng.
2. **Gửi bảng kê.** Kế toán kiểm tra số tiền còn phải thu sau khi trừ tiền nộp trước, bổ sung căn mới và in thông báo cho từng căn hoặc cả kỳ.
3. **[Ghi nhận thanh toán](docs/user-guide/USER_GUIDE.md#ghi-nhận-thanh-toán).** Cư dân kiểm tra công nợ và báo chuyển khoản. Kế toán kiểm tra tiền vào rồi xác nhận. Trong **Lịch sử thu**, kế toán xuất biên lai PDF hoặc tải danh sách phiếu thu dạng CSV.
4. **[Đối soát sao kê](docs/user-guide/USER_GUIDE.md#nhập-và-đối-chiếu-sao-kê).** Kế toán nhập CSV và kiểm tra chênh lệch. Với giao dịch đã có phiếu thu, đối chiếu số phiếu và chọn **Ghép với phiếu đã thu** khi BlueMoon đưa ra gợi ý. Mỗi khoản tiền chỉ ghi nhận một lần.
5. **[Chốt sổ](docs/user-guide/USER_GUIDE.md#chốt-sổ-và-mở-lại).** Kế toán xử lý các giao dịch còn chờ, đối chiếu số liệu rồi chốt tháng hoặc năm.

> **Tiền nộp trước** · Một căn còn nợ 525.000 đồng và nộp 600.000 đồng. Khi kế toán chọn **Lưu và ghi số dư**, BlueMoon ghi nhận khoản nợ đã thanh toán đủ và giữ 75.000 đồng để trừ vào kỳ sau.

Chính sách [lãi chậm nộp](docs/user-guide/USER_GUIDE.md#thẻ-nhà-thầu-và-lãi-chậm-nộp) mặc định tắt. Khi có văn bản phê duyệt, Ban quản trị chọn khoản phí, thời gian ân hạn, lãi suất năm và ngày hiệu lực.

### Dữ liệu demo và VietQR

> **Chỉ dùng VietQR mẫu để minh họa. Không chuyển tiền thật.**

BlueMoon mặc định chạy với `BLUEMOON_PROFILE=demo`. Ứng dụng tạo mã QR ngay trên máy, điền số tiền còn nợ và nội dung `BM` kèm mã khoản thu. Người nhận mẫu là **Ban Quản lý Chung cư BlueMoon**, BIN `000000`, số tài khoản `0000000001`.

Để thử gửi thông báo kỳ thu, mở **Thu phí** rồi chọn **Thông báo thu phí** (Kế toán) hoặc **Thông báo & cảnh báo** (Ban quản trị). Chọn **Mô phỏng email**. Cư dân nhận thông báo trong ứng dụng. **Lịch sử email** lưu địa chỉ người nhận và trạng thái **Gửi giả lập**. Thao tác này độc lập với SMTP.

### Báo cáo thu chi trên điện thoại

Ban quản trị và kế toán chọn tháng để xem biểu đồ thu chi và tỷ lệ thu hồi công nợ. Cư dân đăng nhập cùng địa chỉ để tải sao kê phí cả năm của hộ mình. Trang báo cáo dùng chung dữ liệu và tài khoản với desktop.

[Thiết lập HTTPS](docs/operations/SETUP_AND_OPERATIONS.md#báo-cáo-thu-chi-trên-điện-thoại) · [Ký số báo cáo PDF năm](docs/operations/SETUP_AND_OPERATIONS.md#ký-số-báo-cáo-pdf-năm)

## Phạm vi đáp ứng yêu cầu

Các mã dưới đây đối chiếu với bộ tài liệu W02. Bảng phân biệt chức năng đang chạy trong BlueMoon với những tích hợp cần dịch vụ, thiết bị hoặc hồ sơ của đơn vị vận hành.

| ID tài liệu | Yêu cầu | Hiện trạng |
|---|---|---|
| RAW-014, NFR-013 | Thông báo đẩy trên điện thoại | Khi trang đang hiển thị, web kiểm tra cảnh báo khẩn cấp và xác nhận thanh toán mỗi 5 giây. Khi đóng trình duyệt, điện thoại không nhận được thông báo đẩy từ BlueMoon. |
| RAW-004, VS-03 | Gửi thông báo qua email hoặc Zalo | Cư dân nhận thông báo trong ứng dụng. Giao diện mô phỏng việc gửi email và lưu lịch sử. Bộ xử lý SMTP chạy riêng. BlueMoon chưa tích hợp Zalo. |
| RAW-005, VS-04 | Tự động nhận diện chuyển khoản | BlueMoon tạo VietQR và tự động gạch nợ khi giao dịch trong sao kê nhập vào khớp đủ điều kiện. Hệ thống chưa nhận giao dịch trực tiếp qua API ngân hàng. |
| RAW-030, PB-017 | Đối chiếu tiền thực tế tại ngân hàng | Mục **Kiểm tra chênh lệch** so sánh tiền vào trong sao kê CSV với phiếu thu và khoản đóng góp qua chuyển khoản đã ghi nhận. Kết quả này không xác nhận số dư thực tế của tài khoản ngân hàng. |
| RAW-020, PB-007, NFR-011 | Xuất Excel nhân khẩu theo mẫu nhà nước | Bản demo dùng mẫu nội bộ. BlueMoon hỗ trợ nạp mẫu Excel tùy chỉnh. Việc nghiệm thu cần mẫu chính thức của cơ quan tiếp nhận. |
| RAW-028, PB-027 | Sao kê phí hằng năm bằng PDF có mộc điện tử | BlueMoon ký số PDF khi đơn vị vận hành cấu hình chứng thư số. Bản demo xuất PDF chưa ký. Tệp PDF chưa hiển thị hình con dấu điện tử. |
| RAW-022 | Khóa thẻ thang máy và thẻ cửa | Ban quản trị ghi nhận cấp, khóa và mở lại thẻ trên phần mềm. Thao tác này chưa điều khiển đầu đọc thẻ, cửa hoặc thang máy thực tế. |

## Khôi phục mật khẩu bằng OTP

Cư dân chọn **Lấy lại mật khẩu**, nhập số CCCD/CMND và số điện thoại đã xác minh, sau đó nhập OTP để đặt mật khẩu mới. Mỗi mã dùng một lần, có hiệu lực 5 phút và bị khóa sau 5 lần nhập sai. Chọn **Yêu cầu mã mới** để nhận mã khác.

Khi hỗ trợ trực tiếp, quản trị viên xác minh danh tính cư dân, mở **Tài khoản & phân quyền → Thao tác → Cấp lại mật khẩu** rồi nhập lại mật khẩu quản trị.

<details>
<summary><strong>Thử khôi phục mật khẩu trên desktop</strong></summary>

Bật OTP mô phỏng khi chạy JavaFX với dữ liệu thử nghiệm.

```powershell
$env:BLUEMOON_DESKTOP_DEMO_OTP = 'true'
.\mvnw.cmd javafx:run
```

Quản trị viên đối chiếu số điện thoại với hồ sơ cư dân rồi chọn **Tài khoản & phân quyền → Thao tác → Xác minh số nhận OTP**. Cư dân nhập mã cố định `111111` để đặt lại mật khẩu. Ở chế độ này, ứng dụng xác thực mã ngay trên máy và bỏ qua bước gửi SMS.

</details>

<details>
<summary><strong>Cấu hình dịch vụ gửi OTP qua Twilio</strong></summary>

Đặt các biến môi trường sau trên máy chủ rồi khởi động `RecoveryServer`.

- **MySQL** dùng `BLUEMOON_DB_URL`, `BLUEMOON_DB_USER` và `BLUEMOON_DB_PASSWORD`.
- **Twilio** dùng `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN` và `TWILIO_MESSAGING_SERVICE_SID`.
- **Khóa xác thực** `BLUEMOON_RECOVERY_HMAC_KEY` chứa ít nhất 32 byte ngẫu nhiên, mã hóa Base64.

```powershell
.\mvnw.cmd '-Dbluemoon.mainClass=com.bluemoon.recovery.RecoveryServer' javafx:run
```

Dịch vụ lắng nghe tại `127.0.0.1:8091`. Đổi cổng bằng `BLUEMOON_RECOVERY_PORT`. Để cư dân truy cập từ xa, cấu hình reverse proxy HTTPS chuyển `POST /request` và `POST /complete` tới dịch vụ. Giới hạn nội dung yêu cầu ở 4 KB và đặt thời gian tối đa để đọc yêu cầu.

Cả desktop và web đều có **Lấy lại mật khẩu** trên màn hình đăng nhập. Khi chạy dịch vụ OTP trên máy khác, đặt `BLUEMOON_RECOVERY_URL` trên máy chạy JavaFX và máy chủ web trỏ tới địa chỉ HTTPS của dịch vụ. Chỉ bật `BLUEMOON_WEB_DEMO_OTP` khi thử với dữ liệu mẫu. Ứng dụng loại nội dung chứa CCCD, OTP và mật khẩu khỏi nhật ký.

</details>

## Cấu hình và vận hành

<details>
<summary><strong>Kết nối MySQL</strong></summary>

Mặc định, BlueMoon kết nối tới MySQL trong Docker tại `localhost:3307` theo giờ Việt Nam (UTC+7). Để dùng MySQL riêng, tạo cơ sở dữ liệu, cấp quyền cho tài khoản ứng dụng rồi đặt ba biến sau trong phiên PowerShell chạy BlueMoon.

```powershell
$env:BLUEMOON_DB_URL = 'jdbc:mysql://localhost:3307/bluemoon'
$env:BLUEMOON_DB_USER = 'bluemoon_app'
$env:BLUEMOON_DB_PASSWORD = (Get-Credential -UserName $env:BLUEMOON_DB_USER -Message 'MySQL').GetNetworkCredential().Password
```

Các biến trên chỉ thay đổi cách BlueMoon kết nối. Mật khẩu trong MySQL vẫn giữ nguyên.

</details>

<details>
<summary><strong>Tài khoản máy chủ và thông tin nhận tiền</strong></summary>

Docker Compose trong dự án dùng cho bản demo. Với `BLUEMOON_PROFILE=production`, đặt đủ ba biến kết nối MySQL trên máy chủ, dùng tài khoản ứng dụng riêng và tắt các cờ OTP demo. BlueMoon từ chối tài khoản `root` và mật khẩu mẫu.

Để hiện VietQR, dùng thông tin đã được Ban quản trị xác minh. Đặt tên ngân hàng trong `BLUEMOON_BANK_NAME`, chủ tài khoản trong `BLUEMOON_BANK_HOLDER`, số tài khoản trong `BLUEMOON_BANK_ACCOUNT` và mã BIN trong `BLUEMOON_BANK_BIN`. Khi thiếu thông tin, sai định dạng hoặc dùng BIN mẫu, BlueMoon ẩn mã QR và hướng dẫn cư dân liên hệ Ban quản trị.

</details>

<details>
<summary><strong>Nâng cấp dữ liệu</strong></summary>

1. Sao lưu cơ sở dữ liệu trước khi mở phiên bản mới.
2. Kiểm tra tài khoản gắn sai căn hộ và mã giao dịch trùng nhau sau khi bỏ khoảng trắng ở hai đầu và chuyển sang chữ hoa. Đối chiếu với chứng từ gốc để xử lý từng trường hợp.
3. Giữ nguyên volume và mở BlueMoon. Ứng dụng tự bổ sung bảng, cột và ràng buộc cần thiết, giữ nguyên phiếu thu và liên kết tài khoản với căn hộ.

</details>

## Kiểm thử

Chạy toàn bộ kiểm thử Java trong phiên Windows có giao diện đồ họa, với JDK 25 và Docker Desktop. Script tạo MySQL tạm trên một cổng cục bộ ngẫu nhiên, tách riêng khỏi dữ liệu demo. Ảnh giao diện JavaFX nằm trong `target/ui-review`.

```powershell
powershell.exe -NoProfile -File .\test-isolated.ps1
```

<details>
<summary><strong>Kiểm tra nhanh bằng Maven</strong></summary>

Nhóm kiểm thử này chạy độc lập với MySQL.

```powershell
.\mvnw.cmd "-Dtest=AuthorizationTest,BillingRulesTest,ResidenceChangeServiceTest,CsvExporterTest,FeeNoticePrinterTest,DemoDataSqlTest" test
```

</details>

<details>
<summary><strong>Kiểm tra web trên Chrome và Edge</strong></summary>

Cài Chrome, Edge, Node.js 24 và Docker Compose từ v2.24.4. Giữ cổng `18443` trống. Playwright kiểm tra đăng nhập HTTPS, phân quyền menu, điều hướng bằng bàn phím và xuất tệp PDF, XLSX.

```powershell
npm.cmd install --prefix .tools/web-qa --no-save playwright@1.65.2
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\test-web.ps1
```

Script tự khởi động các dịch vụ kiểm thử và dùng MySQL tạm trong RAM. Ảnh web và cây trợ năng nằm trong `target/web-review`.

</details>

<details>
<summary><strong>Kiểm tra kết nối nội bộ của Cloudflare Tunnel</strong></summary>

Bài kiểm thử dùng tên miền giả để kiểm tra cổng, xác thực và trang đăng nhập từ mạng Docker của `cloudflared` qua Caddy, Java và MySQL. Toàn bộ quá trình chạy cục bộ, độc lập với tài khoản Cloudflare.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\test-web.ps1 -TunnelOrigin
```

</details>

---

<p align="center">
  <a href="docs/user-guide/USER_GUIDE.md">Hướng dẫn sử dụng</a> ·
  <a href="docs/operations/SETUP_AND_OPERATIONS.md">Vận hành</a> ·
  <a href="docs/qa/QA.md">Kiểm thử</a> ·
  <a href="docs/README.md">Mục lục tài liệu</a>
</p>
