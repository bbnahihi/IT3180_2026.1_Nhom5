package com.bluemoon.service;

import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.VehicleDays;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BillingRulesTest {
    @Test
    void feeRateUsesFirstDayOfBillingPeriod() {
        assertEquals(LocalDate.of(2026, 10, 1), BillingRules.rateDate(2026, 10));
        assertEquals(LocalDate.of(2027, 1, 1), BillingRules.rateDate(2027, 1));
    }

    @Test
    void calculatesAreaBasedFeeAndRoundsToWholeDong() {
        assertEquals(new BigDecimal("131250"), BillingRules.calculate(
                CalculationBasis.PER_M2, new BigDecimal("52.5"), new BigDecimal("2500")));
    }

    @Test
    void parkingUsesMonthlyPriceAndRoundsOnceAcrossVehicles() {
        for (int monthDays = 28; monthDays <= 31; monthDays++) {
            for (int total = 0; total <= 4 * monthDays; total++) {
                long expected = (7000025L * total + 50L * monthDays) / (100L * monthDays);
                assertEquals(BigDecimal.valueOf(expected), BillingRules.parkingFee(
                        new BigDecimal("70000.25"), new VehicleDays(total, monthDays)));
            }
        }
        assertEquals(BigDecimal.ONE, BillingRules.parkingFee(BigDecimal.ONE, new VehicleDays(15, 30)));
        assertThrows(IllegalArgumentException.class, () -> BillingRules.calculate(
                CalculationBasis.PER_CAR, BigDecimal.TEN, BigDecimal.ONE, 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> BillingRules.parkingFee(
                new BigDecimal("9999999999999.99"), new VehicleDays(3030, 30)));
    }

    @Test
    void parkingRequiresValidRegistrationDaysAndRate() {
        assertThrows(IllegalArgumentException.class, () -> BillingRules.calculate(
                CalculationBasis.PER_MOTORCYCLE, BigDecimal.TEN, BigDecimal.ONE, 0));
        assertThrows(IllegalArgumentException.class, () -> new VehicleDays(-1, 30));
        assertThrows(IllegalArgumentException.class, () -> new VehicleDays(1, 27));
        assertThrows(IllegalArgumentException.class, () -> new VehicleDays(1, 32));
        assertThrows(IllegalArgumentException.class, () -> BillingRules.parkingFee(BigDecimal.TEN, null));
        assertThrows(IllegalArgumentException.class, () -> BillingRules.parkingFee(
                BigDecimal.ONE.negate(), new VehicleDays(1, 30)));
    }

    @Test
    void calculatesFixedFeeWithoutUsingApartmentArea() {
        assertEquals(new BigDecimal("2500"), BillingRules.calculate(
                CalculationBasis.FIXED, new BigDecimal("99"), new BigDecimal("2500")));
    }

    @Test
    void calculatesPerResidentFeesAndAllowsAnEmptyHousehold() {
        assertEquals(new BigDecimal("24000"), BillingRules.calculate(
                CalculationBasis.PER_RESIDENT, new BigDecimal("80"), new BigDecimal("6000"), 4));
        assertEquals(BigDecimal.ZERO, BillingRules.calculate(
                CalculationBasis.PER_RESIDENT, new BigDecimal("80"), new BigDecimal("6000"), 0));
        assertEquals(ChargeStatus.NO_CHARGE, BillingRules.status(BigDecimal.ZERO, BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> BillingRules.calculate(
                CalculationBasis.VOLUNTARY, BigDecimal.ONE, BigDecimal.ONE, 1));
    }

    @Test
    void acceptsOverpaymentForCreditAndRejectsInvalidAmounts() {
        assertThrows(IllegalArgumentException.class, () -> BillingRules.calculate(
                CalculationBasis.PER_M2, BigDecimal.ZERO, BigDecimal.ONE));
        assertEquals(BigDecimal.ZERO, BillingRules.calculate(
                CalculationBasis.PER_M2, BigDecimal.ONE, new BigDecimal("0.01")),
                "Đơn giá dưới 1 đồng được phép và làm tròn thành 0 đồng");
        assertDoesNotThrow(() -> BillingRules.validatePayment(new BigDecimal("101"), new BigDecimal("100")));
        assertThrows(IllegalArgumentException.class, () -> BillingRules.validatePayment(
                BigDecimal.ONE, BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> BillingRules.validatePayment(
                new BigDecimal("1.5"), new BigDecimal("100")));
    }

    @Test
    void proratesServiceFeeFromHouseholdMoveInDayThroughMonthEnd() {
        LocalDate firstDay = LocalDate.of(2026, 10, 1);
        LocalDate moveIn = firstDay.withDayOfMonth(16);
        assertEquals(moveIn, BillingRules.serviceProrationDate("SERVICE", CalculationBasis.PER_M2, firstDay, moveIn));
        assertEquals(new BigDecimal("247742"), areaFee("48", "10000", moveIn));  // 16/31
        assertEquals(new BigDecimal("15484"), areaFee("48", "10000", firstDay.withDayOfMonth(31)));
        assertEquals(new BigDecimal("16552"), areaFee("48", "10000", LocalDate.of(2028, 2, 29)));
        assertEquals(new BigDecimal("5"), areaFee("1", "10.50", LocalDate.of(2026, 4, 16))); // Round only after 15/30.
    }

    @Test
    void decemberMoveInIncludesAllTwentyTwoDaysForBothFees() {
        var first = LocalDate.of(2026, 12, 1);
        var moveIn = first.withDayOfMonth(10);
        assertEquals(new BigDecimal("354839"), areaFee("50", "10000",
                BillingRules.serviceProrationDate("SERVICE", CalculationBasis.PER_M2, first, moveIn)));
        assertEquals(new BigDecimal("248387"), areaFee("50", "7000",
                BillingRules.serviceProrationDate("MANAGEMENT", CalculationBasis.PER_M2, first, moveIn)));
    }

    @Test
    void onlyProratesServiceAndManagementPerSquareMetreWithAMidMonthMoveIn() {
        LocalDate firstDay = LocalDate.of(2026, 10, 1);
        LocalDate moveIn = firstDay.withDayOfMonth(16);
        assertNull(BillingRules.serviceProrationDate("SERVICE", CalculationBasis.PER_M2, firstDay, null));
        assertNull(BillingRules.serviceProrationDate("SERVICE", CalculationBasis.PER_M2, firstDay, firstDay));
        assertNull(BillingRules.serviceProrationDate("SERVICE", CalculationBasis.PER_M2, firstDay, firstDay.minusDays(1)));
        assertNull(BillingRules.serviceProrationDate("SERVICE", CalculationBasis.PER_M2, firstDay, firstDay.plusMonths(1)));
        assertEquals(moveIn, BillingRules.serviceProrationDate("MANAGEMENT", CalculationBasis.PER_M2, firstDay, moveIn));
        assertNull(BillingRules.serviceProrationDate("OTHER", CalculationBasis.PER_M2, firstDay, moveIn));
        assertNull(BillingRules.serviceProrationDate("MANAGEMENT", CalculationBasis.FIXED, firstDay, moveIn));
        assertNull(BillingRules.serviceProrationDate("SERVICE", CalculationBasis.FIXED, firstDay, moveIn));
        assertEquals(new BigDecimal("480000"), areaFee("48", "10000", null));
    }

    @Test
    void fractionalRateAndAreaRoundOnceForEveryMoveInDay() {
        for (var first : LocalDate.of(2027, 1, 1).datesUntil(LocalDate.of(2029, 1, 1), java.time.Period.ofMonths(1)).toList()) {
            int days = first.lengthOfMonth();
            for (int day = 1; day <= days; day++) {
                var moveIn = first.withDayOfMonth(day);
                // Integer hundredths of m² and hundredths of VND, rounded half up once.
                long numerator = 8025L * 1000025L * (days - day + 1);
                long expected = (numerator + 5000L * days) / (10000L * days);
                var start = BillingRules.serviceProrationDate("SERVICE", CalculationBasis.PER_M2, first, moveIn);
                assertEquals(BigDecimal.valueOf(expected), areaFee("80.25", "10000.25", start), moveIn.toString());
            }
        }
    }

    @Test
    void previewAmountMustFitTheLedgerAfterProrationAndRounding() {
        String rate = "9999999999999.99";
        assertEquals(new BigDecimal("999999999999999"), areaFee("100", rate, null));
        assertThrows(IllegalArgumentException.class, () -> areaFee("101", rate, null));
        assertEquals(new BigDecimal("504999999999999"), areaFee("101", rate, LocalDate.of(2026, 4, 16)));
    }

    private static BigDecimal areaFee(String area, String rate, LocalDate prorationDate) {
        return BillingRules.calculate(CalculationBasis.PER_M2, new BigDecimal(area), new BigDecimal(rate),
                0, 0, 0, prorationDate);
    }

    @Test
    void zeroUnitPriceIsAllowedButNegativeIsNot() {
        assertEquals(BigDecimal.ZERO, BillingRules.calculate(
                CalculationBasis.PER_M2, new BigDecimal("48"), BigDecimal.ZERO));
        assertEquals(BigDecimal.ZERO, BillingRules.calculate(
                CalculationBasis.FIXED, new BigDecimal("48"), BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> BillingRules.calculate(
                CalculationBasis.PER_M2, new BigDecimal("48"), new BigDecimal("-1")));
    }

    @Test
    void derivesUnpaidPartialAndPaidStates() {
        assertEquals(ChargeStatus.UNPAID, BillingRules.status(new BigDecimal("100"), BigDecimal.ZERO));
        assertEquals(ChargeStatus.PARTIALLY_PAID, BillingRules.status(new BigDecimal("100"), new BigDecimal("40")));
        assertEquals(ChargeStatus.PAID, BillingRules.status(new BigDecimal("100"), new BigDecimal("100")));
    }
}
