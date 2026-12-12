package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.PaymentCorrection;
import com.bluemoon.service.LateFeeService;
import com.bluemoon.service.MonthlyFinanceReportService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlLateFeeTest {
    @Test
    void onlyReviewedPrincipalCreatesOneSeparateReceivable() throws Exception {
        String url = System.getenv("BLUEMOON_IT_LATEFEES_DB_URL");
        assumeTrue(url != null && url.endsWith("/latefees_qa"));
        var db = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        var bootstrap = new DatabaseBootstrap(db);
        bootstrap.initialize();
        bootstrap.initialize();
        var admin = new AppUser(1, "admin", "QA", Role.ADMIN);
        var accountant = new AppUser(2, "acc", "QA", Role.ACCOUNTANT);
        var today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        var month = YearMonth.from(today);
        var old = month.minusMonths(1);
        try (var c = db.openConnection(); var sql = c.createStatement()) {
            sql.executeUpdate("INSERT INTO app_users(id,username,password_hash,display_name,role) VALUES (1,'admin','unused','QA','ADMIN'),(2,'acc','unused','QA','ACCOUNTANT')");
            sql.executeUpdate("INSERT INTO apartments(id,code,household_code,area_m2,household_name,contact_phone,move_in_date) VALUES (1,'A1','H1',50,'A','0900000000','2020-01-01'),(2,'A2','H2',60,'B','0900000001','2020-01-01')");
            sql.executeUpdate("INSERT INTO fee_types(id,code,name,required,calculation_basis) VALUES (1,'SERVICE','Phí dịch vụ',TRUE,'PER_M2'),(2,'OTHER','Other',TRUE,'FIXED')");
            sql.executeUpdate(("INSERT INTO billing_periods(id,period_year,period_month,issue_date,due_date,created_by) VALUES "
                    + "(1,%d,%d,'%s','%s',2),(2,%d,%d,'%s','%s',2)").formatted(old.getYear(), old.getMonthValue(),
                    old.atDay(1), today.minusDays(12), month.getYear(), month.getMonthValue(), month.atDay(1), month.atEndOfMonth()));
            sql.executeUpdate("""
                    INSERT INTO charges(id,billing_period_id,apartment_id,fee_type_id,calculation_basis_snapshot,
                    quantity_snapshot,unit_price_snapshot,amount,apartment_code_snapshot,household_name_snapshot) VALUES
                    (1,1,1,1,'PER_M2',50,20000,1000000,'A1','A'),(2,1,2,1,'PER_M2',60,20000,1200000,'A2','B'),
                    (3,1,1,2,'FIXED',1,5000,5000,'A1','A'),(4,2,1,1,'PER_M2',50,20000,1000000,'A1','A')
                    """);
            var fees = new LateFeeService(db);
            var ledger = new AppRepository(db);
            assertNull(fees.review(admin).policy());
            assertTrue(fees.review(accountant).previews().isEmpty());
            assertThrows(SecurityException.class, () -> fees.review(new AppUser(3,"r","R",Role.RESIDENT)));
            var start = today.minusDays(20);
            assertThrows(SecurityException.class, () -> fees.enable(accountant, 1, "2", "3.65", start, "QĐ 1"));
            assertThrows(IllegalArgumentException.class, () -> fees.enable(admin, 2, "2", "3.65", start, "QĐ 1"));
            assertThrows(IllegalArgumentException.class, () -> fees.enable(admin, 1, "2", "3.65", start, " "));
            fees.enable(admin, 1, "2", "3.65", start, "QĐ 1");
            var rows = fees.review(accountant).previews();
            assertEquals(2, rows.size());
            var first = rows.getFirst();
            assertEquals(1, first.source());
            assertEquals(10, first.days());
            assertEquals(new BigDecimal("1000"), first.amount());
            assertEquals(1, ledger.listCharges(2L, "").size());
            assertThrows(SecurityException.class, () -> fees.post(admin, 1, first.token()));
            assertThrows(IllegalArgumentException.class, () -> fees.waive(accountant, 2, rows.getLast().token(), " "));
            fees.waive(accountant, 2, rows.getLast().token(), "Đã được miễn");
            assertThrows(IllegalStateException.class, () -> fees.post(accountant, 2, rows.getLast().token()));
            ledger.recordPayment(1, new BigDecimal("250000"), "A", today, PaymentMethod.CASH, "p1", null, 2, null);
            assertThrows(IllegalStateException.class, () -> fees.post(accountant, 1, first.token()));
            var partial = fees.review(accountant).previews().getFirst();
            assertEquals(new BigDecimal("750"), partial.amount());
            ledger.correctPayment(1, new PaymentCorrection.Request(PaymentCorrection.Kind.ADJUSTMENT,
                    new BigDecimal("-50000"), null, "QA", "qa-1"), 2, today);
            assertThrows(IllegalStateException.class, () -> fees.post(accountant, 1, partial.token()));
            assertEquals(new BigDecimal("800"), fees.review(accountant).previews().getFirst().amount());
            sql.executeUpdate("UPDATE apartment_credits SET remaining_amount=30000 WHERE source_payment_id=1");
            sql.executeUpdate("INSERT INTO credit_applications(credit_id,charge_id,amount) SELECT id,1,20000 FROM apartment_credits WHERE source_payment_id=1");
            var updated = fees.review(accountant).previews().getFirst();
            assertEquals(new BigDecimal("780000"), updated.principal());
            assertEquals(new BigDecimal("780"), updated.amount());
            sql.executeUpdate("UPDATE billing_periods SET closed=TRUE WHERE id=2");
            assertThrows(IllegalStateException.class, () -> fees.post(accountant, 1, updated.token()));
            sql.executeUpdate("UPDATE billing_periods SET closed=FALSE WHERE id=2");
            fees.disable(admin);
            assertThrows(IllegalStateException.class, () -> fees.post(accountant, 1, updated.token()));
            fees.enable(admin, 1, "2", "3.65", start, "QĐ 2");
            assertThrows(IllegalStateException.class, () -> fees.post(accountant, 1, updated.token()));
            String token = fees.review(accountant).previews().getFirst().token();
            try (var pool = Executors.newFixedThreadPool(2)) {
                Callable<Integer> submit = () -> {
                    try { fees.post(accountant, 1, token); return 1; }
                    catch (IllegalStateException duplicate) { return 0; }
                };
                var one = pool.submit(submit);
                var two = pool.submit(submit);
                assertEquals(1, one.get() + two.get());
            }
            var result = fees.review(accountant);
            assertTrue(result.previews().isEmpty());
            assertEquals(2, result.history().size());
            assertEquals("Đã được miễn", result.history().getLast().reason());
            assertEquals(3, ledger.listCharges(1L, "").size());
            assertEquals(2, ledger.listCharges(2L, "").size());
            var report = new MonthlyFinanceReportService(ledger, new ExpenseRepository(db)).report(admin, month);
            assertEquals(new BigDecimal("1000780"), report.due());
            assertEquals(new BigDecimal("250000"), report.cashReceived());
            long posted = result.history().getFirst().posted();
            ledger.recordPayment(posted, new BigDecimal("780"), "A", today, PaymentMethod.CASH, "p2", null, 2, null);
            var paid = new MonthlyFinanceReportService(ledger, new ExpenseRepository(db)).report(admin, month);
            assertEquals(new BigDecimal("250780"), paid.cashReceived());
            assertEquals(new BigDecimal("780"), paid.recovered());
            sql.executeUpdate("INSERT INTO fee_rates(fee_type_id,unit_price,effective_from,created_by) VALUES (1,20000,'2020-01-01',1),(2,5000,'2020-01-01',1)");
            var next = month.plusMonths(1);
            var issued = ledger.issuePeriod(next.getYear(), next.getMonthValue(), next.atDay(1), next.atEndOfMonth(), 2);
            assertEquals(4, issued.chargeCount(), "Manual interest must never become a recurring fee");
        }
    }
}
