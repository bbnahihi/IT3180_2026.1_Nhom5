package com.bluemoon.web;

import com.bluemoon.model.Expense;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExpenseHistoryTest {
    @Test
    void showsBothSnapshotsAndEscapesLedgerText() {
        var before = new Expense(7, LocalDate.of(2026, 1, 1), "Điện", "<cũ>", BigDecimal.TEN, "QA", 0);
        var after = new Expense(7, LocalDate.of(2026, 1, 2), "Nước", "Mới", BigDecimal.ONE, "QA", 1);
        var change = new Expense.Change(before, after, 3, "editor&qa", Instant.parse("2026-02-01T18:15:00Z"));
        String html = FinancePages.expenseHistory(7, List.of(change));
        assertTrue(html.contains("#7"));
        assertTrue(html.contains("02/02/2026 01:15"));
        assertTrue(html.contains("editor&amp;qa"));
        assertTrue(html.contains("Điện") && html.contains("&lt;cũ&gt;"));
        assertFalse(html.contains("<cũ>"));
        assertTrue(html.contains("Nước") && html.contains("Mới"));
        assertTrue(html.contains("href=\"/expenses\""));
    }
}
