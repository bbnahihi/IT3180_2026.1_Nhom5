package com.bluemoon.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Sprint2DemoDataSqlTest {
    @Test
    void demoActivatesParkingAndUtilityInputsForSprint2() throws IOException {
        String sql = Files.readString(Path.of("database", "demo-data.sql")).replaceAll("\\s+", " ");

        List.of("('MOTORCYCLE_PARKING', 'Phí gửi xe máy', TRUE, 'PER_MOTORCYCLE', TRUE)",
                "('CAR_PARKING', 'Phí gửi ô tô', TRUE, 'PER_CAR', TRUE)",
                "('UTILITY_ELECTRICITY', 'Tiền điện', FALSE, 'EXTERNAL_BILL', TRUE)",
                "('UTILITY_WATER', 'Tiền nước', FALSE, 'EXTERNAL_BILL', TRUE)",
                "('UTILITY_INTERNET', 'Tiền internet', FALSE, 'EXTERNAL_BILL', TRUE)")
                .forEach(row -> assertTrue(sql.contains(row), "Thiếu cấu hình khoản thu Sprint 2: " + row));
        assertTrue(sql.contains("'51H-22233'"), "Biển số mẫu chưa đúng dạng chuẩn hóa");
        assertFalse(sql.contains("'51H-222.33'"), "Không seed biển số chưa được chuẩn hóa");
        assertTrue(sql.contains("SELECT 2026, 12, a.id, x.utility_type"), "Hóa đơn tiện ích mẫu phải thuộc kỳ 12/2026");
        assertTrue(sql.contains("SELECT 2026, 11, '2026-11-01', '2026-11-15'"), "Thiếu kỳ thu mẫu đã phát hành 11/2026");
    }
}
