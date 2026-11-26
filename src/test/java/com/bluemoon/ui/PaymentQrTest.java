package com.bluemoon.ui;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaymentQrTest {
    @Test
    void rendersVietQrWithAmountAndAnImmutableChargeReference() throws Exception {
        var qr = new PaymentQr("970436", "0000000001");
        var image = qr.image(7, new BigDecimal("125000.00"));
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        int[] pixels = new int[width * height];
        image.getPixelReader().getPixels(0, 0, width, height,
                javafx.scene.image.PixelFormat.getIntArgbInstance(), pixels, 0, width);
        var bitmap = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(width, height, pixels)));
        assertEquals("00020101021238540010A00000072701240006970436011000000000010208QRIBFTTA"
                + "530370454061250005802VN62070803BM763040467", new QRCodeReader().decode(bitmap).getText());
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
