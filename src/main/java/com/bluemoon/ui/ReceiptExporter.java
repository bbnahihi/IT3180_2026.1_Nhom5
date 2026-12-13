package com.bluemoon.ui;

import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentRecord;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.printing.PDFPageable;

import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class ReceiptExporter {
    private static final String TITLE = "BIÊN LAI THU TIỀN";
    private static final int MARGIN = 50;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private ReceiptExporter() {}

    static void save(Window owner, PaymentRecord payment) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Xuất PDF biên lai");
        chooser.setInitialFileName("bien-lai-" + code(payment) + ".pdf");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Tệp PDF (*.pdf)", "*.pdf"));
        File selected = chooser.showSaveDialog(owner);
        if (selected == null) return;
        File target = selected.getName().toLowerCase(Locale.ROOT).endsWith(".pdf")
                ? selected : new File(selected.getParentFile(), selected.getName() + ".pdf");
        if (target.exists() && !Ui.confirmOverwrite(owner, target.getName())) return;
        try {
            writePdf(target.toPath(), List.of(payment));
        } catch (IOException exception) {
            Ui.error("Không xuất được PDF biên lai", exception);
            return;
        }
        Ui.info("Đã xuất tệp PDF", "Tệp đã được lưu tại:\n" + target.getAbsolutePath());
    }

    static void print(List<PaymentRecord> payments) throws IOException, PrinterException {
        PrinterJob job = PrinterJob.getPrinterJob();
        if (job.getPrintService() == null) {
            throw new PrinterException("Kết nối máy in hoặc chọn máy in PDF trong cài đặt hệ thống.");
        }
        job.setJobName("Biên lai thu tiền BlueMoon");
        try (PDDocument document = new PDDocument()) {
            addReceipts(document, payments);
            job.setPageable(new PDFPageable(document));
            if (job.printDialog()) job.print();
        }
    }

    static void writePdf(Path target, List<PaymentRecord> payments) throws IOException {
        Path temporary = Files.createTempFile(target.toAbsolutePath().getParent(), ".bluemoon-receipt-", ".tmp");
        try {
            try (PDDocument document = new PDDocument()) {
                addReceipts(document, payments);
                document.save(temporary.toFile());
            }
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static byte[] pdf(PaymentRecord payment) throws IOException {
        return pdf(List.of(payment));
    }

    public static byte[] pdf(List<PaymentRecord> payments) throws IOException {
        if (payments.isEmpty()) throw new IllegalArgumentException("Chọn ít nhất một phiếu thu.");
        var output = new ByteArrayOutputStream();
        try (var document = new PDDocument()) {
            addReceipts(document, payments);
            document.save(output);
        }
        return output.toByteArray();
    }

    private static void addReceipts(PDDocument document, List<PaymentRecord> payments) throws IOException {
        try (var fontFile = ReceiptExporter.class.getResourceAsStream(
                "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
            if (fontFile == null) throw new IOException("Không tìm thấy phông chữ để tạo biên lai.");
            // The print job renders the document before it is saved, so it needs the full embedded font.
            PDFont font = PDType0Font.load(document, fontFile, false);
            for (PaymentRecord payment : payments) {
                PDPage page = new PDPage(PDRectangle.A4);
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    float y = page.getMediaBox().getHeight() - MARGIN;
                    y = writeRow(content, font, 11, y, "BAN QUẢN TRỊ TÒA NHÀ CHUNG CƯ BLUEMOON");
                    y = writeRow(content, font, 19, y - 8, TITLE) - 12;
                    for (String row : rows(payment)) {
                        y = writeRow(content, font, 12, y, row);
                    }
                }
            }
        }
    }

    private static List<String> rows(PaymentRecord payment) {
        return List.of(
                "Mã biên lai: " + code(payment),
                "Ngày thu: " + payment.paidAt().format(DATE),
                "Căn hộ: " + payment.apartmentCode(),
                "Người nộp: " + payment.payerName(),
                "Khoản thu: " + payment.feeName(),
                "Kỳ thu: " + payment.period(),
                "Số tiền nhận: " + money(payment.amount()),
                "Đã cấn trừ: " + money(payment.appliedAmount()),
                "Nộp dư: " + money(payment.amount().subtract(payment.appliedAmount())),
                "Hình thức: " + (payment.method() == PaymentMethod.CASH ? "Tiền mặt" : "Chuyển khoản"),
                "Mã giao dịch: " + (payment.reference() == null || payment.reference().isBlank() ? "—" : payment.reference()),
                "Người ghi nhận: " + payment.recordedBy());
    }

    private static String code(PaymentRecord payment) {
        return "PT-" + payment.id();
    }

    private static String money(BigDecimal amount) {
        return NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).format(amount) + " VND";
    }

    private static float writeRow(PDPageContentStream content, PDFont font, int size, float y, String text)
            throws IOException {
        String remaining = Normalizer.normalize(text, Normalizer.Form.NFC).replaceAll("(?U)\\s+", " ").strip();
        try {
            font.encode(remaining);
        } catch (IllegalArgumentException exception) {
            throw new IOException("Biên lai có ký tự mà phông chữ PDF không hỗ trợ.", exception);
        }
        float width = (PDRectangle.A4.getWidth() - 2 * MARGIN) * 1000 / size;
        while (!remaining.isEmpty()) {
            int end = remaining.length();
            while (font.getStringWidth(remaining.substring(0, end)) > width) {
                end = remaining.offsetByCodePoints(end, -1);
            }
            if (end < remaining.length()) {
                int space = remaining.lastIndexOf(' ', end);
                if (space > 0) end = space;
            }
            content.beginText();
            content.setFont(font, size);
            content.newLineAtOffset(MARGIN, y);
            content.showText(remaining.substring(0, end));
            content.endText();
            remaining = remaining.substring(end).stripLeading();
            y -= size + 7;
        }
        return y;
    }
}
