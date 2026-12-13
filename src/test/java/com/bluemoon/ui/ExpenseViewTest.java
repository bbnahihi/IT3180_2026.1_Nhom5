package com.bluemoon.ui;

import com.bluemoon.model.Expense;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpenseViewTest {
    @Test
    void showsEditorLocalTimeAndBothAmountsForTheSelectedExpense() {
        var before = new Expense(7, LocalDate.of(2026, 1, 1), "Điện", "Đèn", BigDecimal.valueOf(120), "QA", 0);
        var after = new Expense(7, LocalDate.of(2026, 1, 2), "Nước", "Bơm", BigDecimal.valueOf(350), "QA", 1);
        var change = new Expense.Change(before, after, 3, "editor", Instant.parse("2026-02-01T18:15:00Z"));
        String text = ExpenseView.historyText(List.of(change));
        assertTrue(text.contains("02/02/2026 01:15") && text.contains("editor"));
        assertTrue(text.contains("01/01/2026") && text.contains("Điện") && text.contains("Đèn") && text.contains("120"));
        assertTrue(text.contains("02/01/2026") && text.contains("Nước") && text.contains("Bơm") && text.contains("350"));
        assertTrue(text.indexOf("Đèn") < text.indexOf("Bơm"));
    }
}
