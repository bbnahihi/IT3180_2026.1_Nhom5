package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.ResidentNotice.Kind;
import com.bluemoon.service.ResidentNoticeService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlResidentNoticeTest {
    @Test
    void scopesInAppDeliveryAndRemindsOnlyOverdueHouseholdsOncePerDay() throws Exception {
        String url = System.getenv("BLUEMOON_IT_DB_URL");
        assumeTrue("true".equals(System.getenv("BLUEMOON_IT_EXISTING_DB")) && url != null);
        var database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(database).initialize();
        var app = new AppRepository(database);
        var admin = app.findLoginCredential("admin").user();
        var accountant = app.findLoginCredential("ngan@bluemoon.vn").user();
        var neighbor = app.findLoginCredential("minhan@gmail.com").user();
        String tag = "QA-" + UUID.randomUUID().toString().substring(0, 8);
        long apartment = 0;
        long settled = 0;
        long period = 0;
        long fee = 0;
        long parking = 0;
        try (Connection connection = database.openConnection()) {
            try {
                apartment = insert(connection, """
                        INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date)
                        VALUES (?, ?, 48, 'QA notice household', '0900000000', '2020-01-01')
                        """, tag, tag);
                settled = insert(connection, """
                        INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date)
                        VALUES (?, ?, 48, 'QA settled household', '0900000000', '2020-01-01')
                        """, tag + "-Z", tag + "-Z");
                String recipientEmail = tag.toLowerCase(java.util.Locale.ROOT) + "@example.test";
                app.createUser(tag, "unused", "QA notice resident", Role.RESIDENT, apartment, recipientEmail, null);
                app.createUser(tag + "-off", "unused", "QA inactive resident", Role.RESIDENT, apartment,
                        "off-" + recipientEmail, null);
                execute(connection, "UPDATE app_users SET active = FALSE WHERE username = ?", tag + "-off");
                var resident = app.findLoginCredential(tag).user();
                period = insert(connection, """
                        INSERT INTO billing_periods(period_year, period_month, issue_date, due_date, created_by)
                        VALUES (2001, 10, '2001-10-01', '2001-10-15', ?)
                        """, admin.id());
                fee = insert(connection, """
                        INSERT INTO fee_types(code, name, required, calculation_basis, active)
                        VALUES (?, 'QA fee', TRUE, 'FIXED', FALSE)
                        """, tag);
                long unpaidCharge = insert(connection, """
                        INSERT INTO charges(billing_period_id, apartment_id, fee_type_id, calculation_basis_snapshot,
                                            quantity_snapshot, unit_price_snapshot, amount)
                        VALUES (?, ?, ?, 'FIXED', 1, 1414000, 1414000)
                        """, period, apartment, fee);
                parking = insert(connection, """
                        INSERT INTO fee_types(code, name, required, calculation_basis, active)
                        VALUES (?, 'Phí xe máy', TRUE, 'PER_MOTORCYCLE', FALSE)
                        """, tag + "-P");
                long parkingCharge = insert(connection, """
                        INSERT INTO charges(billing_period_id, apartment_id, fee_type_id, calculation_basis_snapshot,
                                            quantity_snapshot, unit_price_snapshot, amount)
                        VALUES (?, ?, ?, 'PER_MOTORCYCLE', 2, 5000, 10000)
                        """, period, apartment, parking);
                long prepayment = insert(connection, """
                        INSERT INTO payments(charge_id, payer_name, amount, applied_amount, method, reference, recorded_by)
                        VALUES (?, 'QA', 20000, 10000, 'CASH', ?, ?)
                        """, parkingCharge, tag + "-PRE", accountant.id());
                long credit = insert(connection, """
                        INSERT INTO apartment_credits(apartment_id, source_payment_id, amount, remaining_amount)
                        VALUES (?, ?, 10000, 0)
                        """, apartment, prepayment);
                execute(connection, "INSERT INTO credit_applications(credit_id, charge_id, amount) VALUES (?, ?, 10000)",
                        credit, unpaidCharge);
                long settledCharge = insert(connection, """
                        INSERT INTO charges(billing_period_id, apartment_id, fee_type_id, calculation_basis_snapshot,
                                            quantity_snapshot, unit_price_snapshot, amount)
                        VALUES (?, ?, ?, 'FIXED', 1, 25000, 25000)
                        """, period, settled, fee);
                insert(connection, """
                        INSERT INTO payments(charge_id, payer_name, amount, applied_amount, method, reference, recorded_by)
                        VALUES (?, 'QA', 25000, 25000, 'CASH', ?, ?)
                        """, settledCharge, tag, accountant.id());
                var dueDay = service(database, "2001-10-15T12:00:00Z");
                var afterDue = service(database, "2001-10-16T12:00:00Z");
                long periodId = period;
                var households = Set.of(apartment, settled);
                assertThrows(SecurityException.class, () -> dueDay.send(resident, periodId, households, Kind.FEE_NOTICE));
                assertTrue(dueDay.targets(accountant, periodId, Kind.DEBT_REMINDER).isEmpty());
                var outstanding = new BigDecimal("1404000");
                var targets = dueDay.targets(accountant, periodId, Kind.FEE_NOTICE);
                assertEquals(1, targets.size(), "Fully settled households owe nothing");
                assertEquals(outstanding, targets.getFirst().amount());
                try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
                    var other = pool.submit(() -> dueDay.send(admin, periodId, households, Kind.FEE_NOTICE));
                    assertEquals(1, dueDay.send(admin, periodId, households, Kind.FEE_NOTICE) + other.get());
                }
                execute(connection, "UPDATE fee_types SET name = 'New name' WHERE id = ?", parking);
                assertEquals(0, afterDue.send(admin, periodId, households, Kind.FEE_NOTICE));
                assertEquals(1, afterDue.targets(accountant, periodId, Kind.DEBT_REMINDER).size());
                assertEquals(1, afterDue.send(accountant, periodId, households, Kind.DEBT_REMINDER));
                assertEquals(0, afterDue.send(accountant, periodId, households, Kind.DEBT_REMINDER));
                var inbox = afterDue.list(resident);
                assertEquals(2, inbox.size());
                assertEquals(Set.of(Kind.FEE_NOTICE, Kind.DEBT_REMINDER), Set.of(inbox.get(0).kind(), inbox.get(1).kind()));
                assertTrue(inbox.stream().allMatch(notice -> notice.amount().equals(outstanding)));
                var issued = inbox.stream().filter(n -> n.kind() == Kind.FEE_NOTICE).findFirst().orElseThrow();
                assertTrue(issued.body().contains("QA fee"));
                assertTrue(issued.body().contains("1.414.000 VND"));
                assertTrue(issued.body().contains("Còn phải nộp lúc gửi 1.404.000 VND"));
                assertTrue(issued.body().contains("Phí xe máy"));
                assertTrue(issued.body().contains("2 xe máy × 5.000"));
                assertTrue(issued.body().contains("10.000 VND · Đã thanh toán 10.000 VND · Còn 0 VND"));
                assertFalse(issued.body().contains("25.000"));
                assertFalse(issued.body().contains("New name"));
                assertTrue(afterDue.list(neighbor).stream().noneMatch(notice -> notice.periodId() == periodId));

                var originalSchedule = afterDue.schedule(accountant);
                try {
                    afterDue.configure(accountant, true, 3);
                    execute(connection, "UPDATE reminder_schedule SET last_run = NULL WHERE id = 1");
                    assertEquals(0, afterDue.runScheduledReminders());
                    assertEquals(0, service(database, "2001-10-18T12:00:00Z").runScheduledReminders());
                    var next = service(database, "2001-10-19T12:00:00Z");
                    try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
                        var other = pool.submit(next::runScheduledReminders);
                        assertEquals(1, next.runScheduledReminders() + other.get());
                    }
                    assertEquals(0, next.runScheduledReminders());
                    var scheduled = next.list(resident);
                    assertEquals(3, scheduled.size());
                    assertTrue(scheduled.stream().allMatch(notice -> notice.amount().equals(outstanding)));
                } finally {
                    afterDue.configure(accountant, originalSchedule.enabled(), originalSchedule.intervalDays());
                    execute(connection, "UPDATE reminder_schedule SET last_run = ? WHERE id = 1", originalSchedule.lastRun());
                }
                var collections = new com.bluemoon.service.CollectionService(app);
                var paymentDate = java.time.LocalDate.of(2001, 10, 16);
                var method = com.bluemoon.model.Domain.PaymentMethod.CASH;
                var amount = new BigDecimal("7000");
                String reference = tag + "-CASH";
                execute(connection, "UPDATE app_users SET active = TRUE WHERE username = ?", tag + "-off");
                var coResident = app.findLoginCredential(tag + "-off").user();
                collections.recordPayment(accountant, unpaidCharge, amount, "QA", paymentDate, method, reference, "");
                assertThrows(IllegalArgumentException.class,
                        () -> collections.recordPayment(accountant, unpaidCharge, amount, "QA", paymentDate, method, reference, ""));
                var payments = afterDue.list(resident).stream()
                        .filter(notice -> notice.kind() == Kind.PAYMENT_RECEIVED).toList();
                assertEquals(1, payments.size());
                assertEquals(amount, payments.getFirst().amount());
                assertEquals(new BigDecimal("1397000"), afterDue.targets(accountant, periodId, Kind.FEE_NOTICE).getFirst().amount());
                long paymentId = collections.payments(resident, reference).getFirst().id();
                assertEquals(paymentId, payments.getFirst().paymentId());
                var alert = afterDue.pendingPayment(resident);
                assertEquals(paymentId, alert.paymentId());
                assertEquals(amount, alert.amount());
                assertThrows(SecurityException.class, () -> afterDue.pendingPayment(accountant));
                afterDue.acknowledgePayment(neighbor, paymentId);
                assertEquals(alert, afterDue.pendingPayment(resident));
                afterDue.acknowledgePayment(resident, paymentId);
                afterDue.acknowledgePayment(resident, paymentId);
                assertNull(afterDue.pendingPayment(resident));
                assertEquals(alert, afterDue.nextPopup(coResident));
                afterDue.acknowledgePayment(coResident, paymentId);
                assertNull(afterDue.nextPopup(coResident));
                execute(connection, "UPDATE app_users SET active = FALSE WHERE id = ?", coResident.id());
                assertTrue(afterDue.list(resident).stream().anyMatch(n -> n.kind() == Kind.PAYMENT_RECEIVED));
                assertEquals(paymentId, collections.payments(resident, "PT-" + paymentId).getFirst().id());
                assertTrue(collections.payments(neighbor, "PT-" + paymentId).isEmpty());
                assertThrows(IllegalArgumentException.class,
                        () -> afterDue.send(accountant, periodId, households, Kind.PAYMENT_RECEIVED));
                assertTrue(afterDue.list(neighbor).stream().noneMatch(notice -> notice.periodId() == periodId));

                assertThrows(SecurityException.class, () -> afterDue.queueFeeEmails(resident, periodId, households));
                assertThrows(SecurityException.class, () -> afterDue.emailHistory(resident));
                execute(connection, "UPDATE billing_periods SET due_date = '2001-10-20' WHERE id = ?", period);
                try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
                    var other = pool.submit(() -> afterDue.queueFeeEmails(admin, periodId, households));
                    var queued = afterDue.queueFeeEmails(accountant, periodId, households);
                    assertEquals(0, queued.inApp());
                    assertEquals(1, queued.queued() + other.get().queued());
                    assertEquals(0, queued.missingContact(), "The settled household is no longer a recipient");
                }
                assertEquals(0, afterDue.queueFeeEmails(admin, periodId, households).queued());
                var outbox = new ResidentNoticeRepository(database);
                com.bluemoon.model.ResidentNotice.EmailDelivery first;
                try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
                    var other = pool.submit(outbox::claimEmail);
                    var claim = outbox.claimEmail();
                    var second = other.get();
                    assertNotEquals(claim.isPresent(), second.isPresent());
                    first = claim.or(() -> second).orElseThrow();
                }
                assertEquals(recipientEmail, first.address());
                assertEquals("10/2001", first.period());
                assertEquals(outstanding, first.amount(), "A later payment must not change the issued snapshot");
                assertEquals(java.time.LocalDate.of(2001, 10, 15), first.dueOn());
                assertEquals(issued.body(), first.body());
                outbox.finishEmail(first.id(), com.bluemoon.model.ResidentNotice.EmailStatus.FAILED);
                assertTrue(afterDue.list(resident).stream().anyMatch(notice -> notice.kind() == Kind.FEE_NOTICE));
                assertEquals(1, afterDue.queueFeeEmails(accountant, periodId, households).queued());
                execute(connection, "UPDATE app_users SET email = ? WHERE id = ?", "new-" + recipientEmail, resident.id());
                assertTrue(outbox.claimEmail().isEmpty(), "A queued email cannot go to a former contact");
                assertEquals(1, afterDue.queueFeeEmails(accountant, periodId, households).queued());
                var retry = outbox.claimEmail().orElseThrow();
                assertEquals("new-" + recipientEmail, retry.address());
                outbox.finishEmail(retry.id(), com.bluemoon.model.ResidentNotice.EmailStatus.ACCEPTED);
                assertEquals(0, afterDue.queueFeeEmails(admin, periodId, households).queued());
                assertThrows(SecurityException.class, () -> afterDue.simulateFeeEmails(resident, periodId, households));
                var simulated = afterDue.simulateFeeEmails(accountant, periodId, households);
                assertEquals(0, simulated.inApp());
                assertEquals(1, simulated.queued());
                assertEquals(0, simulated.missingContact());
                assertEquals(0, afterDue.simulateFeeEmails(admin, periodId, households).queued());
                assertTrue(outbox.claimEmail().isEmpty());
                var attempts = afterDue.emailHistory(accountant);
                assertEquals(Set.of("FAILED", "ACCEPTED", "SIMULATED"), attempts.stream()
                        .filter(attempt -> attempt.apartmentCode().equals(tag))
                        .map(attempt -> attempt.status().name()).collect(java.util.stream.Collectors.toSet()));
                assertTrue(attempts.stream().filter(attempt -> attempt.apartmentCode().equals(tag))
                        .allMatch(attempt -> attempt.finishedAt() != null && issued.body().equals(attempt.body())));
                execute(connection, "UPDATE app_users SET active = FALSE WHERE id = ?", resident.id());
                assertEquals(1, afterDue.simulateFeeEmails(accountant, periodId, households).missingContact());
            } finally {
                execute(connection, "DELETE FROM resident_notices WHERE billing_period_id = ?", period);
                execute(connection, "DELETE FROM credit_applications WHERE credit_id IN (SELECT id FROM apartment_credits WHERE apartment_id = ?)", apartment);
                execute(connection, "DELETE FROM apartment_credits WHERE apartment_id = ?", apartment);
                execute(connection, "DELETE FROM payments WHERE reference IN (?, ?, ?)", tag, tag + "-CASH", tag + "-PRE");
                execute(connection, "DELETE FROM charges WHERE billing_period_id = ?", period);
                execute(connection, "DELETE FROM billing_periods WHERE id = ?", period);
                execute(connection, "DELETE FROM fee_types WHERE id IN (?, ?)", fee, parking);
                execute(connection, "DELETE FROM app_users WHERE username IN (?, ?)", tag, tag + "-off");
                execute(connection, "DELETE FROM apartments WHERE id IN (?, ?)", apartment, settled);
            }
        }
    }

    @Test
    void emergencyAcknowledgementIsPerRecipientAndPreservesHistory() throws Exception {
        String url = System.getenv("BLUEMOON_IT_NOTICES_DB_URL");
        assumeTrue(url != null && !url.isBlank(), "Requires a disposable empty schema for broadcasts");
        var db = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        try (var connection = db.openConnection(); var statement = connection.createStatement();
             var tables = statement.executeQuery("SHOW TABLES")) {
            assertFalse(tables.next(), "Never broadcast to an existing database");
        }
        var bootstrap = new DatabaseBootstrap(db);
        bootstrap.initialize();
        try (var connection = db.openConnection()) {
            execute(connection, "ALTER TABLE resident_notices DROP COLUMN period_snapshot, "
                    + "DROP COLUMN due_date_snapshot, DROP COLUMN body_snapshot");
        }
        bootstrap.initialize();
        bootstrap.initialize();
        var app = new AppRepository(db);
        var notices = new ResidentNoticeService(new ResidentNoticeRepository(db));
        try (var connection = db.openConnection()) {
            execute(connection, """
                    INSERT INTO apartments(id, code, household_code, location, area_m2, household_name, contact_phone, move_in_date)
                    VALUES (1, 'A101', 'H101', 'A', 48, 'QA', '0900000001', '2020-01-01'),
                           (2, 'A102', 'H102', 'A', 48, 'QA', '0900000002', '2020-01-01')
                    """);
            execute(connection, """
                    INSERT INTO app_users(username, password_hash, display_name, role, apartment_id, active) VALUES
                    ('admin', 'unused', 'Ban quản trị', 'ADMIN', NULL, TRUE),
                    ('one', 'unused', 'One', 'RESIDENT', 1, TRUE),
                    ('two', 'unused', 'Two', 'RESIDENT', 1, TRUE),
                    ('off', 'unused', 'Off', 'RESIDENT', 2, FALSE)
                    """);
            var admin = app.findLoginCredential("admin").user();
            var one = app.findLoginCredential("one").user();
            var two = app.findLoginCredential("two").user();
            assertTrue(notices.list(one).isEmpty(), "The migrated fee inbox should open before any periods exist");
            assertEquals(2, notices.sendEmergency(admin, "  Cảnh báo thử nghiệm  "));
            var sent = notices.emergencies(admin).getFirst();
            assertEquals("Ban quản trị", sent.sender());
            assertNotNull(sent.sentAt());
            assertEquals("Cảnh báo thử nghiệm", sent.message());
            assertEquals(sent, notices.nextPopup(one));
            notices.acknowledgeEmergency(one, sent.id());
            assertTrue(notices.pendingEmergencies(one).isEmpty());
            assertEquals(sent, notices.emergencies(one).getFirst());
            assertEquals(sent, notices.pendingEmergencies(two).getFirst());
        }
    }

    private static ResidentNoticeService service(Database database, String instant) {
        return new ResidentNoticeService(new ResidentNoticeRepository(database), Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    private static long insert(Connection connection, String sql, Object... values) throws Exception {
        try (var statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            assertEquals(1, statement.executeUpdate());
            try (var keys = statement.getGeneratedKeys()) {
                assertTrue(keys.next());
                return keys.getLong(1);
            }
        }
    }

    private static void execute(Connection connection, String sql, Object... values) throws Exception {
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            statement.executeUpdate();
        }
    }
}
