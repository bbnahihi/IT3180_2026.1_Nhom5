package com.bluemoon.ui;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import javafx.scene.image.WritableImage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public record PaymentQr(String bankBin, String account) {
    private static final BigDecimal MAX_QR_AMOUNT = new BigDecimal("9999999999999");

    public PaymentQr {
        if (!validRecipient(bankBin, account)) {
            throw new IllegalArgumentException("BIN ngân hàng hoặc số tài khoản nhận không hợp lệ.");
        }
    }

    record Recipient(Optional<PaymentQr> qr, String bankInformation, boolean demo) {}
    private static final Recipient RECIPIENT = recipient(System.getenv());

    static Recipient recipient(Map<String, String> env) {
        String bank = env.getOrDefault("BLUEMOON_BANK_NAME", "").strip();
        String account = env.getOrDefault("BLUEMOON_BANK_ACCOUNT", "").strip();
        String holder = env.getOrDefault("BLUEMOON_BANK_HOLDER", "").strip();
        String bin = env.getOrDefault("BLUEMOON_BANK_BIN", "").strip();
        String profile = env.getOrDefault("BLUEMOON_PROFILE", "demo").strip();
        if ("demo".equalsIgnoreCase(profile)) {
            var sample = new PaymentQr("000000", "0000000001");
            return new Recipient(Optional.of(sample), "DEMO – Không chuyển tiền thật. Ngân hàng mô phỏng · "
                    + sample.account() + " · Ban Quản lý Chung cư BlueMoon", true);
        }
        if ("production".equalsIgnoreCase(profile) && !bank.isEmpty() && !holder.isEmpty()
                && validRecipient(bin, account) && !"000000".equals(bin)) {
            return new Recipient(Optional.of(new PaymentQr(bin, account)),
                    "Chuyển khoản: " + bank + " · " + account + " · " + holder, false);
        }
        return new Recipient(Optional.empty(), "Thông tin chuyển khoản: Liên hệ Ban quản trị.", false);
    }

    public static boolean isDemo() {
        return RECIPIENT.demo();
    }

    public static String bankInformation() {
        return RECIPIENT.bankInformation();
    }

    public static Optional<PaymentQr> configured() {
        return RECIPIENT.qr();
    }

    public static String reference(long chargeId) {
        if (chargeId <= 0) throw new IllegalArgumentException("Mã khoản phải thu không hợp lệ.");
        return "BM" + chargeId;
    }

    static boolean supportsAmount(BigDecimal amount) {
        return amount != null && amount.signum() > 0 && amount.compareTo(MAX_QR_AMOUNT) <= 0
                && amount.stripTrailingZeros().scale() <= 0;
    }

    private BitMatrix matrix(long chargeId, BigDecimal amount) throws WriterException {
        if (!supportsAmount(amount)) throw new IllegalArgumentException("Số tiền không thể dùng với VietQR.");
        String recipient = field("00", bankBin) + field("01", account);
        String merchant = field("00", "A000000727") + field("01", recipient) + field("02", "QRIBFTTA");
        String body = "000201010212" + field("38", merchant) + "5303704"
                + field("54", amount.setScale(0).toPlainString()) + "5802VN"
                + field("62", field("08", reference(chargeId))) + "6304";
        String payload = body + "%04X".formatted(checksum(body));
        return new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 240, 240);
    }

    public static Optional<byte[]> configuredPng(long chargeId, BigDecimal amount) {
        var qr = configured();
        if (qr.isEmpty() || !supportsAmount(amount)) return Optional.empty();
        try {
            var matrix = qr.get().matrix(chargeId, amount);
            var image = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_BYTE_BINARY);
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    image.setRGB(x, y, matrix.get(x, y) ? 0 : 0xFFFFFF);
                }
            }
            var output = new ByteArrayOutputStream();
            return ImageIO.write(image, "png", output) ? Optional.of(output.toByteArray()) : Optional.empty();
        } catch (IOException | WriterException failure) {
            // Keep the manual transfer instructions available even if image generation fails.
            return Optional.empty();
        }
    }

    WritableImage image(long chargeId, BigDecimal amount) throws WriterException {
        var matrix = matrix(chargeId, amount);
        var image = new WritableImage(matrix.getWidth(), matrix.getHeight());
        var writer = image.getPixelWriter();
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                writer.setArgb(x, y, matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
            }
        }
        return image;
    }

    private static boolean validRecipient(String bankBin, String account) {
        return bankBin != null && bankBin.matches("[0-9]{6}")
                && account != null && account.matches("[0-9]{1,30}");
    }

    private static String field(String tag, String value) {
        return String.format(Locale.ROOT, "%s%02d%s", tag, value.length(), value);
    }

    // VietQR uses CRC-16/CCITT-FALSE over the ASCII payload including the checksum tag and length.
    private static int checksum(String payload) {
        int crc = 0xFFFF;
        for (int index = 0; index < payload.length(); index++) {
            crc ^= payload.charAt(index) << 8;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc << 1) ^ ((crc & 0x8000) == 0 ? 0 : 0x1021);
            }
            crc &= 0xFFFF;
        }
        return crc;
    }
}
