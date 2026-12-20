package com.bluemoon.service;

import static com.bluemoon.model.Domain.VIETNAM;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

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

    public List<YearMonth> months(AppUser user) throws SQLException {
        YearMonth latest = YearMonth.now(VIETNAM);
        for (BillingPeriod period : periods(user)) {
            YearMonth issued = YearMonth.of(period.year(), period.month());
            if (issued.isAfter(latest)) latest = issued;
        }
        List<YearMonth> months = new ArrayList<>();
        for (int offset = 0; offset < 12; offset++) months.add(latest.minusMonths(offset));
        return months;
    }

    public MonthlyFinanceReport report(AppUser user, YearMonth month) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.ACCOUNTANT);
        if (month == null) throw new IllegalArgumentException("Chọn tháng cần xem báo cáo.");
        BillingPeriod period = repository.listBillingPeriods().stream()
                .filter(item -> item.year() == month.getYear() && item.month() == month.getMonthValue())
                .findFirst().orElse(null);
        List<ChargeSummary> charges = period == null ? List.of() : repository.listCharges(period.id(), "");
        return summarize(month, charges, repository.paymentCashByFeeForMonth(month), repository.listContributions(),
                expenses.listExpenses(month.atDay(1), month.atEndOfMonth()));
    }

    static MonthlyFinanceReport summarize(YearMonth month, List<ChargeSummary> charges,
                                          List<PaymentRecord> payments, List<ContributionRecord> contributions,
                                          List<Expense> expenses) {
        Map<String, BigDecimal> cashByFee = new TreeMap<>();
        payments.stream().filter(payment -> YearMonth.from(payment.paidAt()).equals(month))
                .forEach(payment -> cashByFee.merge(payment.feeName(), payment.amount(), BigDecimal::add));
        return summarize(month, charges, cashByFee, contributions, expenses);
    }

    private static MonthlyFinanceReport summarize(YearMonth month, List<ChargeSummary> charges,
                                                  Map<String, BigDecimal> cashByFee,
                                                  List<ContributionRecord> contributions, List<Expense> expenses) {
        Map<String, BigDecimal> contributionsByFund = new TreeMap<>();
        contributions.stream().filter(record -> YearMonth.from(record.receivedOn()).equals(month))
                .forEach(record -> contributionsByFund.merge(record.feeName(), record.amount(), BigDecimal::add));
        Map<String, BigDecimal> expensesByCategory = new TreeMap<>();
        expenses.stream().filter(expense -> YearMonth.from(expense.date()).equals(month))
                .forEach(expense -> expensesByCategory.merge(expense.category(), expense.amount(), BigDecimal::add));
        Map<String, BigDecimal> dueByFee = new TreeMap<>();
        Map<String, BigDecimal> recoveredByFee = new TreeMap<>();
        // Preserve ledger order, but never merge different apartments that reused a snapshot code.
        Map<Long, MonthlyFinanceReport.UnitDebt> byUnit = new LinkedHashMap<>();
        for (ChargeSummary charge : charges) {
            byUnit.merge(charge.apartmentId(), new MonthlyFinanceReport.UnitDebt(charge.apartmentCode(), charge.amount(), charge.paid()),
                    (a, b) -> new MonthlyFinanceReport.UnitDebt(a.code(), a.due().add(b.due()), a.recovered().add(b.recovered())));
            dueByFee.merge(charge.feeName(), charge.amount(), BigDecimal::add);
            recoveredByFee.merge(charge.feeName(), charge.paid(), BigDecimal::add);
        }

        List<MonthlyFinanceReport.Detail> details = new ArrayList<>();
        cashByFee.forEach((name, amount) -> details.add(new MonthlyFinanceReport.Detail(
                "Thu phí", name, amount, null, null, null)));
        contributionsByFund.forEach((name, amount) -> details.add(new MonthlyFinanceReport.Detail(
                "Đóng góp", name, amount, null, null, null)));
        expensesByCategory.forEach((name, amount) -> details.add(new MonthlyFinanceReport.Detail(
                "Chi phí", name, null, amount, null, null)));
        dueByFee.forEach((name, amount) -> details.add(new MonthlyFinanceReport.Detail(
                "Công nợ", name, null, null, amount, recoveredByFee.get(name))));
        return new MonthlyFinanceReport(total(cashByFee), total(expensesByCategory), total(contributionsByFund),
                total(dueByFee), total(recoveredByFee), details, List.copyOf(byUnit.values()));
    }

    private static BigDecimal total(Map<String, BigDecimal> amounts) {
        return amounts.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
