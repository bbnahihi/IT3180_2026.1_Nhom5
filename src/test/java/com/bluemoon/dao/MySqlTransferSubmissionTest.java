package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.BankTransaction.Input;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.TransferSubmission.Status;
import com.bluemoon.service.CollectionService;
import com.bluemoon.service.TransferService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlTransferSubmissionTest {
    @ParameterizedTest
    @EnumSource(value = CalculationBasis.class, names = {"EXTERNAL_BILL", "FIXED"})
    void verifiesOneLedgerEntryForAResidentChargeTransfer(CalculationBasis basis) throws Exception {
        String url = System.getenv("BLUEMOON_IT_DB_URL");
        assumeTrue("true".equals(System.getenv("BLUEMOON_IT_EXISTING_DB")) && url != null);
        var database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(database).initialize();
        var app = new AppRepository(database);
        var collection = new CollectionService(app);
        var transfers = new TransferService(new TransferRepository(database));
        String tag = UUID.randomUUID().toString().substring(0, 8);
        String code = "QA-" + tag;
        String username = "transfer-" + tag;
        String neighbor = "neighbor-" + tag;
        String accountantName = "transfer-accountant-" + tag;
        String reference = "TEST-TXN-" + tag;
        long apartment = 0;
        long charge = 0;
        long period = 0;
        long fee = 0;
        try (Connection connection = database.openConnection()) {
            try {
                apartment = insert(connection, """
                        INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date)
                        VALUES (?, ?, 48, 'QA transfer household', '0900000000', '2020-01-01')
                        """, code, code);
                long otherApartment = insert(connection, """
                        INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date)
                        VALUES (?, ?, 48, 'QA neighbor', '0900000001', '2020-01-01')
                        """, neighbor, neighbor);
                app.createUser(accountantName, "unused", "Accountant QA", Role.ACCOUNTANT);
                var accountant = app.findLoginCredential(accountantName).user();
                app.createUser("admin-" + tag, "unused", "Admin QA", Role.ADMIN);
                var admin = app.findLoginCredential("admin-" + tag).user();
                period = insert(connection, """
                        INSERT INTO billing_periods(period_year, period_month, issue_date, due_date, created_by)
                        VALUES (2098, 12, '2098-12-01', '2098-12-31', ?)
                        """, admin.id());
                fee = insert(connection, """
                        INSERT INTO fee_types(code, name, required, calculation_basis, active)
                        VALUES (?, 'QA transfer fee', TRUE, ?, FALSE)
                        """, code, basis.name());
                charge = insert(connection, """
                        INSERT INTO charges(billing_period_id, apartment_id, fee_type_id, calculation_basis_snapshot,
                                            quantity_snapshot, unit_price_snapshot, amount)
                        VALUES (?, ?, ?, ?, 1, 375000, 375000)
                        """, period, apartment, fee, basis.name());
                var originalCharge = collection.charges(accountant, period, code).getFirst();
                app.createUser(username, "unused", "Resident QA", Role.RESIDENT, apartment);
                app.createUser(neighbor, "unused", "Neighbor QA", Role.RESIDENT, otherApartment);
                var resident = app.findLoginCredential(username).user();
                var outsider = app.findLoginCredential(neighbor).user();
                var amount = new BigDecimal("100000");
                long chargeId = charge;
                assertThrows(SecurityException.class, () -> transfers.submit(outsider, chargeId, amount, "QA", LocalDate.now(), reference));
                assertThrows(SecurityException.class, () -> transfers.submit(admin, chargeId, amount, "QA", LocalDate.now(), reference));
                transfers.submit(resident, charge, amount, "QA", LocalDate.now(), reference);
                var pending = transfers.list(resident).getFirst();
                assertEquals(Status.PENDING, pending.status());
                assertTrue(transfers.list(outsider).isEmpty());
                assertTrue(collection.payments(accountant, reference).isEmpty());
                assertEquals(originalCharge.balance(), collection.charges(accountant, period, code).getFirst().balance());
                assertThrows(IllegalArgumentException.class,
                        () -> transfers.submit(resident, chargeId, amount, "QA", LocalDate.now(), reference));
                assertThrows(SecurityException.class, () -> transfers.confirm(resident, pending.id()));
                transfers.reject(accountant, pending.id(), "Cần đối chiếu lại");
                assertEquals(Status.REJECTED, transfers.list(resident).getFirst().status());
                transfers.submit(resident, charge, amount, "QA", LocalDate.now(), reference);
                long resubmittedId = transfers.list(resident).getFirst().id();
                try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
                    var first = pool.submit(() -> transfers.confirm(accountant, resubmittedId));
                    var second = pool.submit(() -> transfers.confirm(accountant, resubmittedId));
                    assertEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
                }
                assertEquals(Status.CONFIRMED, transfers.list(resident).getFirst().status());
                assertEquals(1, collection.payments(accountant, reference).size());
                assertEquals(originalCharge.balance().subtract(amount), collection.charges(accountant, period, code).getFirst().balance());

                var reconciliation = new com.bluemoon.service.BankReconciliationService(new BankTransactionRepository(database));
                boolean byCode = basis == CalculationBasis.FIXED;
                String reported = reference + (byCode ? "-A" : "-RESIDENT");
                var statement = new Input(reference + "-A", LocalDate.now(),
                        new BigDecimal("150000"), "QA", byCode ? "" : "BM" + charge);
                var review = new Input(reference + "-B", LocalDate.now(),
                        new BigDecimal("125000"), "QA", "Khong ro");
                var existing = new Input(reference, LocalDate.now(),
                        amount, "QA", "No charge code");
                var receipt = transfers.list(resident).getFirst().paymentId();
                if (byCode) {
                    insert(connection, """
                            INSERT INTO bank_transactions(reference,booked_on,amount,payer_name,description,imported_by)
                            VALUES (?,?,?,?,?,?)
                            """, reference, existing.date(), amount, "QA", existing.description(), accountant.id());
                    new DatabaseBootstrap(database).initialize();
                    assertFalse(reconciliation.page(accountant, true, 0, 25).rows().stream()
                            .anyMatch(row -> row.input().reference().equals(reference)));
                } else assertEquals(1, reconciliation.importRows(accountant, java.util.List.of(existing)));
                assertEquals(receipt, reconciliation.list(accountant).stream().filter(row -> row.input().reference().equals(reference))
                        .findFirst().orElseThrow().paymentId());
                execute(connection, "UPDATE bank_transactions SET payment_id=NULL, matched_by=NULL, matched_at=NULL WHERE reference=?", reference);
                var ambiguous = new Input(reference + "-C", LocalDate.now(),
                        new BigDecimal("10000"), "QA", "BM" + charge + " BM999999");
                var conflict = new Input(reference + "-A", LocalDate.now(),
                        new BigDecimal("160000"), "QA", "BM" + charge);
                var uncertain = new Input(reference + "-D", LocalDate.now(),
                        new BigDecimal("10000"), "QA", "BM" + charge);
                transfers.submit(resident, charge, statement.amount(), "QA", statement.date(), reported);
                long submissionId = transfers.list(resident).getFirst().id();
                assertThrows(SecurityException.class, () -> reconciliation.importRows(resident, java.util.List.of(statement)));
                transfers.submit(resident, charge, new BigDecimal("9000"), "QA", uncertain.date(), uncertain.reference());
                var batch = java.util.List.of(statement, review, existing, ambiguous, uncertain);
                assertEquals(4, reconciliation.importRows(accountant, batch));
                assertEquals(0, reconciliation.importRows(accountant, batch));
                assertThrows(IllegalArgumentException.class, () -> reconciliation.importRows(accountant, java.util.List.of(conflict)));
                var rows = reconciliation.list(accountant).stream()
                        .filter(row -> row.input().reference().startsWith(reference)).toList();
                assertEquals(receipt, rows.stream().filter(row -> row.input().equals(existing)).findFirst().orElseThrow().paymentId());
                var suggested = rows.stream().filter(row -> row.input().equals(statement)).findFirst().orElseThrow();
                var unmatched = rows.stream().filter(row -> row.input().reference().equals(review.reference()))
                        .findFirst().orElseThrow();
                assertTrue(suggested.pending());
                assertTrue(collection.payments(accountant, statement.reference()).isEmpty());
                assertTrue(suggested.matchLabel().contains("Sao kê xác nhận báo chuyển khoản này"));
                assertEquals(submissionId, suggested.transfer().submissionId());
                assertNull(transfers.list(resident).stream().filter(t -> t.id() == submissionId).findFirst().orElseThrow().statement());
                assertThrows(IllegalArgumentException.class, () -> transfers.confirm(accountant, submissionId, unmatched.id()));
                assertThrows(IllegalStateException.class, () -> reconciliation.match(accountant, suggested.id(), chargeId, amount));
                if (!byCode) {
                    transfers.submit(resident, charge, statement.amount(), "QA", statement.date(), reference + "-SECOND");
                    long duplicate = transfers.list(resident).getFirst().id();
                    assertNull(reconciliation.list(accountant).stream().filter(t -> t.id() == suggested.id()).findFirst().orElseThrow().transfer());
                    assertThrows(IllegalArgumentException.class, () -> transfers.confirm(accountant, submissionId, suggested.id()));
                    assertThrows(IllegalArgumentException.class, () -> reconciliation.match(accountant, suggested.id(), chargeId, new BigDecimal("275000")));
                    assertTrue(collection.payments(accountant, statement.reference()).isEmpty());
                    transfers.reject(accountant, duplicate, "Trùng báo cáo");
                }
                try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
                    var fromTransfer = pool.submit(() -> transfers.confirm(accountant, submissionId));
                    var fromBank = pool.submit(() -> reconciliation.match(accountant, suggested.id(), chargeId, new BigDecimal("275000")));
                    assertEquals(fromTransfer.get(5, TimeUnit.SECONDS), fromBank.get(5, TimeUnit.SECONDS));
                }
                var matchedReport = transfers.list(resident).stream().filter(t -> t.id() == submissionId).findFirst().orElseThrow();
                assertEquals(Status.CONFIRMED, matchedReport.status());
                assertEquals(matchedReport.paymentId(), reconciliation.list(accountant).stream()
                        .filter(t -> t.id() == suggested.id()).findFirst().orElseThrow().paymentId());
                assertNull(unmatched.paymentId());
                assertNull(rows.stream().filter(row -> row.input().reference().equals(ambiguous.reference()))
                        .findFirst().orElseThrow().paymentId());
                assertEquals(1, collection.payments(accountant, statement.reference()).size());
                assertEquals(2, collection.payments(accountant, reference).size());
                assertThrows(IllegalArgumentException.class, () -> transfers.submit(resident, chargeId,
                        statement.amount(), "QA", statement.date(), reported));
                assertEquals(matchedReport.paymentId(), transfers.confirm(accountant, submissionId, suggested.id()));
                assertThrows(IllegalArgumentException.class, () -> reconciliation.match(accountant,
                        rows.stream().filter(t -> t.input().equals(uncertain)).findFirst().orElseThrow().id(),
                        chargeId, new BigDecimal("125000")));
                assertNull(rows.stream().filter(row -> row.input().reference().equals(uncertain.reference()))
                        .findFirst().orElseThrow().paymentId());
                var uncertainSubmission = transfers.list(resident).stream()
                        .filter(row -> uncertain.reference().equals(row.reference())).findFirst().orElseThrow();
                assertThrows(IllegalArgumentException.class, () -> transfers.confirm(accountant, uncertainSubmission.id()));
                assertThrows(IllegalArgumentException.class, () -> collection.recordPayment(accountant, chargeId,
                        uncertain.amount(), "QA", uncertain.date(), com.bluemoon.model.Domain.PaymentMethod.BANK_TRANSFER,
                        uncertain.reference(), ""));
                var wrongDay = new Input(reference + "-E", LocalDate.now().minusDays(1),
                        BigDecimal.TEN, "QA", "BM" + charge);
                transfers.submit(resident, charge, wrongDay.amount(), "QA", LocalDate.now(), reference + "-DAY");
                long wrongDaySubmission = transfers.list(resident).getFirst().id();
                reconciliation.importRows(accountant, java.util.List.of(wrongDay));
                var dayRow = reconciliation.list(accountant).stream().filter(t -> t.input().equals(wrongDay)).findFirst().orElseThrow();
                assertTrue(dayRow.pending());
                assertNull(dayRow.transfer());
                assertThrows(IllegalArgumentException.class, () -> transfers.confirm(accountant, wrongDaySubmission));
                assertThrows(IllegalStateException.class, () -> reconciliation.match(accountant, unmatched.id(), chargeId, amount));
                if (byCode) {
                    long matched = reconciliation.match(accountant, unmatched.id(), charge, new BigDecimal("125000"));
                    assertEquals(matched, reconciliation.match(accountant, unmatched.id(), charge, new BigDecimal("125000")));
                } else {
                    var partial = new BigDecimal("50000");
                    transfers.submit(resident, charge, partial, "QA", review.date(), reference + "-LAST");
                    long last = transfers.list(resident).getFirst().id();
                    long paid = transfers.confirm(accountant, last);
                    var corrected = new Input(reference + "-BANK", review.date(), partial, "QA", "BM" + charge);
                    reconciliation.importRows(accountant, java.util.List.of(corrected));
                    var row = reconciliation.list(accountant).stream().filter(t -> t.input().equals(corrected)).findFirst().orElseThrow();
                    assertTrue(row.pending());
                    assertNotNull(row.transfer());
                    assertTrue(row.matchLabel().contains("#" + paid));
                    assertEquals(paid, transfers.confirm(accountant, last, row.id()));
                    assertEquals(paid, transfers.confirm(accountant, last, row.id()));
                    assertTrue(reconciliation.list(accountant).stream().anyMatch(t -> t.id() == row.id() && t.paymentId() == paid));
                    assertEquals(0, reconciliation.importRows(accountant, java.util.List.of(corrected)));
                    assertEquals(3, collection.payments(accountant, reference).size());
                    assertEquals(new BigDecimal("75000"), collection.charges(accountant, period, code).getFirst().balance());
                    assertTrue(reconciliation.variance(accountant, java.time.YearMonth.from(review.date())).exceptions().stream()
                            .noneMatch(item -> corrected.reference().equals(item.reference()) || (reference + "-LAST").equals(item.reference())));
                    assertThrows(IllegalArgumentException.class, () -> transfers.submit(resident, chargeId, partial,
                            "QA", review.date(), corrected.reference()));
                    transfers.submit(resident, charge, new BigDecimal("75000"), "QA", review.date(), reference + "-REST");
                    transfers.confirm(accountant, transfers.list(resident).getFirst().id());
                }
                assertEquals(0, collection.charges(accountant, period, code).getFirst().balance().signum());
                assertThrows(IllegalArgumentException.class, () -> transfers.submit(resident, chargeId, BigDecimal.ONE,
                        "QA", LocalDate.now(), reference + "-CLOSED"));
            } finally {
                execute(connection, "DELETE FROM bank_transactions WHERE reference IN (?, ?, ?, ?, ?, ?, ?)",
                        reference, reference + "-A", reference + "-B", reference + "-C", reference + "-D", reference + "-E", reference + "-BANK");
                execute(connection, "DELETE FROM transfer_submissions WHERE charge_id = ?", charge);
                execute(connection, "DELETE FROM payments WHERE charge_id = ?", charge);
                execute(connection, "DELETE FROM charges WHERE id = ?", charge);
                execute(connection, "DELETE FROM billing_periods WHERE id = ?", period);
                execute(connection, "DELETE FROM fee_types WHERE id = ?", fee);
                execute(connection, "DELETE FROM app_users WHERE username IN (?, ?, ?, ?)", username, neighbor, accountantName, "admin-" + tag);
                execute(connection, "DELETE FROM apartments WHERE id = ? OR code = ?", apartment, neighbor);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = CalculationBasis.class, names = {"EXTERNAL_BILL", "FIXED"})
    void statementBookedAfterConfirmedReportLinksWithoutPostingTwice(CalculationBasis basis) throws Exception {
        String url = System.getenv("BLUEMOON_IT_DB_URL");
        assumeTrue("true".equals(System.getenv("BLUEMOON_IT_EXISTING_DB")) && url != null);
        var database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(database).initialize();
        var app = new AppRepository(database);
        var collection = new CollectionService(app);
        var transfers = new TransferService(new TransferRepository(database));
        var reconciliation = new com.bluemoon.service.BankReconciliationService(new BankTransactionRepository(database));
        String tag = UUID.randomUUID().toString().substring(0, 8);
        String code = "NEAR-" + tag;
        String username = "near-" + tag;
        String accountantName = "near-accountant-" + tag;
        String reference = "TEST-NEAR-" + tag;
        LocalDate today = LocalDate.now(com.bluemoon.model.Domain.VIETNAM);
        LocalDate reportedOn = today.minusDays(1);
        LocalDate statementOn = today;
        if (reportedOn.getMonth() != statementOn.getMonth()) {
            reportedOn = today;
            statementOn = today.plusDays(1);
        }
        long apartment = 0;
        long charge = 0;
        long period = 0;
        long fee = 0;
        try (Connection connection = database.openConnection()) {
            try {
                apartment = insert(connection, """
                        INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date)
                        VALUES (?, ?, 48, 'QA near-date household', '0900000000', '2020-01-01')
                        """, code, code);
                app.createUser(accountantName, "unused", "Accountant QA", Role.ACCOUNTANT);
                var accountant = app.findLoginCredential(accountantName).user();
                app.createUser("near-admin-" + tag, "unused", "Admin QA", Role.ADMIN);
                var admin = app.findLoginCredential("near-admin-" + tag).user();
                period = insert(connection, """
                        INSERT INTO billing_periods(period_year, period_month, issue_date, due_date, created_by)
                        VALUES (2098, 12, '2098-12-01', '2098-12-31', ?)
                        """, admin.id());
                fee = insert(connection, """
                        INSERT INTO fee_types(code, name, required, calculation_basis, active)
                        VALUES (?, 'QA near fee', TRUE, ?, FALSE)
                        """, code, basis.name());
                charge = insert(connection, """
                        INSERT INTO charges(billing_period_id, apartment_id, fee_type_id, calculation_basis_snapshot,
                                            quantity_snapshot, unit_price_snapshot, amount)
                        VALUES (?, ?, ?, ?, 1, 375000, 375000)
                        """, period, apartment, fee, basis.name());
                app.createUser(username, "unused", "Resident QA", Role.RESIDENT, apartment);
                var resident = app.findLoginCredential(username).user();
                var amount = new BigDecimal("100000");
                transfers.submit(resident, charge, amount, "QA", reportedOn, reference);
                long submission = transfers.list(resident).getFirst().id();
                long paid = transfers.confirm(accountant, submission);
                assertEquals(Status.CONFIRMED, transfers.list(resident).getFirst().status());
                var statement = new Input(reference + "-BANK", statementOn, amount, "QA", "BM" + charge);
                assertEquals(1, reconciliation.importRows(accountant, java.util.List.of(statement)));
                var row = reconciliation.list(accountant).stream()
                        .filter(t -> t.input().equals(statement)).findFirst().orElseThrow();
                assertTrue(row.pending());
                assertNotNull(row.transfer());
                assertEquals(paid, row.transfer().paymentId());
                assertTrue(row.matchLabel().contains("#" + paid));
                assertTrue(collection.payments(accountant, statement.reference()).isEmpty());
                assertEquals(1, collection.payments(accountant, reference).size());
                assertEquals(new BigDecimal("275000"), collection.charges(accountant, period, code).getFirst().balance());
                assertEquals(paid, transfers.confirm(accountant, submission, row.id()));
                assertEquals(paid, transfers.confirm(accountant, submission, row.id()));
                assertTrue(reconciliation.list(accountant).stream().anyMatch(t -> t.id() == row.id() && t.paymentId() == paid));
                assertEquals(1, collection.payments(accountant, reference).size());
                assertEquals(0, reconciliation.importRows(accountant, java.util.List.of(statement)));
                assertTrue(reconciliation.variance(accountant, java.time.YearMonth.from(statementOn)).exceptions().stream()
                        .noneMatch(item -> reference.equals(item.reference()) || statement.reference().equals(item.reference())));
            } finally {
                execute(connection, "DELETE FROM bank_transactions WHERE reference = ?", reference + "-BANK");
                execute(connection, "DELETE FROM transfer_submissions WHERE charge_id = ?", charge);
                execute(connection, "DELETE FROM payments WHERE charge_id = ?", charge);
                execute(connection, "DELETE FROM charges WHERE id = ?", charge);
                execute(connection, "DELETE FROM billing_periods WHERE id = ?", period);
                execute(connection, "DELETE FROM fee_types WHERE id = ?", fee);
                execute(connection, "DELETE FROM app_users WHERE username IN (?, ?, ?)", username, accountantName, "near-admin-" + tag);
                execute(connection, "DELETE FROM apartments WHERE id = ? OR code = ?", apartment, code);
            }
        }
    }

    private static long insert(Connection connection, String sql, Object... values) throws Exception {
        try (var insert = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            for (int i = 0; i < values.length; i++) insert.setObject(i + 1, values[i]);
            assertEquals(1, insert.executeUpdate());
            try (var keys = insert.getGeneratedKeys()) {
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
