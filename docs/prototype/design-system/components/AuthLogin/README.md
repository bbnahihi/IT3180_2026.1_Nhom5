# AuthLogin

Màn hình đăng nhập chia đôi: panel thương hiệu `moon-900` bên trái, form trên nền `surface` bên phải. Đăng nhập bằng email hoặc số điện thoại đã đăng ký — không có đăng ký tự do, không có đăng nhập qua Google, Facebook.

**Người dùng cung cấp:** email hoặc số điện thoại, mật khẩu, lựa chọn ghi nhớ đăng nhập.

- Bố cục `.bm-auth`: hai cột bằng nhau, đệm `space-3`. Panel `.bm-auth__brand` bo `radius-xl` như khung ứng dụng: logo + “BlueMoon”, tiêu đề 36/700 trắng (từ nhấn `gold-400`), mô tả `sidebar-ink`, minh họa bằng chính các thành phần thật (KpiCard, danh sách có StatusPill), hàng pha trăng trang trí, chấm chuyển trang.
- Form `.bm-auth__form` rộng tối đa 420px, căn giữa: tiêu đề 28/700 → mô tả → ô “Email hoặc số điện thoại” (icon user) → ô Mật khẩu (icon lock, nút hiện/ẩn) → “Ghi nhớ đăng nhập” + “Quên mật khẩu?” (mở AuthForgotPassword) → nút chính `--lg` rộng hết.
- Ô nhập cao `control-height-lg` 44px. Góc trên phải: “Cần hỗ trợ? Liên hệ Ban quản trị”. Chân: “Tài khoản do Ban quản trị cấp. Hãy đổi mật khẩu sau lần đăng nhập đầu tiên.”
- Tài khoản do Ban quản trị tạo trong “Tài khoản & phân quyền”; không có màn đăng ký. Khi cơ sở dữ liệu chưa có tài khoản nào, ứng dụng mở AuthFirstAdmin thay cho màn này.
- Lỗi đăng nhập: Alert `danger` ngay trên nút (“Email/số điện thoại hoặc mật khẩu không đúng.”) — không nói rõ sai trường nào.
- Enter = Đăng nhập. Focus đầu tiên vào ô Email hoặc số điện thoại.
