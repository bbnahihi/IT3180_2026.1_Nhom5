package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Gender;
import com.bluemoon.model.Domain.ResidentDirectoryEntry;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.AccessRules;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

final class ResidentRosterExporter {
    private ResidentRosterExporter() {}

    static void write(AppUser user, Path target, List<ResidentDirectoryEntry> entries, LocalDate exportDate)
            throws IOException, SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        MonthlyReportExporter.replaceFile(target, temporary -> {
            try (var workbook = new XSSFWorkbook()) {
                var sheet = workbook.createSheet("Nhân khẩu");
                var heading = workbook.createCellStyle();
                var bold = workbook.createFont();
                bold.setBold(true);
                heading.setFont(bold);
                row(sheet.createRow(0), "DANH SÁCH NHÂN KHẨU BLUEMOON");
                sheet.getRow(0).getCell(0).setCellStyle(heading);
                row(sheet.createRow(1), "Danh sách dùng để quản lý cư trú tại chung cư. "
                        + "Hồ sơ nộp cơ quan nhà nước cần theo quy định của nơi tiếp nhận.");
                row(sheet.createRow(2), "Ngày xuất: " + Ui.date(exportDate));
                sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 9));
                sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, 9));
                Row header = sheet.createRow(3);
                row(header, "Căn hộ", "Mã hộ khẩu", "Họ và tên", "Ngày sinh", "Giới tính", "CCCD / CMND",
                        "Quan hệ với chủ hộ", "Ngày chuyển đến", "Tình trạng cư trú", "Ngày chuyển đi");
                int[] widths = {12, 17, 36, 14, 13, 18, 22, 20, 22, 20};
                for (int i = 0; i < widths.length; i++) {
                    sheet.setColumnWidth(i, widths[i] * 256);
                    header.getCell(i).setCellStyle(heading);
                }
                int rowNumber = 4;
                for (var entry : entries) {
                    var resident = entry.resident();
                    if (resident == null) continue;
                    row(sheet.createRow(rowNumber++), entry.apartment().code(), entry.apartment().householdCode(),
                            resident.fullName(), Ui.date(resident.dateOfBirth()),
                            resident.gender() == Gender.MALE ? "Nam" : "Nữ", resident.nationalId(),
                            ResidentView.relationshipName(resident.relationship()), Ui.date(resident.moveInDate()),
                            resident.moveOutDate() == null ? ResidenceChangeView.statusName(entry.residenceStatus()) : "Đã chuyển đi",
                            resident.moveOutDate() == null ? "" : Ui.date(resident.moveOutDate()));
                }
                sheet.createFreezePane(0, 4);
                sheet.setRepeatingRows(CellRangeAddress.valueOf("4:4"));
                sheet.getPrintSetup().setLandscape(true);
                sheet.setFitToPage(true);
                sheet.getPrintSetup().setFitWidth((short) 1);
                sheet.getPrintSetup().setFitHeight((short) 0);
                try (var output = Files.newOutputStream(temporary)) {
                    workbook.write(output);
                }
            }
        });
    }

    private static void row(Row row, String... values) {
        for (int i = 0; i < values.length; i++) row.createCell(i).setCellValue(values[i]);
    }
}
