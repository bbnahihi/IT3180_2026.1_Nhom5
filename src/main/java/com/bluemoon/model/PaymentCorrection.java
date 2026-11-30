package com.bluemoon.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record PaymentCorrection(long id, long paymentId, Kind kind, BigDecimal cashDelta,
                                BigDecimal allocationDelta, LocalDate effectiveDate, String reason,
                                long recordedBy, LocalDateTime recordedAt) {
    public enum Kind { REFUND, VOID, ADJUSTMENT }

    public record Request(Kind kind, BigDecimal amount, LocalDate refundDate, String reason, String idempotencyKey) {}
}
