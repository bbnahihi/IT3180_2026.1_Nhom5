package com.bluemoon.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class LateFeeServiceTest {
    private final LocalDate due = LocalDate.of(2024, 2, 27);

    @Test
    void graceAndApprovedStartLimitSimpleInterestEvenAcrossLeapDay() {
        var terms = new LateFeeService.Terms(2, new BigDecimal("3.65"), due, "QĐ 1");
        assertEquals(0, terms.days(due, due.minusDays(1)));
        assertEquals(0, terms.days(due, due.plusDays(2)));
        assertEquals(1, terms.days(due, due.plusDays(3)));
        assertEquals(new BigDecimal("1"), terms.interest(new BigDecimal("5000"), 1));
        assertEquals(new BigDecimal("73000"), terms.interest(new BigDecimal("1000000"), 730));
        assertEquals(BigDecimal.ZERO, terms.interest(BigDecimal.ZERO, 100));
        var later = new LateFeeService.Terms(0, BigDecimal.ONE, due.plusDays(5), "QĐ 2");
        assertEquals(0, later.days(due, due.plusDays(4)));
        assertEquals(1, later.days(due, due.plusDays(5)));
    }

    @Test
    void noImplicitRateOrGracePeriod() {
        for (var rate : new String[]{"", "0", "-1", "1e10", "0.0000001", "101"}) {
            assertThrows(IllegalArgumentException.class, () -> LateFeeService.Terms.parse("1", rate, due, "QĐ 1"));
        }
        for (var days : new String[]{"", "-1", "1.1"}) {
            assertThrows(IllegalArgumentException.class, () -> LateFeeService.Terms.parse(days, "1", due, "QĐ 1"));
        }
    }
}
