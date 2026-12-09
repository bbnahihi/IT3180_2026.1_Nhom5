package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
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
                long otherApartment = app.listApartments().stream().filter(a -> !a.code().equals(code)).findFirst().orElseThrow().id();
                app.createUser(accountantName, "unused", "Accountant QA", Role.ACCOUNTANT);
                var accountant = app.findLoginCredential(accountantName).user();
                var admin = app.findLoginCredential("admin").user();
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
                var automatic = new com.bluemoon.model.BankTransaction.Input(reference + "-A", LocalDate.now(),
                        new BigDecimal("150000"), "QA", "BM" + charge);
                var review = new com.bluemoon.model.BankTransaction.Input(reference + "-B", LocalDate.now(),
                        new BigDecimal("125000"), "QA", "Khong ro");
                var existing = new com.bluemoon.model.BankTransaction.Input(reference, LocalDate.now(),
                        amount, "QA", "BM" + charge);
                var ambiguous = new com.bluemoon.model.BankTransaction.Input(reference + "-C", LocalDate.now(),
                        new BigDecimal("10000"), "QA", "BM" + charge + " BM999999");
                var conflict = new com.bluemoon.model.BankTransaction.Input(reference + "-A", LocalDate.now(),
                        new BigDecimal("160000"), "QA", "BM" + charge);
                var uncertain = new com.bluemoon.model.BankTransaction.Input(reference + "-D", LocalDate.now(),
                        new BigDecimal("10000"), "QA", "BM" + charge);
                transfers.submit(resident, charge, automatic.amount(), "QA", automatic.date(), automatic.reference());
                assertThrows(SecurityException.class, () -> reconciliation.importRows(resident, java.util.List.of(automatic)));
                transfers.submit(resident, charge, new BigDecimal("9000"), "QA", uncertain.date(), uncertain.reference());
                var batch = java.util.List.of(automatic, review, existing, ambiguous, uncertain);
                assertEquals(5, reconciliation.importRows(accountant, batch));
                assertEquals(0, reconciliation.importRows(accountant, batch));
                assertThrows(IllegalArgumentException.class, () -> reconciliation.importRows(accountant, java.util.List.of(conflict)));
                var rows = reconciliation.list(accountant).stream()
                        .filter(row -> row.input().reference().startsWith(reference)).toList();
                var automaticallyMatched = rows.stream().filter(row -> row.input().reference().equals(automatic.reference()))
                        .findFirst().orElseThrow();
                var unmatched = rows.stream().filter(row -> row.input().reference().equals(review.reference()))
                        .findFirst().orElseThrow();
                assertNotNull(automaticallyMatched.paymentId());
                assertNull(unmatched.paymentId());
                assertNull(rows.stream().filter(row -> row.input().reference().equals(ambiguous.reference()))
                        .findFirst().orElseThrow().paymentId());
                assertEquals(1, collection.payments(accountant, automatic.reference()).size());
                assertEquals(1, collection.payments(accountant, reference).stream()
                        .filter(payment -> reference.equals(payment.reference())).count());
                var automaticSubmission = transfers.list(resident).stream()
                        .filter(row -> automatic.reference().equals(row.reference())).findFirst().orElseThrow();
                assertEquals(Status.CONFIRMED, automaticSubmission.status());
                assertEquals(automaticallyMatched.paymentId(), automaticSubmission.paymentId());
                assertNull(rows.stream().filter(row -> row.input().reference().equals(uncertain.reference()))
                        .findFirst().orElseThrow().paymentId());
                var uncertainSubmission = transfers.list(resident).stream()
                        .filter(row -> uncertain.reference().equals(row.reference())).findFirst().orElseThrow();
                assertThrows(IllegalArgumentException.class, () -> transfers.confirm(accountant, uncertainSubmission.id()));
                assertThrows(IllegalArgumentException.class, () -> collection.recordPayment(accountant, chargeId,
                        uncertain.amount(), "QA", uncertain.date(), com.bluemoon.model.Domain.PaymentMethod.BANK_TRANSFER,
                        uncertain.reference(), ""));
                assertThrows(IllegalStateException.class, () -> reconciliation.match(accountant, unmatched.id(), chargeId, amount));
                long matched = reconciliation.match(accountant, unmatched.id(), charge, new BigDecimal("125000"));
                assertEquals(matched, reconciliation.match(accountant, unmatched.id(), charge, new BigDecimal("125000")));
                assertEquals(0, collection.charges(accountant, period, code).getFirst().balance().signum());
                assertThrows(IllegalArgumentException.class, () -> transfers.submit(resident, chargeId, BigDecimal.ONE,
                        "QA", LocalDate.now(), reference + "-CLOSED"));
            } finally {
                execute(connection, "DELETE FROM bank_transactions WHERE reference IN (?, ?, ?, ?, ?)",
                        reference, reference + "-A", reference + "-B", reference + "-C", reference + "-D");
                execute(connection, "DELETE FROM transfer_submissions WHERE charge_id = ?", charge);
                execute(connection, "DELETE FROM payments WHERE charge_id = ?", charge);
                execute(connection, "DELETE FROM charges WHERE id = ?", charge);
                execute(connection, "DELETE FROM billing_periods WHERE id = ?", period);
                execute(connection, "DELETE FROM fee_types WHERE id = ?", fee);
                execute(connection, "DELETE FROM app_users WHERE username IN (?, ?, ?)", username, neighbor, accountantName);
                execute(connection, "DELETE FROM apartments WHERE id = ?", apartment);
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
