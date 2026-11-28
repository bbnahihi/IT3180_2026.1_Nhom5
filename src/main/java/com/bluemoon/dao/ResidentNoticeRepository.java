package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.ResidentNotice;
import com.bluemoon.model.ResidentNotice.Kind;
import com.bluemoon.model.ResidentNotice.Schedule;
import com.bluemoon.model.ResidentNotice.Target;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class ResidentNoticeRepository {
    private final Database database;

    public ResidentNoticeRepository(Database database) {
        this.database = database;
    }

    public List<ResidentNotice> list(Long apartmentId) throws SQLException {
        try (var connection = database.openConnection(); var query = connection.prepareStatement("""
                SELECT n.billing_period_id, CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year) AS period,
                       n.apartment_code, n.kind, n.amount, p.due_date, n.sent_epoch, u.display_name, n.payment_id
                FROM (
                    SELECT billing_period_id, apartment_id, apartment_code, kind, amount, sent_by,
                           UNIX_TIMESTAMP(sent_at) AS sent_epoch, NULL AS payment_id, id AS event_id
                    FROM resident_notices
                    WHERE (? IS NULL OR apartment_id = ?)
                    UNION ALL
                    SELECT c.billing_period_id, c.apartment_id, COALESCE(c.apartment_code_snapshot, a.code),
                           'PAYMENT_RECEIVED', pm.amount, pm.recorded_by, UNIX_TIMESTAMP(pm.recorded_at), pm.id, pm.id
                    FROM payments pm JOIN charges c ON c.id = pm.charge_id
                    JOIN apartments a ON a.id = c.apartment_id
                    WHERE pm.recorded_at IS NOT NULL AND (? IS NULL OR c.apartment_id = ?)
                ) n JOIN billing_periods p ON p.id = n.billing_period_id
                LEFT JOIN app_users u ON u.id = n.sent_by
                ORDER BY n.sent_epoch DESC, n.event_id DESC, n.kind
                """)) {
            for (int index = 1; index <= 4; index++) {
                query.setObject(index, apartmentId, java.sql.Types.BIGINT);
            }
            var notices = new ArrayList<ResidentNotice>();
            try (var result = query.executeQuery()) {
                while (result.next()) {
                    notices.add(new ResidentNotice(result.getLong("billing_period_id"), result.getString("period"),
                            result.getString("apartment_code"), Kind.valueOf(result.getString("kind")),
                            result.getBigDecimal("amount"), result.getObject("due_date", LocalDate.class),
                            Instant.ofEpochSecond(result.getLong("sent_epoch")), result.getString("display_name"),
                            result.getObject("payment_id", Long.class)));
                }
            }
            return notices;
        }
    }

    public List<Target> targets(long periodId, Kind kind, LocalDate today) throws SQLException {
        try (var connection = database.openConnection()) {
            return candidates(connection, periodId, kind, today).stream().map(Candidate::target).toList();
        }
    }

    public int send(long periodId, Set<Long> apartmentIds, Kind kind, LocalDate today, long senderId) throws SQLException {
        return AppRepository.inPaymentTransaction(database, connection -> {
            var selected = candidates(connection, periodId, kind, today).stream()
                    .filter(row -> apartmentIds.contains(row.target().apartmentId())).toList();
            return insert(connection, selected, kind, today, senderId);
        });
    }

    public Schedule schedule() throws SQLException {
        try (var connection = database.openConnection()) {
            return readSchedule(connection);
        }
    }

    public void configure(boolean enabled, int intervalDays) throws SQLException {
        AppRepository.inPaymentTransaction(database, connection -> {
            try (var update = connection.prepareStatement("""
                    INSERT INTO reminder_schedule(id, enabled, interval_days) VALUES (1, ?, ?) AS saved
                    ON DUPLICATE KEY UPDATE enabled = saved.enabled, interval_days = saved.interval_days
                    """)) {
                update.setBoolean(1, enabled);
                update.setInt(2, intervalDays);
                update.executeUpdate();
            }
            return null;
        });
    }

    public int runSchedule(LocalDate today) throws SQLException {
        if (!isDue(schedule(), today)) return 0;
        return AppRepository.inPaymentTransaction(database, connection -> {
            if (!isDue(readSchedule(connection), today)) return 0;
            int count = insert(connection, candidates(connection, null, Kind.DEBT_REMINDER, today),
                    Kind.DEBT_REMINDER, today, null);
            try (var update = connection.prepareStatement("UPDATE reminder_schedule SET last_run = ? WHERE id = 1")) {
                update.setObject(1, today);
                update.executeUpdate();
            }
            return count;
        });
    }

    private static boolean isDue(Schedule schedule, LocalDate today) {
        return schedule.enabled() && (schedule.lastRun() == null
                || !today.isBefore(schedule.lastRun().plusDays(schedule.intervalDays())));
    }

    private static Schedule readSchedule(Connection connection) throws SQLException {
        try (var query = connection.createStatement();
             var row = query.executeQuery("SELECT enabled, interval_days, last_run FROM reminder_schedule WHERE id = 1")) {
            return row.next() ? new Schedule(row.getBoolean(1), row.getInt(2), row.getObject(3, LocalDate.class))
                    : new Schedule(false, 7, null);
        }
    }

    private record Candidate(long periodId, Target target) {}

    private static List<Candidate> candidates(Connection connection, Long periodId, Kind kind, LocalDate today)
            throws SQLException {
        String amount = kind == Kind.FEE_NOTICE ? "SUM(c.amount)" : """
                SUM(c.amount - COALESCE((SELECT SUM(applied_amount) FROM payments WHERE charge_id = c.id), 0)
                             - COALESCE((SELECT SUM(amount) FROM credit_applications WHERE charge_id = c.id), 0))
                """;
        String dateCondition = kind == Kind.FEE_NOTICE ? "p.issue_date <= ?" : "p.due_date < ?";
        String sql = """
                SELECT p.id AS period_id, a.id AS apartment_id,
                       COALESCE(MAX(c.apartment_code_snapshot), MAX(a.code)) AS code,
                       COALESCE(MAX(c.household_name_snapshot), MAX(a.household_name)) AS household_name,
                       %s AS amount
                FROM charges c JOIN apartments a ON a.id = c.apartment_id
                JOIN billing_periods p ON p.id = c.billing_period_id
                WHERE (? IS NULL OR p.id = ?) AND %s
                GROUP BY p.id, a.id HAVING amount > 0
                ORDER BY code, p.id
                """.formatted(amount, dateCondition);
        var rows = new ArrayList<Candidate>();
        try (var query = connection.prepareStatement(sql)) {
            query.setObject(1, periodId, java.sql.Types.BIGINT);
            query.setObject(2, periodId, java.sql.Types.BIGINT);
            query.setObject(3, today);
            try (var result = query.executeQuery()) {
                while (result.next()) {
                    var target = new Target(result.getLong("apartment_id"), result.getString("code"),
                            result.getString("household_name"), result.getBigDecimal("amount"));
                    rows.add(new Candidate(result.getLong("period_id"), target));
                }
            }
        }
        return rows;
    }

    private static int insert(Connection connection, List<Candidate> candidates, Kind kind, LocalDate today, Long senderId)
            throws SQLException {
        String deliveryKey = kind == Kind.FEE_NOTICE ? "ISSUED" : today.toString();
        try (var insert = connection.prepareStatement("""
                INSERT INTO resident_notices(billing_period_id, apartment_id, apartment_code, kind, delivery_key, amount, sent_by)
                SELECT ?, ?, ?, ?, ?, ?, ? FROM DUAL WHERE NOT EXISTS (
                    SELECT 1 FROM resident_notices WHERE billing_period_id = ? AND apartment_id = ?
                        AND kind = ? AND delivery_key = ?
                )
                """)) {
            for (var row : candidates) {
                var target = row.target();
                insert.setLong(1, row.periodId());
                insert.setLong(2, target.apartmentId());
                insert.setString(3, target.apartmentCode());
                insert.setString(4, kind.name());
                insert.setString(5, deliveryKey);
                insert.setBigDecimal(6, target.amount());
                insert.setObject(7, senderId, java.sql.Types.BIGINT);
                insert.setLong(8, row.periodId());
                insert.setLong(9, target.apartmentId());
                insert.setString(10, kind.name());
                insert.setString(11, deliveryKey);
                insert.addBatch();
            }
            return java.util.Arrays.stream(insert.executeBatch()).sum();
        }
    }
}
