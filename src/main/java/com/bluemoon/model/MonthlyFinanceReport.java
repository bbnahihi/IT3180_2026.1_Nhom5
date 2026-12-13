package com.bluemoon.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

/**
 * cashReceived and expenses are calendar-month figures; due, recovered and outstanding belong to the
 * selected billing period, so a month-specific cash sum is never compared with a billing-period ratio.
 */
public record MonthlyFinanceReport(BigDecimal cashReceived, BigDecimal expenses, BigDecimal contributions,
                                   BigDecimal due, BigDecimal recovered, List<Detail> details, List<UnitDebt> debts) {
    public MonthlyFinanceReport {
        details = List.copyOf(details);
        debts = List.copyOf(debts);
    }

    public record UnitDebt(String code, BigDecimal due, BigDecimal recovered) {
        public BigDecimal outstanding() { return due.subtract(recovered); }
    }

    public MonthlyFinanceReport(BigDecimal cashReceived, BigDecimal expenses, BigDecimal contributions,
                                BigDecimal due, BigDecimal recovered, List<Detail> details) {
        this(cashReceived, expenses, contributions, due, recovered, details, List.of());
    }

    public MonthlyFinanceReport(BigDecimal cashReceived, BigDecimal expenses, BigDecimal contributions,
                                BigDecimal due, BigDecimal recovered) {
        this(cashReceived, expenses, contributions, due, recovered, List.of());
    }

    public record Detail(String group, String name, BigDecimal received, BigDecimal spent,
                         BigDecimal due, BigDecimal recovered) {
        public BigDecimal outstanding() {
            return due == null ? null : due.subtract(recovered);
        }
    }

    public BigDecimal cashReceived() {
        return cashReceived.add(contributions);
    }

    public BigDecimal netCash() {
        return cashReceived().subtract(expenses);
    }

    public BigDecimal outstanding() {
        return due.subtract(recovered);
    }

    public Optional<BigDecimal> recoveryPercent() {
        if (due.signum() <= 0) return Optional.empty();
        return Optional.of(recovered.multiply(BigDecimal.valueOf(100)).divide(due, 2, RoundingMode.HALF_UP));
    }
}
