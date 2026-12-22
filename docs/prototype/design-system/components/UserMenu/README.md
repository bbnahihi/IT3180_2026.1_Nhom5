# UserMenu

Thẻ người dùng ở cuối Topbar (avatar, tên, nhãn vai trò), bấm mở menu Đổi mật khẩu / Đăng xuất.

**Người dùng cung cấp:** họ tên, vai trò (Ban quản trị · Kế toán · Cư dân), email/tên đăng nhập.

- `.bm-user__card` trong Topbar: nền trong suốt, hover `surface-sunken`; avatar 40px pastel; vai trò là nhãn `.bm-role` (`blue-50` / `blue-700`).
- `.bm-menu`: `surface`, `radius-lg`, `shadow-popover`, cách thẻ 8px, căn phải.
- “Đổi mật khẩu” mở ChangePasswordDialog (mọi vai trò).
- “Đăng xuất” dùng `.is-danger` và luôn ở cuối. JavaFX: `ContextMenu` với `-fx-background-radius: 16`.
