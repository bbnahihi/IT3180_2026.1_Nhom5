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
$env:BLUEMOON_DB_URL = 'jdbc:mysql://localhost:3307/bluemoon'
$env:BLUEMOON_DB_USER = 'bluemoon_app'
$env:BLUEMOON_DB_PASSWORD = 'mat-khau-cua-ban'
.\mvnw.cmd javafx:run
```

Thay bằng cấu hình database bạn quản lý. Không đưa mật khẩu thật vào file được commit. Xong việc thì xóa biến:

```powershell
Remove-Item Env:BLUEMOON_DB_URL, Env:BLUEMOON_DB_USER, Env:BLUEMOON_DB_PASSWORD
```

Thông tin trong `compose.yaml` chỉ dùng cho local/demo, không dùng với dữ liệu thật.

## Triển khai web

### Tên miền cố định với Docker và Cloudflare Named Tunnel

1. Kiểm tra Docker Compose từ v2.24.4 và hai tệp `compose.web.yaml`, `compose.tunnel.yaml` trong bản mã đang chạy.
2. Chạy `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\start-web.ps1`. Mở `https://localhost:8443`, đăng nhập lớp ngoài bằng `preview` với mật khẩu trong `.tools/web/access.txt`, rồi tạo quản trị viên đầu tiên nếu cơ sở dữ liệu trống.
3. Làm theo [hướng dẫn Named Tunnel](NAMED_TUNNEL.md) để tạo hostname, cấp token qua môi trường và chạy `-NamedTunnel`. Trên Cloudflare, đặt dịch vụ là `http://proxy:80`. Docker giữ nguyên volume web và đóng các cổng host khi chuyển chế độ.
4. Xác nhận connector báo **Healthy**, thử đăng nhập từ mạng khác và kiểm tra lại sau khi khởi động lại Docker. Tên miền giữ nguyên khi IP thay đổi. Dịch vụ cần máy chạy Docker luôn có mạng.

Web độc lập có MySQL riêng. Để cùng xem dữ liệu desktop trên máy cục bộ, dùng [web cục bộ ở cổng 8090](../../README.md#chạy-web-dùng-chung-dữ-liệu-desktop). Không công bố cổng MySQL, Java hoặc giao diện quản trị Docker ra Internet. Các cấu hình sau dành cho demo kín với OTP cố định và email mô phỏng. Chỉ dùng dữ liệu giả và giữ khóa ngoài Git, ảnh chụp và nhật ký.

### Các cách triển khai khác

#### 1. Cloudflare Containers

Dùng khi có Cloudflare Workers hỗ trợ Containers (có thể tính phí), Docker đang chạy lúc build, Node.js 24 và một database MySQL 8.4 riêng, bền vững, truy cập được từ container qua TLS. Cấp tài khoản riêng trên đúng schema, gồm quyền tạo, sửa bảng và chỉ mục khi nâng cấp. Không dùng root. Chứng chỉ máy chủ MySQL phải hợp lệ với hostname và được JVM tin cậy. Không lưu MySQL trong filesystem tạm của container. Vercel hoặc Pages tĩnh không chạy trực tiếp HTTP server Java 25 này.

Từ gốc repo, kiểm tra trước, chưa đưa gì lên mạng:

```powershell
npm.cmd --prefix cloudflare ci
npm.cmd --prefix cloudflare test
npm.cmd --prefix cloudflare run check
```

Khi sẵn sàng phát hành, kiểm tra `name` trong `wrangler.jsonc` không trùng Worker đang dùng. Đăng nhập Cloudflare và chạy:

```powershell
.\cloudflare\node_modules\.bin\wrangler.cmd login
npm.cmd --prefix cloudflare run deploy
```

Lần đầu Worker trả **503** cho đến khi đủ cấu hình. Tại **Workers & Pages → Worker vừa tạo → Settings → Variables and Secrets**, đặt cả năm giá trị dưới dạng **Secret**, lưu và triển khai thay đổi:

| Tên | Giá trị |
|---|---|
| `BLUEMOON_WEB_ORIGIN` | Chính xác URL HTTPS của Worker, ví dụ `https://bluemoon-web.example.workers.dev` (không dấu `/` cuối). |
| `BLUEMOON_DB_URL` | `jdbc:mysql://db.example.org:3306/bluemoon?sslMode=VERIFY_IDENTITY`, thay host, port và tên database. Không thêm tùy chọn khác hoặc nhúng mật khẩu. |
| `BLUEMOON_DB_USER` | Tài khoản MySQL dành riêng cho web. |
| `BLUEMOON_DB_PASSWORD` | Mật khẩu tài khoản đó. |
| `WEB_ACCESS_KEY` | Khóa ngẫu nhiên lưu bằng trình quản lý mật khẩu, 32–128 ký tự ASCII gồm chữ, số, `_` hoặc `-`. |

Mở URL, đăng nhập bằng `preview` và `WEB_ACCESS_KEY`, xác nhận `/healthz` trả `ok`. Trên database trống, **tự tạo quản trị viên đầu tiên tại `/setup` trước khi chia sẻ khóa**. Chưa xác thực phải nhận 401; 403 thường do sai tên miền. Nếu thay cấu hình kết nối, khởi động lại container để nhận biến mới. Chỉ dùng một instance vì phiên ở RAM. Sau 35 phút không có request, container có thể ngủ; lần mở đầu chậm hơn, phải đăng nhập lại khi khởi động lại và nhắc nợ chỉ chạy khi JVM hoạt động. Tắt hoặc xóa deployment trong Cloudflare khi kết thúc demo để dừng phát sinh chi phí; sao lưu database riêng.

#### 2. Docker cục bộ hoặc connector cài trên máy chủ

Chạy `powershell -ExecutionPolicy Bypass -File .\start-web.ps1`. Docker Compose khởi tạo MySQL riêng, ứng dụng và Caddy; không nạp lại dữ liệu mẫu. Cổng mặc định chỉ nghe loopback. Giữ kín và sao lưu `.tools/web/.env` cùng `.tools/web/access.txt` ngoài Git; nếu mất phải khôi phục đúng cặp khóa của volume. Mở `https://localhost:8443`, dùng tên `preview` và mật khẩu trong `access.txt`, sau đó tạo quản trị viên. Chứng chỉ phát hành bởi CA nội bộ của Caddy, không phải chứng chỉ công cộng.

**Chia sẻ tạm**: cài `cloudflared`. Trong cửa sổ thứ nhất chạy `cloudflared tunnel --url http://127.0.0.1:18091`. Giữ cửa sổ mở, lấy hostname ngẫu nhiên Cloudflare cấp. Trong cửa sổ thứ hai chạy lệnh sau, thay hostname ví dụ:

```powershell
powershell -ExecutionPolicy Bypass -File .\start-web.ps1 -Tunnel -Domain ten-ngau-nhien.trycloudflare.com -SkipBuild
```

**Nếu đã cài connector trực tiếp trên máy chủ**, tạo Cloudflare Tunnel với public hostname trỏ tới `http://127.0.0.1:18091`, giữ nguyên Host, bắt buộc HTTPS tại Cloudflare và không cache nội dung. Khi dùng `-NamedTunnel` trong Docker, địa chỉ tương ứng là `http://proxy:80`. Chạy `powershell -ExecutionPolicy Bypass -File .\start-web.ps1 -Tunnel -Domain demo.example.org` với hostname của mình. Nếu đã chạy connector dạng service thì không cần token trong shell. Nếu chưa, đưa `TUNNEL_TOKEN` vào môi trường từ kho bí mật trước khi chạy, script sẽ chạy `cloudflared` ở foreground. Không ghi token vào lệnh hoặc source.

Chỉ chia sẻ URL HTTPS sau khi tạo quản trị viên. Tunnel cần máy chủ đang bật. Dừng connector để ngừng chia sẻ rồi chạy lại script không có `-Tunnel -Domain` để trở về localhost. Mỗi lần đổi origin đều làm mất phiên web cũ. Để dừng mà không xóa dữ liệu, chọn **Stop** cho nhóm `bluemoon-web` trong Docker Desktop. Không xóa volume.

#### 3. Máy chủ Docker có DNS và IP công khai

Chỉ khi muốn mở trực tiếp cổng 80/443, trỏ DNS tới máy chủ và chạy `powershell -ExecutionPolicy Bypass -File .\start-web.ps1 -Domain demo.example.org` **không** có `-Tunnel`. Caddy tự xin chứng chỉ. Cả hai cổng sẽ nghe trên mọi interface; bảo vệ bằng tường lửa và giới hạn người truy cập. Cần sao lưu MySQL trước các lần nâng cấp.

## Mẫu xuất nhân khẩu

Mặc định xuất XLSX nội bộ. Khi có mẫu đã duyệt, đặt `BLUEMOON_ROSTER_TEMPLATE` tới tệp XLSX tin cậy, `BLUEMOON_ROSTER_UNIT` tới đơn vị và `BLUEMOON_ROSTER_VERSION` tới phiên bản trên máy chạy Java. Với Docker, gắn mẫu chỉ đọc và truyền ba biến vào service `app`. Dùng một trang tính, không macro, liên kết ngoài hoặc công thức. Đặt `{{name}}` và các ô cần thiết trên **một dòng mẫu**: `{{number}}`, `{{apartment}}`, `{{household}}`, `{{birth}}`, `{{gender}}`, `{{id}}`, `{{relationship}}`, `{{arrival}}`, `{{status}}`, `{{departure}}`, `{{location}}`. Dùng `{{unit}}`, `{{version}}`, `{{date}}` trong tiêu đề. Kiểm tra bản in với đơn vị nhận trước khi sử dụng chính thức.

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

## Báo cáo thu chi trên điện thoại

1. Dùng cùng database đã được BlueMoon desktop khởi tạo và cập nhật schema. Đặt `BLUEMOON_DB_URL`, `BLUEMOON_DB_USER` và `BLUEMOON_DB_PASSWORD` trong môi trường của dịch vụ trên máy chủ.
2. Đặt `BLUEMOON_REPORT_ORIGIN` bằng địa chỉ HTTPS dành riêng cho báo cáo, ví dụ `https://baocao.example.org`. Dùng địa chỉ gốc, không thêm đường dẫn, dấu `/` cuối hoặc cổng mặc định `443`. Nếu dùng cổng HTTPS khác, ghi cổng trong địa chỉ. Đặt `BLUEMOON_REPORT_PORT` nếu cần đổi cổng nội bộ `8092`.
3. Chạy dịch vụ bằng JDK 25.

   ```powershell
   .\mvnw.cmd '-Dbluemoon.mainClass=com.bluemoon.report.FinanceReportServer' javafx:run
   ```

4. Cấu hình reverse proxy HTTPS với chứng thư được điện thoại tin cậy. Chuyển mọi đường dẫn ở địa chỉ dành riêng cho báo cáo đến `http://127.0.0.1:8092` trên cùng máy, giữ nguyên phương thức, query, `Origin`, cookie và các tiêu đề phản hồi. Giới hạn body ở 4 KB, đặt thời gian chờ đọc yêu cầu và giữ mật khẩu, cookie và nội dung form ngoài log proxy.
5. Từ điện thoại truy cập địa chỉ HTTPS. Kiểm tra lần lượt với tài khoản quản trị và kế toán, đổi một tháng rồi đăng xuất. Tài khoản cư dân chỉ mở được trang sao kê của hộ. Phiên hết hạn sau 30 phút hoặc khi dịch vụ khởi động lại. Thay mật khẩu, đổi quyền hoặc khóa tài khoản bằng luồng quản trị thu hồi phiên đang dùng.

## Ký số báo cáo PDF năm

Để ký sao kê cư dân, cấu hình ba biến dưới đây trong môi trường máy chủ chạy `FinanceReportServer`, rồi khởi động lại dịch vụ. Trên máy desktop của cư dân, chỉ cần đặt `BLUEMOON_REPORT_ORIGIN` bằng địa chỉ HTTPS ở trên để hiện nút mở trang sao kê ký số.

| Biến | Giá trị |
|---|---|
| `BLUEMOON_REPORT_KEYSTORE` | Đường dẫn đến tệp `.p12` hoặc `.pfx` có khóa ký RSA hoặc EC và chuỗi chứng thư. |
| `BLUEMOON_REPORT_KEYSTORE_PASSWORD` | Mật khẩu kho khóa và mục khóa riêng. |
| `BLUEMOON_REPORT_KEY_ALIAS` | Bí danh của mục khóa riêng dùng để ký. |

Giữ kho khóa ngoài repo và giới hạn quyền đọc cho tài khoản hệ điều hành của dịch vụ. Nếu bỏ cả ba biến, dịch vụ vẫn phục vụ báo cáo thu-chi và báo chưa cấu hình ký số trên trang cư dân. Nếu cấu hình thiếu hoặc không hợp lệ, dịch vụ báo lỗi khi khởi động. Để nghiệm thu, tải sao kê bằng tài khoản cư dân có giao dịch, đối chiếu mã phiếu và số tiền của hộ, rồi mở bảng chữ ký trong trình đọc PDF để kiểm tra chữ ký CMS và chuỗi tin cậy của chứng thư được đơn vị phê duyệt.

Với bản **Xuất PDF năm** của Ban quản trị và kế toán trên máy desktop chuyên dùng được đơn vị giao quyền ký, cấu hình cùng ba biến cho tiến trình desktop nếu quy trình vận hành yêu cầu ký báo cáo đó. Khi không cấu hình, bản xuất ghi rõ trạng thái chưa ký. Lỗi cấu hình không ghi đè tệp đích.

## Cập nhật và kiểm tra

- Sao lưu database trước khi đổi schema hoặc cập nhật phiên bản.
- Đọc thay đổi trong `src/main/resources/db/schema.sql` và `DatabaseBootstrap` trước khi cập nhật dữ liệu cũ. Script khởi tạo của Docker chỉ chạy lúc tạo volume mới.
- Kiểm tra theo [hướng dẫn QA](../qa/QA.md). Quy trình hiện tại dùng database demo ở cổng `3307`; đừng chạy test có ghi dữ liệu khi người khác đang dùng database đó.
- Báo lỗi thì ghi phiên bản Java, commit đang chạy, trạng thái container và thao tác dẫn tới lỗi. Đừng gửi mật khẩu hay thông tin cá nhân vào báo cáo.
