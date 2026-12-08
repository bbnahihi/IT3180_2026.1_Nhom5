package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.ResidentNotice;
import com.bluemoon.model.ResidentNotice.EmailAttempt;
import com.bluemoon.model.ResidentNotice.EmailDelivery;
import com.bluemoon.model.ResidentNotice.EmailQueueResult;
import com.bluemoon.model.ResidentNotice.EmailStatus;
import com.bluemoon.model.ResidentNotice.Kind;
import com.bluemoon.model.ResidentNotice.Schedule;
import com.bluemoon.model.ResidentNotice.Target;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
            return insert(connection, selectedCandidates(connection, periodId, apartmentIds, kind, today),
                    kind, today, senderId);
        });
    }

    public EmailQueueResult queueFeeEmails(long periodId, Set<Long> apartmentIds, LocalDate today, long senderId,
                                          boolean simulated) throws SQLException {
        String status = (simulated ? EmailStatus.SIMULATED : EmailStatus.QUEUED).name();
        return AppRepository.inPaymentTransaction(database, connection -> {
            var selected = selectedCandidates(connection, periodId, apartmentIds, Kind.FEE_NOTICE, today);
            int inApp = insert(connection, selected, Kind.FEE_NOTICE, today, senderId);
            int queued = 0;
            int missingContact = 0;
            try (var contacts = connection.prepareStatement("""
                    SELECT n.id AS notice_id, u.id AS recipient_id, u.email
                    FROM resident_notices n
                    LEFT JOIN app_users u ON u.apartment_id = n.apartment_id AND u.role = 'RESIDENT'
                        AND u.active AND NULLIF(TRIM(u.email), '') IS NOT NULL
                    WHERE n.billing_period_id = ? AND n.apartment_id = ? AND n.kind = 'FEE_NOTICE'
                        AND n.delivery_key = 'ISSUED'
                    """); var enqueue = connection.prepareStatement("""
                    INSERT INTO resident_notice_emails(notice_id, recipient_id, address, queued_by, status, finished_at)
                    SELECT ?, ?, ?, ?, ?, IF(?, CURRENT_TIMESTAMP, NULL) FROM DUAL WHERE NOT EXISTS (
                        SELECT 1 FROM resident_notice_emails WHERE notice_id = ? AND recipient_id = ?
                            AND status <> 'FAILED' AND (status = 'SIMULATED') = ?
                    )
                    """)) {
                contacts.setLong(1, periodId);
                for (var row : selected) {
                    contacts.setLong(2, row.target().apartmentId());
                    try (var result = contacts.executeQuery()) {
                        while (result.next()) {
                            long recipientId = result.getLong("recipient_id");
                            if (result.wasNull()) {
                                missingContact++;
                                continue;
                            }
                            long noticeId = result.getLong("notice_id");
                            enqueue.setLong(1, noticeId);
                            enqueue.setLong(2, recipientId);
                            enqueue.setString(3, result.getString("email"));
                            enqueue.setLong(4, senderId);
                            enqueue.setString(5, status);
                            enqueue.setBoolean(6, simulated);
                            enqueue.setLong(7, noticeId);
                            enqueue.setLong(8, recipientId);
                            enqueue.setBoolean(9, simulated);
                            queued += enqueue.executeUpdate();
                        }
                    }
                }
            }
            return new EmailQueueResult(inApp, queued, missingContact);
        });
    }

    public List<EmailAttempt> emailHistory() throws SQLException {
        try (var connection = database.openConnection(); var query = connection.prepareStatement("""
                SELECT n.apartment_code, CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year) AS period,
                       e.address, e.status, UNIX_TIMESTAMP(e.queued_at) AS queued_epoch,
                       UNIX_TIMESTAMP(e.finished_at) AS finished_epoch, u.display_name
                FROM resident_notice_emails e JOIN resident_notices n ON n.id = e.notice_id
                JOIN billing_periods p ON p.id = n.billing_period_id
                LEFT JOIN app_users u ON u.id = e.queued_by
                ORDER BY e.id DESC
                """); var result = query.executeQuery()) {
            var rows = new ArrayList<EmailAttempt>();
            while (result.next()) {
                Long finished = result.getObject("finished_epoch", Long.class);
                rows.add(new EmailAttempt(result.getString("apartment_code"), result.getString("period"),
                        result.getString("address"), EmailStatus.valueOf(result.getString("status")),
                        Instant.ofEpochSecond(result.getLong("queued_epoch")),
                        finished == null ? null : Instant.ofEpochSecond(finished), result.getString("display_name")));
            }
            return rows;
        }
    }

    public Optional<EmailDelivery> claimEmail() throws SQLException {
        return AppRepository.inPaymentTransaction(database, connection -> {
            try (var query = connection.prepareStatement("""
                    SELECT e.id, e.address, n.apartment_code, n.amount, p.due_date,
                           CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year) AS period,
                           u.id IS NOT NULL AS valid_contact
                    FROM resident_notice_emails e JOIN resident_notices n ON n.id = e.notice_id
                    JOIN billing_periods p ON p.id = n.billing_period_id
                    LEFT JOIN app_users u ON u.id = e.recipient_id AND u.apartment_id = n.apartment_id
                        AND u.role = 'RESIDENT' AND u.active AND CAST(u.email AS BINARY) = CAST(e.address AS BINARY)
                    WHERE e.status = 'QUEUED' ORDER BY e.id LIMIT 1
                    """); var row = query.executeQuery()) {
                if (!row.next()) return Optional.empty();
                long id = row.getLong("id");
                boolean valid = row.getBoolean("valid_contact");
                updateEmailStatus(connection, id, EmailStatus.QUEUED, valid ? EmailStatus.SENDING : EmailStatus.FAILED);
                return valid ? Optional.of(new EmailDelivery(id, row.getString("address"), row.getString("apartment_code"),
                        row.getString("period"), row.getBigDecimal("amount"), row.getObject("due_date", LocalDate.class)))
                        : Optional.<EmailDelivery>empty();
            }
        });
    }

    public void finishEmail(long id, EmailStatus status) throws SQLException {
        if (status == EmailStatus.QUEUED || status == EmailStatus.SENDING) {
            throw new IllegalArgumentException("Kết quả gửi email không hợp lệ.");
        }
        try (var connection = database.openConnection()) {
            updateEmailStatus(connection, id, EmailStatus.SENDING, status);
        }
    }

    private static void updateEmailStatus(Connection connection, long id, EmailStatus previous, EmailStatus status)
            throws SQLException {
        try (var update = connection.prepareStatement("""
                UPDATE resident_notice_emails
                SET status = ?, finished_at = IF(? = 'SENDING', NULL, CURRENT_TIMESTAMP)
                WHERE id = ? AND status = ?
                """)) {
            update.setString(1, status.name());
            update.setString(2, status.name());
            update.setLong(3, id);
            update.setString(4, previous.name());
            if (update.executeUpdate() != 1) throw new SQLException("Trạng thái gửi email đã thay đổi.");
        }
    }

    private static List<Candidate> selectedCandidates(Connection connection, long periodId, Set<Long> apartmentIds,
                                                       Kind kind, LocalDate today) throws SQLException {
        return candidates(connection, periodId, kind, today).stream()
                .filter(row -> apartmentIds.contains(row.target().apartmentId())).toList();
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
        String amount = kind == Kind.FEE_NOTICE ? "SUM(c.amount)" : "SUM(c.amount - " + AppRepository.chargePaidSql("c.id") + ")";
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
