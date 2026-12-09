package com.bluemoon.ui;

import com.bluemoon.model.MonthlyFinanceReport;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.text.PDFTextStripper;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.time.Instant;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import javax.security.auth.x500.X500Principal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
    void exportsDetailValuesAndKeepsLaterRowsVisibleInPdf(@TempDir Path dir) throws Exception {
        var details = java.util.stream.IntStream.rangeClosed(1, 42)
                .mapToObj(index -> new MonthlyFinanceReport.Detail("Chi phí", "Hạng mục " + index,
                        null, vnd(index), null, null)).toList();
        var report = new MonthlyFinanceReport(vnd(0), vnd(903), vnd(0), vnd(0), vnd(0), details);
        Path workbookFile = dir.resolve("details.xlsx");
        Path pdf = dir.resolve("details.pdf");
        MonthlyReportExporter.writeWorkbook(workbookFile, NOVEMBER, report);
        MonthlyReportExporter.writeMonthlyPdf(pdf, NOVEMBER, report);
        try (Workbook workbook = WorkbookFactory.create(workbookFile.toFile())) {
            Sheet sheet = workbook.getSheet("Chi tiết theo loại khoản");
            assertEquals("Hạng mục 42", sheet.getRow(42).getCell(1).getStringCellValue());
            assertEquals(42, sheet.getRow(42).getCell(3).getNumericCellValue());
        }
        try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
            assertTrue(document.getNumberOfPages() > 1);
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("Hạng mục 42"));
            assertTrue(text.contains("Chi phí: 42"));
        }
    }

    @Test
    void annualPdfListsEveryMonthWithoutClaimingASignatureOrSeal(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("bao-cao-nam-2026.pdf");
        MonthlyReportExporter.writeAnnualPdf(file, 2026, List.of(
                new MonthlyReportExporter.AnnualLine(NOVEMBER, NOVEMBER_REPORT),
                new MonthlyReportExporter.AnnualLine(YearMonth.of(2026, 2), FEBRUARY_REPORT)), null);

        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            assertEquals(1, document.getNumberOfPages());
            assertTrue(document.getSignatureDictionaries().isEmpty());
        }
        String text = pdfText(file);

        assertTrue(text.contains("BÁO CÁO THU – CHI – CÔNG NỢ NĂM 2026"));
        assertTrue(text.contains("11/2026"));
        assertTrue(text.contains("02/2026"));
        assertTrue(text.contains("Bản xuất chưa ký số và chưa đóng dấu điện tử."));
        assertFalse(text.contains("đã ký") || text.contains("đã đóng dấu"));
    }

    @Test
    void annualPdfSignatureVerifiesAgainstTheConfiguredCertificate(@TempDir Path dir) throws Exception {
        var keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        var subject = new X500Principal("CN=BlueMoon QA Report Signing");
        var now = Instant.now();
        var certificate = new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(subject, BigInteger.ONE, Date.from(now.minus(1, ChronoUnit.DAYS)),
                        Date.from(now.plus(1, ChronoUnit.DAYS)), subject, keys.getPublic())
                        .build(new JcaContentSignerBuilder("SHA256withRSA").build(keys.getPrivate())));
        var keystore = KeyStore.getInstance("PKCS12");
        char[] password = "synthetic-qa-password".toCharArray();
        keystore.load(null, null);
        keystore.setKeyEntry("qa-signing", keys.getPrivate(), password, new Certificate[]{certificate});
        Path keyFile = dir.resolve("qa-signing.p12");
        try (var output = Files.newOutputStream(keyFile)) {
            keystore.store(output, password);
        }
        assertThrows(java.io.IOException.class, () -> AnnualReportSigner.load(keyFile, password, "other-alias"));
        Path file = dir.resolve("bao-cao-nam-2026.pdf");
        var lines = List.of(new MonthlyReportExporter.AnnualLine(NOVEMBER, NOVEMBER_REPORT));

        MonthlyReportExporter.writeAnnualPdf(file, 2026, lines,
                AnnualReportSigner.load(keyFile, password, "qa-signing"));

        byte[] pdf = Files.readAllBytes(file);
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDSignature signature = document.getSignatureDictionaries().getFirst();
            byte[] content = signature.getSignedContent(pdf);
            var verifier = new JcaSimpleSignerInfoVerifierBuilder().build(certificate);
            var cms = new CMSSignedData(new CMSProcessableByteArray(content), signature.getContents(pdf));
            assertTrue(cms.getSignerInfos().getSigners().iterator().next().verify(verifier));
            content[0] ^= 1;
            var tampered = new CMSSignedData(new CMSProcessableByteArray(content), signature.getContents(pdf));
            assertThrows(org.bouncycastle.cms.CMSSignerDigestMismatchException.class,
                    () -> tampered.getSignerInfos().getSigners().iterator().next().verify(verifier));
        }
        assertTrue(pdfText(file).contains("Chữ ký số của đơn vị"));
        assertFalse(pdfText(file).contains("Bản xuất chưa ký số"));
    }

    @Test
    void residentStatementIncludesAdjustmentsAndAnnualNet(@TempDir Path dir) throws Exception {
        var day = java.time.LocalDate.of(2026, 11, 1);
        var receipt = new com.bluemoon.model.AnnualFeeEntry(12, day, "A101", "Phí quản lý",
                "11/2026", vnd(100_000), com.bluemoon.model.AnnualFeeEntry.Kind.RECEIPT);
        var refund = new com.bluemoon.model.AnnualFeeEntry(12, day.plusDays(1), "A101", "Phí quản lý",
                "11/2026", vnd(-25_000), com.bluemoon.model.AnnualFeeEntry.Kind.REFUND);
        var file = dir.resolve("sao-ke.pdf");

        MonthlyReportExporter.writeResidentStatement(file, 2026, List.of(receipt, refund));

        String text = pdfText(file);
        assertTrue(text.contains("SAO KÊ PHÍ ĐÃ NỘP NĂM 2026"));
        assertTrue(text.contains("A101"));
        assertTrue(text.contains("PT-12"));
        assertTrue(text.contains("Hoàn tiền"));
        assertTrue(text.contains("75.000"));
        assertTrue(text.contains("Bản sao kê chưa ký số"));
    }

    @Test
    void residentStatementUsesTheConfiguredSignatureAndSaysSo(@TempDir Path dir) throws Exception {
        var keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        var subject = new X500Principal("CN=BlueMoon QA Statement Signing");
        var now = Instant.now();
        var certificate = new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(subject, BigInteger.TWO, Date.from(now.minus(1, ChronoUnit.DAYS)),
                        Date.from(now.plus(1, ChronoUnit.DAYS)), subject, keys.getPublic())
                        .build(new JcaContentSignerBuilder("SHA256withRSA").build(keys.getPrivate())));
        var keystore = KeyStore.getInstance("PKCS12");
        char[] password = "synthetic-qa-password".toCharArray();
        keystore.load(null, null);
        keystore.setKeyEntry("qa-signing", keys.getPrivate(), password, new Certificate[]{certificate});
        Path keyFile = dir.resolve("qa-statement.p12");
        try (var output = Files.newOutputStream(keyFile)) {
            keystore.store(output, password);
        }
        var receipt = new com.bluemoon.model.AnnualFeeEntry(7, java.time.LocalDate.of(2026, 3, 2), "B202",
                "Phí gửi xe", "03/2026", vnd(60_000), com.bluemoon.model.AnnualFeeEntry.Kind.RECEIPT);
        byte[] pdf = MonthlyReportExporter.signedResidentStatement(2026, List.of(receipt),
                AnnualReportSigner.load(keyFile, password, "qa-signing"));

        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDSignature signature = document.getSignatureDictionaries().getFirst();
            byte[] content = signature.getSignedContent(pdf);
            var verifier = new JcaSimpleSignerInfoVerifierBuilder().build(certificate);
            var cms = new CMSSignedData(new CMSProcessableByteArray(content), signature.getContents(pdf));
            assertTrue(cms.getSignerInfos().getSigners().iterator().next().verify(verifier));
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("SAO KÊ PHÍ ĐÃ NỘP NĂM 2026"));
            assertTrue(text.contains("PT-7"));
            assertTrue(text.contains("Sao kê có chữ ký số của đơn vị"));
            assertFalse(text.contains("Bản sao kê chưa ký số"));
        }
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
