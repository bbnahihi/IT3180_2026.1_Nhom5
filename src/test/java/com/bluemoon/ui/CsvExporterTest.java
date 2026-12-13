package com.bluemoon.ui;

import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.HouseholdDebt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CsvExporterTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void debtCsvKeepsPrepaidCreditSeparateFromOutstandingDebt() throws IOException {
        var row = new HouseholdDebt("A101", "QA", 1, BigDecimal.TEN, 2, new BigDecimal("100"),
                new BigDecimal("70"), new BigDecimal("30"), new BigDecimal("12.50"), ChargeStatus.PARTIALLY_PAID,
                null, "01/2026", LocalDate.of(2026, 1, 10));
        var file = temporaryDirectory.resolve("debt.csv");
        DebtView.writeDebts(file, List.of(row));
        var lines = Files.readAllLines(file);
        var headers = List.of(lines.get(1).split(","));
        var values = List.of(lines.get(2).split(","));
        assertEquals(headers.size(), values.size());
        assertEquals("\"30\"", values.get(headers.indexOf("\"Còn nợ (đ)\"")));
        assertEquals("\"Số dư nộp trước (đ)\"", headers.get(7));
        assertEquals("\"12.50\"", values.get(7));
    }

    @Test
    void writesExcelCsvWithVietnameseTextAndSafeEscaping() throws IOException {
        Path file = temporaryDirectory.resolve("bao-cao.csv");
        CsvExporter.write(file, List.of("Người báo", "Mô tả", "Số tiền"), List.of(
                List.of("Nguyễn \"An\", căn hộ", "Vòi nước\nrò rỉ", "350000"),
                List.of("  =1+1", "Đã xử lý", "0")));

        String expected = "\uFEFFsep=,\r\n"
                + "\"Người báo\",\"Mô tả\",\"Số tiền\"\r\n"
                + "\"Nguyễn \"\"An\"\", căn hộ\",\"Vòi nước\nrò rỉ\",\"350000\"\r\n"
                + "\"'  =1+1\",\"Đã xử lý\",\"0\"\r\n";
        assertEquals(expected, Files.readString(file, StandardCharsets.UTF_8));
    }
}
