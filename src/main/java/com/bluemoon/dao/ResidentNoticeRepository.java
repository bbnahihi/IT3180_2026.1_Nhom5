package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.ResidentNotice;
import com.bluemoon.model.ResidentNotice.Emergency;
import com.bluemoon.model.ResidentNotice.EmailAttempt;
import com.bluemoon.model.ResidentNotice.EmailDelivery;
import com.bluemoon.model.ResidentNotice.EmailQueueResult;
import com.bluemoon.model.ResidentNotice.EmailStatus;
import com.bluemoon.model.ResidentNotice.Kind;
import com.bluemoon.model.ResidentNotice.Schedule;
import com.bluemoon.model.ResidentNotice.Target;
import com.bluemoon.ui.PaymentQr;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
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
                SELECT n.billing_period_id, COALESCE(n.period_snapshot, CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year)) AS period,
                       n.apartment_code, n.kind, n.amount, COALESCE(n.due_date_snapshot, p.due_date) AS due_date,
                       n.sent_epoch, u.display_name, n.payment_id, n.body_snapshot
                FROM (
                    SELECT billing_period_id, apartment_id, apartment_code, kind, amount, sent_by,
                           UNIX_TIMESTAMP(sent_at) AS sent_epoch, NULL AS payment_id, id AS event_id,
                           period_snapshot, due_date_snapshot, body_snapshot
                    FROM resident_notices rn
                    WHERE (? IS NULL OR (rn.apartment_id = ? AND NOT EXISTS (
                        SELECT 1 FROM household_handovers h WHERE h.apartment_id = rn.apartment_id AND rn.id <= h.last_notice)))
                    UNION ALL
                    SELECT c.billing_period_id, c.apartment_id, COALESCE(c.apartment_code_snapshot, a.code),
                           'PAYMENT_RECEIVED', pm.amount, pm.recorded_by, UNIX_TIMESTAMP(pm.recorded_at), pm.id, pm.id,
                           NULL, NULL, NULL
                    FROM payments pm JOIN charges c ON c.id = pm.charge_id
                    JOIN apartments a ON a.id = c.apartment_id
                    WHERE pm.recorded_at IS NOT NULL AND (? IS NULL OR (c.apartment_id = ? AND NOT EXISTS (
                        SELECT 1 FROM household_handovers h WHERE h.apartment_id = c.apartment_id AND pm.id <= h.last_payment)))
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
                            result.getObject("payment_id", Long.class), "FEE_NOTICE".equals(result.getString("kind"))
                                    ? feeBody(result) : result.getString("body_snapshot")));
                }
            }
            return notices;
        }
    }

    private static String feeBody(ResultSet row) throws SQLException {
        String body = row.getString("body_snapshot");
        return body != null ? body : ResidentNotice.feeMessage(row.getString("apartment_code"), row.getString("period"),
                row.getBigDecimal("amount"), row.getObject("due_date", LocalDate.class), null);
    }

    public ResidentNotice.PaymentAlert pendingPayment(long recipient, long apartment) throws SQLException {
        try (var connection = database.openConnection(); var query = connection.prepareStatement("""
                SELECT pm.id, pm.amount, CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year) AS period, f.name
                FROM pending_payment_alerts alert
                JOIN payments pm ON pm.id = alert.payment_id
                JOIN charges c ON c.id = pm.charge_id
                JOIN billing_periods p ON p.id = c.billing_period_id
                JOIN fee_types f ON f.id = c.fee_type_id
                WHERE alert.recipient_id = ? AND c.apartment_id = ?
                  AND NOT EXISTS (SELECT 1 FROM household_handovers h
                                  WHERE h.apartment_id = c.apartment_id AND pm.id <= h.last_payment)
                  AND NOT EXISTS (SELECT 1 FROM payment_corrections pc
                                  WHERE pc.payment_id = pm.id AND pc.kind IN ('VOID','REFUND'))
                ORDER BY alert.payment_id LIMIT 1
                """)) {
            query.setLong(1, recipient);
            query.setLong(2, apartment);
            try (var row = query.executeQuery()) {
                return row.next() ? new ResidentNotice.PaymentAlert(row.getLong("id"), row.getBigDecimal("amount"),
                        row.getString("period"), row.getString("name")) : null;
            }
        }
    }

    public void acknowledgePayment(long recipient, long payment) throws SQLException {
        try (var connection = database.openConnection(); var query = connection.prepareStatement(
                "DELETE FROM pending_payment_alerts WHERE recipient_id = ? AND payment_id = ?")) {
            query.setLong(1, recipient);
            query.setLong(2, payment);
            query.executeUpdate();
        }
    }

    public int sendEmergency(long senderId, String message) throws SQLException {
        return AppRepository.inPaymentTransaction(database, connection -> {
            try (var insert = connection.prepareStatement("""
                    INSERT INTO emergency_notices(message, sent_by, sender_name)
                    SELECT ?, id, display_name FROM app_users WHERE id = ? AND active AND role = 'ADMIN'
                    """, Statement.RETURN_GENERATED_KEYS);
                 var recipients = connection.prepareStatement("""
                    INSERT INTO emergency_notice_recipients(notice_id, recipient_id)
                    SELECT ?, id FROM app_users WHERE active AND role = 'RESIDENT'
                    """)) {
                insert.setString(1, message);
                insert.setLong(2, senderId);
                if (insert.executeUpdate() != 1) throw new SecurityException("Cần quyền quản trị để gửi cảnh báo.");
                try (var keys = insert.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("Không tạo được cảnh báo.");
                    recipients.setLong(1, keys.getLong(1));
                }
                int count = recipients.executeUpdate();
                if (count == 0) throw new IllegalArgumentException("Chưa có tài khoản cư dân đang hoạt động.");
                return count;
            }
        });
    }

    public List<Emergency> emergencies(Long recipientId, boolean pendingOnly) throws SQLException {
        String sql = """
                SELECT n.id, n.message, n.sender_name, UNIX_TIMESTAMP(n.sent_at) AS sent_epoch
                FROM emergency_notices n
                """;
        if (recipientId != null) {
            sql += " JOIN emergency_notice_recipients r ON r.notice_id = n.id WHERE r.recipient_id = ?";
            if (pendingOnly) sql += " AND r.acknowledged_at IS NULL";
        }
        try (var connection = database.openConnection(); var query = connection.prepareStatement(sql + " ORDER BY n.id DESC")) {
            if (recipientId != null) query.setLong(1, recipientId);
            var alerts = new ArrayList<Emergency>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) alerts.add(new Emergency(rows.getLong("id"), rows.getString("message"),
                        rows.getString("sender_name"), Instant.ofEpochSecond(rows.getLong("sent_epoch"))));
            }
            return alerts;
        }
    }

    public void acknowledgeEmergency(long recipientId, long noticeId) throws SQLException {
        try (var connection = database.openConnection(); var update = connection.prepareStatement("""
                UPDATE emergency_notice_recipients SET acknowledged_at = CURRENT_TIMESTAMP
                WHERE notice_id = ? AND recipient_id = ? AND acknowledged_at IS NULL
                """)) {
            update.setLong(1, noticeId);
            update.setLong(2, recipientId);
            update.executeUpdate();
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
                        AND NOT EXISTS (SELECT 1 FROM household_handovers h WHERE h.apartment_id = n.apartment_id AND n.id <= h.last_notice)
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
                SELECT n.apartment_code, COALESCE(n.period_snapshot, CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year)) AS period,
                       n.amount, COALESCE(n.due_date_snapshot, p.due_date) AS due_date, n.body_snapshot,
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
                        finished == null ? null : Instant.ofEpochSecond(finished), result.getString("display_name"), feeBody(result)));
            }
            return rows;
        }
    }

    public Optional<EmailDelivery> claimEmail() throws SQLException {
        return AppRepository.inPaymentTransaction(database, connection -> {
            try (var query = connection.prepareStatement("""
                    SELECT e.id, e.address, n.apartment_code, n.amount, n.body_snapshot,
                           COALESCE(n.due_date_snapshot, p.due_date) AS due_date,
                           COALESCE(n.period_snapshot, CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year)) AS period,
                           u.id IS NOT NULL AS valid_contact
                    FROM resident_notice_emails e JOIN resident_notices n ON n.id = e.notice_id
                    JOIN billing_periods p ON p.id = n.billing_period_id
                    LEFT JOIN app_users u ON u.id = e.recipient_id AND u.apartment_id = n.apartment_id
                        AND u.role = 'RESIDENT' AND u.active AND CAST(u.email AS BINARY) = CAST(e.address AS BINARY)
                        AND NOT EXISTS (SELECT 1 FROM household_handovers h WHERE h.apartment_id = n.apartment_id AND n.id <= h.last_notice)
                    WHERE e.status = 'QUEUED' ORDER BY e.id LIMIT 1 FOR UPDATE OF e SKIP LOCKED
                    """); var row = query.executeQuery()) {
                if (!row.next()) return Optional.empty();
                long id = row.getLong("id");
                boolean valid = row.getBoolean("valid_contact");
                updateEmailStatus(connection, id, EmailStatus.QUEUED, valid ? EmailStatus.SENDING : EmailStatus.FAILED);
                return valid ? Optional.of(new EmailDelivery(id, row.getString("address"), row.getString("apartment_code"),
                        row.getString("period"), row.getBigDecimal("amount"), row.getObject("due_date", LocalDate.class), feeBody(row)))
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
        // A period row exists even before the first notice or email for that period.
        try (var lock = connection.prepareStatement("SELECT id FROM billing_periods WHERE id = ? FOR UPDATE")) {
            lock.setLong(1, periodId);
            try (var period = lock.executeQuery()) {
                if (!period.next()) return List.of();
            }
        }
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
            try (var lock = connection.prepareStatement("SELECT id FROM billing_periods WHERE due_date < ? ORDER BY id FOR UPDATE")) {
                lock.setObject(1, today);
                lock.executeQuery().close();
            }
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
             var row = query.executeQuery("SELECT enabled, interval_days, last_run FROM reminder_schedule WHERE id = 1"
                     + (connection.getAutoCommit() ? "" : " FOR UPDATE"))) {
            return row.next() ? new Schedule(row.getBoolean(1), row.getInt(2), row.getObject(3, LocalDate.class))
                    : new Schedule(false, 7, null);
        }
    }

    private record Candidate(long periodId, Target target, String period, LocalDate due, String body) {}

    private static List<Candidate> candidates(Connection connection, Long periodId, Kind kind, LocalDate today)
            throws SQLException {
        boolean fee = kind == Kind.FEE_NOTICE;
        String sql = """
                SELECT p.id AS period_id, a.id AS apartment_id, c.id AS charge_id,
                       COALESCE(c.apartment_code_snapshot, a.code) AS code,
                       COALESCE(c.household_name_snapshot, a.household_name) AS household_name,
                       CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year) AS period, p.due_date,
                       f.name, c.calculation_basis_snapshot, c.quantity_snapshot, c.unit_price_snapshot,
                       c.service_move_in_date_snapshot, c.vehicle_days_snapshot, p.period_year, p.period_month,
                       c.amount, %s AS paid
                FROM charges c JOIN apartments a ON a.id = c.apartment_id
                JOIN billing_periods p ON p.id = c.billing_period_id
                JOIN fee_types f ON f.id = c.fee_type_id
                WHERE (? IS NULL OR p.id = ?) AND %s
                ORDER BY a.code, a.id, p.id, f.name, c.id
                """.formatted(AppRepository.chargePaidSql("c.id"), fee ? "p.issue_date <= ?" : "p.due_date < ?");
        var rows = new ArrayList<Candidate>();
        try (var query = connection.prepareStatement(sql)) {
            query.setObject(1, periodId, java.sql.Types.BIGINT);
            query.setObject(2, periodId, java.sql.Types.BIGINT);
            query.setObject(3, today);
            try (var result = query.executeQuery()) {
                boolean more = result.next();
                while (more) {
                    long id = result.getLong("period_id");
                    long apartment = result.getLong("apartment_id");
                    String code = result.getString("code");
                    String household = result.getString("household_name");
                    String period = result.getString("period");
                    LocalDate due = result.getObject("due_date", LocalDate.class);
                    var lines = new java.util.StringJoiner("\n");
                    var total = BigDecimal.ZERO;
                    // Compute the total and all lines from one consistent read, without GROUP_CONCAT truncation.
                    do {
                        var billed = result.getBigDecimal("amount");
                        var paid = result.getBigDecimal("paid");
                        total = total.add(billed.subtract(paid));
                        if (fee) lines.add(PaymentQr.reference(result.getLong("charge_id")) + " · "
                                + ResidentNotice.feeLine(result.getString("name"),
                                CalculationBasis.valueOf(result.getString("calculation_basis_snapshot")),
                                result.getBigDecimal("quantity_snapshot"), result.getBigDecimal("unit_price_snapshot"),
                                result.getObject("service_move_in_date_snapshot", LocalDate.class), billed, paid,
                                AppRepository.vehicleDays(result)));
                        more = result.next();
                    } while (more && id == result.getLong("period_id") && apartment == result.getLong("apartment_id"));
                    if (total.signum() > 0) {
                        var target = new Target(apartment, code, household, total);
                        String body = fee ? ResidentNotice.feeMessage(code, period, total, due, lines.toString()) : null;
                        rows.add(new Candidate(id, target, period, due, body));
                    }
                }
            }
        }
        return rows;
    }

    private static int insert(Connection connection, List<Candidate> candidates, Kind kind, LocalDate today, Long senderId)
            throws SQLException {
        String deliveryKey = kind == Kind.FEE_NOTICE ? "ISSUED" : today.toString();
        try (var insert = connection.prepareStatement("""
                INSERT INTO resident_notices(billing_period_id, apartment_id, apartment_code, kind, delivery_key, amount,
                                             sent_by, period_snapshot, due_date_snapshot, body_snapshot)
                SELECT ?, ?, ?, ?, ?, ?, ?, ?, ?, ? FROM DUAL WHERE NOT EXISTS (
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
                insert.setString(8, row.period());
                insert.setObject(9, row.due());
                insert.setString(10, row.body());
                insert.setLong(11, row.periodId());
                insert.setLong(12, target.apartmentId());
                insert.setString(13, kind.name());
                insert.setString(14, deliveryKey);
                insert.addBatch();
            }
            return java.util.Arrays.stream(insert.executeBatch()).sum();
        }
    }
}
