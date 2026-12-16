package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.Domain.*;
import com.bluemoon.service.BillingService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlPeriodCloseTest {
    @Test
    void closedPeriodRejectsLedgerWrites() throws Exception {
        var url = System.getenv("BLUEMOON_IT_CLOSE_DB_URL");
        assumeTrue(url != null && url.endsWith("/close_qa"));
        var db = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(db).initialize();
        var repo = new AppRepository(db);
        var billing = new BillingService(repo);
        var expenses = new ExpenseRepository(db);
        var accountant = new AppUser(1, "qa", "QA", Role.ACCOUNTANT);
        var admin = new AppUser(2, "mgr", "QA", Role.ADMIN);
        var date = LocalDate.of(2026, 1, 1);
        var amount = BigDecimal.valueOf(100);
        try (var connection = db.openConnection(); var sql = connection.createStatement()) {
            try (var rs = sql.executeQuery("SHOW COLUMNS FROM billing_periods LIKE 'closed'")) {
                assertTrue(rs.next(), "The ledger needs durable close state");
            }
            sql.executeUpdate("INSERT INTO app_users(id, username, password_hash, display_name, role) VALUES (1,'qa','unused','QA','ACCOUNTANT'),(2,'mgr','unused','QA','ADMIN')");
            sql.executeUpdate("INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date) VALUES ('A101','H101',48,'QA','0900000000','2020-01-01')");
            sql.executeUpdate("INSERT INTO fee_types(code,name,required,calculation_basis) VALUES ('F','Fee',TRUE,'PER_M2')");
            sql.executeUpdate("INSERT INTO fee_rates(fee_type_id,unit_price,effective_from,created_by) VALUES (1,100,'2025-01-01',1)");
            var period = billing.issue(accountant, 2026, 1, date, date.plusDays(15));
            long charge = repo.listCharges(period.id(), "").getFirst().id();
            expenses.recordExpense(date, "QA", "Original", amount, 1);
            sql.executeUpdate("ALTER TABLE expenses DROP COLUMN revision");
            new DatabaseBootstrap(db).initialize();
            var original = expenses.listExpenses().getFirst();
            assertEquals(0, original.revision());
            assertEquals(amount, original.amount());
            repo.recordPayment(charge, amount, "QA", date, PaymentMethod.CASH, "QA-FIRST", null, 1, null);
            var receipt = repo.listPayments("QA-FIRST").getFirst();
            assertEquals(date.atStartOfDay(), receipt.paidAt());
            try (var rs = sql.executeQuery("SELECT UNIX_TIMESTAMP(paid_at) FROM payments WHERE reference = 'QA-FIRST'")) {
                assertTrue(rs.next());
                assertEquals(java.time.Instant.parse("2025-12-31T17:00:00Z").getEpochSecond(), rs.getLong(1));
            }
            long payment = receipt.id();
            assertThrows(IllegalStateException.class, () -> billing.deleteUnpaid(accountant, period.id(), period.chargeCount()));
            assertEquals(charge, repo.listCharges(period.id(), "").getFirst().id());
            assertThrows(SecurityException.class, () -> billing.changeLock(admin, period, true, false, "Wrong role"));
            assertThrows(IllegalStateException.class, () -> billing.changeLock(accountant, period, true, true, "Incomplete"));
            assertFalse(billing.list(accountant).getFirst().closed());
            billing.changeLock(accountant, period, true, false, "Checked");
            assertTrue(billing.list(accountant).getFirst().closed());
            assertThrows(IllegalStateException.class, () -> billing.previewSupplement(accountant, period.id()));
            assertThrows(IllegalStateException.class, () -> billing.deleteUnpaid(accountant, period.id(), period.chargeCount()));
            assertThrows(SecurityException.class, () -> billing.changeLock(accountant, period, false, false, "Wrong role"));
            assertThrows(IllegalArgumentException.class, () -> billing.changeLock(admin, period, false, false, "  "));
            var request = new com.bluemoon.model.PaymentCorrection.Request(com.bluemoon.model.PaymentCorrection.Kind.VOID,
                    null, null, "QA correction", java.util.UUID.randomUUID().toString());
            assertThrows(IllegalStateException.class, () -> repo.correctPayment(payment, request, 1, date.plusMonths(1)));
            assertThrows(IllegalStateException.class, () -> expenses.recordExpense(date, "QA", "New", amount, 1));
            assertThrows(IllegalStateException.class, () -> expenses.updateExpense(original, date.plusMonths(1), "QA", "Moved", amount, accountant.id()));
            assertThrows(IllegalStateException.class, () -> repo.addFeeRate(1, amount, date, 1));
            assertThrows(IllegalStateException.class, () -> repo.recordPayment(charge, amount, "QA", date.plusMonths(1), PaymentMethod.CASH, "QA-LOCK", null, 1, null));
            assertEquals(1, expenses.listExpenses().size());
            billing.changeLock(admin, period, false, false, "Correction");
            assertEquals(2, billing.history(admin, period.id()).size());
            expenses.updateExpense(original, date, "QA", "Corrected", amount, accountant.id());
            for (int m = 2; m <= 12; m++) {
                billing.issue(accountant, 2026, m, date.withMonth(m), date.withMonth(m).plusDays(15));
            }
            try (var pool = Executors.newFixedThreadPool(2)) {
                var ready = new java.util.concurrent.CountDownLatch(1);
                var first = pool.submit(() -> {
                    connection.setAutoCommit(false);
                    try {
                        PeriodLock.requireOpen(connection, date);
                        ready.countDown();
                        sql.executeUpdate("INSERT INTO expenses(expense_date,category,description,amount,recorded_by) VALUES ('2026-01-01','QA','In flight',100,1)");
                        connection.commit();
                    } finally { connection.rollback(); }
                    return true;
                });
                assertTrue(ready.await(5, TimeUnit.SECONDS));
                var close = pool.submit(() -> { billing.changeLock(accountant, period, true, true, "Year checked"); return true; });
                assertTrue(first.get(10, TimeUnit.SECONDS));
                assertTrue(close.get(10, TimeUnit.SECONDS));
            }
            assertTrue(billing.list(admin).stream().allMatch(BillingPeriod::closed));
            assertEquals(3, billing.history(admin, period.id()).size());
            assertThrows(IllegalStateException.class, () -> expenses.recordExpense(date.withMonth(12), "QA", "Late", amount, 1));
        }
    }
}
