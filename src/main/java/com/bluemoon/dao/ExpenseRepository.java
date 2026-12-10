package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.Expense;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class ExpenseRepository {
    private final Database database;

    public ExpenseRepository(Database database) {
        this.database = database;
    }

    public List<Expense> listExpenses() throws SQLException {
        String sql = """
                SELECT e.id, e.expense_date, e.category, e.description, e.amount, u.display_name
                FROM expenses e
                JOIN app_users u ON u.id = e.recorded_by
                ORDER BY e.expense_date DESC, e.id DESC
                """;
        List<Expense> expenses = new ArrayList<>();
        try (Connection connection = database.openConnection(); Statement query = connection.createStatement();
             ResultSet result = query.executeQuery(sql)) {
            while (result.next()) expenses.add(new Expense(result.getLong("id"),
                    result.getDate("expense_date").toLocalDate(), result.getString("category"),
                    result.getString("description"), result.getBigDecimal("amount"),
                    result.getString("display_name")));
        }
        return expenses;
    }

    public void recordExpense(LocalDate date, String category, String description, BigDecimal amount,
                              long userId) throws SQLException {
        String sql = """
                INSERT INTO expenses(expense_date, category, description, amount, recorded_by)
                VALUES (?, ?, ?, ?, ?)
                """;
        AppRepository.inPaymentTransaction(database, connection -> {
            PeriodLock.requireOpen(connection, date);
            try (PreparedStatement insert = connection.prepareStatement(sql)) {
                insert.setDate(1, Date.valueOf(date));
                insert.setString(2, category);
                insert.setString(3, description);
                insert.setBigDecimal(4, amount);
                insert.setLong(5, userId);
                insert.executeUpdate();
            }
            return null;
        });
    }

    public void updateExpense(Expense original, LocalDate date, String category, String description,
                              BigDecimal amount) throws SQLException {
        String sql = """
                UPDATE expenses
                SET expense_date = ?, category = ?, description = ?, amount = ?
                WHERE id = ? AND expense_date = ? AND CAST(category AS BINARY) = CAST(? AS BINARY)
                    AND CAST(description AS BINARY) = CAST(? AS BINARY) AND amount = ?
                """;
        AppRepository.inPaymentTransaction(database, connection -> {
            PeriodLock.requireOpen(connection, original.date());
            if (!date.equals(original.date())) PeriodLock.requireOpen(connection, date);
            try (PreparedStatement update = connection.prepareStatement(sql)) {
                update.setDate(1, Date.valueOf(date));
                update.setString(2, category);
                update.setString(3, description);
                update.setBigDecimal(4, amount);
                update.setLong(5, original.id());
                update.setDate(6, Date.valueOf(original.date()));
                update.setString(7, original.category());
                update.setString(8, original.description());
                update.setBigDecimal(9, original.amount());
                if (update.executeUpdate() == 0) {
                    throw new IllegalStateException("Khoản chi đã thay đổi. Chọn lại khoản chi để tiếp tục sửa.");
                }
            }
            return null;
        });
    }
}
