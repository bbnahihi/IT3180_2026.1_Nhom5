// Ví dụ — đặt vào package UI của app (đổi tên package cho khớp), gọi BlueMoonTheme.apply(scene) cho mọi Scene.
// Không chứa logic nghiệp vụ; chỉ nạp font, stylesheet và vài hàm định dạng dùng chung.

import java.text.NumberFormat;
import java.util.Locale;
import javafx.scene.Scene;
import javafx.scene.text.Font;

public final class BlueMoonTheme {

    private static final String[] FONTS = {
        "/fonts/BeVietnamPro-Regular.ttf",
        "/fonts/BeVietnamPro-Medium.ttf",
        "/fonts/BeVietnamPro-SemiBold.ttf",
        "/fonts/BeVietnamPro-Bold.ttf",
        "/fonts/IBMPlexSans-Medium.ttf",
        "/fonts/IBMPlexSans-SemiBold.ttf",
    };
    private static boolean fontsLoaded;

    /** Gọi một lần trước khi tạo Scene đầu tiên (ví dụ đầu Application.start). */
    public static synchronized void loadFonts() {
        if (fontsLoaded) return;
        for (String path : FONTS) {
            var url = BlueMoonTheme.class.getResource(path);
            if (url == null) throw new IllegalStateException("Thiếu font: " + path);
            Font f = Font.loadFont(url.toExternalForm(), 14);
            // Lần đầu chạy: kiểm tra tên họ font mà JavaFX đọc được. Nếu khác tên trong bluemoon.css
            // (ví dụ "Be Vietnam Pro SemiBold", "IBM Plex Sans SmBld") thì sửa trong CSS cho khớp.
            System.out.println("[BlueMoon] font " + path + " -> family=\"" + (f == null ? "LỖI" : f.getFamily()) + "\"");
        }
        fontsLoaded = true;
    }

    public static void apply(Scene scene) {
        loadFonts();
        scene.getStylesheets().add(BlueMoonTheme.class.getResource("/css/bluemoon.css").toExternalForm());
    }

    // ---- Định dạng dùng chung -------------------------------------------------

    private static final NumberFormat VND = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"));

    /** 10905500 -> "10.905.500 ₫" (một khoảng trắng trước ₫). */
    public static String money(long amount) {
        return VND.format(amount) + " ₫";
    }

    /** 77.14 -> "77,1%" */
    public static String percent(double value) {
        return String.format(Locale.forLanguageTag("vi-VN"), "%.1f%%", value);
    }

    private static final String[] AVATAR_COLORS = {"blue", "peach", "mint", "lilac", "butter", "aqua", "rose"};

    /** Màu avatar pastel cố định theo mã căn hộ hoặc tên — cùng đầu vào luôn cùng màu. */
    public static String avatarColor(String key) {
        return AVATAR_COLORS[Math.floorMod(key == null ? 0 : key.hashCode(), AVATAR_COLORS.length)];
    }

    /** "Trần Thị Hồng Nhung" -> "TN" (chữ đầu của họ + chữ đầu của tên). */
    public static String initials(String fullName) {
        if (fullName == null || fullName.isBlank()) return "?";
        String[] p = fullName.trim().split("\\s+");
        String first = p[0].substring(0, 1);
        String last = p.length > 1 ? p[p.length - 1].substring(0, 1) : "";
        return (first + last).toUpperCase(Locale.forLanguageTag("vi-VN"));
    }

    private BlueMoonTheme() {}
}
