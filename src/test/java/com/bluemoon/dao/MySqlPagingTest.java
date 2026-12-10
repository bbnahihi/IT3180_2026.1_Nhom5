package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.BankReconciliationService;
import com.bluemoon.service.CollectionService;
import com.bluemoon.service.ResidentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.LocalDate;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlPagingTest {
    @Test @Timeout(120)
    void deepPagesRetainGlobalCountsAndRespectExportLimits() throws Exception {
        String url = System.getenv("BLUEMOON_IT_PAGING_DB_URL");
        assumeTrue(url != null && url.endsWith("/paging_qa"));
        var database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        try (var connection = database.openConnection(); var sql = connection.createStatement()) {
            try (var tables = sql.executeQuery("SHOW TABLES")) { assertFalse(tables.next()); }
            new DatabaseBootstrap(database).initialize();
            sql.executeUpdate("INSERT INTO app_users(username,password_hash,display_name,role) VALUES ('qa','unused','QA','ACCOUNTANT')");
            sql.executeUpdate("INSERT INTO fee_types(code,name,calculation_basis) VALUES ('F','Fee','FIXED')");
            sql.executeUpdate("""
                    INSERT INTO apartments(code,household_code,area_m2,household_name,contact_phone,move_in_date)
                    WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM seq WHERE n<1000)
                    SELECT CONCAT('A',n+1000),CONCAT('H',n),50,'QA','0900000000','2020-01-01' FROM seq
                    """);
            sql.executeUpdate("""
                    INSERT INTO billing_periods(period_year,period_month,issue_date,due_date,created_by)
                    WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM seq WHERE n<12)
                    SELECT 2025,n,MAKEDATE(2025,1) + INTERVAL (n-1) MONTH,'2025-12-31',1 FROM seq
                    """);
            sql.executeUpdate("""
                    INSERT INTO charges(billing_period_id,apartment_id,fee_type_id,calculation_basis_snapshot,
                                        quantity_snapshot,unit_price_snapshot,amount)
                    SELECT p.id,a.id,1,'FIXED',1,100,100 FROM apartments a CROSS JOIN billing_periods p
                    """);
            sql.executeUpdate("""
                    INSERT INTO residents(apartment_id,full_name,date_of_birth,gender,relationship,move_in_date)
                    SELECT apartment_id,CONCAT('QA ',id),'2000-01-01','MALE','OTHER','2020-01-01' FROM charges
                    """);
            sql.executeUpdate("""
                    INSERT INTO bank_transactions(reference,booked_on,amount,payer_name,description,imported_by)
                    SELECT CONCAT('QA-',id),'2025-12-01',100,'QA','',1 FROM charges
                    """);
        }
        var repo = new AppRepository(database);
        var people = new ResidentService(repo);
        var collection = new CollectionService(repo);
        var bank = new BankReconciliationService(new BankTransactionRepository(database));
        var accountant = new AppUser(1, "qa", "QA", Role.ACCOUNTANT);
        var directory = new ResidentService.DirectoryFilter("qa", null, false, LocalDate.of(2026, 1, 1));
        var debts = new CollectionService.DebtFilter(null, null, null, null, "A", CollectionService.DebtAge.ALL, null);
        measure("residents", i -> {
            var result = people.searchPage(accountant, directory, i, 25);
            assertEquals(12000, result.total());
            assertEquals(25, result.rows().size());
        });
        measure("debts", i -> {
            var result = collection.debtPage(accountant, debts, i, 25);
            assertEquals(12000, result.summary().total());
            assertEquals(1200000, result.summary().balance().intValueExact());
            assertEquals(25, result.rows().size());
        });
        measure("statements", i -> {
            var result = bank.page(accountant, true, i, 25);
            assertEquals(12000, result.total());
            assertEquals(25, result.rows().size());
        });
        measure("matching", i -> {
            var result = collection.matchCandidates(accountant, "Fee", i, 25);
            assertEquals(12000, result.total());
            assertEquals(25, result.rows().size());
        });
        assertThrows(IllegalArgumentException.class, () -> collection.exportDebts(accountant, debts));
        assertEquals(1000, collection.matchCandidates(accountant, "12/2025", 0, 25).total());
    }

    @FunctionalInterface interface Query { void run(int page) throws Exception; }

    private static void measure(String name, Query query) throws Exception {
        query.run(0);
        long[] times = new long[20];
        for (int i = 0; i < times.length; i++) {
            long start = System.nanoTime();
            query.run(i * 479 / (times.length - 1));
            times[i] = System.nanoTime() - start;
        }
        Arrays.sort(times);
        System.out.printf("%s (12000 rows, 20 reads): p95 %.1f ms%n", name, times[18] / 1e6);
    }
}
