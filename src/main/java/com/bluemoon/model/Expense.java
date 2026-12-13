package com.bluemoon.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record Expense(long id, LocalDate date, String category, String description,
                      BigDecimal amount, String recordedBy, long revision) {
    public record Change(Expense before, Expense after, long editorId, String editor, Instant editedAt) {}
}
