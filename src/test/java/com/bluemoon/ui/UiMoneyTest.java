package com.bluemoon.ui;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UiMoneyTest {
    @Test
    void wholeDongInputsNeverInterpretGroupingAsADecimalPoint() {
        assertEquals(new BigDecimal("10000"), Ui.parseVnd(" 10000 "));
        assertEquals(new BigDecimal("999999999999999"), Ui.parseVnd("999999999999999"));
        for (String value : new String[]{"10.000", "10,000", "10 000", "1e4", "1.5", "1000000000000000", ""}) {
            assertThrows(IllegalArgumentException.class, () -> Ui.parseVnd(value), value);
        }
    }
}
