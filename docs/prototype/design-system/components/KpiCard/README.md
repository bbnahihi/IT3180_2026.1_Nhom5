# KpiCard

Thẻ chỉ số: nhãn, số lớn, nhãn xu hướng ▲/▼ % và (với tỉ lệ thu) thanh tiến độ.

**Người dùng cung cấp:** nhãn, giá trị đã định dạng, đơn vị (₫ hoặc %), phần trăm thay đổi so với kỳ trước, icon.

- Bốn thẻ của kỳ: Tổng phải thu · Đã thu · Còn phải thu · Tỉ lệ thu. Lưới `.bm-kpis` 4 cột, cách `space-4`.
- Số: `kpi-number` (IBM Plex Sans 600 28px); đơn vị nhỏ hơn, màu `ink-muted`.
- Xu hướng: mũi tên theo chiều số liệu (▲ tăng, ▼ giảm), màu theo ý nghĩa: `.bm-trend.is-good` (`success`) hoặc `.is-bad` (`danger`). Ví dụ “Còn phải thu” giảm là tốt → ▼ màu `success`.
- Tỉ lệ thu: `.bm-progress` (rãnh `surface-sunken`, phần đầy `blue-600`; đạt 100% đổi `.is-done` sang `success`).
- Ô icon `.bm-kpi__chip`; ô trăng `.is-moon` (nền `moon-900`, icon `gold-400`) chỉ dùng cho Tỉ lệ thu.
