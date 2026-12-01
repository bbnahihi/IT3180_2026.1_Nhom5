package com.bluemoon.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaSqlTest {
    @Test
    void feeRateConstraintAllowsZeroRates() throws IOException {
        String sql = Files.readString(Path.of("src", "main", "resources", "db", "schema.sql"));
        assertTrue(sql.contains("chk_fee_rate_nonnegative CHECK (unit_price >= 0)"),
                "Đơn giá phải cho phép 0 nhưng không được âm");
        assertFalse(sql.contains("chk_fee_rate_positive"), "Không còn ràng buộc đơn giá dương");
    }
}
