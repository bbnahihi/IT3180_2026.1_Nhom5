package com.bluemoon.service;

import com.bluemoon.dao.ExpenseRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Expense;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

public final class ExpenseService {
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999999");

    private final ExpenseRepository repository;

    public ExpenseService(ExpenseRepository repository) {
        this.repository = repository;
    }

    public List<Expense> list(AppUser user) throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        return repository.listExpenses();
    }

    public void record(AppUser user, LocalDate date, String category, String description, BigDecimal amount)
            throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        if (date == null || date.getYear() < 1000 || date.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("Ngày chi phải từ năm 1000 và không được lớn hơn ngày hiện tại.");
        }
        String trimmedCategory = category == null ? "" : category.strip();
        if (trimmedCategory.isEmpty() || trimmedCategory.length() > 100) {
            throw new IllegalArgumentException("Loại chi phí là bắt buộc và tối đa 100 ký tự.");
        }
        String trimmedDescription = description == null ? "" : description.strip();
        if (trimmedDescription.isEmpty() || trimmedDescription.length() > 500) {
            throw new IllegalArgumentException("Nội dung chi là bắt buộc và tối đa 500 ký tự.");
        }
        if (amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 0
                || amount.compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException("Số tiền chi phải là số nguyên VND dương, tối đa 15 chữ số.");
        }
        repository.recordExpense(date, trimmedCategory, trimmedDescription, amount, user.id());
    }
}
