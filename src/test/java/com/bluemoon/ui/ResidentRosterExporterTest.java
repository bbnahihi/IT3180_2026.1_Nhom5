package com.bluemoon.ui;

import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Gender;
import com.bluemoon.model.Domain.HouseholdRelationship;
import com.bluemoon.model.Domain.OccupancyStatus;
import com.bluemoon.model.Domain.ResidenceStatus;
import com.bluemoon.model.Domain.Resident;
import com.bluemoon.model.Domain.ResidentDirectoryEntry;
import com.bluemoon.model.Domain.Role;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ResidentRosterExporterTest {
    @TempDir
    Path directory;

    private static ResidentDirectoryEntry entry(String apartmentCode, Long residentId, String name,
                                                ResidenceStatus status) {
        Apartment apartment = new Apartment(1L, apartmentCode, "H-" + apartmentCode, new BigDecimal("48"),
                "Hộ Trần", "0901234567", LocalDate.of(2021, 8, 1), OccupancyStatus.OCCUPIED, true,
                null, "Tòa Đông, sảnh A");
        Resident resident = residentId == null ? null
                : new Resident(residentId, 1L, name, LocalDate.of(1980, 1, 1), Gender.FEMALE, "001080001234",
                HouseholdRelationship.HEAD, LocalDate.of(2021, 8, 1));
        return new ResidentDirectoryEntry(apartment, resident, status);
    }

    @Test
    void writesOnlyMatchingPeopleWithVietnameseTextAndLiteralIdentifiers() throws Exception {
        Path target = directory.resolve("danh-sach.xlsx");
        var admin = new AppUser(1, "admin", "Quản trị", Role.ADMIN);
        ResidentRosterExporter.write(admin, target, List.of(
                entry("A101", 7L, "Nguyễn Thị Hồng", ResidenceStatus.TEMPORARY_ABSENCE),
                entry("B202", 8L, "=1+1", null),
                entry("C303", null, null, null)), LocalDate.of(2026, 12, 4));

        try (InputStream input = Files.newInputStream(target); Workbook workbook = new XSSFWorkbook(input)) {
            Sheet sheet = workbook.getSheetAt(0);
            assertEquals("Danh sách dùng để quản lý cư trú tại chung cư. Hồ sơ nộp cơ quan nhà nước cần theo quy định của nơi tiếp nhận.",
                    cell(sheet, 1, 0));
            assertEquals("A101", cell(sheet, 4, 0));
            assertEquals("Vị trí căn hộ", cell(sheet, 3, 10));
            assertEquals("Tòa Đông, sảnh A", cell(sheet, 4, 10));
            assertEquals("Nguyễn Thị Hồng", cell(sheet, 4, 2));
            assertEquals("001080001234", cell(sheet, 4, 5));
            assertEquals(CellType.STRING, sheet.getRow(4).getCell(5).getCellType());
            assertEquals("Tạm vắng", cell(sheet, 4, 8));
            assertEquals("=1+1", cell(sheet, 5, 2));
            assertEquals(CellType.STRING, sheet.getRow(5).getCell(2).getCellType());
            assertEquals("Chưa ghi nhận", cell(sheet, 5, 8));
            assertEquals(5, sheet.getLastRowNum());
        }
    }

    @Test
    void exportRequiresAnAdministrator() {
        Path target = directory.resolve("khong-xuat.xlsx");
        var resident = new AppUser(1, "resident", "Cư dân", Role.RESIDENT, 1L);
        var accountant = new AppUser(2, "accountant", "Kế toán", Role.ACCOUNTANT);
        var rows = List.of(entry("A101", 7L, "Nguyễn Thị Hồng", null));
        assertThrows(SecurityException.class, () -> ResidentRosterExporter.write(resident, target, rows, LocalDate.now()));
        assertThrows(SecurityException.class, () -> ResidentRosterExporter.write(accountant, target, rows, LocalDate.now()));
        assertFalse(Files.exists(target));
    }

    @Test
    void fillsSuppliedTemplateAndPreservesItsOrderAndFooter() throws Exception {
        Path template = directory.resolve("template.xlsx");
        Path target = directory.resolve("result.xlsx");
        try (var workbook = new XSSFWorkbook(); var output = Files.newOutputStream(template)) {
            var sheet = workbook.createSheet("Báo cáo");
            sheet.createRow(0).createCell(0).setCellValue("{{unit}} · {{version}} · {{date}}");
            var row = sheet.createRow(1);
            row.createCell(0).setCellValue("{{number}}");
            row.createCell(1).setCellValue("{{name}}");
            row.createCell(2).setCellValue("{{id}}");
            row.createCell(3).setCellValue("{{apartment}}");
            sheet.createRow(2).createCell(0).setCellValue("Người lập biểu");
            workbook.write(output);
        }
        var rows = List.of(entry("A101", 7L, "Nguyễn Thị Hồng", null), entry("B202", 8L, "=1+1", null));
        var admin = new AppUser(1, "admin", "QA", Role.ADMIN);
        var date = LocalDate.of(2026, 12, 4);
        ResidentRosterExporter.writeTemplate(admin, target, rows, date, template, "QA", "v3");
        try (var workbook = new XSSFWorkbook(Files.newInputStream(target))) {
            Sheet sheet = workbook.getSheetAt(0);
            assertEquals("QA · v3 · 04/12/2026", cell(sheet, 0, 0));
            assertEquals("Nguyễn Thị Hồng", cell(sheet, 1, 1));
            assertEquals("001080001234", cell(sheet, 1, 2));
            assertEquals("=1+1", cell(sheet, 2, 1));
            assertEquals(CellType.STRING, sheet.getRow(2).getCell(1).getCellType());
            assertEquals("B202", cell(sheet, 2, 3));
            assertEquals("Người lập biểu", cell(sheet, 3, 0));
        }
        assertThrows(java.io.IOException.class, () -> ResidentRosterExporter.writeTemplate(admin, template,
                rows, date, template, "QA", "v3"));
        assertThrows(java.io.IOException.class, () -> ResidentRosterExporter.writeTemplate(admin, directory.resolve("bad.xlsx"),
                rows, date, target, "QA", "v3"));
    }

    private static String cell(Sheet sheet, int row, int column) {
        var cell = sheet.getRow(row).getCell(column);
        return cell == null ? "" : cell.toString();
    }
}
