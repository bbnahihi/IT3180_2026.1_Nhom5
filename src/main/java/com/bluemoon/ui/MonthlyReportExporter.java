package com.bluemoon.ui;

import com.bluemoon.model.MonthlyFinanceReport;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.NumberFormat;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

final class MonthlyReportExporter {
    private static final NumberFormat MONEY = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
    private static final float LEFT = 50;
    private static final float RIGHT = PDRectangle.A4.getWidth() - 50;
    // Right edges for the annual table: one column per figure, aligned so amounts of any width stay inside the page.
    private static final float[] ANNUAL_EDGES = {255, 330, 405, 480, 540, RIGHT};
    private static final List<Item> ITEMS = List.of(
            new Item("Tiền thu trong tháng", MonthlyFinanceReport::cashReceived),
            new Item("Chi phí trong tháng", MonthlyFinanceReport::expenses),
            new Item("Chênh lệch thu – chi", MonthlyFinanceReport::netCash),
            new Item("Phải thu của kỳ", MonthlyFinanceReport::due),
            new Item("Đã thu hồi của kỳ", MonthlyFinanceReport::recovered),
            new Item("Còn nợ của kỳ", MonthlyFinanceReport::outstanding));

    record AnnualLine(YearMonth month, MonthlyFinanceReport report) {}

    @FunctionalInterface
    interface FileWriter {
        void write(Path target) throws IOException;
    }

    private MonthlyReportExporter() {}

    static void saveWorkbook(Window owner, YearMonth month, MonthlyFinanceReport report) {
        save(owner, "Xuất Excel báo cáo tháng", "bao-cao-thu-chi-" + fileName(month) + ".xlsx",
                "Bảng tính Excel (*.xlsx)", "*.xlsx", "Không xuất được tệp Excel",
                target -> writeWorkbook(target, month, report));
    }

    static void saveMonthlyPdf(Window owner, YearMonth month, MonthlyFinanceReport report) {
        save(owner, "Xuất PDF báo cáo tháng", "bao-cao-thu-chi-" + fileName(month) + ".pdf",
                "Tệp PDF (*.pdf)", "*.pdf", "Không xuất được tệp PDF",
                target -> writeMonthlyPdf(target, month, report));
    }

    static void saveAnnualPdf(Window owner, int year, List<AnnualLine> lines) {
        save(owner, "Xuất PDF báo cáo năm", "bao-cao-thu-chi-nam-" + year + ".pdf",
                "Tệp PDF (*.pdf)", "*.pdf", "Không xuất được tệp PDF",
                target -> writeAnnualPdf(target, year, lines, AnnualReportSigner.configured()));
    }

    private static void save(Window owner, String title, String fileName, String filterName,
                             String pattern, String failureTitle, FileWriter writer) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.setInitialFileName(fileName);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(filterName, pattern));
        File selected = chooser.showSaveDialog(owner);
        if (selected == null) return;
        String extension = pattern.substring(1);
        File target = selected.getName().toLowerCase(Locale.ROOT).endsWith(extension)
                ? selected : new File(selected.getParentFile(), selected.getName() + extension);
        if (target.exists()) {
            Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
                    "Tệp đã tồn tại. Ghi đè tệp này?", ButtonType.OK, ButtonType.CANCEL);
            confirmation.setTitle("Xác nhận ghi đè");
            confirmation.setHeaderText(target.getName());
            confirmation.initOwner(owner);
            if (confirmation.showAndWait().filter(ButtonType.OK::equals).isEmpty()) return;
        }
        try {
            writer.write(target.toPath());
        } catch (IOException exception) {
            Ui.error(failureTitle, exception);
            return;
        }
        Ui.info("Đã xuất tệp", "Tệp đã được lưu tại:\n" + target.getAbsolutePath());
    }

    static void writeWorkbook(Path target, YearMonth month, MonthlyFinanceReport report) throws IOException {
        replaceFile(target, temporary -> createWorkbook(temporary, month, report));
    }

    private static void createWorkbook(Path target, YearMonth month, MonthlyFinanceReport report) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Báo cáo");
            row(sheet.createRow(0), "BÁO CÁO THU – CHI – CÔNG NỢ THÁNG " + label(month));
            row(sheet.createRow(2), "Chỉ tiêu", "Số tiền (VND)");
            for (int index = 0; index < ITEMS.size(); index++) {
                Item item = ITEMS.get(index);
                Row row = sheet.createRow(3 + index);
                row.createCell(0).setCellValue(item.label());
                row.createCell(1).setCellValue(item.amount().apply(report).doubleValue());
            }
            row(sheet.createRow(10), "Tỷ lệ thu hồi", recovery(report));
            row(sheet.createRow(12), "Tiền thu là tiền thực nhận trong tháng (phiếu thu và đóng góp). "
                    + "Đã thu hồi của kỳ tính trên các khoản phải thu của kỳ nên không cộng lại vào số liệu tháng.");
            sheet.setColumnWidth(0, 9000);
            sheet.setColumnWidth(1, 6000);
            try (var output = Files.newOutputStream(target)) {
                workbook.write(output);
            }
        }
    }

    static void writeMonthlyPdf(Path target, YearMonth month, MonthlyFinanceReport report) throws IOException {
        List<String[]> rows = new ArrayList<>();
        for (Item item : ITEMS) rows.add(new String[]{item.label(), money(item.amount().apply(report))});
        rows.add(new String[]{"Tỷ lệ thu hồi", recovery(report)});
        writePdf(target, "BÁO CÁO THU – CHI – CÔNG NỢ THÁNG " + label(month), rows,
                new float[]{RIGHT}, null);
    }

    static void writeAnnualPdf(Path target, int year, List<AnnualLine> lines, AnnualReportSigner signer) throws IOException {
        List<String[]> rows = new ArrayList<>();
        for (AnnualLine line : lines) {
            MonthlyFinanceReport report = line.report();
            rows.add(new String[]{label(line.month()),
                    money(report.cashReceived()), money(report.expenses()), money(report.netCash()),
                    money(report.due()), money(report.recovered()), money(report.outstanding())});
        }
        String footer = "Cột số liệu: Tiền thu – Chi phí – Chênh lệch – Phải thu – Đã thu hồi – Còn nợ\n"
                + (signer == null ? "Bản xuất chưa ký số và chưa đóng dấu điện tử."
                : "Chữ ký số của đơn vị: xem chứng thư trong trình đọc PDF.");
        replaceFile(target, temporary -> {
            createPdf(temporary, "BÁO CÁO THU – CHI – CÔNG NỢ NĂM " + year, rows, ANNUAL_EDGES, footer);
            if (signer != null) signer.sign(temporary);
        });
    }

    private static void writePdf(Path target, String title, List<String[]> rows,
                                 float[] rightEdges, String footer) throws IOException {
        replaceFile(target, temporary -> createPdf(temporary, title, rows, rightEdges, footer));
    }

    private static void replaceFile(Path target, FileWriter writer) throws IOException {
        Path temporary = Files.createTempFile(target.toAbsolutePath().getParent(), ".bluemoon-", ".tmp");
        try {
            writer.write(temporary);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void createPdf(Path target, String title, List<String[]> rows,
                                  float[] rightEdges, String footer) throws IOException {
        try (PDDocument document = new PDDocument();
             InputStream fontFile = font()) {
            PDFont font = PDType0Font.load(document, fontFile);
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                float y = page.getMediaBox().getHeight() - 50;
                write(content, font, 14, LEFT, y, title);
                for (String[] row : rows) {
                    y -= 18;
                    write(content, font, 9, LEFT, y, row[0]);
                    for (int index = 1; index < row.length; index++) {
                        float width = font.getStringWidth(row[index]) / 1000 * 9;
                        // Keep a long value inside the page even when it starts left of the previous column.
                        float x = Math.max(LEFT + 30, rightEdges[index - 1] - width);
                        write(content, font, 9, x, y, row[index]);
                    }
                }
                if (footer != null) {
                    for (String line : footer.split("\n")) {
                        y -= 22;
                        write(content, font, 9, LEFT, y, line);
                    }
                }
            }
            document.save(target.toFile());
        }
    }

    private static void write(PDPageContentStream content, PDFont font, int size,
                              float x, float y, String text) throws IOException {
        content.beginText();
        content.setFont(font, size);
        content.newLineAtOffset(x, y);
        content.showText(text);
        content.endText();
    }

    /** The bundled font is Liberation Sans, which lacks "₫"; writing money without a currency symbol avoids a crash. */
    private static InputStream font() throws IOException {
        InputStream bundled = MonthlyReportExporter.class.getResourceAsStream(
                "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf");
        if (bundled != null) return bundled;
        Path systemFont = Path.of(System.getenv().getOrDefault("WINDIR", "C:/Windows"), "Fonts", "arial.ttf");
        if (Files.isRegularFile(systemFont)) return Files.newInputStream(systemFont);
        throw new IOException("Không tìm thấy phông chữ để tạo PDF.");
    }

    private static String label(YearMonth month) {
        return "%02d/%d".formatted(month.getMonthValue(), month.getYear());
    }

    private static String fileName(YearMonth month) {
        return label(month).replace('/', '-');
    }

    private static String money(BigDecimal amount) {
        return MONEY.format(amount);
    }

    private static String recovery(MonthlyFinanceReport report) {
        Optional<BigDecimal> percent = report.recoveryPercent();
        if (percent.isPresent()) {
            return percent.get().setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',') + " %";
        }
        return report.due().signum() == 0
                ? "Kỳ chưa phát hành hoặc chưa có khoản phải thu trong tháng."
                : "Kỳ chưa có khoản phải thu.";
    }

    private static void row(Row row, String... values) {
        for (int index = 0; index < values.length; index++) row.createCell(index).setCellValue(values[index]);
    }

    private record Item(String label, Function<MonthlyFinanceReport, BigDecimal> amount) {}
}
