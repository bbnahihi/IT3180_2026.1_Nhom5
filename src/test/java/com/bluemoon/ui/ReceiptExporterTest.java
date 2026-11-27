package com.bluemoon.ui;

import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentRecord;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReceiptExporterTest {
    @Test
    void receiptPdfIdentifiesPaymentAndShowsTheActualSurplus(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("receipt.pdf");
        ReceiptExporter.writePdf(file, List.of(payment(42, PaymentMethod.BANK_TRANSFER, "BANK-293")));

        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            assertEquals(1, document.getNumberOfPages());
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("Mã biên lai: PT-42"));
            assertTrue(text.contains("Căn hộ: B-1204"));
            assertTrue(text.contains("Khoản thu: Phí quản lý"));
            assertTrue(text.contains("Ngày thu: 03/11/2026"));
            assertFalse(text.contains("08:45"));
            assertTrue(text.contains("Số tiền nhận: 1.250.000 VND"));
            assertTrue(text.contains("Đã cấn trừ: 1.000.000 VND"));
            assertTrue(text.contains("Nộp dư: 250.000 VND"));
            assertTrue(text.contains("Mã giao dịch: BANK-293"));
        }
    }

    @Test
    void batchUsesOnePagePerPaymentInInputOrder(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("batch.pdf");
        ReceiptExporter.writePdf(file, List.of(
                payment(56, PaymentMethod.CASH, null), payment(42, PaymentMethod.BANK_TRANSFER, "BANK-293")));

        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            assertEquals(2, document.getNumberOfPages());
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setEndPage(1);
            String firstPage = stripper.getText(document);
            assertTrue(firstPage.contains("PT-56"));
            assertTrue(firstPage.contains("Mã giao dịch: —"));
            assertFalse(firstPage.contains("BANK-293"));
            stripper.setEndPage(2);
            stripper.setStartPage(2);
            String secondPage = stripper.getText(document);
            assertTrue(secondPage.contains("PT-42"));
            assertTrue(secondPage.contains("BANK-293"));
            assertFalse(secondPage.contains("PT-56"));
        }
    }

    private static PaymentRecord payment(long id, PaymentMethod method, String reference) {
        return new PaymentRecord(id, "B-1204", "Nguyễn An", "Phí quản lý", "11/2026",
                LocalDateTime.of(2026, 11, 3, 8, 45), "Nguyễn Bình", new BigDecimal("1250000.00"),
                new BigDecimal("1000000.00"), method, reference, null, "Kế toán");
    }
}
