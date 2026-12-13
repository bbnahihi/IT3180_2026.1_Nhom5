package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.Expense;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class ExpenseRepository {
    private final Database database;

    public ExpenseRepository(Database database) {
        this.database = database;
    }

    public List<Expense> listExpenses() throws SQLException {
        return listExpenses(null, null);
    }

    public List<Expense> listExpenses(LocalDate from, LocalDate to) throws SQLException {
        String sql = """
                SELECT e.id, e.expense_date, e.category, e.description, e.amount, u.display_name, e.revision
                FROM expenses e
                JOIN app_users u ON u.id = e.recorded_by
                WHERE e.expense_date BETWEEN COALESCE(?, '1000-01-01') AND COALESCE(?, '9999-12-31')
                ORDER BY e.expense_date DESC, e.id DESC
                """;
        List<Expense> expenses = new ArrayList<>();
        try (var connection = database.openConnection(); var query = connection.prepareStatement(sql)) {
            query.setObject(1, from, java.sql.Types.DATE);
            query.setObject(2, to, java.sql.Types.DATE);
            try (var result = query.executeQuery()) {
                while (result.next()) expenses.add(new Expense(result.getLong("id"),
                        result.getDate("expense_date").toLocalDate(), result.getString("category"),
                        result.getString("description"), result.getBigDecimal("amount"),
                        result.getString("display_name"), result.getLong("revision")));
            }
        }
        return expenses;
    }

    public List<Expense.Change> history(long expenseId) throws SQLException {
        String sql = """
                SELECT h.*, recorder.display_name, editor.username, UNIX_TIMESTAMP(h.edited_at) AS edited_epoch,
                       ROW_NUMBER() OVER (ORDER BY h.id) AS revision
                FROM expense_history h
                JOIN expenses e ON e.id = h.expense_id
                JOIN app_users recorder ON recorder.id = e.recorded_by
                JOIN app_users editor ON editor.id = h.edited_by
                WHERE h.expense_id = ? ORDER BY h.id DESC
                """;
        List<Expense.Change> changes = new ArrayList<>();
        try (var connection = database.openConnection(); var query = connection.prepareStatement(sql)) {
            query.setLong(1, expenseId);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    long revision = rows.getLong("revision");
                    changes.add(new Expense.Change(snapshot(rows, "before_", revision - 1), snapshot(rows, "after_", revision),
                            rows.getLong("edited_by"), rows.getString("username"),
                            Instant.ofEpochSecond(rows.getLong("edited_epoch"))));
                }
            }
        }
        return changes;
    }

    private static Expense snapshot(ResultSet row, String prefix, long revision) throws SQLException {
        return new Expense(row.getLong("expense_id"), row.getDate(prefix + "date").toLocalDate(),
                row.getString(prefix + "category"), row.getString(prefix + "description"),
                row.getBigDecimal(prefix + "amount"), row.getString("display_name"), revision);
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
                              BigDecimal amount, long editorId) throws SQLException {
        String sql = """
                UPDATE expenses
                SET expense_date = ?, category = ?, description = ?, amount = ?, revision = revision + 1
                WHERE id = ? AND expense_date = ? AND CAST(category AS BINARY) = CAST(? AS BINARY)
                    AND CAST(description AS BINARY) = CAST(? AS BINARY) AND amount = ? AND revision = ?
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
                update.setLong(10, original.revision());
                if (update.executeUpdate() == 0) {
                    throw new IllegalStateException("Khoản chi đã thay đổi. Chọn lại khoản chi để tiếp tục sửa.");
                }
            }
            try (var history = connection.prepareStatement("""
                    INSERT INTO expense_history(expense_id, before_date, before_category, before_description,
                        before_amount, after_date, after_category, after_description, after_amount, edited_by)
                    SELECT id, ?, ?, ?, ?, expense_date, category, description, amount, ? FROM expenses WHERE id = ?
                    """)) {
                history.setDate(1, Date.valueOf(original.date()));
                history.setString(2, original.category());
                history.setString(3, original.description());
                history.setBigDecimal(4, original.amount());
                history.setLong(5, editorId);
                history.setLong(6, original.id());
                if (history.executeUpdate() != 1) throw new SQLException("Không lưu được lịch sử sửa khoản chi.");
            }
            return null;
        });
    }
}
