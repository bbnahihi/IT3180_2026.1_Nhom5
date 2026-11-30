package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.ExpenseService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlExpenseCorrectionTest {
    @Test
    void correctsAnExpenseAndRejectsAnEditBasedOnAnOlderCopy() throws Exception {
        String url = System.getenv("BLUEMOON_IT_DB_URL");
        assumeTrue("true".equals(System.getenv("BLUEMOON_IT_EXISTING_DB")) && url != null && !url.isBlank(),
                "Explicit opt-in required for the isolated MySQL QA database.");
        Database database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"),
                System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        AppUser accountant;
        try (var connection = database.openConnection(); var query = connection.createStatement();
             var rows = query.executeQuery("""
                     SELECT id, username, display_name FROM app_users WHERE role = 'ACCOUNTANT' AND active LIMIT 1
                     """)) {
            if (!rows.next()) throw new IllegalStateException("The QA database requires an accountant fixture.");
            accountant = new AppUser(rows.getLong("id"), rows.getString("username"),
                    rows.getString("display_name"), Role.ACCOUNTANT);
        }
        var service = new ExpenseService(new ExpenseRepository(database));
        var date = LocalDate.of(2026, 1, 1);
        String category = "QA-EXPENSE-" + UUID.randomUUID();
        try {
            service.record(accountant, date, category, "Đèn tầng 1", BigDecimal.valueOf(100_000));
            var original = service.list(accountant).stream().filter(row -> category.equals(row.category()))
                    .findFirst().orElseThrow();
            service.update(accountant, original, date, category, "Đèn tầng 2", BigDecimal.valueOf(120_000));
            assertThrows(IllegalStateException.class, () -> service.update(accountant, original, date, category,
                    "Đèn tầng 3", BigDecimal.valueOf(125_000)));

            var updated = service.list(accountant).stream().filter(row -> row.id() == original.id())
                    .findFirst().orElseThrow();
            assertEquals("Đèn tầng 2", updated.description());
            assertEquals(BigDecimal.valueOf(120_000), updated.amount());
            assertEquals(original.recordedBy(), updated.recordedBy());
        } finally {
            try (var connection = database.openConnection();
                 var delete = connection.prepareStatement("DELETE FROM expenses WHERE category = ?")) {
                delete.setString(1, category);
                delete.executeUpdate();
            }
        }
    }
}
