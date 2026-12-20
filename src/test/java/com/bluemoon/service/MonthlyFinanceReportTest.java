package com.bluemoon.service;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.ContributionRecord;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Expense;
import com.bluemoon.model.MonthlyFinanceReport;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MonthlyFinanceReportTest {
    @Test
    void recordSeparatesCashFromRecoveryAndDerivesOutstanding() {
        var report = new MonthlyFinanceReport(vnd(670), vnd(50), vnd(90), vnd(1000), vnd(750));

        assertEquals(vnd(760), report.cashReceived());
        assertEquals(vnd(710), report.netCash());
        assertEquals(vnd(250), report.outstanding());
        assertEquals(new BigDecimal("75.00"), report.recoveryPercent().orElseThrow());
    }

    @Test
    void monthWithNoChargesHasNoRecoveryPercentageEvenWhenCashWasReceived() {
        var report = new MonthlyFinanceReport(vnd(80), vnd(50), vnd(200), vnd(0), vnd(0));

        assertEquals(vnd(230), report.netCash());
        assertEquals(vnd(0), report.outstanding());
        assertTrue(report.recoveryPercent().isEmpty());
    }

    @Test
    void cashCountsTheOverpaymentOnceAndOnlyTransactionsInsideTheMonth() {
        var october = YearMonth.of(2026, 10);
        List<ChargeSummary> charges = List.of(
                charge(1_000_000, 500_000, LocalDate.of(2026, 11, 10)));
        List<PaymentRecord> payments = List.of(
                payment(LocalDateTime.of(2026, 10, 5, 9, 0), 700_000, 500_000),
                payment(LocalDateTime.of(2026, 9, 30, 17, 0), 300_000, 300_000));
        List<ContributionRecord> contributions = List.of(
                contribution(LocalDate.of(2026, 10, 20), 50_000),
                contribution(LocalDate.of(2026, 11, 2), 80_000));
        List<Expense> expenses = List.of(
                new Expense(1, LocalDate.of(2026, 10, 31), "Điện", "Hành lang", vnd(20_000), "Kế toán", 0),
                new Expense(2, LocalDate.of(2026, 11, 1), "Nước", "Sân", vnd(99_000), "Kế toán", 0));

        MonthlyFinanceReport report = MonthlyFinanceReportService.summarize(
                october, charges, payments, contributions, expenses);

        assertEquals(vnd(750_000), report.cashReceived());
        assertEquals(vnd(730_000), report.netCash());
        assertEquals(vnd(1_000_000), report.due());
        assertEquals(vnd(500_000), report.recovered());
        assertEquals(vnd(500_000), report.outstanding());
        assertEquals(new BigDecimal("50.00"), report.recoveryPercent().orElseThrow());
        var details = report.details();
        assertEquals(List.of("Phí quản lý", "Quỹ chung", "Điện", "Phí quản lý"),
                details.stream().map(MonthlyFinanceReport.Detail::name).toList());
        assertEquals(vnd(700_000), details.get(0).received());
        assertEquals(vnd(50_000), details.get(1).received());
        assertEquals(vnd(20_000), details.get(2).spent());
        assertEquals(vnd(1_000_000), details.get(3).due());
        assertEquals(vnd(500_000), details.get(3).outstanding());
    }

    @Test
    void residentsAndSignedOutUsersCannotReadBuildingWideTotals() {
        var service = new MonthlyFinanceReportService(null, null);
        var resident = new AppUser(3, "resident", "Cư dân", Role.RESIDENT);
        var month = YearMonth.of(2026, 10);

        assertThrows(SecurityException.class, () -> service.report(resident, month));
        assertThrows(SecurityException.class, () -> service.report(null, month));
    }

    @Test
    void supplementaryIssueKeepsDistinctApartmentsWithReusedSnapshotCodeSeparate() {
        var month = YearMonth.of(2026, 10);
        var first = charge(100, 0, month.atEndOfMonth());
        var supplement = new ChargeSummary(2, 1, 2, "A101", "Hộ B", "Phí quản lý", "10/2026",
                CalculationBasis.FIXED, BigDecimal.ONE, vnd(200), vnd(200), vnd(50), vnd(150),
                ChargeStatus.PARTIALLY_PAID, month.atEndOfMonth(), null);
        var report = MonthlyFinanceReportService.summarize(month, List.of(first, supplement),
                List.of(), List.of(), List.of());
        assertEquals(vnd(300), report.due());
        assertEquals(vnd(50), report.recovered());
        assertEquals(List.of(vnd(100), vnd(150)), report.debts().stream()
                .map(MonthlyFinanceReport.UnitDebt::outstanding).sorted().toList());
    }

    private static ChargeSummary charge(long amount, long paid, LocalDate dueDate) {
        return new ChargeSummary(1, 1, 1, "A101", "Hộ A", "Phí quản lý", "10/2026",
                CalculationBasis.FIXED, BigDecimal.ONE, BigDecimal.valueOf(amount), vnd(amount), vnd(paid),
                vnd(amount - paid), ChargeStatus.UNPAID, dueDate, null);
    }

    private static PaymentRecord payment(LocalDateTime paidAt, long amount, long applied) {
        return new PaymentRecord(1, "A101", "Hộ A", "Phí quản lý", "10/2026", paidAt,
                "Nguyễn An", vnd(amount), vnd(applied), PaymentMethod.BANK_TRANSFER,
                "FT-1", null, "Kế toán");
    }

    private static ContributionRecord contribution(LocalDate receivedOn, long amount) {
        return new ContributionRecord(1, "A101", "Hộ A", "Quỹ chung", receivedOn, vnd(amount),
                PaymentMethod.CASH, null, null, "Kế toán");
    }

    private static BigDecimal vnd(long value) {
        return BigDecimal.valueOf(value);
    }
}
