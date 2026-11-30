package com.bluemoon.service;

import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.ExpenseRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.ContributionRecord;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Expense;
import com.bluemoon.model.MonthlyFinanceReport;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.YearMonth;
import java.util.List;

public final class MonthlyFinanceReportService {
    private final AppRepository repository;
    private final ExpenseRepository expenses;

    public MonthlyFinanceReportService(AppRepository repository, ExpenseRepository expenses) {
        this.repository = repository;
        this.expenses = expenses;
    }

    public List<BillingPeriod> periods(AppUser user) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.ACCOUNTANT);
        return repository.listBillingPeriods();
    }

    public MonthlyFinanceReport report(AppUser user, YearMonth month) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.ACCOUNTANT);
        if (month == null) throw new IllegalArgumentException("Chọn tháng cần xem báo cáo.");
        BillingPeriod period = repository.listBillingPeriods().stream()
                .filter(item -> item.year() == month.getYear() && item.month() == month.getMonthValue())
                .findFirst().orElse(null);
        List<ChargeSummary> charges = period == null ? List.of() : repository.listCharges(period.id(), "");
        return summarize(month, charges, repository.paymentCashForMonth(month), repository.listContributions(),
                expenses.listExpenses());
    }

    static MonthlyFinanceReport summarize(YearMonth month, List<ChargeSummary> charges,
                                          List<PaymentRecord> payments, List<ContributionRecord> contributions,
                                          List<Expense> expenses) {
        BigDecimal cash = payments.stream()
                .filter(payment -> YearMonth.from(payment.paidAt()).equals(month))
                .map(PaymentRecord::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return summarize(month, charges, cash, contributions, expenses);
    }

    private static MonthlyFinanceReport summarize(YearMonth month, List<ChargeSummary> charges, BigDecimal cash,
                                                  List<ContributionRecord> contributions, List<Expense> expenses) {
        BigDecimal due = charges.stream().map(ChargeSummary::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal recovered = charges.stream().map(ChargeSummary::paid).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal receivedContributions = contributions.stream()
                .filter(record -> YearMonth.from(record.receivedOn()).equals(month))
                .map(ContributionRecord::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal spent = expenses.stream()
                .filter(expense -> YearMonth.from(expense.date()).equals(month))
                .map(Expense::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new MonthlyFinanceReport(cash, spent, receivedContributions, due, recovered);
    }
}
