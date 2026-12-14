package com.bluemoon.ui;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentQrTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "BLUEMOON_ISOLATED_UI", matches = "true")
    void demoWithoutBankSettingsLabelsTheNonRoutingDesktopQr() throws Exception {
        assertTrue(PaymentQr.bankInformation().startsWith("DEMO – Không chuyển tiền thật."));
        assertTrue(PaymentQr.bankInformation().contains("0000000001 · Ban Quản lý Chung cư BlueMoon"));
        String payload = decode(PaymentQr.configured().orElseThrow());
        assertTrue(payload.contains("0006000000011000000000010208QRIBFTTA"));
        assertTrue(payload.contains("54061250005802VN62070803BM76304"));
    }

    @Test
    void rendersVietQrWithAmountAndAnImmutableChargeReference() throws Exception {
        assertEquals("00020101021238540010A00000072701240006970436011000000000010208QRIBFTTA"
                + "530370454061250005802VN62070803BM763040467", decode(new PaymentQr("970436", "0000000001")));
    }

    private static String decode(PaymentQr qr) throws Exception {
        var image = qr.image(7, new BigDecimal("125000.00"));
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        int[] pixels = new int[width * height];
        image.getPixelReader().getPixels(0, 0, width, height,
                javafx.scene.image.PixelFormat.getIntArgbInstance(), pixels, 0, width);
        var bitmap = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(width, height, pixels)));
        return new QRCodeReader().decode(bitmap).getText();
    }

    @Test
    void onlyDemoCanUseTheSampleRecipient() {
        assertTrue(PaymentQr.recipient(Map.of()).demo());
        assertTrue(PaymentQr.recipient(Map.of("BLUEMOON_PROFILE", " Demo ", "BLUEMOON_BANK_BIN", " ")).demo());
        for (String profile : new String[]{"production", "", "prodution"}) {
            var recipient = PaymentQr.recipient(Map.of("BLUEMOON_PROFILE", profile));
            assertTrue(recipient.qr().isEmpty());
            assertFalse(recipient.demo());
        }
        for (String field : new String[]{"NAME", "HOLDER", "BIN", "ACCOUNT"}) {
            var recipient = PaymentQr.recipient(Map.of("BLUEMOON_PROFILE", "production", "BLUEMOON_BANK_" + field, "1"));
            assertTrue(recipient.qr().isEmpty());
            assertTrue(recipient.bankInformation().contains("Liên hệ Ban quản trị"));
        }
    }

    @Test
    void onlyProductionUsesConfiguredBankAndInvalidSettingsNeverFallBack() {
        var env = new HashMap<>(Map.of("BLUEMOON_BANK_NAME", " QA BANK ", "BLUEMOON_BANK_HOLDER", "QA HOLDER",
                "BLUEMOON_BANK_BIN", "970436", "BLUEMOON_BANK_ACCOUNT", "0000000002"));
        var sample = PaymentQr.recipient(Map.of());
        assertEquals(sample, PaymentQr.recipient(env));
        env.put("BLUEMOON_PROFILE", "demo");
        assertEquals(sample, PaymentQr.recipient(env));
        env.put("BLUEMOON_PROFILE", "production");
        var recipient = PaymentQr.recipient(env);
        assertFalse(recipient.demo());
        assertEquals(new PaymentQr("970436", "0000000002"), recipient.qr().orElseThrow());
        assertEquals("Chuyển khoản: QA BANK · 0000000002 · QA HOLDER", recipient.bankInformation());
        for (String bin : new String[]{"", "invalid", "000000"}) {
            env.put("BLUEMOON_BANK_BIN", bin);
            var missing = PaymentQr.recipient(env);
            assertTrue(missing.qr().isEmpty());
            assertTrue(missing.bankInformation().contains("Liên hệ Ban quản trị"));
        }
    }

    @Test
    void rejectsInvalidRecipientAndZeroBalance() {
        assertThrows(IllegalArgumentException.class, () -> new PaymentQr("invalid", "0000000001"));
        assertThrows(IllegalArgumentException.class, () -> new PaymentQr("970436", "invalid"));
        var qr = new PaymentQr("970436", "0000000001");
        assertThrows(IllegalArgumentException.class, () -> qr.image(7, BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> qr.image(0, BigDecimal.ONE));
    }
}
