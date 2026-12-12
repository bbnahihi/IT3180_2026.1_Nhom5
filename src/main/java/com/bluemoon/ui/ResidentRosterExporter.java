package com.bluemoon.ui;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Gender;
import com.bluemoon.model.Domain.ResidentDirectoryEntry;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.AccessRules;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

public final class ResidentRosterExporter {
    private ResidentRosterExporter() {}

    private record Template(Path path, String unit, String version) {}

    private static Template configuredTemplate() {
        String path = System.getenv("BLUEMOON_ROSTER_TEMPLATE");
        return path == null || path.isBlank() ? null : new Template(Path.of(path),
                System.getenv("BLUEMOON_ROSTER_UNIT"), System.getenv("BLUEMOON_ROSTER_VERSION"));
    }

    public static byte[] bytes(AppUser user, List<ResidentDirectoryEntry> entries, LocalDate date)
            throws IOException, SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        var output = new ByteArrayOutputStream();
        writeWorkbook(output, entries, date, configuredTemplate());
        return output.toByteArray();
    }

    static void write(AppUser user, Path target, List<ResidentDirectoryEntry> entries, LocalDate date)
            throws IOException, SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        writeFile(target, entries, date, configuredTemplate());
    }

    static void writeTemplate(AppUser user, Path target, List<ResidentDirectoryEntry> entries, LocalDate date,
                              Path template, String unit, String version) throws IOException, SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        writeFile(target, entries, date, new Template(template, unit, version));
    }

    private static void writeFile(Path target, List<ResidentDirectoryEntry> entries, LocalDate date, Template template)
            throws IOException {
        if (template != null && Files.exists(target) && Files.isSameFile(template.path(), target)) {
            throw new IOException("Không thể ghi đè mẫu gốc.");
        }
        MonthlyReportExporter.replaceFile(target, temporary -> {
            try (var output = Files.newOutputStream(temporary)) {
                writeWorkbook(output, entries, date, template);
            }
        });
    }

    private static void writeWorkbook(OutputStream output, List<ResidentDirectoryEntry> entries, LocalDate exportDate,
                                      Template template) throws IOException {
        if (template != null) {
            fillTemplate(output, entries, exportDate, template.path(), template.unit(), template.version());
            return;
        }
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
                    "Quan hệ với chủ hộ", "Ngày chuyển đến", "Tình trạng cư trú", "Ngày chuyển đi", "Vị trí căn hộ");
            int[] widths = {12, 17, 36, 14, 13, 18, 22, 20, 22, 20, 36};
            for (int i = 0; i < widths.length; i++) {
                sheet.setColumnWidth(i, widths[i] * 256);
                header.getCell(i).setCellStyle(heading);
            }
            int rowNumber = 4;
            for (var entry : entries) {
                if (entry.resident() != null) row(sheet.createRow(rowNumber++), values(entry));
            }
            sheet.createFreezePane(0, 4);
            sheet.setRepeatingRows(CellRangeAddress.valueOf("4:4"));
            sheet.getPrintSetup().setLandscape(true);
            sheet.setFitToPage(true);
            sheet.getPrintSetup().setFitWidth((short) 1);
            sheet.getPrintSetup().setFitHeight((short) 0);
            workbook.write(output);
        }
    }

    private static final List<String> FIELDS = List.of("{{apartment}}", "{{household}}", "{{name}}", "{{birth}}",
            "{{gender}}", "{{id}}", "{{relationship}}", "{{arrival}}", "{{status}}", "{{departure}}", "{{location}}");

    private static String[] values(ResidentDirectoryEntry entry) {
        var resident = entry.resident();
        return new String[]{entry.apartment().code(), entry.apartment().householdCode(), resident.fullName(),
                Ui.date(resident.dateOfBirth()), resident.gender() == Gender.MALE ? "Nam" : "Nữ", resident.nationalId(),
                ResidentView.relationshipName(resident.relationship()), Ui.date(resident.moveInDate()),
                resident.moveOutDate() == null ? ResidenceChangeView.statusName(entry.residenceStatus()) : "Đã chuyển đi",
                resident.moveOutDate() == null ? "" : Ui.date(resident.moveOutDate()), entry.apartment().location()};
    }

    private static void fillTemplate(OutputStream output, List<ResidentDirectoryEntry> entries, LocalDate date,
                                     Path template, String unit, String version) throws IOException {
        if (unit == null || unit.isBlank() || version == null || version.isBlank()) {
            throw new IOException("Cần cấu hình mã đơn vị và phiên bản biểu mẫu nhân khẩu.");
        }
        var people = entries.stream().filter(e -> e.resident() != null).toList();
        if (people.isEmpty()) throw new IOException("Không có nhân khẩu phù hợp để xuất.");
        try (var input = Files.newInputStream(template)) {
            try (var book = new XSSFWorkbook(input)) {
                if (book.isMacroEnabled() || book.getNumberOfSheets() != 1 || !book.getExternalLinksTable().isEmpty()) {
                    throw new IOException("Chọn mẫu XLSX một trang tính, không macro hoặc liên kết ngoài.");
                }
                var sheet = book.getSheetAt(0);
                Row prototype = null;
                boolean hasName = false;
                for (var row : sheet) for (var cell : row) {
                    if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) {
                        throw new IOException("Biểu mẫu nhân khẩu không được chứa công thức.");
                    }
                    if (cell.getCellType() != org.apache.poi.ss.usermodel.CellType.STRING) continue;
                    String text = cell.getStringCellValue();
                    if (FIELDS.contains(text) || text.equals("{{number}}")) {
                        if (prototype != null && prototype != row) throw new IOException("Chỉ dùng một dòng mẫu nhân khẩu.");
                        prototype = row;
                        hasName |= text.equals("{{name}}");
                    } else if (text.contains("{{")) {
                        String label = text.replace("{{date}}", Ui.date(date)).replace("{{unit}}", unit).replace("{{version}}", version);
                        if (label.contains("{{")) throw new IOException("Biểu mẫu có trường không được hỗ trợ.");
                        // POI otherwise keeps the old inlineStr text when replacing a template cell.
                        cell.setBlank();
                        cell.setCellValue(label);
                    }
                }
                if (!hasName) throw new IOException("Không tìm thấy ô {{name}} trong dòng mẫu nhân khẩu.");
                int start = prototype.getRowNum();
                if (people.size() > 1 && start < sheet.getLastRowNum()) {
                    sheet.shiftRows(start + 1, sheet.getLastRowNum(), people.size() - 1);
                }
                // Fill the prototype last so its original field names remain available to every copy.
                for (int i = people.size() - 1; i >= 0; i--) {
                    Row row = i == 0 ? prototype : sheet.createRow(start + i);
                    row.setHeight(prototype.getHeight());
                    var data = values(people.get(i));
                    for (var source : prototype) {
                        var cell = i == 0 ? source : row.createCell(source.getColumnIndex());
                        cell.setCellStyle(source.getCellStyle());
                        if (source.getCellType() == org.apache.poi.ss.usermodel.CellType.BLANK) continue;
                        if (source.getCellType() != org.apache.poi.ss.usermodel.CellType.STRING) {
                            throw new IOException("Dòng mẫu chỉ được chứa văn bản hoặc các trường nhân khẩu.");
                        }
                        String key = source.getStringCellValue();
                        int index = FIELDS.indexOf(key);
                        if (i == 0) cell.setBlank();
                        if (key.equals("{{number}}")) cell.setCellValue(i + 1);
                        else cell.setCellValue(index < 0 ? key : data[index]);
                    }
                }
                book.getProperties().getCoreProperties().setKeywords(version);
                book.getProperties().getCoreProperties().setSubjectProperty(unit);
                book.write(output);
            }
        }
    }

    private static void row(Row row, String... values) {
        for (int i = 0; i < values.length; i++) row.createCell(i).setCellValue(values[i]);
    }
}
