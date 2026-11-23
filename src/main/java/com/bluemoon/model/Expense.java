package com.bluemoon.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public record Expense(long id, LocalDate date, String category, String description,
                      BigDecimal amount, String recordedBy) {}
