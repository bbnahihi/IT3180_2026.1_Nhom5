package com.bluemoon.ui;

import com.bluemoon.model.Domain.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ResidentRosterInlineTemplateTest {
    @Test
    void replacesInlineTextInLabelsAndFirstResidentRow(@TempDir Path directory) throws Exception {
        Path template = directory.resolve("template.xlsx");
        Path target = directory.resolve("roster.xlsx");
        try (var book = new XSSFWorkbook(); var output = Files.newOutputStream(template)) {
            var sheet = book.createSheet();
            for (String field : List.of("{{unit}}", "{{name}}")) {
                var cell = sheet.createRow(sheet.getPhysicalNumberOfRows()).createCell(0).getCTCell();
                cell.setT(STCellType.INLINE_STR);
                cell.addNewIs().setT(field);
            }
            book.write(output);
        }
        var date = LocalDate.of(2026, 1, 1);
        var home = new Apartment(1L, "A101", "HK-A101", BigDecimal.TEN, "An", "0901234567", date, OccupancyStatus.OCCUPIED, true);
        var person = new Resident(1L, 1L, "Nguyễn An", date.minusYears(10), Gender.FEMALE, null, HouseholdRelationship.CHILD, date);
        ResidentRosterExporter.writeTemplate(new AppUser(1, "admin", "QA", Role.ADMIN), target,
                List.of(new ResidentDirectoryEntry(home, person, null)), date, template, "QA", "v1");
        try (var input = Files.newInputStream(target); var book = new XSSFWorkbook(input)) {
            var sheet = book.getSheetAt(0);
            assertEquals("Nguyễn An", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("QA", sheet.getRow(0).getCell(0).getStringCellValue());
        }
    }
}
