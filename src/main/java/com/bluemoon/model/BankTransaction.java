package com.bluemoon.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BankTransaction(long id, Input input, Long paymentId, Long chargeId) {
    public record Input(String reference, LocalDate date, BigDecimal amount, String payer, String description) {}
}
