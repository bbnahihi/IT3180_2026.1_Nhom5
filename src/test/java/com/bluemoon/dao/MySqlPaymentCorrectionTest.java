package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.BankTransaction;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.PaymentCorrection;
import com.bluemoon.model.PaymentCorrection.Kind;
import com.bluemoon.model.ResidentNotice;
import com.bluemoon.service.BillingService;
import com.bluemoon.service.CollectionService;
import com.bluemoon.service.MonthlyFinanceReportService;
import com.bluemoon.service.ResidentNoticeService;
import com.bluemoon.service.TransferService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlPaymentCorrectionTest {
    @Test
    void correctionsPreserveReceiptsAndUpdateChargeCashAdvanceAndEligibility() throws Exception {
        String url = System.getenv("BLUEMOON_IT_CORRECTIONS_DB_URL");
        assumeTrue(url != null && !url.isBlank(), "Requires a disposable, empty MySQL schema.");
        var database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        try (var connection = database.openConnection(); var statement = connection.createStatement();
             var tables = statement.executeQuery("SHOW TABLES")) {
            assertFalse(tables.next(), "Correction test must not run against an existing schema.");
        }
        var bootstrap = new DatabaseBootstrap(database);
        bootstrap.initialize();
        var repo = new AppRepository(database);
        var collections = new CollectionService(repo);
        var reports = new MonthlyFinanceReportService(repo, new ExpenseRepository(database));
        var transfers = new TransferService(new TransferRepository(database));
        var notices = new ResidentNoticeService(new ResidentNoticeRepository(database));
        var bank = new BankTransactionRepository(database);
        LocalDate paidOn = LocalDate.of(2024, 9, 1);
        LocalDate refundedOn = LocalDate.of(2024, 10, 1);
        long apartment;
        long charge;
        long period;
        AppUser admin;
        AppUser accountant;
        AppUser resident;
        AppUser outsider;
        try (var connection = database.openConnection()) {
            // Reproduce an older payment profile before re-running startup.
            try (var alter = connection.createStatement()) {
                alter.executeUpdate("ALTER TABLE payments DROP CHECK chk_payment_applied, DROP COLUMN applied_amount");
                alter.executeUpdate("ALTER TABLE fee_rates DROP CHECK chk_fee_rate_nonnegative,"
                        + " ADD CONSTRAINT chk_fee_rate_positive CHECK (unit_price > 0)");
            }
            bootstrap.initialize();
            apartment = insert(connection, """
                    INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date)
                    VALUES ('A101', 'HK-A101', 48, 'QA household', '0900000001', '2020-01-01')
                    """);
            long otherApartment = insert(connection, """
                    INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date, active)
                    VALUES ('A102', 'HK-A102', 48, 'QA neighbor', '0900000002', '2020-01-01', FALSE)
                    """);
            admin = user(connection, "admin", Role.ADMIN, null);
            accountant = user(connection, "cashier", Role.ACCOUNTANT, null);
            resident = user(connection, "resident", Role.RESIDENT, apartment);
            outsider = user(connection, "neighbor", Role.RESIDENT, otherApartment);
            period = insert(connection, """
                    INSERT INTO billing_periods(period_year, period_month, issue_date, due_date, created_by)
                    VALUES (2024, 9, '2024-09-01', '2024-09-30', ?)
                    """, admin.id());
            long fee = insert(connection, """
                    INSERT INTO fee_types(code, name, required, calculation_basis)
                    VALUES ('CORRECTION_UTILITY', 'Utility', FALSE, 'EXTERNAL_BILL')
                    """);
            charge = insert(connection, """
                    INSERT INTO charges(billing_period_id, apartment_id, fee_type_id, calculation_basis_snapshot,
                                        quantity_snapshot, unit_price_snapshot, amount)
                    VALUES (?, ?, ?, 'EXTERNAL_BILL', 1, 100, 100)
                    """, period, apartment, fee);
            long nextFee = insert(connection, """
                    INSERT INTO fee_types(code, name, required, calculation_basis)
                    VALUES ('CORRECTION_FIXED', 'Recurring', TRUE, 'FIXED')
                    """);
            insert(connection, "INSERT INTO fee_rates(fee_type_id, unit_price, effective_from, created_by) VALUES (?, 20, '2024-09-01', ?)",
                    nextFee, admin.id());
            // Bootstrap migrated the old positive-only check, so a zero rate is now accepted.
            insert(connection, "INSERT INTO fee_rates(fee_type_id, unit_price, effective_from, created_by)"
                    + " VALUES (?, 0, '2024-10-01', ?)", nextFee, admin.id());
            try (var cleanup = connection.createStatement()) {
                cleanup.executeUpdate("DELETE FROM fee_rates WHERE fee_type_id = " + nextFee
                        + " AND effective_from = '2024-10-01'");
            }
        }

        transfers.submit(resident, charge, money(140), "QA", paidOn, "SOURCE");
        transfers.confirm(accountant, transfers.list(resident).getFirst().id());
        bank.importRows(List.of(new BankTransaction.Input("SOURCE", paidOn, money(140), "QA", "BM" + charge)), accountant.id());
        var original = collections.payments(resident, "SOURCE").getFirst();
        long payment = original.id();
        assertEquals(paidOn, original.paidAt().toLocalDate());
        assertThrows(IllegalArgumentException.class,
                () -> transfers.submit(resident, charge, money(10), "QA", refundedOn, "AFTER"));
        assertTrue(notices.targets(accountant, period, ResidentNotice.Kind.DEBT_REMINDER).isEmpty());
        var adjustment = request(Kind.ADJUSTMENT, -30, null);
        assertThrows(SecurityException.class, () -> collections.correctPayment(resident, payment, adjustment));
        assertThrows(SecurityException.class, () -> collections.correctPayment(admin, payment, adjustment));
        var wrongAccount = new AppUser(resident.id(), resident.username(), resident.displayName(), Role.ACCOUNTANT);
        assertThrows(SecurityException.class, () -> collections.correctPayment(wrongAccount, payment, adjustment));
        assertThrows(IllegalArgumentException.class, () -> collections.correctPayment(accountant, payment,
                new PaymentCorrection.Request(Kind.ADJUSTMENT, money(-1), null, "  ", adjustment.idempotencyKey())));
        var moved = collections.correctPayment(accountant, payment, adjustment);
        assertEquals(money(0), moved.cashDelta());
        assertEquals(money(-30), moved.allocationDelta());
        assertEquals(accountant.id(), moved.recordedBy());
        assertNotNull(moved.recordedAt());
        assertEquals(money(30), collections.charges(accountant, period, "").getFirst().balance());
        assertEquals(money(30), notices.targets(accountant, period, ResidentNotice.Kind.DEBT_REMINDER).getFirst().amount());
        transfers.submit(resident, charge, money(10), "QA", refundedOn, "AFTER");
        assertEquals(money(30), collections.debts(resident, period, null, null, null).getFirst().balance());
        assertEquals(money(70), collections.debts(resident, period, null, null, null).getFirst().creditBalance());
        assertThrows(IllegalArgumentException.class, () -> collections.correctPayment(accountant, payment,
                request(Kind.REFUND, 1, paidOn.minusDays(1))));
        assertThrows(IllegalArgumentException.class, () -> collections.correctPayment(accountant, payment,
                request(Kind.REFUND, 1, LocalDate.now().plusDays(1))));

        var refund = request(Kind.REFUND, 50, refundedOn);
        PaymentCorrection refunded;
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> collections.correctPayment(accountant, payment, refund));
            var retry = pool.submit(() -> collections.correctPayment(accountant, payment, refund));
            refunded = first.get(10, TimeUnit.SECONDS);
            assertEquals(refunded, retry.get(10, TimeUnit.SECONDS));
        }
        assertEquals(money(-50), refunded.cashDelta());
        assertEquals(money(0), refunded.allocationDelta());
        assertEquals(refundedOn, refunded.effectiveDate());
        assertThrows(IllegalArgumentException.class, () -> collections.correctPayment(accountant, payment,
                new PaymentCorrection.Request(Kind.REFUND, money(51), refundedOn, refund.reason(), refund.idempotencyKey())));
        assertEquals(money(-15), collections.correctPayment(accountant, payment,
                request(Kind.REFUND, 35, refundedOn)).allocationDelta());
        assertEquals(money(45), collections.charges(resident, period, "").getFirst().balance());
        assertEquals(money(0), collections.debts(resident, period, null, null, null).getFirst().creditBalance());
        assertThrows(IllegalArgumentException.class, () -> collections.correctPayment(accountant, payment,
                request(Kind.ADJUSTMENT, 1, null)));
        assertThrows(IllegalArgumentException.class, () -> collections.correctPayment(accountant, payment,
                request(Kind.VOID, null, null)));
        assertEquals(3, collections.paymentCorrections(resident, payment).size());
        assertTrue(collections.paymentCorrections(outsider, payment).isEmpty());
        assertEquals(original, collections.payments(resident, "SOURCE").getFirst());
        assertEquals(payment, bank.list().getFirst().paymentId());
        assertEquals(payment, transfers.list(resident).stream().filter(row -> row.reference().equals("SOURCE"))
                .findFirst().orElseThrow().paymentId());
        assertThrows(IllegalArgumentException.class, () -> collections.recordPayment(accountant, charge,
                money(1), "QA", paidOn, PaymentMethod.CASH, "SOURCE", null));

        var voided = post(collections, accountant, charge, paidOn, 45, "VOIDABLE");
        collections.correctPayment(accountant, voided, request(Kind.ADJUSTMENT, -15, null));
        collections.correctPayment(accountant, voided, request(Kind.ADJUSTMENT, 10, null));
        var reversed = collections.correctPayment(accountant, voided, request(Kind.VOID, null, null));
        assertEquals(paidOn, reversed.effectiveDate());
        assertEquals(money(-45), reversed.cashDelta());
        assertEquals(money(-40), reversed.allocationDelta());
        assertThrows(IllegalArgumentException.class, () -> collections.correctPayment(accountant, voided,
                request(Kind.ADJUSTMENT, -1, null)));
        assertEquals(money(140), reports.report(accountant, YearMonth.from(paidOn)).cashReceived());
        assertEquals(money(-85), reports.report(accountant, YearMonth.from(refundedOn)).cashReceived());
        assertEquals(money(55), reports.report(accountant, YearMonth.from(paidOn)).recovered());

        var statement = collections.annualStatement(resident, 2024);
        assertEquals(List.of(money(140), money(45), money(-45), money(-50), money(-35)),
                statement.stream().map(com.bluemoon.model.AnnualFeeEntry::amount).toList());
        assertTrue(collections.annualStatement(resident, 2023).isEmpty());
        assertTrue(collections.annualStatement(outsider, 2024).isEmpty());
        assertThrows(SecurityException.class, () -> collections.annualStatement(accountant, 2024));

        var withSpent = post(collections, accountant, charge, paidOn, 100, "SPENT");
        var next = new BillingService(repo).issue(accountant, 2024, 10, LocalDate.of(2024, 10, 1), LocalDate.of(2024, 10, 31));
        assertEquals(money(20), collections.charges(resident, next.id(), "").getFirst().paid());
        assertEquals(money(35), collections.debts(resident, period, null, null, null).getFirst().creditBalance());
        assertThrows(IllegalArgumentException.class, () -> collections.correctPayment(accountant, withSpent,
                request(Kind.VOID, null, null)));
        assertThrows(IllegalArgumentException.class, () -> collections.correctPayment(accountant, withSpent,
                request(Kind.REFUND, 81, refundedOn)));
        assertEquals(money(-5), collections.correctPayment(accountant, withSpent,
                request(Kind.REFUND, 40, refundedOn)).allocationDelta());
        assertEquals(money(20), collections.charges(resident, next.id(), "").getFirst().paid());
        assertEquals(money(5), collections.charges(resident, period, "").getFirst().balance());
        assertEquals(money(0), collections.debts(resident, period, null, null, null).getFirst().creditBalance());

        // Issuance and refund may win in either order, but cannot both spend the same advance.
        long racingPayment = post(collections, accountant, charge, paidOn, 50, "RACE");
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var issue = pool.submit(() -> new BillingService(repo).issue(accountant, 2024, 11,
                    LocalDate.of(2024, 11, 1), LocalDate.of(2024, 11, 30)));
            var tryRefund = pool.submit(() -> {
                try {
                    collections.correctPayment(accountant, racingPayment, request(Kind.REFUND, 40, refundedOn));
                    return true;
                } catch (IllegalArgumentException spentAdvance) {
                    return false;
                }
            });
            long issuedPeriod = issue.get(10, TimeUnit.SECONDS).id();
            boolean refundWon = tryRefund.get(10, TimeUnit.SECONDS);
            assertEquals(money(refundWon ? 5 : 20), collections.charges(resident, issuedPeriod, "").getFirst().paid());
            assertEquals(money(refundWon ? 0 : 25), collections.debts(resident, period, null, null, null).getFirst().creditBalance());
        }
    }

    private static BigDecimal money(int value) {
        return BigDecimal.valueOf(value);
    }

    private static PaymentCorrection.Request request(Kind kind, Integer amount, LocalDate date) {
        return new PaymentCorrection.Request(kind, amount == null ? null : money(amount), date,
                "QA correction reason", UUID.randomUUID().toString());
    }

    private static long post(CollectionService collections, AppUser accountant, long charge, LocalDate date,
                             int amount, String reference) throws Exception {
        collections.recordPayment(accountant, charge, money(amount), "QA", date, PaymentMethod.CASH, reference, null);
        return collections.payments(accountant, reference).getFirst().id();
    }

    private static AppUser user(Connection connection, String name, Role role, Long apartment) throws Exception {
        long id = insert(connection, "INSERT INTO app_users(username, password_hash, display_name, role, apartment_id) VALUES (?, 'unused', ?, ?, ?)",
                name, name, role.name(), apartment);
        return new AppUser(id, name, name, role, apartment);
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
}
