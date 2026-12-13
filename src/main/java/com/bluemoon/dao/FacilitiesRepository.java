package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;

import static com.bluemoon.model.Domain.Role.*;

public final class FacilitiesRepository {
    public enum Status {
        ACTIVE("Đang sử dụng"), LOCKED("Tạm khóa"), LOST("Báo mất"), RETURNED("Đã trả");
        private final String label;
        Status(String label) { this.label = label; }
        public String label() { return label; }
    }
    public record Unit(long id, String code) {
        @Override public String toString() { return code; }
    }
    public record Card(long id, String apartment, String code, Status status) {}
    public record Register(List<Unit> units, List<Card> cards) {}
    public record Contractor(long id, String name, String service, String phone, BigDecimal total) {
        @Override public String toString() { return name + " · " + service; }
    }
    public record Entry(long id, LocalDate date, String description, BigDecimal amount, Long contractorId,
                        String contractor) {}
    public record Monthly(List<Contractor> contractors, List<Entry> expenses) {}

    private final Database db;
    public FacilitiesRepository(Database db) { this.db = db; }

    private <T> T checked(AppUser user, Role required, AppRepository.PaymentTransaction<T> action) throws SQLException {
        if (user == null || (user.role() != ADMIN && user.role() != ACCOUNTANT)
                || (required != null && user.role() != required)) throw new SecurityException();
        return AppRepository.inPaymentTransaction(db, connection -> {
            try (var query = connection.prepareStatement("""
                    SELECT session_version FROM app_users WHERE id = ? AND active AND role = ? FOR SHARE
                    """)) {
                query.setLong(1, user.id());
                query.setString(2, user.role().name());
                try (var result = query.executeQuery()) {
                    if (!result.next() || (user.session() != null && result.getLong(1) != user.session().version())) {
                        throw new SecurityException("Tài khoản không còn quyền thực hiện thao tác này.");
                    }
                }
            }
            return action.run(connection);
        });
    }

    public Register cards(AppUser user) throws SQLException {
        return checked(user, ADMIN, connection -> {
            var units = new ArrayList<Unit>();
            var cards = new ArrayList<Card>();
            try (var sql = connection.createStatement()) {
                try (var rows = sql.executeQuery("SELECT id, code FROM apartments WHERE active ORDER BY code")) {
                    while (rows.next()) units.add(new Unit(rows.getLong(1), rows.getString(2)));
                }
                try (var rows = sql.executeQuery("""
                        SELECT c.id, a.code, c.code, c.status FROM access_cards c
                        JOIN apartments a ON a.id = c.apartment_id ORDER BY a.code, c.code
                        """)) {
                    while (rows.next()) cards.add(new Card(rows.getLong(1), rows.getString(2), rows.getString(3),
                            Status.valueOf(rows.getString(4))));
                }
            }
            return new Register(units, cards);
        });
    }

    private static void requireRecord(Connection connection, String sql, long id, String message) throws SQLException {
        try (var query = connection.prepareStatement(sql)) {
            query.setLong(1, id);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new IllegalArgumentException(message);
            }
        }
    }

    public void issue(AppUser user, long apartment, String code) throws SQLException {
        checked(user, ADMIN, connection -> {
            requireRecord(connection, "SELECT id FROM apartments WHERE id = ? AND active FOR SHARE", apartment,
                    "Chọn căn hộ đang hoạt động.");
            try (var insert = connection.prepareStatement(
                    "INSERT INTO access_cards(apartment_id, code, changed_by) VALUES (?, ?, ?)")) {
                insert.setLong(1, apartment);
                insert.setString(2, code);
                insert.setLong(3, user.id());
                return insert.executeUpdate();
            }
        });
    }

    public void changeStatus(AppUser user, long id, Status original, Status status) throws SQLException {
        checked(user, ADMIN, connection -> {
            try (var update = connection.prepareStatement("""
                    UPDATE access_cards c JOIN apartments a ON a.id = c.apartment_id
                    SET c.status = ?, c.changed_by = ? WHERE c.id = ? AND c.status = ? AND (a.active OR ?)
                    """)) {
                update.setString(1, status.name());
                update.setLong(2, user.id());
                update.setLong(3, id);
                update.setString(4, original.name());
                update.setBoolean(5, status != Status.ACTIVE);
                if (update.executeUpdate() != 1) {
                    throw new IllegalStateException("Thẻ đã thay đổi hoặc căn hộ đã ngừng hoạt động. Hãy làm mới danh sách.");
                }
            }
            return null;
        });
    }

    public void addContractor(AppUser user, String name, String service, String phone) throws SQLException {
        checked(user, null, connection -> {
            try (var insert = connection.prepareStatement(
                    "INSERT INTO contractors(name, service, phone, created_by) VALUES (?, ?, ?, ?)")) {
                insert.setString(1, name);
                insert.setString(2, service);
                insert.setString(3, phone);
                insert.setLong(4, user.id());
                return insert.executeUpdate();
            }
        });
    }

    public Monthly monthly(AppUser user, YearMonth month) throws SQLException {
        return checked(user, null, connection -> {
            var totals = new HashMap<Long, BigDecimal>();
            var entries = new ArrayList<Entry>();
            try (var query = connection.prepareStatement("""
                    SELECT e.id, e.expense_date, e.description, e.amount, c.id, CONCAT(c.name, ' · ', c.service)
                    FROM expenses e LEFT JOIN contractor_expenses l ON l.expense_id = e.id
                    LEFT JOIN contractors c ON c.id = l.contractor_id
                    WHERE e.expense_date BETWEEN ? AND ? ORDER BY e.expense_date DESC, e.id DESC
                    """)) {
                query.setObject(1, month.atDay(1));
                query.setObject(2, month.atEndOfMonth());
                try (var rows = query.executeQuery()) {
                    while (rows.next()) {
                        var entry = new Entry(rows.getLong(1), rows.getObject(2, LocalDate.class), rows.getString(3),
                                rows.getBigDecimal(4), rows.getObject(5, Long.class), rows.getString(6));
                        entries.add(entry);
                        if (entry.contractorId() != null) totals.merge(entry.contractorId(), entry.amount(), BigDecimal::add);
                    }
                }
            }
            var contractors = new ArrayList<Contractor>();
            try (var sql = connection.createStatement(); var rows = sql.executeQuery(
                    "SELECT id, name, service, phone FROM contractors ORDER BY name, service")) {
                while (rows.next()) contractors.add(new Contractor(rows.getLong(1), rows.getString(2),
                        rows.getString(3), rows.getString(4), totals.getOrDefault(rows.getLong(1), BigDecimal.ZERO)));
            }
            return new Monthly(contractors, entries);
        });
    }

    public void associate(AppUser user, YearMonth month, long expense, Long original, Long contractor) throws SQLException {
        checked(user, ACCOUNTANT, connection -> {
            try (var query = connection.prepareStatement("""
                    SELECT e.expense_date, l.contractor_id FROM expenses e
                    LEFT JOIN contractor_expenses l ON l.expense_id = e.id WHERE e.id = ? FOR UPDATE
                    """)) {
                query.setLong(1, expense);
                try (var rows = query.executeQuery()) {
                    if (!rows.next()) throw new IllegalArgumentException("Khoản chi không tồn tại.");
                    LocalDate date = rows.getObject(1, LocalDate.class);
                    if (!YearMonth.from(date).equals(month) || !Objects.equals(original, rows.getObject(2, Long.class))) {
                        throw new IllegalStateException("Khoản chi đã thay đổi. Hãy làm mới danh sách.");
                    }
                    PeriodLock.requireOpen(connection, date);
                }
            }
            if (contractor == null) {
                try (var delete = connection.prepareStatement("DELETE FROM contractor_expenses WHERE expense_id = ?")) {
                    delete.setLong(1, expense);
                    return delete.executeUpdate();
                }
            }
            requireRecord(connection, "SELECT id FROM contractors WHERE id = ? FOR SHARE", contractor,
                    "Nhà thầu không tồn tại.");
            try (var save = connection.prepareStatement(original == null
                    ? "INSERT INTO contractor_expenses(contractor_id, linked_by, expense_id) VALUES (?, ?, ?)"
                    : "UPDATE contractor_expenses SET contractor_id = ?, linked_by = ?, linked_at = CURRENT_TIMESTAMP WHERE expense_id = ?")) {
                save.setLong(1, contractor);
                save.setLong(2, user.id());
                save.setLong(3, expense);
                return save.executeUpdate();
            }
        });
    }
}
