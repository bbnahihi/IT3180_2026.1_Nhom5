package com.bluemoon.ui;

import com.bluemoon.model.AnnualFeeEntry;
import com.bluemoon.model.MonthlyFinanceReport;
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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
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

public final class MonthlyReportExporter {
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

    public record AnnualLine(YearMonth month, MonthlyFinanceReport report) {}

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
        Path target = chooseTarget(owner, title, fileName, filterName, pattern);
        if (target == null) return;
        try {
            writer.write(target);
        } catch (IOException exception) {
            Ui.error(failureTitle, exception);
            return;
        }
        Ui.info("Đã xuất tệp", "Tệp đã được lưu tại:\n" + target.toAbsolutePath());
    }

    static Path chooseTarget(Window owner, String title, String fileName, String filterName, String pattern) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.setInitialFileName(fileName);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(filterName, pattern));
        File selected = chooser.showSaveDialog(owner);
        if (selected == null) return null;
        String extension = pattern.substring(1);
        File target = selected.getName().toLowerCase(Locale.ROOT).endsWith(extension)
                ? selected : new File(selected.getParentFile(), selected.getName() + extension);
        if (target.exists() && !Ui.confirmOverwrite(owner, target.getName())) return null;
        return target.toPath();
    }

    static void writeWorkbook(Path target, YearMonth month, MonthlyFinanceReport report) throws IOException {
        replaceFile(target, temporary -> {
            try (var output = Files.newOutputStream(temporary)) {
                createWorkbook(output, month, report);
            }
        });
    }

    public static byte[] monthlyWorkbook(YearMonth month, MonthlyFinanceReport report) throws IOException {
        var output = new ByteArrayOutputStream();
        createWorkbook(output, month, report);
        return output.toByteArray();
    }

    private static void createWorkbook(OutputStream output, YearMonth month, MonthlyFinanceReport report) throws IOException {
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
            if (!report.details().isEmpty()) {
                Sheet details = workbook.createSheet("Chi tiết theo loại khoản");
                row(details.createRow(0), "Nhóm", "Loại khoản", "Tiền thu (VND)", "Chi phí (VND)",
                        "Phải thu (VND)", "Đã thu hồi (VND)", "Còn nợ (VND)");
                details.setColumnWidth(1, 11000);
                for (int column = 2; column <= 6; column++) details.setColumnWidth(column, 5200);
                int index = 1;
                for (var detail : report.details()) {
                    Row entry = details.createRow(index++);
                    row(entry, detail.group(), detail.name());
                    BigDecimal[] values = {detail.received(), detail.spent(), detail.due(), detail.recovered(),
                            detail.outstanding()};
                    for (int column = 0; column < values.length; column++) {
                        if (values[column] != null) entry.createCell(column + 2).setCellValue(values[column].doubleValue());
                    }
                }
            }
            Sheet debts = workbook.createSheet("Công nợ theo căn");
            row(debts.createRow(0), "Căn hộ", "Phải thu (VND)", "Đã thu hồi (VND)", "Còn nợ (VND)");
            debts.createFreezePane(0, 1);
            debts.setDefaultColumnWidth(22);
            int index = 1;
            for (var debt : report.debts()) {
                Row entry = debts.createRow(index++);
                row(entry, debt.code());
                entry.createCell(1).setCellValue(debt.due().doubleValue());
                entry.createCell(2).setCellValue(debt.recovered().doubleValue());
                entry.createCell(3).setCellValue(debt.outstanding().doubleValue());
            }
            workbook.write(output);
        }
    }

    static void writeMonthlyPdf(Path target, YearMonth month, MonthlyFinanceReport report) throws IOException {
        writePdf(target, monthlyTitle(month), monthlyRows(report), new float[]{RIGHT}, null);
    }

    public static byte[] monthlyPdf(YearMonth month, MonthlyFinanceReport report) throws IOException {
        var output = new ByteArrayOutputStream();
        createPdf(output, monthlyTitle(month), monthlyRows(report), new float[]{RIGHT}, null);
        return output.toByteArray();
    }

    private static String monthlyTitle(YearMonth month) {
        return "BÁO CÁO THU – CHI – CÔNG NỢ THÁNG " + label(month);
    }

    private static List<String[]> monthlyRows(MonthlyFinanceReport report) {
        List<String[]> rows = new ArrayList<>();
        for (Item item : ITEMS) rows.add(new String[]{item.label(), money(item.amount().apply(report))});
        rows.add(new String[]{"Tỷ lệ thu hồi", recovery(report)});
        if (!report.details().isEmpty()) rows.add(new String[]{"CHI TIẾT THEO LOẠI KHOẢN (VND)"});
        for (var detail : report.details()) {
            rows.add(new String[]{detail.group() + " · " + detail.name()});
            if (detail.received() != null) {
                rows.add(new String[]{"Tiền thu: " + money(detail.received())});
            } else if (detail.spent() != null) {
                rows.add(new String[]{"Chi phí: " + money(detail.spent())});
            } else {
                rows.add(new String[]{"Phải thu: " + money(detail.due()) + "   Đã thu hồi: "
                        + money(detail.recovered()) + "   Còn nợ: " + money(detail.outstanding())});
            }
        }
        return rows;
    }

    static void saveResidentStatement(Window owner, int year, List<AnnualFeeEntry> entries) {
        Path target = chooseTarget(owner, "Xuất sao kê phí", "sao-ke-phi-" + year + ".pdf", "Tệp PDF (*.pdf)", "*.pdf");
        if (target == null) return;
        Ui.runInBackground(() -> {
            writeResidentStatement(target, year, entries);
            return target.toAbsolutePath();
        }, path -> Ui.info("Đã xuất sao kê", "Tệp đã được lưu tại:\n" + path),
                failure -> Ui.error("Không xuất được sao kê", failure));
    }

    static void writeResidentStatement(Path target, int year, List<AnnualFeeEntry> entries) throws IOException {
        writePdf(target, "SAO KÊ PHÍ ĐÃ NỘP NĂM " + year, residentStatementRows(entries), new float[]{RIGHT},
                "Bản sao kê chưa ký số và chưa đóng dấu điện tử.");
    }

    public static byte[] unsignedResidentStatement(int year, List<AnnualFeeEntry> entries) throws IOException {
        var output = new ByteArrayOutputStream();
        createPdf(output, "SAO KÊ PHÍ ĐÃ NỘP NĂM " + year, residentStatementRows(entries), new float[]{RIGHT},
                "Bản sao kê chưa ký số và chưa đóng dấu điện tử.");
        return output.toByteArray();
    }

    public static byte[] signedResidentStatement(int year, List<AnnualFeeEntry> entries,
                                                 AnnualReportSigner signer) throws IOException {
        var unsigned = new ByteArrayOutputStream();
        createPdf(unsigned, "SAO KÊ PHÍ ĐÃ NỘP NĂM " + year, residentStatementRows(entries), new float[]{RIGHT},
                "Sao kê có chữ ký số của đơn vị: xem chứng thư trong trình đọc PDF.");
        return signer.sign(unsigned.toByteArray());
    }

    private static List<String[]> residentStatementRows(List<AnnualFeeEntry> entries) {
        List<String[]> rows = new ArrayList<>();
        var date = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");
        for (AnnualFeeEntry entry : entries) {
            String kind = switch (entry.kind()) {
                case RECEIPT -> "Thu phí";
                case REFUND -> "Hoàn tiền";
                case VOID -> "Hủy phiếu thu";
            };
            rows.add(new String[]{entry.date().format(date) + " · PT-" + entry.receiptId() + " · "
                    + entry.apartmentCode() + " · " + entry.feeName() + " · Kỳ " + entry.period()});
            rows.add(new String[]{kind, money(entry.amount()) + " VND"});
        }
        BigDecimal net = entries.stream().map(AnnualFeeEntry::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        rows.add(new String[]{"Tổng thực thu trong năm", money(net) + " VND"});
        return rows;
    }

    static void writeAnnualPdf(Path target, int year, List<AnnualLine> lines, AnnualReportSigner signer) throws IOException {
        replaceFile(target, temporary -> Files.write(temporary, annualPdf(year, lines, signer)));
    }

    public static byte[] annualPdf(int year, List<AnnualLine> lines, AnnualReportSigner signer) throws IOException {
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
        var output = new ByteArrayOutputStream();
        createPdf(output, "BÁO CÁO THU – CHI – CÔNG NỢ NĂM " + year, rows, ANNUAL_EDGES, footer);
        byte[] pdf = output.toByteArray();
        return signer == null ? pdf : signer.sign(pdf);
    }

    private static void writePdf(Path target, String title, List<String[]> rows,
                                 float[] rightEdges, String footer) throws IOException {
        replaceFile(target, temporary -> createPdf(temporary, title, rows, rightEdges, footer));
    }

    static void replaceFile(Path target, FileWriter writer) throws IOException {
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
        try (var output = Files.newOutputStream(target)) {
            createPdf(output, title, rows, rightEdges, footer);
        }
    }

    private static void createPdf(OutputStream output, String title, List<String[]> rows,
                                  float[] rightEdges, String footer) throws IOException {
        try (PDDocument document = new PDDocument();
             InputStream fontFile = font()) {
            PDFont font = PDType0Font.load(document, fontFile);
            List<String[]> lines = new ArrayList<>();
            for (String[] row : rows) {
                if (row.length == 1) {
                    addTextLines(lines, font, row[0]);
                } else {
                    lines.add(row);
                }
            }
            if (footer != null) {
                for (String line : footer.split("\n")) addTextLines(lines, font, line);
            }
            float top = PDRectangle.A4.getHeight() - 50;
            int linesPerPage = (int) ((top - 50) / 18);
            for (int start = 0; start < Math.max(1, lines.size()); start += linesPerPage) {
                PDPage page = new PDPage(PDRectangle.A4);
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    write(content, font, 14, LEFT, top, title);
                    int end = Math.min(start + linesPerPage, lines.size());
                    for (int line = start; line < end; line++) {
                        String[] row = lines.get(line);
                        float y = top - 18 * (line - start + 1);
                        write(content, font, 9, LEFT, y, row[0]);
                        for (int index = 1; index < row.length; index++) {
                            float width = font.getStringWidth(row[index]) / 1000 * 9;
                            float x = Math.max(LEFT + 30, rightEdges[index - 1] - width);
                            write(content, font, 9, x, y, row[index]);
                        }
                    }
                }
            }
            document.save(output);
        } catch (IllegalArgumentException exception) {
            throw new IOException("Báo cáo có ký tự mà phông chữ PDF không hỗ trợ.", exception);
        }
    }

    private static void addTextLines(List<String[]> lines, PDFont font, String text) throws IOException {
        String remaining = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFC)
                .replaceAll("(?U)\\s+", " ").strip();
        while (!remaining.isEmpty()) {
            int end = remaining.length();
            while (font.getStringWidth(remaining.substring(0, end)) * 9 / 1000 > RIGHT - LEFT) {
                end = remaining.offsetByCodePoints(end, -1);
            }
            if (end < remaining.length()) {
                int space = remaining.lastIndexOf(' ', end);
                if (space > 0) end = space;
            }
            lines.add(new String[]{remaining.substring(0, end)});
            remaining = remaining.substring(end).stripLeading();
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

    private static synchronized String money(BigDecimal amount) {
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
