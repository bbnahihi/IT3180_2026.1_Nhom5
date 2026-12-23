package com.bluemoon.dao;

import com.bluemoon.model.Domain.BillingPeriod;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;

final class PeriodLock {
    private PeriodLock() {}

    // Hold a shared lock through commit so a concurrent close waits for this posting.
    static void requireOpen(Connection connection, LocalDate date) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT period_month, period_year, closed FROM billing_periods
                WHERE period_year = ? AND period_month = ? FOR SHARE
                """)) {
            query.setInt(1, date.getYear());
            query.setInt(2, date.getMonthValue());
            check(query);
        }
    }

    // Same shared lock as requireOpenCharge, for callers that can leave the row pending instead of failing.
    static boolean isChargeOpen(Connection connection, long chargeId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT p.closed FROM billing_periods p
                JOIN charges c ON c.billing_period_id = p.id WHERE c.id = ? FOR SHARE OF p
                """)) {
            query.setLong(1, chargeId);
            try (var rows = query.executeQuery()) {
                return rows.next() && !rows.getBoolean(1);
            }
        }
    }

    static void requireOpenCharge(Connection connection, long chargeId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT p.period_month, p.period_year, p.closed FROM billing_periods p
                JOIN charges c ON c.billing_period_id = p.id WHERE c.id = ? FOR SHARE OF p
                """)) {
            query.setLong(1, chargeId);
            check(query);
        }
    }

    private static void check(PreparedStatement query) throws SQLException {
        if (query.getConnection().getAutoCommit()) throw new IllegalStateException("Cần giao dịch để kiểm tra kỳ thu.");
        try (var rows = query.executeQuery()) {
            if (rows.next() && rows.getBoolean("closed")) {
                throw new IllegalStateException("Kỳ %02d/%d đã chốt sổ. Liên hệ Ban quản trị để mở lại kỳ."
                        .formatted(rows.getInt("period_month"), rows.getInt("period_year")));
            }
        }
    }

    static void change(Connection connection, long actor, BillingPeriod period, boolean close, boolean year,
                       String reason) throws SQLException {
        try (var user = connection.prepareStatement("SELECT id FROM app_users WHERE id = ? AND active AND role = ? FOR SHARE")) {
            user.setLong(1, actor);
            user.setString(2, close ? "ACCOUNTANT" : "ADMIN");
            try (var result = user.executeQuery()) {
                if (!result.next()) throw new SecurityException("Không có quyền thay đổi trạng thái sổ.");
            }
        }
        var targets = new ArrayList<Long>();
        int months = 0;
        boolean found = false;
        try (var query = connection.prepareStatement("""
                SELECT id, period_month, closed FROM billing_periods WHERE period_year = ?
                AND (? OR id = ?) ORDER BY period_month FOR UPDATE
                """)) {
            query.setInt(1, period.year());
            query.setBoolean(2, year);
            query.setLong(3, period.id());
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    months++;
                    long id = rows.getLong("id");
                    if (id == period.id() && rows.getInt("period_month") == period.month()) found = true;
                    if (rows.getBoolean("closed") != close) targets.add(id);
                }
            }
        }
        if (year && months != 12) throw new IllegalStateException("Cần phát hành đủ 12 kỳ trước khi chốt năm.");
        if (!found || targets.isEmpty()) throw new IllegalStateException("Kỳ thu đã thay đổi. Vui lòng làm mới danh sách.");
        try (var update = connection.prepareStatement("UPDATE billing_periods SET closed = ? WHERE id = ?");
             var log = connection.prepareStatement("""
                     INSERT INTO billing_period_events(billing_period_id, closed, changed_by, reason) VALUES (?, ?, ?, ?)
                     """)) {
            for (long id : targets) {
                update.setBoolean(1, close);
                update.setLong(2, id);
                update.executeUpdate();
                log.setLong(1, id);
                log.setBoolean(2, close);
                log.setLong(3, actor);
                log.setString(4, reason);
                log.executeUpdate();
            }
        }
    }
}
