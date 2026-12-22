# Avatar

Avatar chữ cái tắt màu pastel: tròn cho cư dân/người dùng, vuông bo cho căn hộ.

**Người dùng cung cấp:** họ tên (hoặc mã căn hộ) và kích thước.

- Chữ cái tắt = chữ đầu của họ + chữ đầu của tên (“Trần Thị Hồng Nhung” → TN, “Đặng Thu Hương” → ĐH). Căn hộ: hiện nguyên mã căn trong hệ thống (“A101”), chữ 11px.
- Màu: `hash(mã) % 7` → một trong `.is-blue · peach · mint · lilac · butter · aqua · rose`.
- Kích thước: `--sm` 24 · mặc định 32 · `--lg` 40 · `--xl` 56. `.bm-who` ghép avatar + tên + dòng phụ.
- Không dùng ảnh người thật.
