package com.bluemoon.ui;

import com.bluemoon.model.MonthlyFinanceReport;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MonthlyReportExportTest {
    private static final YearMonth NOVEMBER = YearMonth.of(2026, 11);
    private static final MonthlyFinanceReport NOVEMBER_REPORT =
            new MonthlyFinanceReport(vnd(2_500_000), vnd(1_200_000), vnd(500_000), vnd(3_000_000), vnd(1_500_000));
    private static final MonthlyFinanceReport FEBRUARY_REPORT =
            new MonthlyFinanceReport(vnd(1_000_000), vnd(400_000), vnd(0), vnd(0), vnd(0));

    @Test
    void workbookKeepsAmountsAsNumbersAndRewritesAnExistingFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("bao-cao-thang-11-2026.xlsx");
        MonthlyReportExporter.writeWorkbook(file, NOVEMBER, NOVEMBER_REPORT);

        try (InputStream input = Files.newInputStream(file); Workbook workbook = WorkbookFactory.create(input)) {
            Sheet sheet = workbook.getSheetAt(0);
            assertEquals("Phải thu của kỳ", sheet.getRow(6).getCell(0).getStringCellValue());
            assertEquals(0, new BigDecimal("3000000").compareTo(
                    BigDecimal.valueOf(sheet.getRow(6).getCell(1).getNumericCellValue())));
            assertEquals("Còn nợ của kỳ", sheet.getRow(8).getCell(0).getStringCellValue());
            assertEquals(0, new BigDecimal("1500000").compareTo(
                    BigDecimal.valueOf(sheet.getRow(8).getCell(1).getNumericCellValue())));
            assertEquals("50,00 %", sheet.getRow(10).getCell(1).getStringCellValue());
        }

        MonthlyReportExporter.writeWorkbook(file, NOVEMBER, FEBRUARY_REPORT);

        try (InputStream input = Files.newInputStream(file); Workbook workbook = WorkbookFactory.create(input)) {
            assertEquals(0, new BigDecimal("1000000").compareTo(
                    BigDecimal.valueOf(workbook.getSheetAt(0).getRow(3).getCell(1).getNumericCellValue())));
        }
    }

    @Test
    void monthlyPdfCarriesTheSummaryAndIsReplacedOnTheNextExport(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("bao-cao-thang-11-2026.pdf");
        MonthlyReportExporter.writeMonthlyPdf(file, NOVEMBER, NOVEMBER_REPORT);

        String text = pdfText(file);
        assertTrue(text.contains("BÁO CÁO THU – CHI – CÔNG NỢ THÁNG 11/2026"));
        assertTrue(text.contains("3.000.000"));
        assertTrue(text.contains("50,00 %"));

        MonthlyReportExporter.writeMonthlyPdf(file, NOVEMBER, FEBRUARY_REPORT);

        String replaced = pdfText(file);
        assertTrue(replaced.contains("1.000.000"));
        assertFalse(replaced.contains("3.000.000"));
    }

    @Test
    void annualPdfListsEveryMonthWithoutClaimingASignatureOrSeal(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("bao-cao-nam-2026.pdf");
        MonthlyReportExporter.writeAnnualPdf(file, 2026, List.of(
                new MonthlyReportExporter.AnnualLine(NOVEMBER, NOVEMBER_REPORT),
                new MonthlyReportExporter.AnnualLine(YearMonth.of(2026, 2), FEBRUARY_REPORT)));

        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            assertEquals(1, document.getNumberOfPages());
        }
        String text = pdfText(file);

        assertTrue(text.contains("BÁO CÁO THU – CHI – CÔNG NỢ NĂM 2026"));
        assertTrue(text.contains("11/2026"));
        assertTrue(text.contains("02/2026"));
        assertTrue(text.contains("Bản xuất chưa ký số và chưa đóng dấu điện tử."));
        assertFalse(text.contains("đã ký") || text.contains("đã đóng dấu"));
    }

    private static String pdfText(Path file) throws Exception {
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            return new PDFTextStripper().getText(document);
        }
    }

    private static BigDecimal vnd(long value) {
        return BigDecimal.valueOf(value);
    }
}
