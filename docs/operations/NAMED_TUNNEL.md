# BlueMoon với đường dẫn cố định

Đặt một hostname như `demo.example.org` trên Cloudflare và giữ nguyên bản ghi DNS cùng Named Tunnel. Sau khi khởi động lại Docker hoặc đổi IP mạng, người dùng vẫn mở `https://demo.example.org`. Thay hostname ví dụ trong hướng dẫn bằng tên miền bạn quản lý.

Trình duyệt đi qua HTTPS tới Cloudflare. Container `cloudflared` mở kết nối đi ra Cloudflare và chuyển yêu cầu tới Caddy ở `http://proxy:80`. Caddy xác thực `preview` rồi gọi `app:8090`. Java dùng `db:3306`. Chế độ `-NamedTunnel` không công bố cổng nào trên máy chủ. Connector chỉ tham gia mạng `public` của Compose, tách khỏi mạng Java và MySQL.

## Chọn nơi chạy

- Windows có Docker Desktop phù hợp cho buổi trình bày. Bật Docker khi đăng nhập, tránh để máy ngủ khi cần truy cập từ xa. Đóng PowerShell sau khi khởi động vẫn giữ dịch vụ chạy.
- Nếu cần truy cập khi tắt laptop, dùng máy Linux chạy liên tục hoặc VPS. Có thể bắt đầu với 2 vCPU, 4 GB RAM và SSD 40 GB, sau đó đo với dữ liệu thực tế của buổi demo. Giữ một tiến trình web vì phiên nằm trong RAM. Đăng nhập lại sau khi Java khởi động lại.
- Cần tên miền đã kích hoạt DNS trên Cloudflare và quyền tạo tunnel, route và bản ghi DNS. Không cần IP tĩnh, chuyển tiếp cổng router hay Cloudflare Worker. Nếu mạng giới hạn kết nối đi ra, kiểm tra DNS và cổng 7844 TCP/UDP theo [hướng dẫn mạng của Cloudflare](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/configure-tunnels/tunnel-with-firewall/).

## 1. Chuẩn bị riêng tư trên Windows

Chạy từ thư mục chứa `compose.web.yaml` bằng Docker Compose v2.24.4 trở lên. Giữ nguyên project `bluemoon-web` và volume `web-data` qua các lần chạy. Nếu đã có dữ liệu web, sao lưu trước khi cập nhật. Thư mục `.tools/web` giữ cấu hình máy chủ và mật khẩu `preview`. Sao lưu riêng, giới hạn người đọc và không đưa lên Git.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\start-web.ps1
```

Mở `https://localhost:8443`. Caddy dùng chứng chỉ cục bộ. Đăng nhập lớp ngoài bằng `preview` và mật khẩu trong `.tools/web/access.txt`. Trên cơ sở dữ liệu mới, tự tạo quản trị viên ở `/setup` trước khi kết nối tunnel. Web độc lập khởi tạo dữ liệu trống. Dữ liệu mẫu của desktop nằm ở volume khác.

Chỉ dùng thông tin giả. Cấu hình này dùng OTP demo và email mô phỏng. Giữ kín mật khẩu `preview`. Có thể thêm Cloudflare Access với danh sách người được phép truy cập trước khi chia sẻ. Chưa dùng cấu hình này để xử lý dữ liệu cư dân hoặc thu tiền thật.

## 2. Thiết lập một lần trên Cloudflare

1. Vào Cloudflare Zero Trust, mở **Networks → Connectors → Cloudflare Tunnels**. Tạo tunnel loại **Cloudflared**, đặt tên dễ nhận biết và chọn quản lý từ dashboard. Lấy riêng giá trị token từ hướng dẫn cài connector. Docker Compose sẽ chạy connector.
2. Thêm **Published application route** cho hostname đã chọn. Nếu dashboard yêu cầu kết nối connector trước, chạy bước 3 rồi quay lại thêm route.

| Trường | Giá trị mẫu |
|---|---|
| Subdomain | `demo` |
| Domain | `example.org` |
| Path | Để trống |
| Service type | `HTTP` |
| URL của dịch vụ | `proxy:80` |
| HTTP Host Header | Để trống để giữ Host gốc, hoặc đặt chính xác `demo.example.org` |

3. Kiểm tra bản ghi DNS được tạo cho hostname và trỏ tới `<UUID>.cfargotunnel.com`. Nếu hostname đã dùng cho dịch vụ khác, chọn tên phụ chưa dùng. Không ghi đè DNS của dịch vụ đó.
4. Yêu cầu HTTPS ở Cloudflare cho hostname này, đặt quy tắc bỏ qua cache tại biên cho ứng dụng và giữ nguyên cookie, Origin, đường dẫn và query string. Không dùng `localhost` trong URL dịch vụ vì địa chỉ đó trỏ về chính container connector.

Xem [hướng dẫn chính thức về tunnel quản lý từ dashboard](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/get-started/create-remote-tunnel/).

## 3. Chạy connector cùng Docker

Nhập token vào lời nhắc ẩn ở máy triển khai. Nếu đã cấp `TUNNEL_TOKEN` bằng trình quản lý bí mật, chỉ cần lệnh khởi động trong khối `try`. Không gửi token qua chat, không lưu trong mã nguồn hoặc đối số lệnh. Người có quyền quản lý Docker có thể xem biến môi trường container.

```powershell
$domain = 'demo.example.org'
$secret = Read-Host 'Cloudflare Tunnel token' -AsSecureString
try {
    $env:TUNNEL_TOKEN = [System.Net.NetworkCredential]::new('', $secret).Password
    powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\start-web.ps1 -NamedTunnel -Domain $domain
    if ($LASTEXITCODE) { throw 'Khởi động thất bại' }
} finally {
    Remove-Item Env:TUNNEL_TOKEN -ErrorAction SilentlyContinue
    $secret.Dispose()
}
```

Bốn container dùng `restart: unless-stopped`. Sau khi Docker khởi động lại, connector hiện có dùng lại cấu hình của nó. Khi tạo lại container, cập nhật mã hoặc thay token thì chạy lại bước này với cùng hostname. Không chạy đồng thời `-Tunnel`, `-NamedTunnel` hoặc một connector thứ hai trỏ sang cơ sở dữ liệu khác. Khi chuyển sang chế độ này, cổng cục bộ 8443 và 18091 sẽ đóng.

## 4. Kiểm tra trước khi chia sẻ

```powershell
docker ps --filter label=com.docker.compose.project=bluemoon-web --format '{{.Names}}  {{.Status}}  {{.Ports}}'
curl.exe -sS -o NUL -w '%{http_code}' "https://$domain/healthz"
curl.exe -fsS -u preview "https://$domain/healthz"
```

- Xác nhận tunnel báo **Healthy** trên Cloudflare. `docker compose up --wait` chỉ xác nhận trạng thái cục bộ. Không có cổng host dạng `0.0.0.0:…->…` hoặc `127.0.0.1:…->…`.
- Với riêng lớp Caddy, lần gọi đầu trả 401. Lần thứ hai yêu cầu nhập mật khẩu `preview` và trả `ok`. Nếu bật Cloudflare Access, hoàn tất xác thực Access trong trình duyệt trước.
- Từ điện thoại dùng mạng di động, thử đăng nhập, mở bảng kê, xem trước kỳ, hủy, tải báo cáo rồi đăng xuất. Khởi động lại connector trong cửa sổ bảo trì và mở lại chính URL trên. Không phát hành thử trên sổ đang dùng.
- Lỗi 1033 thường do connector mất kết nối. Lỗi 502 cần kiểm tra `http://proxy:80` và trạng thái Caddy. Khi lỗi 400/403, kiểm tra HTTPS, Host và hostname truyền cho `-Domain`. Khi lỗi 503, kiểm tra sức khỏe Java và MySQL. Nếu mất token, xoay token trong dashboard và tạo lại connector.

Kiểm thử cục bộ bằng `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\test-web.ps1 -TunnelOrigin`. Bài thử dùng MySQL tạm, kiểm tra mạng, cổng, xác thực Caddy, `/healthz` và `/login`. Bài thử không kết nối Cloudflare hoặc thay đổi DNS.

## 5. Vận hành và quay lui

- Dùng `docker stats --no-stream` để theo dõi. Container `app` mặc định tối đa 1 GiB, JVM đặt trần heap theo 70% ngân sách đó. MySQL, Docker Desktop và quá trình build dùng bộ nhớ riêng. Có thể đặt `$env:WEB_APP_MEMORY = '1536m'` trước bước 3 nếu đã đo thấy cần thêm RAM khi xuất báo cáo lớn.
- Để ngừng truy cập ngoài, tắt route trong Cloudflare hoặc dừng đúng connector bằng lệnh dưới đây. Dừng connector trước khi đổi chế độ, chuyển máy hay phục hồi dữ liệu.

```powershell
$connector = docker ps -q --filter label=com.docker.compose.project=bluemoon-web --filter label=com.docker.compose.service=cloudflared
if ($connector) { docker stop $connector }
```

- Sao lưu hằng ngày và trước khi nâng cấp. Chạy lệnh dưới đây trong PowerShell, sau đó chuyển bản sao ra nơi lưu trữ riêng có kiểm soát truy cập. Lệnh ghi tệp trong container rồi sao chép nguyên byte, tránh lỗi mã hóa của Windows PowerShell 5.1.

```powershell
$db = docker ps -q --filter label=com.docker.compose.project=bluemoon-web --filter label=com.docker.compose.service=db
if (!$db -or @($db).Count -ne 1) { throw 'Kiểm tra container MySQL' }
$name = 'bluemoon-' + (Get-Date -Format yyyyMMdd-HHmmss) + '.sql'
$dest = Join-Path $HOME $name
if (Test-Path $dest) { throw 'Tệp sao lưu đã tồn tại' }
try {
    docker exec $db sh -c 'umask 077 && MYSQL_PWD=$MYSQL_ROOT_PASSWORD mysqldump -uroot --single-transaction --no-tablespaces --set-gtid-purged=OFF bluemoon > /tmp/$1' sh $name
    if ($LASTEXITCODE) { throw 'Không tạo được bản sao MySQL' }
    docker cp "${db}:/tmp/$name" $dest
    if ($LASTEXITCODE -or (Get-Item $dest).Length -eq 0) { throw 'Kiểm tra tệp sao lưu' }
    Get-FileHash $dest
} finally {
    docker exec $db rm -f "/tmp/$name"
}
```

- Thử khôi phục vào MySQL 8.4 riêng trước khi thay hệ thống đang chạy. Đối chiếu số kỳ, tổng phải thu, số phiếu, số dư và tài khoản. Ghi lại commit, bản sao và thời điểm trước khi nâng cấp. Khi quay lui dùng bản mã tương thích schema. Nếu cần phục hồi dữ liệu, trỏ ứng dụng về bản đã kiểm tra và giữ volume cũ để đối chiếu. Không xóa volume hoặc nạp lại dữ liệu demo.
