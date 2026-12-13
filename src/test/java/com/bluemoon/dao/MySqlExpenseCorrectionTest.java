package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.ExpenseService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
        String username = "qa_" + UUID.randomUUID().toString().substring(0, 12);
        var users = new AppRepository(database);
        users.createUser(username, "unused", "QA Editor", Role.ACCOUNTANT);
        try {
            var editor = users.findLoginCredential(username).user();
            service.record(accountant, date, category, "Đèn tầng 1", BigDecimal.valueOf(100_000));
            var original = service.list(accountant).stream().filter(row -> category.equals(row.category()))
                    .findFirst().orElseThrow();
            Instant start = Instant.now().minusSeconds(2);
            service.update(editor, original, date.plusDays(1), category + "-2", "Đèn tầng 2", BigDecimal.valueOf(120_000));
            assertThrows(IllegalStateException.class, () -> service.update(accountant, original, date, category,
                    "Đèn tầng 3", BigDecimal.valueOf(125_000)));

            var updated = service.list(accountant).stream().filter(row -> row.id() == original.id())
                    .findFirst().orElseThrow();
            assertEquals("Đèn tầng 2", updated.description());
            assertEquals(BigDecimal.valueOf(120_000), updated.amount());
            assertEquals(original.recordedBy(), updated.recordedBy());
            assertEquals(date.plusDays(1), updated.date());
            assertEquals(category + "-2", updated.category());
            service.update(editor, updated, updated.date(), updated.category(), updated.description(), updated.amount());
            var history = service.history(accountant, original.id());
            assertEquals(1, history.size());
            var change = history.getFirst();
            assertEquals(original, change.before());
            assertEquals(updated, change.after());
            assertEquals(editor.id(), change.editorId());
            assertEquals(username, change.editor());
            assertTrue(change.editedAt().isAfter(start) && change.editedAt().isBefore(Instant.now().plusSeconds(2)));
            assertTrue(service.history(accountant, original.id() + 1).isEmpty());

            var missingEditor = new AppUser(-1, "missing", "Missing", Role.ACCOUNTANT);
            assertThrows(SQLIntegrityConstraintViolationException.class, () -> service.update(missingEditor, updated,
                    date, category, "Không được lưu", BigDecimal.TEN));
            assertEquals(history, service.history(accountant, original.id()));
            assertEquals(updated, service.list(accountant).stream().filter(row -> row.id() == original.id())
                    .findFirst().orElseThrow());
            service.update(editor, updated, date, category, original.description(), original.amount());
            assertThrows(IllegalStateException.class, () -> service.update(accountant, original, date, category,
                    "Thay đổi từ biểu mẫu cũ", BigDecimal.TEN));
            assertEquals(2, service.history(accountant, original.id()).size());
        } finally {
            try (var connection = database.openConnection();
                 var history = connection.prepareStatement("DELETE FROM expense_history WHERE before_category IN (?, ?)");
                 var delete = connection.prepareStatement("DELETE FROM expenses WHERE category IN (?, ?)");
                 var user = connection.prepareStatement("DELETE FROM app_users WHERE username = ?")) {
                history.setString(1, category);
                history.setString(2, category + "-2");
                history.executeUpdate();
                delete.setString(1, category);
                delete.setString(2, category + "-2");
                delete.executeUpdate();
                user.setString(1, username);
                user.executeUpdate();
            }
        }
    }
}
