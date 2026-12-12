package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.FacilitiesService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;

import static com.bluemoon.dao.FacilitiesRepository.Status.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlFacilitiesTest {
    private final AppUser admin = new AppUser(1, "mgr", "QA", Role.ADMIN);
    private final AppUser accountant = new AppUser(2, "acc", "QA", Role.ACCOUNTANT);
    private final YearMonth month = YearMonth.of(2025, 12);

    @Test
    void rejectsInvalidInputAndWrongRolesBeforeOpeningDatabase() {
        var service = new FacilitiesService(new Database("jdbc:unused", "", ""));
        assertThrows(SecurityException.class, () -> service.cards(accountant));
        assertThrows(SecurityException.class, () -> service.issue(accountant, 1, "QA1"));
        assertThrows(SecurityException.class, () -> service.changeStatus(accountant, 1, ACTIVE, LOST));
        assertThrows(SecurityException.class, () -> service.monthly(new AppUser(3, "res", "QA", Role.RESIDENT), month));
        assertThrows(SecurityException.class, () -> service.associate(admin, month, 1, null, 1L));
        assertThrows(IllegalArgumentException.class, () -> service.issue(admin, 1, " "));
        assertThrows(IllegalArgumentException.class, () -> service.changeStatus(admin, 1, ACTIVE, null));
        assertThrows(IllegalArgumentException.class, () -> service.addContractor(admin, " ", "QA", ""));
        assertThrows(IllegalArgumentException.class, () -> service.addContractor(admin, "QA", "QA", "bad"));
    }

    @Test
    void apartmentCardsAndMonthlyExpenseLinksUseCurrentDatabaseState() throws Exception {
        String url = System.getenv("BLUEMOON_IT_FACILITIES_DB_URL");
        assumeTrue(url != null && url.endsWith("/facilities_qa"));
        var db = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(db).initialize();
        var service = new FacilitiesService(db);
        try (var connection = db.openConnection(); var sql = connection.createStatement()) {
            assertEquals("facilities_qa", connection.getCatalog());
            sql.executeUpdate("""
                    INSERT INTO app_users(id,username,password_hash,display_name,role) VALUES
                    (1,'mgr','unused','QA','ADMIN'), (2,'acc','unused','QA','ACCOUNTANT')
                    """);
            sql.executeUpdate("""
                    INSERT INTO apartments(id,code,household_code,area_m2,household_name,contact_phone,move_in_date,active)
                    VALUES (1,'A1','H1',50,'QA','0900000000','2020-01-01',TRUE),
                           (2,'A2','H2',50,'QA','0900000000','2020-01-01',FALSE)
                    """);
            assertThrows(SecurityException.class, () -> service.cards(new AppUser(2, "acc", "QA", Role.ADMIN)));
            assertThrows(IllegalArgumentException.class, () -> service.issue(admin, 2, "QA1"));
            service.issue(admin, 1, " qa1 ");
            assertThrows(IllegalArgumentException.class, () -> service.issue(admin, 1, "QA1"));
            var card = service.cards(admin).cards().getFirst();
            assertEquals("A1", card.apartment());
            assertEquals(ACTIVE, card.status());
            service.changeStatus(admin, card.id(), ACTIVE, LOST);
            assertThrows(IllegalStateException.class, () -> service.changeStatus(admin, card.id(), ACTIVE, RETURNED));
            service.changeStatus(admin, card.id(), LOST, RETURNED);
            assertEquals(RETURNED, service.cards(admin).cards().getFirst().status());
            sql.executeUpdate("UPDATE apartments SET active = FALSE WHERE id = 1");
            assertThrows(IllegalStateException.class, () -> service.changeStatus(admin, card.id(), RETURNED, ACTIVE));

            sql.executeUpdate("""
                    INSERT INTO expenses(id,expense_date,category,description,amount,recorded_by) VALUES
                    (1,'2025-12-01','QA','First',100,2), (2,'2025-12-31','QA','Last',250,2),
                    (3,'2026-01-01','QA','Next',500,2)
                    """);
            service.addContractor(admin, "QA", "Bảo trì", "0900000000");
            long id = service.monthly(accountant, month).contractors().getFirst().id();
            assertThrows(IllegalArgumentException.class, () -> service.associate(accountant, month, 1, null, 999L));
            assertThrows(IllegalArgumentException.class, () -> service.associate(accountant, month, 999, null, id));
            assertThrows(IllegalStateException.class, () -> service.associate(accountant, month, 3, null, id));
            service.associate(accountant, month, 1, null, id);
            assertThrows(IllegalStateException.class, () -> service.associate(accountant, month, 1, null, id));
            service.associate(accountant, month, 2, null, id);
            var report = service.monthly(admin, month);
            assertEquals(2, report.expenses().size());
            assertEquals(new BigDecimal("350"), report.contractors().getFirst().total());
            service.addContractor(accountant, "QA2", "An ninh", null);
            long other = service.monthly(accountant, month).contractors().getLast().id();
            service.associate(accountant, month, 2, id, other);
            assertThrows(IllegalStateException.class, () -> service.associate(accountant, month, 2, id, null));
            assertEquals(new BigDecimal("250"), service.monthly(admin, month).contractors().getLast().total());
            service.associate(accountant, month, 2, other, null);
            sql.executeUpdate("""
                    INSERT INTO billing_periods(period_year,period_month,issue_date,due_date,created_by,closed)
                    VALUES (2025,12,'2025-12-01','2025-12-20',2,TRUE)
                    """);
            assertThrows(IllegalStateException.class, () -> service.associate(accountant, month, 2, null, id));
            assertThrows(IllegalStateException.class, () -> service.associate(accountant, month, 1, id, null));
            assertEquals(new BigDecimal("100"), service.monthly(accountant, month).contractors().getFirst().total());
            assertEquals(3, new ExpenseRepository(db).listExpenses().size());
            sql.executeUpdate("UPDATE app_users SET active = FALSE WHERE id = 2");
            assertThrows(SecurityException.class, () -> service.monthly(accountant, month));
        }
    }
}
