package com.bluemoon.service;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.ResidentNotice;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ResidentNoticeServiceTest {
    private final ResidentNoticeService service = new ResidentNoticeService(null);
    private final AppUser admin = new AppUser(1, "admin", "Admin", Role.ADMIN);
    private final AppUser accountant = new AppUser(2, "staff", "Staff", Role.ACCOUNTANT);
    private final AppUser resident = new AppUser(3, "resident", "Resident", Role.RESIDENT, 4L);

    @Test
    void itemizedTextKeepsFractionalPriceAndProrationAndUsesBilledAmount() {
        String line = ResidentNotice.feeLine("Quản lý", CalculationBasis.PER_M2, new BigDecimal("40.50"),
                new BigDecimal("2000.25"), LocalDate.of(2024, 2, 15), new BigDecimal("41902"));
        assertTrue(line.contains("Quản lý"));
        assertTrue(line.contains("40,5 m² × 2.000,25"));
        assertTrue(line.contains("15/29 ngày"));
        assertTrue(line.contains("41.902 VND"));
    }

    @Test
    void feeMessageIdentifiesOutstandingAmountAtSendTime() {
        String line = ResidentNotice.feeLine("Quản lý", CalculationBasis.FIXED, BigDecimal.ONE,
                new BigDecimal("1424000"), null, new BigDecimal("1424000"), new BigDecimal("20000"));
        assertTrue(line.contains("= 1.424.000 VND"));
        assertTrue(line.contains("Đã thanh toán 20.000 VND"));
        assertTrue(line.contains("Còn 1.404.000 VND"));
        String body = ResidentNotice.feeMessage("A101", "10/2001", new BigDecimal("1404000"),
                LocalDate.of(2001, 10, 15), line);
        assertTrue(body.contains("Còn phải nộp lúc gửi 1.404.000 VND"), body);
    }

    @Test
    void oldNoticeWithoutDetailsKeepsItsTotalAndDoesNotInventFeeLines() {
        String body = ResidentNotice.feeMessage("A101", "10/2001", new BigDecimal("50000"),
                LocalDate.of(2001, 10, 15), null);
        assertTrue(body.contains("A101"));
        assertTrue(body.contains("50.000 VND"));
        assertTrue(body.contains("15/10/2001"));
        assertFalse(body.contains("null"));
    }

    @Test
    void emergencyBroadcastIsAdminOnlyAndValidatesContentBeforeWriting() {
        assertThrows(SecurityException.class, () -> service.sendEmergency(accountant, "Test"));
        assertThrows(SecurityException.class, () -> service.sendEmergency(resident, "Test"));
        assertThrows(SecurityException.class, () -> service.emergencies(accountant));
        assertThrows(SecurityException.class, () -> service.pendingEmergencies(admin));
        assertThrows(SecurityException.class, () -> service.acknowledgeEmergency(accountant, 1));
        assertThrows(IllegalArgumentException.class, () -> service.sendEmergency(admin, null));
        assertThrows(IllegalArgumentException.class, () -> service.sendEmergency(admin, "  \n"));
        assertThrows(IllegalArgumentException.class, () -> service.sendEmergency(admin, "a".repeat(1001)));
    }
}
