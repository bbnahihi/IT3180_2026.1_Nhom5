package com.bluemoon.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TransferSubmission(long id, String apartmentCode, String feeName, String period,
                                 String payerName, LocalDate transferredOn, BigDecimal amount, String reference,
                                 Status status, String reviewNote, Long paymentId, BankTransaction.TransferMatch statement) {
    public enum Status { PENDING, CONFIRMED, REJECTED }
}
