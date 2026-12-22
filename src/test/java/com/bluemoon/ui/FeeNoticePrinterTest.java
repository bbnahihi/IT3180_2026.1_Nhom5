package com.bluemoon.ui;

import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.ChargeSummary;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FeeNoticePrinterTest {
    @Test
    void identifiesTheChargeInsteadOfTheApartmentAndMonthForTransfers() {
        ChargeSummary charge = new ChargeSummary(1, 2, 1, "P1204", "Nguyễn Văn An", "Phí quản lý",
                "11/2026", CalculationBasis.PER_M2, new BigDecimal("80"), new BigDecimal("7000"),
                new BigDecimal("560000"), BigDecimal.ZERO, new BigDecimal("560000"), ChargeStatus.UNPAID,
                LocalDate.of(2026, 12, 15), null);

        assertEquals("BM1 · Phí quản lý", FeeNoticePrinter.transferDescription(charge));
    }

    @Test
    void printedFormulaKeepsFractionalRateAndWholeDongTotal() {
        var amount = new BigDecimal("800020");
        var charge = new ChargeSummary(1, 2, 1, "P1204", "QA", "Phí dịch vụ",
                "11/2026", CalculationBasis.PER_M2, new BigDecimal("80"), new BigDecimal("10000.25"),
                amount, BigDecimal.ZERO, amount, ChargeStatus.UNPAID, LocalDate.of(2026, 12, 15), null);
        assertEquals("80 m² × 10.000,25 ₫", ChargesView.formula(charge).replace('\u00a0', ' '));
        assertEquals("800.020 ₫", Ui.money(charge.amount()).replace('\u00a0', ' '));
    }

    @Test
    void parkingPrintUsesTheBilledMonthAndKeepsTheLegacyFormula() {
        var price = BigDecimal.valueOf(70000);
        var amount = BigDecimal.valueOf(2258);
        var due = LocalDate.of(2026, 2, 15);
        var partial = new ChargeSummary(1, 2, 1, "P1204", "QA", "Phí gửi xe máy", "01/2026",
                CalculationBasis.PER_MOTORCYCLE, BigDecimal.ONE, price, amount, BigDecimal.ZERO, amount,
                ChargeStatus.UNPAID, due, null, new com.bluemoon.model.Domain.VehicleDays(1, 31));
        assertEquals("1 ngày gửi xe máy × " + Ui.money(price) + " / 31 ngày", ChargesView.formula(partial));
        var legacy = new ChargeSummary(1, 2, 1, "P1204", "QA", "Phí gửi xe máy", "01/2026",
                CalculationBasis.PER_MOTORCYCLE, BigDecimal.ONE, price, price, BigDecimal.ZERO, price,
                ChargeStatus.UNPAID, due, null);
        assertEquals("1 xe máy × " + Ui.money(price), ChargesView.formula(legacy));
    }

    @Test
    void showsProrationInThePrintedCalculation() {
        ChargeSummary charge = new ChargeSummary(1, 2, 1, "P1204", "Nguyễn Văn An", "Phí dịch vụ",
                "11/2026", CalculationBasis.PER_M2, new BigDecimal("80"), new BigDecimal("10000"),
                new BigDecimal("400000"), BigDecimal.ZERO, new BigDecimal("400000"), ChargeStatus.UNPAID,
                LocalDate.of(2026, 12, 15), LocalDate.of(2026, 11, 16));
        assertEquals("80 m² × " + Ui.money(new BigDecimal("10000")) + " × 15/30 ngày", ChargesView.formula(charge));
    }
}
